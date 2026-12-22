package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.example.data.network.EthernetAwareHttpFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Optional ElevenLabs TTS client for Maya.
 * Uses only the user's locally stored encrypted API key + Voice ID.
 * Falls back cleanly via [onFallbackNeeded] when key/voice ID is missing, offline, or HTTP fails.
 */
class ElevenLabsTtsClient(
    private val context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
    private val onStatusEvent: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isPlaying = AtomicBoolean(false)
    @Volatile
    private var mediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeTempFile: File? = null
    @Volatile
    private var cancelledSeq = 0

    private val client: OkHttpClient by lazy {
        EthernetAwareHttpFactory.createBuilder(
            context = appContext,
            connectTimeoutSeconds = 12,
            readTimeoutSeconds = 25
        ).build()
    }

    fun isSpeaking(): Boolean = isPlaying.get()

    fun stop() {
        cancelledSeq += 1
        val mp = mediaPlayer
        mediaPlayer = null
        try {
            mp?.stop()
        } catch (_: Exception) {
        }
        try {
            mp?.release()
        } catch (_: Exception) {
        }
        activeTempFile?.let { f ->
            try { f.delete() } catch (_: Exception) {}
        }
        activeTempFile = null
        if (isPlaying.getAndSet(false)) {
            mainHandler.post { onSpeakingStateChanged(false) }
        }
    }

    fun speakOrFallback(
        text: String,
        apiKey: String,
        voiceId: String,
        onFallbackNeeded: (reason: String) -> Unit
    ) {
        val cleanedText = text.replace("*", "").replace("#", "").trim()
        if (cleanedText.isEmpty()) return

        val key = apiKey.trim()
        val voice = voiceId.trim()
        if (key.isEmpty() || voice.isEmpty()) {
            onFallbackNeeded("ElevenLabs API key or Voice ID missing")
            return
        }

        stop()
        val mySeq = cancelledSeq

        thread(isDaemon = true, name = "ElevenLabsTts") {
            try {
                val url = "https://api.elevenlabs.io/v1/text-to-speech/$voice"
                val json = JSONObject().apply {
                    put("text", cleanedText)
                    put("model_id", "eleven_multilingual_v2")
                }
                val body = json.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .addHeader("xi-api-key", key)
                    .addHeader("Accept", "audio/mpeg")
                    .post(body)
                    .build()

                val audioBytes = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val code = response.code
                        if (mySeq == cancelledSeq) {
                            mainHandler.post {
                                onStatusEvent("ElevenLabs HTTP $code — using Google TTS")
                                onFallbackNeeded("HTTP $code")
                            }
                        }
                        return@thread
                    }
                    response.body?.bytes()
                }

                if (audioBytes == null || audioBytes.isEmpty()) {
                    if (mySeq == cancelledSeq) {
                        mainHandler.post { onFallbackNeeded("Empty audio response") }
                    }
                    return@thread
                }
                if (mySeq != cancelledSeq) return@thread

                val tempFile = File.createTempFile("maya_tts_", ".mp3", appContext.cacheDir)
                FileOutputStream(tempFile).use { it.write(audioBytes) }
                activeTempFile = tempFile

                mainHandler.post {
                    if (mySeq != cancelledSeq) {
                        try { tempFile.delete() } catch (_: Exception) {}
                        return@post
                    }
                    playTempFile(tempFile, mySeq, onFallbackNeeded)
                }
            } catch (e: Exception) {
                if (mySeq == cancelledSeq) {
                    mainHandler.post {
                        onStatusEvent("ElevenLabs unavailable — using Google TTS")
                        onFallbackNeeded(e.message ?: "network error")
                    }
                }
            }
        }
    }

    private fun playTempFile(
        file: File,
        mySeq: Int,
        onFallbackNeeded: (reason: String) -> Unit
    ) {
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    if (mySeq == cancelledSeq) {
                        stop()
                    }
                }
                setOnErrorListener { _, what, extra ->
                    if (mySeq == cancelledSeq) {
                        stop()
                        onFallbackNeeded("MediaPlayer error $what/$extra")
                    }
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            isPlaying.set(true)
            onSpeakingStateChanged(true)
        } catch (e: Exception) {
            stop()
            onFallbackNeeded(e.message ?: "playback failed")
        }
    }
}
