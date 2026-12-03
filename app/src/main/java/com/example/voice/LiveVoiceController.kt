package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.util.Base64
import com.example.data.network.EthernetAwareHttpFactory
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Direct bidirectional voice controller powered by the Gemini Live API WebSocket (BidiGenerateContent).
 * Streams raw 16kHz PCM16 mono microphone chunks via AudioRecord and plays incoming 24kHz PCM16
 * response audio immediately via AudioTrack with NO speech-to-text or text-to-speech step.
 */
class LiveVoiceController(
    private val context: Context? = null,
    private val onSetupReady: () -> Unit,
    private val onUserTranscriptPartial: (String) -> Unit = {},
    private val onUserTranscript: (String) -> Unit,
    private val onAssistantTurnComplete: (String) -> Unit,
    private val onAmplitudeChanged: (Float) -> Unit,
    private val onSessionEnded: () -> Unit,
    private val onFallbackToOffline: (String) -> Unit,
    private val onDiagnosticEvent: (String) -> Unit = {}
) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 10,
        readTimeoutSeconds = 0,
        writeTimeoutSeconds = 15,
        pingIntervalSeconds = 20
    ).build()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isRunning = false
    @Volatile
    private var setupCompleted = false

    private val sessionSeq = AtomicInteger(0)
    private val isModelSpeaking = AtomicBoolean(false)
    @Volatile
    private var lastAudioEnqueuedAtMs = 0L

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null
    private var recordThread: Thread? = null
    private var playbackThread: Thread? = null
    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    @Volatile
    private var previousAudioMode: Int? = null

    private val pendingInputTranscript = StringBuilder()
    private val pendingOutputTranscript = StringBuilder()

    fun isLiveActive(): Boolean = isRunning && setupCompleted

    fun startSession(
        apiKey: String,
        preferredModel: String,
        systemInstruction: String,
        voiceName: String = "Puck"
    ) {
        stopSession(notifyEnded = false)
        if (apiKey.isBlank()) {
            onDiagnosticEvent("Aborted LiveVoiceController: Missing Gemini API key")
            onFallbackToOffline("Missing Gemini API key — using VoiceController fallback.")
            return
        }
        if (context != null && !EthernetAwareHttpFactory.isInternetAvailable(context)) {
            onDiagnosticEvent("Offline detected -> switching to VoiceController fallback")
            onFallbackToOffline("No internet connection — using VoiceController offline fallback.")
            return
        }

        val currentSessionId = sessionSeq.incrementAndGet()
        val liveModel = resolveLiveModel(preferredModel)
        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"

        isRunning = true
        setupCompleted = false
        isModelSpeaking.set(false)
        lastAudioEnqueuedAtMs = 0L
        pendingInputTranscript.clear()
        pendingOutputTranscript.clear()
        playbackQueue.clear()

        // Pre-warm AudioTrack concurrently during WebSocket TLS handshake
        thread(start = true, isDaemon = true, name = "LiveAudioPrewarm") {
            if (sessionSeq.get() == currentSessionId && isRunning) {
                initAudioPlayback()
            }
        }

        val netName = EthernetAwareHttpFactory.describeActiveNetwork(context)
        onDiagnosticEvent("LiveVoiceController opening WS ($liveModel, voice=$voiceName) via $netName")

        thread(start = true, isDaemon = true, name = "LiveVoiceWatchdog") {
            try {
                Thread.sleep(10_000)
                if (sessionSeq.get() == currentSessionId && isRunning && !setupCompleted) {
                    onDiagnosticEvent("Live setup timed out (10s) -> VoiceController fallback")
                    cleanupAudio()
                    isRunning = false
                    try {
                        webSocket?.cancel()
                    } catch (_: Exception) {
                    }
                    webSocket = null
                    onFallbackToOffline("Gemini Live timed out (10s) — switched to VoiceController.")
                }
            } catch (_: InterruptedException) {
            }
        }

        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (sessionSeq.get() != currentSessionId) return
                onDiagnosticEvent("Live WS connected (HTTP ${response.code}), sending setup...")

                val setupPayload = buildSetupPayload(
                    liveModel = liveModel,
                    systemInstruction = systemInstruction,
                    voiceName = voiceName
                )
                webSocket.send(setupPayload.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (sessionSeq.get() != currentSessionId) return
                handleServerMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (sessionSeq.get() != currentSessionId) return
                handleServerMessage(bytes.utf8())
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (sessionSeq.get() != currentSessionId) return
                val wasSetup = setupCompleted
                flushRemainingUserTranscript()
                cleanupAudio()
                isRunning = false
                val detail = if (reason.isNotBlank()) " ($code: $reason)" else " (code $code)"
                onDiagnosticEvent("Live WS closed$detail")
                if (!wasSetup) {
                    onFallbackToOffline("Live closed$detail — using VoiceController.")
                } else {
                    onSessionEnded()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (sessionSeq.get() != currentSessionId) return
                val wasSetup = setupCompleted
                flushRemainingUserTranscript()
                cleanupAudio()
                isRunning = false
                val httpInfo = response?.let { " HTTP ${it.code}" }.orEmpty()
                val errMsg = "${t.javaClass.simpleName}: ${t.message ?: "connection failed"}$httpInfo"
                onDiagnosticEvent("Live WS failure: $errMsg")
                if (!wasSetup) {
                    onFallbackToOffline("Live failed ($errMsg) — using VoiceController.")
                } else {
                    onSessionEnded()
                }
            }
        })
    }

    /**
     * Streams a compressed JPEG frame from camera or screen share into the active Gemini Live session.
     */
    fun sendImageFrame(jpegBytes: ByteArray) {
        val socket = webSocket ?: return
        if (!isRunning || !setupCompleted || jpegBytes.isEmpty()) return
        if (socket.queueSize() > 512_000L) return

        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        socket.send(
            """{"realtimeInput":{"mediaChunks":[{"mimeType":"image/jpeg","data":"$b64"}]}}"""
        )
    }

    private fun handleServerMessage(raw: String) {
        try {
            val json = JSONObject(raw)

            val errorObj = json.optJSONObject("error")
            if (errorObj != null) {
                val errCode = errorObj.optInt("code", -1)
                val errMsg = errorObj.optString("message", "Unknown Gemini Live error")
                onDiagnosticEvent("Gemini Live error $errCode: $errMsg")
                if (!setupCompleted) {
                    stopSession(notifyEnded = false)
                    onFallbackToOffline("Gemini Live error ($errCode): $errMsg")
                }
                return
            }

            if (json.has("setupComplete")) {
                setupCompleted = true
                onDiagnosticEvent("LiveVoiceController ready! Streaming 20ms AudioRecord -> AudioTrack")
                if (audioTrack == null) {
                    initAudioPlayback()
                }
                startAudioCapture()
                playReadyChime()
                onSetupReady()
                return
            }

            val serverContent = json.optJSONObject("serverContent") ?: return

            if (serverContent.optBoolean("interrupted", false)) {
                flushAudioPlayback()
                pendingOutputTranscript.clear()
            }

            val inputTranscript = serverContent.optJSONObject("inputTranscription")
                ?.optString("text")
                .orEmpty()
            if (inputTranscript.isNotBlank()) {
                pendingInputTranscript.append(inputTranscript)
                onUserTranscriptPartial(pendingInputTranscript.toString().trim())
            }

            val outputTranscript = serverContent.optJSONObject("outputTranscription")
                ?.optString("text")
                .orEmpty()
            if (outputTranscript.isNotBlank()) {
                pendingOutputTranscript.append(outputTranscript)
            }

            val modelTurn = serverContent.optJSONObject("modelTurn")
            val parts = modelTurn?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val partText = part.optString("text")
                    if (partText.isNotBlank() && outputTranscript.isBlank()) {
                        pendingOutputTranscript.append(partText)
                    }
                    val inlineData = part.optJSONObject("inlineData")
                    val mimeType = inlineData?.optString("mimeType").orEmpty()
                    val base64Audio = inlineData?.optString("data").orEmpty()
                    if (mimeType.startsWith("audio/pcm") && base64Audio.isNotEmpty()) {
                        enqueuePcmAudio(Base64.decode(base64Audio, Base64.DEFAULT))
                    }
                }
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                flushRemainingUserTranscript()
                val reply = pendingOutputTranscript.toString().trim()
                pendingOutputTranscript.clear()
                if (reply.isNotEmpty()) {
                    onAssistantTurnComplete(reply)
                }
            }
        } catch (e: Exception) {
            onDiagnosticEvent("Live frame note: ${e.message}")
        }
    }

    private fun flushRemainingUserTranscript() {
        val spoken = pendingInputTranscript.toString().trim()
        pendingInputTranscript.clear()
        if (spoken.isNotEmpty()) {
            onUserTranscript(spoken)
        }
    }

    private fun playReadyChime() {
        thread(start = true, isDaemon = true, name = "LiveReadyTone") {
            try {
                val toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 65)
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 65)
                Thread.sleep(90)
                toneGen.release()
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        if (audioRecord != null) return
        val sampleRate = INPUT_SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val recorder = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        ).firstNotNullOfOrNull { source ->
            try {
                val candidate = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    candidate
                } else {
                    candidate.release()
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            onDiagnosticEvent("AudioRecord init failed on device")
            stopSession(notifyEnded = false)
            onFallbackToOffline("Microphone stream unavailable; using VoiceController.")
            return
        }

        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (_: Exception) {
        }

        audioRecord = recorder
        recorder.startRecording()

        recordThread = thread(start = true, name = "LiveVoiceAudioRecord") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            val buffer = ByteArray(CHUNK_BYTES) // 20ms PCM16 mono chunks @ 16kHz

            while (isRunning && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val amplitude = computeNormalizedRms(buffer, read)
                    onAmplitudeChanged(amplitude)

                    val chunk = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val b64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                    webSocket?.send(
                        """{"realtimeInput":{"mediaChunks":[{"mimeType":"audio/pcm;rate=16000","data":"$b64"}]}}"""
                    )
                }
            }
        }
    }

    @Synchronized
    private fun initAudioPlayback() {
        if (audioTrack != null || !isRunning) return

        // Keep MODE_NORMAL + USAGE_MEDIA so speaker output is never trapped in the call earpiece
        try {
            val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                if (previousAudioMode == null) {
                    previousAudioMode = am.mode
                }
                if (am.mode != AudioManager.MODE_NORMAL) {
                    am.mode = AudioManager.MODE_NORMAL
                }
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }

        val sampleRate = OUTPUT_SAMPLE_RATE_HZ
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferBytes = (minBuf * 2).coerceAtLeast(4800)

        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build().also { it.play() }
        audioTrack = track
        playbackQueue.clear()

        playbackThread = thread(start = true, name = "LiveVoiceAudioTrack") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            while (isRunning) {
                try {
                    val chunk = playbackQueue.poll(80, TimeUnit.MILLISECONDS)
                    if (chunk == null) {
                        if (isModelSpeaking.get() &&
                            System.currentTimeMillis() - lastAudioEnqueuedAtMs > 550L
                        ) {
                            isModelSpeaking.set(false)
                        }
                        continue
                    }
                    if (!isRunning) break
                    var offset = 0
                    while (offset < chunk.size && isRunning) {
                        val written = track.write(chunk, offset, chunk.size - offset)
                        if (written <= 0) break
                        offset += written
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun enqueuePcmAudio(bytes: ByteArray) {
        if (isRunning && bytes.isNotEmpty()) {
            lastAudioEnqueuedAtMs = System.currentTimeMillis()
            isModelSpeaking.set(true)
            playbackQueue.offer(bytes)
        }
    }

    private fun flushAudioPlayback() {
        isModelSpeaking.set(false)
        playbackQueue.clear()
        try {
            audioTrack?.let { track ->
                track.pause()
                track.flush()
                track.play()
            }
        } catch (_: Exception) {
        }
    }

    private fun computeNormalizedRms(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sum / samples)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    fun stopSession(notifyEnded: Boolean = true) {
        sessionSeq.incrementAndGet()
        isRunning = false
        setupCompleted = false
        isModelSpeaking.set(false)
        flushRemainingUserTranscript()
        try {
            webSocket?.close(1000, "User ended session")
        } catch (_: Exception) {
        }
        webSocket = null
        cleanupAudio()
        if (notifyEnded) {
            onSessionEnded()
        }
    }

    fun release() {
        stopSession(notifyEnded = false)
    }

    private fun cleanupAudio() {
        isModelSpeaking.set(false)
        playbackQueue.clear()
        try {
            playbackThread?.interrupt()
        } catch (_: Exception) {
        }
        playbackThread = null

        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null

        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            audioTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
        recordThread = null

        try {
            val prevMode = previousAudioMode
            if (prevMode != null) {
                val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.mode = prevMode
                previousAudioMode = null
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val INPUT_SAMPLE_RATE_HZ = 16000
        const val OUTPUT_SAMPLE_RATE_HZ = 24000
        const val CHUNK_BYTES = 640 // 20ms at 16kHz PCM16 mono
        const val DEFAULT_LIVE_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"

        fun shouldUseLiveVoice(
            liveSwitchEnabled: Boolean,
            isInternetAvailable: Boolean,
            hasGeminiKey: Boolean
        ): Boolean = liveSwitchEnabled && isInternetAvailable && hasGeminiKey

        fun resolveLiveModel(preferred: String): String {
            val clean = preferred.removePrefix("models/").trim()
            return if (clean.contains("live", ignoreCase = true) ||
                clean.contains("native-audio", ignoreCase = true)
            ) {
                clean
            } else {
                DEFAULT_LIVE_MODEL
            }
        }

        fun buildSetupPayload(
            liveModel: String,
            systemInstruction: String,
            voiceName: String = "Puck"
        ): JSONObject {
            val generationConfig = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put(
                    "speechConfig",
                    JSONObject().put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", voiceName)
                        )
                    )
                )

            val vadConfig = JSONObject()
                .put("disabled", false)
                .put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                .put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                .put("prefixPaddingMs", 60)
                .put("silenceDurationMs", 200)

            return JSONObject().put(
                "setup",
                JSONObject()
                    .put("model", "models/$liveModel")
                    .put("generationConfig", generationConfig)
                    .put(
                        "realtimeInputConfig",
                        JSONObject().put("automaticActivityDetection", vadConfig)
                    )
                    .put("inputAudioTranscription", JSONObject())
                    .put("outputAudioTranscription", JSONObject())
                    .put(
                        "systemInstruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemInstruction))
                        )
                    )
            )
        }
    }
}
