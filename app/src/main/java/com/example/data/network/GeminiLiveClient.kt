package com.example.data.network

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.util.Base64
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Low-latency bidirectional Gemini Live API client over WebSocket (BidiGenerateContent).
 * Supports real-time PCM16 audio streaming with hardware AEC/NS, non-blocking AudioTrack queue,
 * live JPEG camera/screen frame streaming, and complete-turn transcript emission.
 */
class GeminiLiveClient(
    private val context: Context? = null,
    private val onSetupReady: () -> Unit,
    private val onUserTranscriptPartial: (String) -> Unit = {},
    private val onUserTranscript: (String) -> Unit,
    private val onAssistantTurnComplete: (String) -> Unit,
    private val onAmplitudeChanged: (Float) -> Unit,
    private val onSessionEnded: () -> Unit,
    private val onFallbackToRest: (String) -> Unit,
    private val onDiagnosticEvent: (String) -> Unit = {}
) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 12,
        readTimeoutSeconds = 0
    ).build()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isRunning = false
    @Volatile
    private var setupCompleted = false

    private val sessionSeq = AtomicInteger(0)

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null
    private var recordThread: Thread? = null
    private var playbackThread: Thread? = null
    private val playbackQueue = LinkedBlockingQueue<ByteArray>()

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
            onDiagnosticEvent("Aborted: Missing Gemini API key")
            onFallbackToRest("Missing Gemini API key.")
            return
        }

        val currentSessionId = sessionSeq.incrementAndGet()
        val liveModel = resolveLiveModel(preferredModel)
        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"

        isRunning = true
        setupCompleted = false
        pendingInputTranscript.clear()
        pendingOutputTranscript.clear()
        playbackQueue.clear()

        val netName = EthernetAwareHttpFactory.describeActiveNetwork(context)
        onDiagnosticEvent("Opening Live WS ($liveModel, voice=$voiceName) via $netName")

        thread(start = true, isDaemon = true, name = "GeminiLiveWatchdog") {
            try {
                Thread.sleep(12_000)
                if (sessionSeq.get() == currentSessionId && isRunning && !setupCompleted) {
                    onDiagnosticEvent("Live setup timed out after 12s -> fallback to Speech")
                    cleanupAudio()
                    isRunning = false
                    try {
                        webSocket?.cancel()
                    } catch (_: Exception) {
                    }
                    webSocket = null
                    onFallbackToRest("Gemini Live timed out (12s) — switched to Speech + Gemini.")
                }
            } catch (_: InterruptedException) {
            }
        }

        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (sessionSeq.get() != currentSessionId) return
                onDiagnosticEvent("WS connected (HTTP ${response.code}), sending setup...")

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
                onDiagnosticEvent("WS closed$detail")
                if (!wasSetup) {
                    onFallbackToRest("Live closed$detail — using Speech + Gemini.")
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
                onDiagnosticEvent("WS failure: $errMsg")
                if (!wasSetup) {
                    onFallbackToRest("Live failed ($errMsg) — using Speech + Gemini.")
                } else {
                    onSessionEnded()
                }
            }
        })
    }

    /**
     * Streams a compressed JPEG frame from camera or screen capture into the active Gemini Live session.
     * Drops the frame cleanly if the socket send queue is busy so audio latency stays unaffected.
     */
    fun sendImageFrame(jpegBytes: ByteArray) {
        val socket = webSocket ?: return
        if (!isRunning || !setupCompleted || jpegBytes.isEmpty()) return
        if (socket.queueSize() > 512_000L) return

        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "mediaChunks",
                JSONArray().put(
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", b64)
                )
            )
        )
        socket.send(payload.toString())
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
                    onFallbackToRest("Gemini Live error ($errCode): $errMsg")
                }
                return
            }

            if (json.has("setupComplete")) {
                setupCompleted = true
                onDiagnosticEvent("Live ready! Low-latency 16kHz mic + 24kHz speaker")
                initAudioPlayback()
                startAudioCapture()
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
            onDiagnosticEvent("Frame parse note: ${e.message}")
        }
    }

    private fun flushRemainingUserTranscript() {
        val spoken = pendingInputTranscript.toString().trim()
        pendingInputTranscript.clear()
        if (spoken.isNotEmpty()) {
            onUserTranscript(spoken)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2560)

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
            onFallbackToRest("Microphone stream unavailable; using speech recognition.")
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

        recordThread = thread(start = true, name = "JarvisLiveMic") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Exception) {
            }
            val buffer = ByteArray(1280) // 40ms chunks at 16kHz PCM16 mono
            while (isRunning && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val amplitude = computeNormalizedRms(buffer, read)
                    onAmplitudeChanged(amplitude)

                    val chunk = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val b64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                    val payload = JSONObject().put(
                        "realtimeInput",
                        JSONObject().put(
                            "mediaChunks",
                            JSONArray().put(
                                JSONObject()
                                    .put("mimeType", "audio/pcm;rate=16000")
                                    .put("data", b64)
                            )
                        )
                    )
                    webSocket?.send(payload.toString())
                }
            }
        }
    }

    private fun initAudioPlayback() {
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3840)

        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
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
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build().also { it.play() }
        audioTrack = track
        playbackQueue.clear()

        playbackThread = thread(start = true, name = "JarvisLiveSpeaker") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Exception) {
            }
            while (isRunning) {
                try {
                    val chunk = playbackQueue.poll(120, TimeUnit.MILLISECONDS) ?: continue
                    if (!isRunning) break
                    track.write(chunk, 0, chunk.size)
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun enqueuePcmAudio(bytes: ByteArray) {
        if (isRunning && bytes.isNotEmpty()) {
            playbackQueue.offer(bytes)
        }
    }

    private fun flushAudioPlayback() {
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

    private fun cleanupAudio() {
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
    }

    private fun resolveLiveModel(preferred: String): String {
        val clean = preferred.removePrefix("models/").trim()
        return if (clean.contains("live", ignoreCase = true) ||
            clean.contains("native-audio", ignoreCase = true)
        ) {
            clean
        } else {
            "gemini-2.5-flash-native-audio-preview-12-2025"
        }
    }

    companion object {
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
                .put("prefixPaddingMs", 80)
                .put("silenceDurationMs", 220)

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
