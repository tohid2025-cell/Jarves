package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.model.AppLanguage
import com.example.voice.verification.SpeakerEvalStatus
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
 * Delegates fuzzy/phonetic matching and GitHub-synced Bengali variants to [BengaliCommandDictionary].
 */
object WakePhraseMatcher {

    fun normalize(raw: String): String = BengaliCommandDictionary.normalizeRaw(raw)

    fun isSleepPhrase(raw: String): Boolean = BengaliCommandDictionary.isSleepPhrase(raw)

    fun isWakePhrase(raw: String): Boolean = BengaliCommandDictionary.isWakePhrase(raw)
}

/**
 * Unified always-on standby listener for "Hey Jarvis" / "হেই জারভিস".
 *
 * Uses ONE exclusive [AudioRecord] stream protected by [MicOwnershipManager] across ALL Android API levels:
 * - Never contends with SpeechRecognizer or EnrollmentRecorder.
 * - Verifies on-device voiceprint FIRST (when "Only My Voice" is enabled) from the SAME AudioRecord buffer.
 * - Transcribes via API 33+ muted EXTRA_AUDIO_SOURCE pipe, or Gemini WAV fallback on the same buffer,
 *   eliminating repetitive Google mic start/stop beeps during standby.
 */
class WakeWordController(
    private val context: Context,
    private val speakerVerifier: SpeakerVerificationCoordinator? = null,
    private val isAssistantSpeakingProvider: () -> Boolean = { false },
    private val onWakeDetected: (heardPhrase: String) -> Unit,
    private val onStatusUpdate: (String) -> Unit = {},
    private val onAmplitudeChanged: (Float) -> Unit = {},
    private val onSpeechHeard: (String) -> Unit = {},
    private val onHeardTranscript: ((transcript: String, verifiedAccepted: Boolean?, score: Float?, capturedSamples: FloatArray?) -> Unit)? = null,
    private val onStrangerRejected: ((score: Float, threshold: Float) -> Unit)? = null,
    private val onVoiceLockCommandDetected: ((
        kind: BengaliCommandDictionary.CommandKind,
        phrase: String,
        alreadyVerifiedAccepted: Boolean?,
        score: Float?
    ) -> Unit)? = null,
    private val onTranscribeFallbackWav: ((wavBytes: ByteArray, language: AppLanguage) -> String?)? = null,
    private val onError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val beepMuter = SpeechBeepMuter(appContext)
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "WakeWordLifecycle").apply { isDaemon = true }
    }

    private val wakeSeq = AtomicInteger(0)
    private val isStandbyActive = AtomicBoolean(false)

    @Volatile
    private var activeLanguage: AppLanguage = AppLanguage.ENGLISH
    @Volatile
    var noiseSuppressionEnabled: Boolean = true
    @Volatile
    var customWakeWords: List<String> = LiveSilenceAndFarewellPolicy.DEFAULT_WAKE_WORDS
    @Volatile
    var onDeviceOnlyWakeMode: Boolean = true
    @Volatile
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile
    private var vadThread: Thread? = null
    @Volatile
    private var speechRecognizer: SpeechRecognizer? = null
    @Volatile
    private var activePipeReadFd: ParcelFileDescriptor? = null

    init {
        MicOwnershipManager.registerReleaser(MIC_OWNER_ID) {
            forceReleaseForOwnershipSync()
        }
    }

    fun isRunning(): Boolean = isStandbyActive.get()

    fun startStandby(language: AppLanguage) {
        activeLanguage = language
        val seq = wakeSeq.incrementAndGet()
        isStandbyActive.set(true)

        lifecycleExecutor.execute {
            cleanupHardwareSync()
            if (wakeSeq.get() != seq || !isStandbyActive.get()) return@execute

            MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 95L)
            if (wakeSeq.get() != seq || !isStandbyActive.get()) {
                MicOwnershipManager.release(MIC_OWNER_ID)
                return@execute
            }

            startUnifiedAudioRecordLoop(seq, preferredSourceIndex = 0)
        }
    }

    /**
     * Stops wake standby and ensures AudioRecord is released before transferring the mic.
     */
    fun stopStandbyAndWait(maxWaitMs: Long = 500L, onReleased: (() -> Unit)? = null) {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        val latch = CountDownLatch(1)

        lifecycleExecutor.execute {
            cleanupHardwareSync()
            MicOwnershipManager.release(MIC_OWNER_ID)
            logMicReleased("stopStandbyAndWait")
            latch.countDown()
            postMain {
                onAmplitudeChanged(0f)
                onReleased?.invoke()
            }
        }
        if (onReleased == null && Looper.myLooper() != Looper.getMainLooper()) {
            try {
                latch.await(maxWaitMs.coerceIn(100L, 800L), TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        lifecycleExecutor.execute {
            cleanupHardwareSync()
            MicOwnershipManager.release(MIC_OWNER_ID)
            logMicReleased("release")
        }
    }

    private fun forceReleaseForOwnershipSync() {
        wakeSeq.incrementAndGet()
        isStandbyActive.set(false)
        cleanupHardwareSync()
        MicOwnershipManager.release(MIC_OWNER_ID)
        logMicReleased("forceReleaseForOwnershipSync")
        postMain { onAmplitudeChanged(0f) }
    }

    @SuppressLint("MissingPermission")
    private fun startUnifiedAudioRecordLoop(seq: Int, preferredSourceIndex: Int) {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val candidateSources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        var chosenSourceIdx = preferredSourceIndex
        var recorder: AudioRecord? = null
        for (idx in preferredSourceIndex until candidateSources.size) {
            val src = candidateSources[idx]
            try {
                val cand = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (cand.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = cand
                    chosenSourceIdx = idx
                    break
                } else {
                    cand.release()
                }
            } catch (e: SecurityException) {
                isStandbyActive.set(false)
                MicOwnershipManager.release(MIC_OWNER_ID)
                postMain {
                    onStatusUpdate("Mic permission missing")
                    onError("Microphone permission required for Hey Jarvis.")
                }
                return
            } catch (_: Exception) {
            }
        }

        if (recorder == null) {
            isStandbyActive.set(false)
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain {
                onStatusUpdate("Wake mic busy")
                onError("Wake-word microphone could not open (busy by another app).")
            }
            return
        }

        if (wakeSeq.get() != seq || !isStandbyActive.get()) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        audioRecord = recorder
        MicOwnershipManager.registerActiveHandle(
            ownerId = MIC_OWNER_ID,
            closeAudioRecord = {
                val r = audioRecord
                audioRecord = null
                if (r != null) {
                    try {
                        if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) r.stop()
                    } catch (_: Throwable) {
                    }
                    try {
                        r.release()
                    } catch (_: Throwable) {
                    }
                }
            },
            threadProvider = { vadThread }
        )
        if (noiseSuppressionEnabled) {
            try {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            } catch (_: Exception) {
            }
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            } catch (_: Exception) {
            }
        }
        try {
            recorder.startRecording()
        } catch (e: Exception) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            audioRecord = null
            isStandbyActive.set(false)
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain {
                onStatusUpdate("Wake mic start failed")
                onError("Wake-word mic start failed: ${e.message ?: "busy"}")
            }
            return
        }

        postMain {
            val waitingMsg = if (activeLanguage == AppLanguage.BENGALI) {
                "হেই জারভিসের জন্য অপেক্ষা করছি"
            } else {
                "Waiting for \"Hey Jarvis\"..."
            }
            onStatusUpdate(waitingMsg)
        }

        vadThread = thread(start = true, name = "WakeWordVadThread") {
            val buf = ByteArray(CHUNK_BYTES)
            val preRoll = ArrayDeque<ByteArray>()
            val phraseStream = ByteArrayOutputStream()
            var ambientRms = 0.0045f
            var inSpeech = false
            var quietChunks = 0
            var lastUiAmpMs = 0L

            var initialCheckChunks = 0
            var maxInitialRms = 0f
            var deadSignalReported = false
            var negativeReadStreak = 0

            try {
                while (isStandbyActive.get() &&
                    wakeSeq.get() == seq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (!isStandbyActive.get() || wakeSeq.get() != seq) break

                    if (read < 0) {
                        negativeReadStreak++
                        if (negativeReadStreak >= 5) {
                            deadSignalReported = true
                            val msg = "Wake mic read failed (code $read). Microphone may be busy."
                            isStandbyActive.set(false)
                            postMain { onError(msg) }
                            break
                        }
                        continue
                    }
                    if (read == 0) {
                        initialCheckChunks++
                        if (initialCheckChunks >= 100 && maxInitialRms == 0f) {
                            deadSignalReported = true
                            break
                        }
                        continue
                    }
                    negativeReadStreak = 0

                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)
                    if (initialCheckChunks < 100) {
                        initialCheckChunks++
                        if (rms > maxInitialRms) maxInitialRms = rms
                        if (initialCheckChunks == 100 && maxInitialRms == 0f) {
                            // HAL delivered pure digital zeros -> try fallback source or surface error
                            deadSignalReported = true
                            break
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastUiAmpMs >= 65L) {
                        lastUiAmpMs = now
                        val normAmp = VoiceController.sanitizeAmplitude(rms / 0.16f)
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

                        val onsetThresh = max(ONSET_MIN_RMS, ambientRms * 2.2f).coerceAtMost(0.022f)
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
                            preRoll.clear()
                        } else if (readyByPause || readyByMaxLen) {
                            val capturedPcm = phraseStream.toByteArray()
                            inSpeech = false
                            quietChunks = 0
                            phraseStream.reset()
                            preRoll.clear()

                            // 1. Check on-device voiceprint FIRST on the SAME AudioRecord capture (with VAD silence gate)
                            val verifier = speakerVerifier
                            val svState = verifier?.state?.value
                            var standbyVerifiedAccepted: Boolean? = null
                            var standbyScore: Float? = null
                            val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(capturedPcm)
                            if (svState != null && svState.enabled && !svState.isModelPresent) {
                                postMain {
                                    val msg = if (activeLanguage == AppLanguage.BENGALI) {
                                        "ভয়েস লক চালু কিন্তু মডেল ডাউনলোড করা নেই।"
                                    } else {
                                        "Only My Voice is ON but the voice model is missing."
                                    }
                                    onError(msg)
                                }
                                isStandbyActive.set(false)
                                break
                            }
                            if (verifier?.shouldGateSpeech() == true && capturedPcm.size >= MIN_PHRASE_BYTES) {
                                val eval = try {
                                    verifier.evaluateWithOutcome(
                                        samples = floats,
                                        allowAdaptiveLearning = true,
                                        isAssistantSpeaking = isAssistantSpeakingProvider()
                                    )
                                } catch (t: Throwable) {
                                    com.example.voice.verification.SpeakerEvalResult(
                                        status = SpeakerEvalStatus.ERROR,
                                        errorMessage = t.message
                                    )
                                }
                                when (eval.status) {
                                    SpeakerEvalStatus.SILENCE_NO_SPEECH -> {
                                        // Ambient noise / odd sound only — clear buffers and continue fresh
                                        preRoll.clear()
                                        phraseStream.reset()
                                        continue
                                    }
                                    SpeakerEvalStatus.ERROR -> {
                                        preRoll.clear()
                                        phraseStream.reset()
                                        val errNote = eval.errorMessage ?: "Voice check error"
                                        postMain { onError(errNote) }
                                        continue
                                    }
                                    SpeakerEvalStatus.REJECTED_STRANGER -> {
                                        // Clear buffers immediately so odd sounds ("আং"/"উং") never block next speech
                                        preRoll.clear()
                                        phraseStream.reset()
                                        val score = eval.score ?: 0f
                                        val thresh = eval.threshold
                                        postMain {
                                            onStrangerRejected?.invoke(score, thresh)
                                        }
                                        continue
                                    }
                                    SpeakerEvalStatus.MATCHED -> {
                                        standbyVerifiedAccepted = true
                                        standbyScore = eval.score
                                    }
                                }
                            } else {
                                // Even when gate is OFF, ignore empty ambient noise before wasting ASR
                                if (!SpeakerFeatureExtractor.analyzeVoiceActivity(floats).hasClearSpeech) {
                                    continue
                                }
                            }

                            // 2. Transcribe that SAME capturedPcm cleanly without dual mic open
                            var transcript: String? = null
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                SpeechRecognizer.isRecognitionAvailable(appContext)
                            ) {
                                transcript = recognizePcmViaPipeSync(seq, capturedPcm, activeLanguage)
                            }
                            if (!isStandbyActive.get() || wakeSeq.get() != seq) break

                            if (!onDeviceOnlyWakeMode && transcript.isNullOrBlank() && onTranscribeFallbackWav != null) {
                                val wav = VoiceController.encodePcm16ToWav(capturedPcm, sampleRate)
                                transcript = try {
                                    onTranscribeFallbackWav.invoke(wav, activeLanguage)
                                } catch (_: Throwable) {
                                    null
                                }
                            }

                            if (!isStandbyActive.get() || wakeSeq.get() != seq) break

                            if (!transcript.isNullOrBlank()) {
                                val fixed = BengaliCommandDictionary.normalizeTranscriptForAssistant(transcript)
                                val cmdKind = BengaliCommandDictionary.classifyCommand(fixed)

                                if (cmdKind == BengaliCommandDictionary.CommandKind.ENABLE_ONLY_MY_VOICE ||
                                    cmdKind == BengaliCommandDictionary.CommandKind.DISABLE_ONLY_MY_VOICE
                                ) {
                                    if (standbyVerifiedAccepted == null &&
                                        verifier != null &&
                                        svState != null &&
                                        svState.isModelPresent &&
                                        svState.hasVoiceprint
                                    ) {
                                        val eval = try {
                                            verifier.evaluateWithOutcome(
                                                samples = floats,
                                                allowAdaptiveLearning = true,
                                                isAssistantSpeaking = isAssistantSpeakingProvider()
                                            )
                                        } catch (_: Throwable) {
                                            null
                                        }
                                        if (eval != null && eval.status != SpeakerEvalStatus.SILENCE_NO_SPEECH) {
                                            standbyScore = eval.score
                                            standbyVerifiedAccepted = eval.accepted
                                            if (!eval.accepted) {
                                                postMain {
                                                    onStrangerRejected?.invoke(eval.score ?: 0f, eval.threshold)
                                                }
                                                continue
                                            }
                                        }
                                    }

                                    wakeSeq.incrementAndGet()
                                    isStandbyActive.set(false)
                                    releaseAudioRecordOnlySync(recorder)
                                    MicOwnershipManager.release(MIC_OWNER_ID)
                                    try {
                                        Thread.sleep(60L)
                                    } catch (_: InterruptedException) {
                                    }
                                    val finalAccepted = standbyVerifiedAccepted
                                    val finalScore = standbyScore
                                    postMain {
                                        onAmplitudeChanged(0f)
                                        onHeardTranscript?.invoke(fixed, finalAccepted, finalScore, floats)
                                        onVoiceLockCommandDetected?.invoke(cmdKind, fixed, finalAccepted, finalScore)
                                    }
                                    return@thread
                                } else if (
                                    cmdKind == BengaliCommandDictionary.CommandKind.WAKE_HEY_JARVIS ||
                                    LiveSilenceAndFarewellPolicy.matchWakeWord(fixed, customWakeWords) != null
                                ) {
                                    val wakeMatch = LiveSilenceAndFarewellPolicy.matchWakeWord(fixed, customWakeWords)
                                    wakeSeq.incrementAndGet()
                                    isStandbyActive.set(false)
                                    playWakeAckTone()
                                    releaseAudioRecordOnlySync(recorder)
                                    MicOwnershipManager.release(MIC_OWNER_ID)
                                    try {
                                        Thread.sleep(60L)
                                    } catch (_: InterruptedException) {
                                    }
                                    val finalAccepted = standbyVerifiedAccepted
                                    val finalScore = standbyScore
                                    postMain {
                                        onAmplitudeChanged(0f)
                                        onHeardTranscript?.invoke(fixed, finalAccepted, finalScore, floats)
                                        onSpeechHeard("WAKE_WORD_HEARD word=${wakeMatch?.matchedWord ?: "wake"}")
                                        onWakeDetected(fixed)
                                    }
                                    return@thread
                                } else {
                                    val finalAccepted = standbyVerifiedAccepted
                                    val finalScore = standbyScore
                                    postMain {
                                        onHeardTranscript?.invoke(fixed, finalAccepted, finalScore, floats)
                                        onSpeechHeard("Heard: \"$fixed\"")
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                if (isStandbyActive.get() && wakeSeq.get() == seq) {
                    postMain { onError("Wake mic error: ${t.message ?: "failed"}") }
                }
            } finally {
                releaseAudioRecordOnlySync(recorder)
            }

            if (deadSignalReported && isStandbyActive.get() && wakeSeq.get() == seq) {
                if (chosenSourceIdx + 1 < candidateSources.size) {
                    postMain { onStatusUpdate("Switching wake mic source...") }
                    lifecycleExecutor.execute {
                        if (isStandbyActive.get() && wakeSeq.get() == seq) {
                            startUnifiedAudioRecordLoop(seq, preferredSourceIndex = chosenSourceIdx + 1)
                        }
                    }
                } else {
                    isStandbyActive.set(false)
                    MicOwnershipManager.release(MIC_OWNER_ID)
                    postMain {
                        onError("Microphone signal is 0.00 (no audio from mic — close other audio apps).")
                    }
                }
            } else if (!isStandbyActive.get()) {
                MicOwnershipManager.release(MIC_OWNER_ID)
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
        val writeStarted = AtomicBoolean(false)
        val writeFdRef = AtomicReference<ParcelFileDescriptor?>(null)
        var writerThread: Thread? = null

        fun startWritingPipeOnce() {
            if (!writeStarted.compareAndSet(false, true)) return
            val wfd = writeFdRef.getAndSet(null) ?: return
            writerThread = thread(start = true, name = "WakePipeWriter") {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(wfd).use { out ->
                        var offset = 0
                        while (offset < pcmBytes.size && isStandbyActive.get() && wakeSeq.get() == seq) {
                            val len = minOf(3200, pcmBytes.size - offset)
                            out.write(pcmBytes, offset, len)
                            offset += len
                        }
                        // Append ~280ms trailing silence so on-device/cloud ASR finalizes cleanly
                        out.write(ByteArray(9000))
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }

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
                override fun onReadyForSpeech(params: Bundle?) {
                    beepMuter.restoreAfterReady(180L)
                    startWritingPipeOnce()
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    beepMuter.restoreNow()
                }

                override fun onError(error: Int) {
                    try {
                        writeFdRef.getAndSet(null)?.close()
                    } catch (_: Throwable) {
                    }
                    postMain {
                        beepMuter.restoreNow()
                        destroyRecognizerOnMain()
                        latch.countDown()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = try {
                        partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                    } catch (_: Throwable) {
                        ""
                    }
                    if (WakePhraseMatcher.isWakePhrase(partial)) {
                        resultRef.compareAndSet(null, partial)
                        postMain {
                            beepMuter.restoreNow()
                            destroyRecognizerOnMain()
                            latch.countDown()
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val text = try {
                        results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                    } catch (_: Throwable) {
                        null
                    }
                    if (!text.isNullOrBlank()) {
                        resultRef.compareAndSet(null, text)
                    }
                    postMain {
                        beepMuter.restoreNow()
                        destroyRecognizerOnMain()
                        latch.countDown()
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            try {
                val pipe = ParcelFileDescriptor.createPipe()
                val readFd = pipe[0]
                val writeFd = pipe[1]
                activePipeReadFd = readFd
                writeFdRef.set(writeFd)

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

                beepMuter.muteBriefly(650L)
                recognizer.startListening(intent)
                mainHandler.postDelayed({ startWritingPipeOnce() }, 220L)
            } catch (_: Exception) {
                beepMuter.restoreNow()
                try {
                    writeFdRef.getAndSet(null)?.close()
                } catch (_: Exception) {
                }
                destroyRecognizerOnMain()
                latch.countDown()
            }
        }

        try {
            latch.await(4200L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        try {
            writerThread?.join(250L)
        } catch (_: Exception) {
        }
        postMain {
            beepMuter.restoreNow()
            if (resultRef.get() == null) {
                destroyRecognizerOnMain()
            }
        }
        return resultRef.get()
    }

    private fun destroyRecognizerOnMain() {
        beepMuter.restoreNow()
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        try {
            activePipeReadFd?.close()
        } catch (_: Exception) {
        }
        activePipeReadFd = null
    }

    private fun releaseAudioEffectsSync() {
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
    }

    private fun releaseAudioRecordOnlySync(rec: AudioRecord?) {
        releaseAudioEffectsSync()
        val target = rec ?: audioRecord
        if (target != null && audioRecord === target) {
            audioRecord = null
        }
        try {
            if (target != null && target.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                target.stop()
            }
        } catch (_: Exception) {
        }
        try {
            target?.release()
        } catch (_: Exception) {
        }
    }

    private fun cleanupHardwareSync() {
        releaseAudioEffectsSync()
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
        MicOwnershipManager.joinThreadBounded(
            thread = t,
            ownerId = MIC_OWNER_ID,
            timeoutMs = MicOwnershipManager.DEFAULT_THREAD_JOIN_TIMEOUT_MS,
            contextLabel = "WakeWordController.cleanup"
        )
        try {
            rec?.release()
        } catch (_: Exception) {
        }
        MicOwnershipManager.clearActiveHandle(MIC_OWNER_ID)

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
        const val STAGE_WAKE_LISTENER_MIC_RELEASED = "WAKE_LISTENER_MIC_RELEASED"

        fun shouldAcquireMicForWake(wakeSwitchEnabled: Boolean, hasMicPermission: Boolean): Boolean {
            return wakeSwitchEnabled && hasMicPermission
        }

        fun logMicReleased(reason: String) {
            com.example.diagnostics.JarvisTerminalLog.recordOk(
                category = com.example.diagnostics.TerminalCategory.MIC,
                stage = STAGE_WAKE_LISTENER_MIC_RELEASED,
                component = "WakeWordController",
                message = "$STAGE_WAKE_LISTENER_MIC_RELEASED reason=$reason"
            )
        }

        const val MIC_OWNER_ID = "wake_standby"
        private const val CHUNK_BYTES = 640 // 20ms @ 16kHz PCM16 mono
        private const val PRE_ROLL_CHUNKS = 14 // 280ms
        private const val ONSET_MIN_RMS = 0.0080f
        private const val CONTINUE_RMS = 0.0052f
        private const val END_PAUSE_CHUNKS = 14 // 280ms pause ends phrase faster for snappy response
        private const val MIN_PHRASE_BYTES = 11_200 // 0.35s
        private const val MAX_PHRASE_BYTES = 80_000 // 2.50s
    }
}
