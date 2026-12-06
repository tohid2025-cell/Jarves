package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.model.AppLanguage
import com.example.voice.verification.SpeakerFeatureExtractor
import com.example.voice.verification.SpeakerVerificationCoordinator
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Pure Kotlin wake/sleep phrase matcher supporting English & Bengali speech recognition outputs.
 */
object WakePhraseMatcher {

    private val PUNCT_REGEX = Regex("[\\p{Punct}।,!?\"'`;:\\-–—]+")
    private val SPACE_REGEX = Regex("\\s+")

    private val SLEEP_PHRASES = listOf(
        "bye jarvis",
        "by jarvis",
        "buy jarvis",
        "goodbye jarvis",
        "good bye jarvis",
        "ok bye jarvis",
        "okay bye jarvis",
        "bye jarves",
        "bye jarvish",
        "bye service",
        "stop jarvis",
        "end jarvis",
        "বাই জারভিস",
        "বাই জারভেস",
        "বাই জার্ভিস",
        "বিদায় জারভিস",
        "বিদায় জারভেস",
        "বিদায় জার্ভিস",
        "জারভিস বন্ধ করো",
        "জারভিস থামো"
    )

    private val SHORT_EXACT_SLEEP = setOf(
        "bye",
        "goodbye",
        "good bye",
        "বিদায়",
        "কথা শেষ"
    )

    private val WAKE_PHRASES = listOf(
        "hey jarvis",
        "hey jarves",
        "hey jarvish",
        "hey service",
        "he jarvis",
        "hi jarvis",
        "hi jarves",
        "hello jarvis",
        "hello jarves",
        "ok jarvis",
        "okay jarvis",
        "a jarvis",
        "হেই জারভিস",
        "হেই জারভেস",
        "হেই জার্ভিস",
        "হে জারভিস",
        "হে জারভেস",
        "হাই জারভিস",
        "হাই জারভেস",
        "হ্যালো জারভিস",
        "হ্যালো জারভেস",
        "ওকে জারভিস",
        "ওকে জারভেস",
        "এই জারভিস",
        "এই জারভেস"
    )

    private val SHORT_WAKE_TOKENS = listOf(
        "jarvis",
        "jarves",
        "jarvish",
        "জারভিস",
        "জারভেস",
        "জার্ভিস"
    )

    fun normalize(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(PUNCT_REGEX, " ")
            .replace(SPACE_REGEX, " ")
            .trim()
    }

    fun isSleepPhrase(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        if (SLEEP_PHRASES.any { it in norm }) return true
        if (norm in SHORT_EXACT_SLEEP) return true
        return false
    }

    fun isWakePhrase(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty() || isSleepPhrase(norm)) return false
        if (WAKE_PHRASES.any { it in norm }) return true
        val words = norm.split(' ')
        if (words.size <= 3 && SHORT_WAKE_TOKENS.any { token -> token in norm }) {
            return true
        }
        return false
    }
}

/**
 * Lightweight always-on standby listener for "Hey Jarvis" / "হেই জারভিস".
 *
 * - On Android 13+ (API 33+): uses low-overhead AudioRecord RMS VAD (zero Google mic beeps during silence),
 *   runs optional on-device speaker verification if "Only My Voice" is active, and pipes buffered
 *   PCM16 audio to SpeechRecognizer via EXTRA_AUDIO_SOURCE.
 * - On Android < 13: runs a controlled SpeechRecognizer standby loop with fast partial matching.
 */
