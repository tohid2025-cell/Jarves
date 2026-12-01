package com.example.data.network

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Bidirectional Gemini Live API client over WebSocket (BidiGenerateContent).
 * Streams 16kHz PCM16 microphone audio up and plays 24kHz PCM16 voice replies down,
 * while emitting input/output transcripts for Room persistence and memory extraction.
 */
class GeminiLiveClient(
    context: Context? = null,
    private val onSetupReady: () -> Unit,
    private val onUserTranscript: (String) -> Unit,
    private val onAssistantTurnComplete: (String) -> Unit,
    private val onAmplitudeChanged: (Float) -> Unit,
    private val onSessionEnded: () -> Unit,
    private val onFallbackToRest: (String) -> Unit
) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 15,
        readTimeoutSeconds = 0
    ).build()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isRunning = false
    @Volatile
    private var setupCompleted = false

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var recordThread: Thread? = null

    private val pendingInputTranscript = StringBuilder()
    private val pendingOutputTranscript = StringBuilder()

    fun startSession(
        apiKey: String,
        preferredModel: String,
        systemInstruction: String
    ) {
        stopSession(notifyEnded = false)
        if (apiKey.isBlank()) {
            onFallbackToRest("Missing Gemini API key.")
            return
        }

        val liveModel = resolveLiveModel(preferredModel)
        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"

        isRunning = true
        setupCompleted = false
        pendingInputTranscript.clear()
        pendingOutputTranscript.clear()

        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setupPayload = JSONObject().put(
                    "setup",
                    JSONObject()
                        .put("model", "models/$liveModel")
                        .put(
                            "generationConfig",
                            JSONObject().put(
                                "responseModalities",
                                JSONArray().put("AUDIO")
                            )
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
                webSocket.send(setupPayload.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val wasSetup = setupCompleted
                cleanupAudio()
                isRunning = false
                if (!wasSetup) {
                    onFallbackToRest("Using Speech + Gemini voice mode.")
                } else {
                    onSessionEnded()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val wasSetup = setupCompleted
                cleanupAudio()
                isRunning = false
                if (!wasSetup) {
                    onFallbackToRest("Switched to Speech + Gemini voice mode.")
                } else {
                    onSessionEnded()
                }
            }
        })
    }

    private fun handleServerMessage(raw: String) {
        try {
            val json = JSONObject(raw)
            if (json.has("setupComplete")) {
                setupCompleted = true
                initAudioPlayback()
                startAudioCapture()
                onSetupReady()
                return
            }

            val serverContent = json.optJSONObject("serverContent") ?: return

            val inputTranscript = serverContent.optJSONObject("inputTranscription")
                ?.optString("text")
                .orEmpty()
            if (inputTranscript.isNotBlank()) {
                pendingInputTranscript.append(inputTranscript)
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
                        if (pendingInputTranscript.isNotBlank()) {
                            onUserTranscript(pendingInputTranscript.toString().trim())
                            pendingInputTranscript.clear()
                        }
                        playPcmAudio(Base64.decode(base64Audio, Base64.DEFAULT))
                    }
                }
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                if (pendingInputTranscript.isNotBlank()) {
                    onUserTranscript(pendingInputTranscript.toString().trim())
                    pendingInputTranscript.clear()
                }
                val reply = pendingOutputTranscript.toString().trim()
                pendingOutputTranscript.clear()
                if (reply.isNotEmpty()) {
                    onAssistantTurnComplete(reply)
                }
            }
        } catch (_: Exception) {
            // Ignore malformed incremental frames
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        ).firstNotNullOfOrNull { source ->
            try {
                val candidate = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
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
            stopSession(notifyEnded = false)
            onFallbackToRest("Microphone stream unavailable; using speech recognition.")
            return
        }

        audioRecord = recorder
        recorder.startRecording()

        recordThread = thread(start = true, name = "JarvisLiveMic") {
            val buffer = ByteArray(3200) // ~100ms at 16kHz PCM16 mono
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
        ).coerceAtLeast(4800)

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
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
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { it.play() }
    }

    private fun playPcmAudio(bytes: ByteArray) {
        try {
            audioTrack?.write(bytes, 0, bytes.size)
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
        isRunning = false
        setupCompleted = false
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
}