class WakeWordController(
    private val context: Context,
    private val speakerVerifier: SpeakerVerificationCoordinator? = null,
    private val onWakeDetected: (heardPhrase: String) -> Unit,
    private val onStatusUpdate: (String) -> Unit = {},
    private val onAmplitudeChanged: (Float) -> Unit = {},
    private val onSpeechHeard: (String) -> Unit = {},
    private val onError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "WakeWordLifecycle").apply { isDaemon = true }
    }

    private val wakeSeq = AtomicInteger(0)
    private val isStandbyActive = AtomicBoolean(false)

    @Volatile
    private var activeLanguage: AppLanguage = AppLanguage.ENGLISH
    @Volatile
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var vadThread: Thread? = null
    @Volatile
    private var speechRecognizer: SpeechRecognizer? = null
    @Volatile
    private var legacyRestartRunnable: Runnable? = null

    fun isRunning(): Boolean = isStandbyActive.get()

    fun startStandby(language: AppLanguage) {
        activeLanguage = language
        val seq = wakeSeq.incrementAndGet()
        isStandbyActive.set(true)

        lifecycleExecutor.execute {
            cleanupHardwareSync()
            if (wakeSeq.get() != seq || !isStandbyActive.get()) return@execute

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                startApi33VadLoop(seq)
            } else {
                postMain {
                    if (wakeSeq.get() == seq && isStandbyActive.get()) {
                        startLegacyRecognizerAttempt(seq)
                    }
                }
            }
        }
    }

    /**
     * Stops wake standby and waits briefly for the AudioRecord handle to close
     * before handing the microphone over to LiveVoiceController / VoiceController.
     */
    fun stopStandbyAndWait(maxWaitMs: Long = 350L, onReleased: (() -> Unit)? = null) {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        cancelLegacyRestart()

        lifecycleExecutor.execute {
            cleanupHardwareSync()
            postMain {
                onAmplitudeChanged(0f)
                onReleased?.invoke()
            }
        }
        if (onReleased == null) {
            // Best-effort wait when caller invokes synchronously from background
            try {
                vadThread?.join(maxWaitMs.coerceIn(50L, 400L))
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        cancelLegacyRestart()
        lifecycleExecutor.execute {
            cleanupHardwareSync()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startApi33VadLoop(seq: Int) {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val recorder = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        ).firstNotNullOfOrNull { src ->
            try {
                val candidate = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) candidate else {
                    candidate.release()
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

        if (recorder == null) {
            isStandbyActive.set(false)
            postMain {
                onStatusUpdate("Wake mic busy")
                onError("Wake-word microphone could not open.")
            }
            return
        }

        if (wakeSeq.get() != seq || !isStandbyActive.get()) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            return
        }

        audioRecord = recorder
        try {
            recorder.startRecording()
        } catch (e: Exception) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            audioRecord = null
            isStandbyActive.set(false)
            postMain {
                onError("Wake-word mic start failed: ${e.message ?: "busy"}")
            }
            return
        }

        postMain {
            onStatusUpdate("Listening for \"Hey Jarvis\"...")
        }

        vadThread = thread(start = true, name = "WakeWordVadThread") {
            val buf = ByteArray(CHUNK_BYTES)
            val preRoll = ArrayDeque<ByteArray>()
            val phraseStream = ByteArrayOutputStream()
            var ambientRms = 0.0045f
            var inSpeech = false
            var quietChunks = 0
            var lastUiAmpMs = 0L

            try {
                while (isStandbyActive.get() &&
                    wakeSeq.get() == seq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (!isStandbyActive.get() || wakeSeq.get() != seq) break
                    if (read <= 0) {
                        if (read < 0) break
                        continue
                    }

                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)
                    val now = System.currentTimeMillis()
                    if (now - lastUiAmpMs >= 65L) {
                        lastUiAmpMs = now
                        val normAmp = (rms / 0.18f).coerceIn(0f, 1f)
                        postMain {
                            if (isStandbyActive.get() && wakeSeq.get() == seq) {
                                onAmplitudeChanged(normAmp)
                            }
                        }
                    }

                    if (!inSpeech) {
                        if (rms < 0.024f) {
                            ambientRms = (ambientRms * 0.96f + rms * 0.04f).coerceIn(0.0012f, 0.014f)
                        }
                        preRoll.addLast(chunk)
                        while (preRoll.size > PRE_ROLL_CHUNKS) preRoll.removeFirst()

                        val onsetThresh = max(ONSET_MIN_RMS, ambientRms * 2.4f).coerceAtMost(0.026f)
                        if (rms >= onsetThresh) {
                            inSpeech = true
                            quietChunks = 0
                            phraseStream.reset()
                            for (pre in preRoll) {
                                phraseStream.write(pre)
                            }
                            preRoll.clear()
                        }
                    } else {
                        phraseStream.write(chunk)
                        if (rms >= CONTINUE_RMS) {
                            quietChunks = 0
                        } else {
                            quietChunks++
                        }

                        val readyByPause = quietChunks >= END_PAUSE_CHUNKS && phraseStream.size() >= MIN_PHRASE_BYTES
                        val droppedShortNoise = quietChunks >= END_PAUSE_CHUNKS && phraseStream.size() < MIN_PHRASE_BYTES
                        val readyByMaxLen = phraseStream.size() >= MAX_PHRASE_BYTES

                        if (droppedShortNoise) {
                            inSpeech = false
                            quietChunks = 0
                            phraseStream.reset()
                        } else if (readyByPause || readyByMaxLen) {
                            val capturedPcm = phraseStream.toByteArray()
                            inSpeech = false
                            quietChunks = 0
                            phraseStream.reset()

                            // Check optional speaker verification FIRST when enabled
                            val verifier = speakerVerifier
                            if (verifier?.shouldGateSpeech() == true && capturedPcm.size >= MIN_PHRASE_BYTES) {
                                val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(capturedPcm)
                                val eval = try {
                                    verifier.evaluateDetailed(floats)
                                } catch (t: Throwable) {
                                    Result.failure(t)
                                }
                                if (eval.isFailure) {
                                    val errNote = eval.exceptionOrNull()?.message ?: "Voice check error"
                                    postMain { onStatusUpdate("Voice check error: $errNote") }
                                    continue
                                }
                                val (score, accepted) = eval.getOrThrow()
                                if (!accepted) {
                                    postMain {
                                        onSpeechHeard(String.format(Locale.US, "Standby ignored other voice (%.2f)", score))
                                    }
                                    continue
                                }
                            }

                            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                                postMain { onStatusUpdate("Device SpeechRecognizer unavailable") }
                                continue
                            }

                            val transcript = recognizePcmViaPipeSync(seq, capturedPcm, activeLanguage)
                            if (!isStandbyActive.get() || wakeSeq.get() != seq) break

                            if (!transcript.isNullOrBlank()) {
                                if (WakePhraseMatcher.isWakePhrase(transcript)) {
                                    isStandbyActive.set(false)
                                    wakeSeq.incrementAndGet()
                                    playWakeAckTone()
                                    cleanupHardwareSync()
                                    postMain {
                                        onAmplitudeChanged(0f)
                                        onSpeechHeard("Wake word: \"$transcript\"")
                                        onWakeDetected(transcript)
                                    }
                                    break
                                } else {
                                    postMain {
                                        onSpeechHeard("Heard: \"$transcript\"")
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun recognizePcmViaPipeSync(
        seq: Int,
        pcmBytes: ByteArray,
        language: AppLanguage
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<String?>(null)
        var writerThread: Thread? = null

        postMain {
            if (!isStandbyActive.get() || wakeSeq.get() != seq) {
                latch.countDown()
                return@postMain
            }
            destroyRecognizerOnMain()
            val recognizer = try {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            } catch (_: Exception) {
                latch.countDown()
                return@postMain
            }
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    destroyRecognizerOnMain()
                    latch.countDown()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (WakePhraseMatcher.isWakePhrase(partial)) {
                        resultRef.compareAndSet(null, partial)
                        destroyRecognizerOnMain()
                        latch.countDown()
                    }
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!text.isNullOrBlank()) {
                        resultRef.compareAndSet(null, text)
                    }
                    destroyRecognizerOnMain()
                    latch.countDown()
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            try {
                val pipe = ParcelFileDescriptor.createPipe()
                val readFd = pipe[0]
                val writeFd = pipe[1]
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SpeakerFeatureExtractor.SAMPLE_RATE_HZ)
                }

                writerThread = thread(start = true, name = "WakePipeWriter") {
                    try {
                        ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { out ->
                            out.write(pcmBytes)
                            // Append 250ms trailing silence so ASR finalizes cleanly
                            out.write(ByteArray(8000))
                            out.flush()
                        }
                    } catch (_: Exception) {
                    }
                }
                recognizer.startListening(intent)
            } catch (_: Exception) {
                destroyRecognizerOnMain()
                latch.countDown()
            }
        }

        try {
            latch.await(4500L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        try {
            writerThread?.join(200L)
        } catch (_: Exception) {
        }
        postMain {
            if (resultRef.get() == null) {
                destroyRecognizerOnMain()
            }
        }
        return resultRef.get()
    }

    private fun startLegacyRecognizerAttempt(seq: Int) {
        if (!isStandbyActive.get() || wakeSeq.get() != seq) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Speech recognition service unavailable for wake word.")
            isStandbyActive.set(false)
            return
        }
        destroyRecognizerOnMain()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        } catch (_: Exception) {
            scheduleLegacyRetry(seq, 1200L)
            return
        }
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                onStatusUpdate("Listening for \"Hey Jarvis\"...")
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                if (!isStandbyActive.get() || wakeSeq.get() != seq) return
                onAmplitudeChanged(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                onAmplitudeChanged(0f)
            }

            override fun onError(error: Int) {
                if (!isStandbyActive.get() || wakeSeq.get() != seq) return
                destroyRecognizerOnMain()
                onAmplitudeChanged(0f)
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    isStandbyActive.set(false)
                    onError("Microphone permission required for Hey Jarvis.")
                    return
                }
                val delayMs = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 900L else 450L
                scheduleLegacyRetry(seq, delayMs)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isStandbyActive.get() || wakeSeq.get() != seq) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (WakePhraseMatcher.isWakePhrase(partial)) {
                    triggerLegacyWake(partial)
                }
            }

            override fun onResults(results: Bundle?) {
                if (!isStandbyActive.get() || wakeSeq.get() != seq) return
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (WakePhraseMatcher.isWakePhrase(text)) {
                    triggerLegacyWake(text)
                } else {
                    if (text.isNotEmpty()) {
                        onSpeechHeard("Heard: \"$text\"")
                    }
                    destroyRecognizerOnMain()
                    scheduleLegacyRetry(seq, 350L)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguage.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            destroyRecognizerOnMain()
            scheduleLegacyRetry(seq, 1000L)
        }
    }

    private fun triggerLegacyWake(phrase: String) {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        cancelLegacyRestart()
        destroyRecognizerOnMain()
        onAmplitudeChanged(0f)
        playWakeAckTone()
        onSpeechHeard("Wake word: \"$phrase\"")
        mainHandler.postDelayed({
            onWakeDetected(phrase)
        }, 120L)
    }

    private fun scheduleLegacyRetry(seq: Int, delayMs: Long) {
        cancelLegacyRestart()
        val runnable = Runnable {
            if (isStandbyActive.get() && wakeSeq.get() == seq) {
                startLegacyRecognizerAttempt(seq)
            }
        }
        legacyRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelLegacyRestart() {
        legacyRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        legacyRestartRunnable = null
    }

    private fun destroyRecognizerOnMain() {
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun cleanupHardwareSync() {
        val rec = audioRecord
        audioRecord = null
        val t = vadThread
        vadThread = null

        try {
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Exception) {
        }
        try {
            t?.join(400L)
        } catch (_: Exception) {
        }
        try {
            rec?.release()
        } catch (_: Exception) {
        }

        val latch = CountDownLatch(1)
        postMain {
            destroyRecognizerOnMain()
            latch.countDown()
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            try {
                latch.await(300L, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    private fun playWakeAckTone() {
        thread(start = true, isDaemon = true, name = "WakeAckTone") {
            var tone: ToneGenerator? = null
            try {
                tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 80)
                Thread.sleep(100)
            } catch (_: Exception) {
            } finally {
                try {
                    tone?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val CHUNK_BYTES = 640 // 20ms @ 16kHz PCM16 mono
        private const val PRE_ROLL_CHUNKS = 13 // 260ms
        private const val ONSET_MIN_RMS = 0.0085f
        private const val CONTINUE_RMS = 0.0055f
        private const val END_PAUSE_CHUNKS = 20 // 400ms pause ends phrase
        private const val MIN_PHRASE_BYTES = 12_800 // 0.40s
        private const val MAX_PHRASE_BYTES = 80_000 // 2.50s
    }
}
