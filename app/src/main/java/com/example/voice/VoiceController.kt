package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.model.AppLanguage
import com.example.model.JarvisVoice
import com.example.voice.verification.SpeakerEvalStatus
import com.example.voice.verification.SpeakerFeatureExtractor
import com.example.voice.verification.SpeakerVerificationCoordinator
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.max

enum class TtsErrorReason {
    MISSING_ENGINE,
    MISSING_LANGUAGE,
    SYNTHESIS_ERROR
}

data class TtsErrorInfo(
    val reason: TtsErrorReason,
    val errorCode: Int,
    val enginePackage: String = "",
    val detail: String = ""
)

object TtsSettingsHelper {
    const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"

    fun openTtsSettings(context: Context): Boolean {
        val intents = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(android.provider.Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        return false
    }
}

class VoiceController(
    private val context: Context,
    private val speakerVerifier: SpeakerVerificationCoordinator? = null,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onVerifiedAudioCaptured: ((wavBytes: ByteArray, pcmBytes: ByteArray) -> Unit)? = null,
    private val onVerificationRejected: () -> Unit = {},
    private val onStrangerRejected: ((score: Float?, threshold: Float?) -> Unit)? = null,
    private val onRmsChanged: (Float) -> Unit,
    private val onRecognitionError: (String) -> Unit,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
    private val onStatusEvent: (String) -> Unit = {},
    private val onListeningReady: () -> Unit = {},
    private val onTtsError: (TtsErrorInfo) -> Unit = {}
) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    @Volatile
    private var activeEnginePackage: String? = null
    @Volatile
    private var lastRequestedLanguageSupported = true
    private val triedEnginePackages = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val ttsLock = Any()
    private data class SpeakRequest(
        val text: String,
        val language: AppLanguage,
        val voice: JarvisVoice,
        val speechRateOverride: Float? = null,
        val pitchOverride: Float? = null
    )

    @Volatile
    private var lastFailedSpeakRequest: SpeakRequest? = null
    private val pendingSpeakQueue = ArrayDeque<SpeakRequest>()
    private val activeUtteranceIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingRetryByUtterance = java.util.concurrent.ConcurrentHashMap<String, SpeakRequest>()

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val beepMuter = SpeechBeepMuter(appContext)
    private val verifyExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VoiceControllerVerify").apply { isDaemon = true }
    }
    private val captureSeq = AtomicInteger(0)
    private val isCapturingVerified = AtomicBoolean(false)
    private val forceFinishVerified = AtomicBoolean(false)
    private val isTtsSpeaking = AtomicBoolean(false)
    @Volatile
    private var verifiedAudioRecord: AudioRecord? = null
    @Volatile
    private var verifiedRecordThread: Thread? = null
    @Volatile
    private var activePipeReadFd: ParcelFileDescriptor? = null
    @Volatile
    private var lastCapturedSamples: FloatArray? = null

    private var listeningWatchdogRunnable: Runnable? = null
    private var readyWatchdogRunnable: Runnable? = null
    private var ttsWatchdogRunnable: Runnable? = null

    private val latestRmsValue = java.util.concurrent.atomic.AtomicReference(0f)
    private val rmsCallbackGuard = AtomicBoolean(false)

    @Volatile
    internal var asyncMainPoster: ((() -> Unit) -> Boolean) = { block -> mainHandler.post(block) }

    fun isSpeaking(): Boolean = isTtsSpeaking.get()

    fun getLastCapturedSamples(): FloatArray? = lastCapturedSamples

    fun currentRms(): Float = latestRmsValue.get()

    init {
        MicOwnershipManager.registerReleaser(MIC_OWNER_ID) {
            forceReleaseForOwnershipSync()
        }
        initTts()
    }

    internal fun postMain(block: () -> Unit) {
        // Always post asynchronously to the main Handler — never execute inline on the main thread.
        asyncMainPoster {
            try {
                block()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun handleRecognizerRms(
        rmsdB: Float,
        isStale: Boolean,
        deliverToListener: (Float) -> Unit
    ): Boolean {
        if (isStale) return false
        if (!rmsCallbackGuard.compareAndSet(false, true)) return false
        return try {
            val normalized = normalizeSpeechRecognizerRms(rmsdB)
            latestRmsValue.set(normalized)
            deliverToListener(normalized)
            true
        } catch (_: Throwable) {
            false
        } finally {
            rmsCallbackGuard.set(false)
        }
    }

    private fun forceReleaseForOwnershipSync() {
        captureSeq.incrementAndGet()
        cancelListeningWatchdog()
        cancelReadyWatchdog()
        stopVerifiedCaptureOnly()

        val latch = CountDownLatch(1)
        postMain {
            beepMuter.restoreNow()
            destroyRecognizer()
            onRmsChanged(0f)
            latch.countDown()
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            try {
                latch.await(300L, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
        MicOwnershipManager.release(MIC_OWNER_ID)
    }

    private fun discoverInstalledTtsEngines(): List<String> {
        val discovered = linkedSetOf<String>()
        try {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            val resolved = appContext.packageManager.queryIntentServices(intent, 0)
            resolved.mapNotNull { it.serviceInfo?.packageName }
                .filter { it.isNotBlank() }
                .forEach { discovered.add(it) }
        } catch (_: Exception) {
        }
        try {
            textToSpeech?.engines
                ?.mapNotNull { it.name }
                ?.filter { it.isNotBlank() }
                ?.forEach { discovered.add(it) }
        } catch (_: Exception) {
        }
        // Prefer Google TTS first if installed, then any other engine
        return discovered.sortedBy { if (it == TtsSettingsHelper.GOOGLE_TTS_PACKAGE) 0 else 1 }
    }

    private fun pickNextFallbackEngine(): String? {
        val engines = discoverInstalledTtsEngines()
        return engines.firstOrNull { pkg -> pkg !in triedEnginePackages }
    }

    private fun tryFallbackEngineWithPending(pending: SpeakRequest?, errorCode: Int): Boolean {
        val nextEngine = pickNextFallbackEngine() ?: return false
        synchronized(ttsLock) {
            if (pending != null) {
                synchronized(pendingSpeakQueue) {
                    pendingSpeakQueue.addFirst(pending)
                }
            }
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            }
            textToSpeech = null
            ttsReady = false
        }
        postMain {
            onStatusEvent("Switching TTS engine to $nextEngine after error $errorCode")
        }
        initTts(enginePackage = nextEngine)
        return true
    }

    private fun emitTtsFailure(errorCode: Int, detail: String, failedRequest: SpeakRequest? = null) {
        if (failedRequest != null) {
            lastFailedSpeakRequest = failedRequest
        }
        val engines = discoverInstalledTtsEngines()
        val reason = classifyTtsError(
            errorCode = errorCode,
            hasAnyEngine = engines.isNotEmpty(),
            languageSupported = lastRequestedLanguageSupported
        )
        val info = TtsErrorInfo(
            reason = reason,
            errorCode = errorCode,
            enginePackage = activeEnginePackage.orEmpty(),
            detail = detail
        )
        postMain {
            onStatusEvent(detail)
            onTtsError(info)
            onSpeakingStateChanged(false)
        }
    }

    /**
     * Clears failed-engine history, cleanly rebinds the device TTS engine, and replays
     * the last failed utterance (used by the Retry button in the TTS recovery dialog).
     */
    fun retryLastTts(): Boolean {
        val replay = lastFailedSpeakRequest
        synchronized(ttsLock) {
            triedEnginePackages.clear()
            activeEnginePackage = null
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            }
            textToSpeech = null
            ttsReady = false
            if (replay != null) {
                synchronized(pendingSpeakQueue) {
                    pendingSpeakQueue.clear()
                    pendingSpeakQueue.addLast(replay)
                }
            }
        }
        initTts(enginePackage = null)
        return replay != null
    }

    private fun initTts(enginePackage: String? = null) {
        try {
            val engineToUse = enginePackage?.takeIf { it.isNotBlank() }
            if (engineToUse != null) {
                triedEnginePackages.add(engineToUse)
                activeEnginePackage = engineToUse
            }
            val initListener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    try {
                        val defaultEng = textToSpeech?.defaultEngine
                        if (activeEnginePackage.isNullOrBlank() && !defaultEng.isNullOrBlank()) {
                            activeEnginePackage = defaultEng
                            triedEnginePackages.add(defaultEng)
                        }
                        textToSpeech?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                isTtsSpeaking.set(true)
                                postMain {
                                    scheduleTtsWatchdog()
                                    onSpeakingStateChanged(true)
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                if (utteranceId != null) {
                                    activeUtteranceIds.remove(utteranceId)
                                    pendingRetryByUtterance.remove(utteranceId)
                                }
                                val queueEmpty = synchronized(pendingSpeakQueue) { pendingSpeakQueue.isEmpty() }
                                if (activeUtteranceIds.isEmpty() && queueEmpty) {
                                    isTtsSpeaking.set(false)
                                    postMain {
                                        cancelTtsWatchdog()
                                        onSpeakingStateChanged(false)
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                handleUtteranceError(utteranceId, TextToSpeech.ERROR)
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                handleUtteranceError(utteranceId, errorCode)
                            }
                        })
                    } catch (_: Exception) {
                    }
                    postMain {
                        var first = true
                        while (true) {
                            val next = synchronized(pendingSpeakQueue) {
                                if (pendingSpeakQueue.isEmpty()) null else pendingSpeakQueue.removeFirst()
                            } ?: break
                            speak(
                                text = next.text,
                                language = next.language,
                                voice = next.voice,
                                flushExisting = first,
                                speechRateOverride = next.speechRateOverride,
                                pitchOverride = next.pitchOverride
                            )
                            first = false
                        }
                    }
                } else {
                    ttsReady = false
                    if (tryFallbackEngineWithPending(pending = null, errorCode = status)) {
                        return@OnInitListener
                    }
                    isTtsSpeaking.set(false)
                    activeUtteranceIds.clear()
                    pendingRetryByUtterance.clear()
                    synchronized(pendingSpeakQueue) { pendingSpeakQueue.clear() }
                    emitTtsFailure(status, "Device TTS unavailable (code $status)")
                }
            }
            textToSpeech = if (engineToUse != null) {
                TextToSpeech(appContext, initListener, engineToUse)
            } else {
                TextToSpeech(appContext, initListener)
            }
        } catch (e: Exception) {
            ttsReady = false
            if (tryFallbackEngineWithPending(pending = null, errorCode = TextToSpeech.ERROR)) {
                return
            }
            isTtsSpeaking.set(false)
            activeUtteranceIds.clear()
            pendingRetryByUtterance.clear()
            synchronized(pendingSpeakQueue) { pendingSpeakQueue.clear() }
            emitTtsFailure(TextToSpeech.ERROR, "TTS init failed: ${e.message ?: "error"}")
        }
    }

    private fun handleUtteranceError(utteranceId: String?, errorCode: Int) {
        val retrySpec = utteranceId?.let { pendingRetryByUtterance.remove(it) }
        if (utteranceId != null) {
            activeUtteranceIds.remove(utteranceId)
        }
        if (retrySpec != null && ttsReady && textToSpeech != null) {
            postMain {
                val retried = speakSafeFallbackRetry(
                    text = retrySpec.text,
                    language = retrySpec.language,
                    voice = retrySpec.voice,
                    flushExisting = activeUtteranceIds.isEmpty(),
                    speechRateOverride = retrySpec.speechRateOverride,
                    pitchOverride = retrySpec.pitchOverride
                )
                if (!retried) {
                    if (tryFallbackEngineWithPending(pending = retrySpec, errorCode = errorCode)) {
                        return@postMain
                    }
                    if (activeUtteranceIds.isEmpty() && synchronized(pendingSpeakQueue) { pendingSpeakQueue.isEmpty() }) {
                        isTtsSpeaking.set(false)
                        cancelTtsWatchdog()
                        emitTtsFailure(errorCode, "Device TTS error (code $errorCode)")
                    }
                }
            }
            return
        }
        if (tryFallbackEngineWithPending(pending = retrySpec, errorCode = errorCode)) {
            return
        }
        val queueEmpty = synchronized(pendingSpeakQueue) { pendingSpeakQueue.isEmpty() }
        if (activeUtteranceIds.isEmpty() && queueEmpty) {
            isTtsSpeaking.set(false)
            postMain {
                cancelTtsWatchdog()
                emitTtsFailure(errorCode, "Device TTS error (code $errorCode)")
            }
        }
    }

    private fun scheduleTtsWatchdog() {
        cancelTtsWatchdog()
        val runnable = Runnable {
            isTtsSpeaking.set(false)
            onSpeakingStateChanged(false)
        }
        ttsWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 25_000L)
    }

    private fun cancelTtsWatchdog() {
        ttsWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsWatchdogRunnable = null
    }

    private fun scheduleReadyWatchdog(seq: Int) {
        cancelReadyWatchdog()
        val runnable = Runnable {
            if (captureSeq.get() == seq) {
                captureSeq.incrementAndGet()
                cancelListeningWatchdog()
                beepMuter.restoreNow()
                destroyRecognizer()
                MicOwnershipManager.release(MIC_OWNER_ID)
                onRmsChanged(0f)
                onRecognitionError("Speech recognizer did not start within 10s (microphone busy or network offline).")
            }
        }
        readyWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 10_000L)
    }

    private fun cancelReadyWatchdog() {
        readyWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        readyWatchdogRunnable = null
    }

    private fun scheduleListeningWatchdog(seq: Int) {
        cancelListeningWatchdog()
        val runnable = Runnable {
            if (captureSeq.get() == seq) {
                captureSeq.incrementAndGet()
                cancelReadyWatchdog()
                beepMuter.restoreNow()
                destroyRecognizer()
                MicOwnershipManager.release(MIC_OWNER_ID)
                onRmsChanged(0f)
                onRecognitionError("Listening timed out. Tap mic to try again.")
            }
        }
        listeningWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 22_000L)
    }

    private fun cancelListeningWatchdog() {
        listeningWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        listeningWatchdogRunnable = null
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    fun startListening(language: AppLanguage, muteBeeps: Boolean = false) {
        stopSpeaking()
        cancelListeningWatchdog()
        cancelReadyWatchdog()
        val seq = captureSeq.incrementAndGet()
        stopVerifiedCaptureOnly()
        lastCapturedSamples = null
        postMain { destroyRecognizer() }

        val shouldVerify = speakerVerifier?.shouldGateSpeech() == true
        val shouldAutoEnrollCapture = !shouldVerify && speakerVerifier?.shouldCaptureForAutoEnrollment() == true
        val svState = speakerVerifier?.state?.value
        if (svState != null && svState.enabled && !svState.isModelPresent) {
            postMain {
                onRecognitionError("Only My Voice is enabled, but the ECAPA voice model is missing.")
            }
            return
        }

        if (shouldVerify || shouldAutoEnrollCapture) {
            // Single-mic capture FIRST -> verify speaker if locked, or keep samples for 0/20 auto-enrollment.
            verifyExecutor.execute {
                if (captureSeq.get() != seq) return@execute
                MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 95L)
                if (captureSeq.get() != seq) {
                    MicOwnershipManager.release(MIC_OWNER_ID)
                    return@execute
                }
                startVerifiedTurnRecording(seq, language, preferredSourceIndex = 0)
            }
        } else {
            verifyExecutor.execute {
                if (captureSeq.get() != seq) return@execute
                MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 95L)
                if (captureSeq.get() != seq) {
                    MicOwnershipManager.release(MIC_OWNER_ID)
                    return@execute
                }
                postMain {
                    if (captureSeq.get() == seq) {
                        startRecognizerInternal(seq, language, pipeSourcePcm = null, muteBeeps = muteBeeps)
                    } else {
                        MicOwnershipManager.release(MIC_OWNER_ID)
                    }
                }
            }
        }
    }

    /**
     * Captures one short utterance via single-mic AudioRecord and evaluates voiceprint even when
     * Only My Voice gate is currently OFF (used to verify lock-toggle voice commands).
     */
    fun captureSampleAndVerifySpeaker(
        thresholdOverride: Float? = null,
        onVerifiedResult: (accepted: Boolean, score: Float?, threshold: Float?) -> Unit,
        onVerifyError: (String) -> Unit
    ) {
        val verifier = speakerVerifier
        if (verifier == null || !verifier.state.value.isModelPresent || !verifier.state.value.hasVoiceprint) {
            onVerifyError("Voiceprint or model is missing.")
            return
        }
        stopSpeaking()
        cancelListeningWatchdog()
        cancelReadyWatchdog()
        val seq = captureSeq.incrementAndGet()
        stopVerifiedCaptureOnly()
        postMain { destroyRecognizer() }

        verifyExecutor.execute {
            if (captureSeq.get() != seq) return@execute
            MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 95L)
            if (captureSeq.get() != seq) {
                MicOwnershipManager.release(MIC_OWNER_ID)
                return@execute
            }
            captureAudioAndEvaluateOnce(seq, verifier, thresholdOverride, onVerifiedResult, onVerifyError)
        }
    }

    @SuppressLint("MissingPermission")
    private fun captureAudioAndEvaluateOnce(
        seq: Int,
        verifier: SpeakerVerificationCoordinator,
        thresholdOverride: Float?,
        onVerifiedResult: (Boolean, Float?, Float?) -> Unit,
        onVerifyError: (String) -> Unit
    ) {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

        var recorder: AudioRecord? = null
        for (src in listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            try {
                val cand = AudioRecord(
                    src, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf
                )
                if (cand.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = cand
                    break
                } else {
                    cand.release()
                }
            } catch (_: Exception) {
            }
        }
        if (recorder == null) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain { onVerifyError("Microphone unavailable for voiceprint verification.") }
            return
        }

        verifiedAudioRecord = recorder
        registerVerifiedMicHandle()
        forceFinishVerified.set(false)
        isCapturingVerified.set(true)
        try {
            recorder.startRecording()
        } catch (e: Exception) {
            isCapturingVerified.set(false)
            try { recorder.release() } catch (_: Exception) {}
            verifiedAudioRecord = null
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain { onVerifyError("Mic start failed: ${e.message ?: "busy"}") }
            return
        }

        verifiedRecordThread = thread(start = true, name = "QuickSpeakerVerifyMic") {
            val buf = ByteArray(640)
            val pcmOut = ByteArrayOutputStream()
            var speechStarted = false
            var quietChunks = 0
            var totalChunks = 0
            try {
                while (isCapturingVerified.get() && captureSeq.get() == seq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read <= 0) {
                        totalChunks++
                        if (totalChunks >= 250) break
                        continue
                    }
                    totalChunks++
                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)
                    val safeAmp = sanitizeAmplitude(rms / 0.16f)
                    postMain {
                        if (captureSeq.get() == seq) onRmsChanged(safeAmp)
                    }
                    if (!speechStarted) {
                        if (rms >= 0.0085f) {
                            speechStarted = true
                            pcmOut.write(chunk)
                        } else if (totalChunks >= 250) { // 5s max wait
                            break
                        }
                    } else {
                        pcmOut.write(chunk)
                        quietChunks = if (rms >= 0.0052f) 0 else quietChunks + 1
                        if (quietChunks >= 35 || pcmOut.size() >= 128_000) break
                    }
                }
            } finally {
                isCapturingVerified.set(false)
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                } catch (_: Exception) {}
                try { recorder.release() } catch (_: Exception) {}
                if (verifiedAudioRecord === recorder) verifiedAudioRecord = null
                MicOwnershipManager.release(MIC_OWNER_ID)
                postMain { onRmsChanged(0f) }
            }

            if (captureSeq.get() != seq) return@thread
            val bytes = pcmOut.toByteArray()
            if (bytes.size < 8_000) {
                postMain { onVerifyError("No voice heard during verification check.") }
                return@thread
            }
            val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(bytes)
            val eval = verifier.evaluateWithOutcome(
                samples = floats,
                thresholdOverride = thresholdOverride,
                allowAdaptiveLearning = true,
                isAssistantSpeaking = isTtsSpeaking.get()
            )
            postMain {
                when (eval.status) {
                    com.example.voice.verification.SpeakerEvalStatus.MATCHED -> {
                        onVerifiedResult(true, eval.score, eval.threshold)
                    }
                    com.example.voice.verification.SpeakerEvalStatus.REJECTED_STRANGER -> {
                        onVerifiedResult(false, eval.score, eval.threshold)
                    }
                    com.example.voice.verification.SpeakerEvalStatus.SILENCE_NO_SPEECH -> {
                        onVerifyError("No voice heard during verification check.")
                    }
                    com.example.voice.verification.SpeakerEvalStatus.ERROR -> {
                        onVerifyError(eval.errorMessage ?: "Verification error")
                    }
                }
            }
        }
    }

    /**
     * Used after on-device speaker verification succeeds when a non-Gemini provider needs STT.
     * On API 33+ feeds the already-recorded PCM16 bytes through a ParcelFileDescriptor pipe;
     * on older APIs falls back cleanly to single-mic SpeechRecognizer.
     */
    fun transcribeVerifiedPcm(pcmBytes: ByteArray, language: AppLanguage, muteBeeps: Boolean = true) {
        cancelListeningWatchdog()
        cancelReadyWatchdog()
        val seq = captureSeq.incrementAndGet()
        postMain { destroyRecognizer() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && pcmBytes.isNotEmpty()) {
            postMain {
                if (captureSeq.get() == seq) {
                    startRecognizerInternal(seq, language, pipeSourcePcm = pcmBytes, muteBeeps = muteBeeps)
                }
            }
        } else {
            verifyExecutor.execute {
                if (captureSeq.get() != seq) return@execute
                MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 90L)
                if (captureSeq.get() != seq) {
                    MicOwnershipManager.release(MIC_OWNER_ID)
                    return@execute
                }
                postMain {
                    if (captureSeq.get() == seq) {
                        startRecognizerInternal(seq, language, pipeSourcePcm = null, muteBeeps = muteBeeps)
                    } else {
                        MicOwnershipManager.release(MIC_OWNER_ID)
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startVerifiedTurnRecording(
        seq: Int,
        language: AppLanguage,
        preferredSourceIndex: Int
    ) {
        if (captureSeq.get() != seq) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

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
                MicOwnershipManager.release(MIC_OWNER_ID)
                postMain {
                    onRecognitionError("Microphone permission is required.")
                }
                return
            } catch (_: Exception) {
            }
        }

        if (recorder == null) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain {
                onRecognitionError("Microphone is currently busy by another app. Please try again.")
            }
            return
        }

        verifiedAudioRecord = recorder
        registerVerifiedMicHandle()
        forceFinishVerified.set(false)
        isCapturingVerified.set(true)

        try {
            recorder.startRecording()
        } catch (e: Exception) {
            isCapturingVerified.set(false)
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            verifiedAudioRecord = null
            MicOwnershipManager.release(MIC_OWNER_ID)
            postMain {
                onRecognitionError("Could not start microphone (${e.message ?: "busy"}). Please try again.")
            }
            return
        }

        postMain {
            onListeningReady()
            onStatusEvent("Listening (voiceprint lock ON)...")
        }

        verifiedRecordThread = thread(start = true, name = "VerifiedTurnMic") {
            val buf = ByteArray(640) // 20ms @ 16kHz PCM16 mono
            val preRoll = ArrayDeque<ByteArray>()
            val capturedSpeech = ByteArrayOutputStream()
            var ambientRms = 0.004f
            var speechStarted = false
            var quietChunksAfterSpeech = 0
            var totalChunks = 0
            var lastUiAmpMs = 0L

            var maxStartupRms = 0f
            var deadSignalDetected = false
            var negativeReadStreak = 0
            var lastNegativeCode = 0

            try {
                while (isCapturingVerified.get() &&
                    captureSeq.get() == seq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (!isCapturingVerified.get() || captureSeq.get() != seq) break
                    if (read < 0) {
                        lastNegativeCode = read
                        negativeReadStreak++
                        if (negativeReadStreak >= 5) {
                            deadSignalDetected = true
                            break
                        }
                        continue
                    }
                    if (read == 0) {
                        totalChunks++
                        if (totalChunks >= 100 && maxStartupRms == 0f) {
                            deadSignalDetected = true
                            break
                        }
                        continue
                    }
                    negativeReadStreak = 0

                    totalChunks++
                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)
                    if (totalChunks <= 100) {
                        if (rms > maxStartupRms) maxStartupRms = rms
                        if (totalChunks == 100 && maxStartupRms == 0f) {
                            deadSignalDetected = true
                            break
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastUiAmpMs >= 45L) {
                        lastUiAmpMs = now
                        val normAmp = sanitizeAmplitude(rms / 0.16f)
                        postMain {
                            if (captureSeq.get() == seq && isCapturingVerified.get()) {
                                onRmsChanged(normAmp)
                            }
                        }
                    }

                    if (!speechStarted) {
                        if (rms < 0.025f) {
                            ambientRms = (ambientRms * 0.95f + rms * 0.05f).coerceIn(0.001f, 0.015f)
                        }
                        preRoll.addLast(chunk)
                        while (preRoll.size > 15) preRoll.removeFirst()

                        val onsetThresh = max(0.0080f, ambientRms * 2.2f).coerceAtMost(0.022f)
                        if (rms >= onsetThresh) {
                            speechStarted = true
                            quietChunksAfterSpeech = 0
                            postMain {
                                if (captureSeq.get() == seq) {
                                    onStatusEvent("Speech heard — capturing audio...")
                                }
                            }
                            for (pre in preRoll) {
                                capturedSpeech.write(pre)
                            }
                            preRoll.clear()
                        } else if (totalChunks >= 475 || forceFinishVerified.get()) { // ~9.5s wait timeout
                            break
                        }
                    } else {
                        capturedSpeech.write(chunk)
                        if (rms >= 0.0052f) {
                            quietChunksAfterSpeech = 0
                        } else {
                            quietChunksAfterSpeech++
                        }
                        // Stop ~800ms after user finishes speaking, or when tapped, or 10s max
                        if (quietChunksAfterSpeech >= 40 ||
                            capturedSpeech.size() >= 320_000 ||
                            forceFinishVerified.get()
                        ) {
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (captureSeq.get() == seq) {
                    postMain { onRecognitionError("Mic read error: ${t.message ?: "failed"}") }
                }
            } finally {
                isCapturingVerified.set(false)
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                } catch (_: Exception) {
                }
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                if (verifiedAudioRecord === recorder) {
                    verifiedAudioRecord = null
                }
                MicOwnershipManager.release(MIC_OWNER_ID)
                postMain { onRmsChanged(0f) }
            }

            if (captureSeq.get() != seq) return@thread

            if (deadSignalDetected) {
                if (chosenSourceIdx + 1 < candidateSources.size) {
                    postMain { onStatusEvent("Mic returned 0 signal — retrying MIC source...") }
                    verifyExecutor.execute {
                        if (captureSeq.get() == seq) {
                            MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 80L)
                            startVerifiedTurnRecording(seq, language, preferredSourceIndex = chosenSourceIdx + 1)
                        }
                    }
                } else {
                    postMain {
                        val reason = if (lastNegativeCode < 0) {
                            "Microphone failed (read error $lastNegativeCode). Another app may hold the mic."
                        } else {
                            "Microphone returned 0.00 signal. Check mic permission or close conflicting audio apps."
                        }
                        onRecognitionError(reason)
                    }
                }
                return@thread
            }

            val pcmBytes = capturedSpeech.toByteArray()
            if (!speechStarted || pcmBytes.size < 8_000) { // < 0.25s audio
                postMain {
                    if (forceFinishVerified.get()) {
                        onStatusEvent("Stopped before voice check")
                        onVerificationRejected()
                    } else {
                        onStatusEvent("No speech detected (too quiet/short)")
                        onRecognitionError("No speech detected. Tap mic and speak clearly.")
                    }
                }
                return@thread
            }

            val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcmBytes)
            lastCapturedSamples = floats

            // Evaluate on-device before any audio leaves phone
            val activeVerifier = speakerVerifier
            if (activeVerifier != null && activeVerifier.shouldGateSpeech()) {
                verifyExecutor.execute {
                    if (captureSeq.get() != seq) return@execute
                    val eval = activeVerifier.evaluateWithOutcome(
                        samples = floats,
                        allowAdaptiveLearning = true,
                        isAssistantSpeaking = isTtsSpeaking.get()
                    )
                    postMain {
                        if (captureSeq.get() != seq) return@postMain
                        when (eval.status) {
                            SpeakerEvalStatus.MATCHED -> {
                                eval.score?.let { sc ->
                                    onStatusEvent(String.format(Locale.US, "Speaker matched (%.2f)", sc))
                                }
                                val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate)
                                if (onVerifiedAudioCaptured != null) {
                                    onVerifiedAudioCaptured.invoke(wavBytes, pcmBytes)
                                } else {
                                    transcribeVerifiedPcm(pcmBytes, language)
                                }
                            }
                            SpeakerEvalStatus.SILENCE_NO_SPEECH -> {
                                // Silence or ambient click must NEVER raise stranger rejection
                                onVerificationRejected()
                            }
                            SpeakerEvalStatus.REJECTED_STRANGER -> {
                                onStrangerRejected?.invoke(eval.score, eval.threshold)
                                onVerificationRejected()
                            }
                            SpeakerEvalStatus.ERROR -> {
                                val msg = eval.errorMessage ?: "Speaker verification error"
                                onStatusEvent(msg)
                                onRecognitionError(msg)
                            }
                        }
                    }
                }
            } else {
                postMain {
                    val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate)
                    onVerifiedAudioCaptured?.invoke(wavBytes, pcmBytes)
                        ?: transcribeVerifiedPcm(pcmBytes, language)
                }
            }
        }
    }

    private fun startRecognizerInternal(
        seq: Int,
        language: AppLanguage,
        pipeSourcePcm: ByteArray?,
        muteBeeps: Boolean
    ) {
        val available = try {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        } catch (_: Throwable) {
            false
        }
        if (!available) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            onRecognitionError("Speech recognition service is not available on this device.")
            return
        }

        destroyRecognizer()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        } catch (t: Throwable) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            onRecognitionError("Unable to create SpeechRecognizer: ${t.message ?: "error"}")
            return
        }
        speechRecognizer = recognizer

        val writeStarted = AtomicBoolean(false)
        val writeFdRef = AtomicReference<ParcelFileDescriptor?>(null)
        fun startPipeWriteOnce() {
            val pcm = pipeSourcePcm ?: return
            if (!writeStarted.compareAndSet(false, true)) return
            val wfd = writeFdRef.getAndSet(null) ?: return
            thread(start = true, name = "SpeechPipeWriter") {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(wfd).use { out ->
                        var offset = 0
                        while (offset < pcm.size && captureSeq.get() == seq) {
                            val len = minOf(3200, pcm.size - offset)
                            out.write(pcm, offset, len)
                            offset += len
                        }
                        // Append ~280ms trailing silence so ASR finalizes clean phrase end
                        out.write(ByteArray(9000))
                        out.flush()
                    }
                } catch (_: Throwable) {
                }
            }
        }

        try {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    try {
                        if (captureSeq.get() != seq) return
                        postMain {
                            if (captureSeq.get() != seq) return@postMain
                            cancelReadyWatchdog()
                            onListeningReady()
                            if (muteBeeps) {
                                beepMuter.restoreAfterReady(220L)
                            }
                            startPipeWriteOnce()
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onBeginningOfSpeech() {
                    try {
                        postMain { cancelReadyWatchdog() }
                    } catch (_: Throwable) {
                    }
                }

                override fun onRmsChanged(rmsdB: Float) {
                    handleRecognizerRms(
                        rmsdB = rmsdB,
                        isStale = captureSeq.get() != seq
                    ) { normalized ->
                        postMain {
                            if (captureSeq.get() != seq) return@postMain
                            cancelReadyWatchdog()
                            this@VoiceController.onRmsChanged(normalized)
                        }
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    try {
                        latestRmsValue.set(0f)
                        postMain {
                            beepMuter.restoreNow()
                            this@VoiceController.onRmsChanged(0f)
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onError(error: Int) {
                    try {
                        if (captureSeq.get() != seq) return
                        try {
                            writeFdRef.getAndSet(null)?.close()
                        } catch (_: Throwable) {
                        }
                        latestRmsValue.set(0f)
                        postMain {
                            if (captureSeq.get() != seq) return@postMain
                            cancelReadyWatchdog()
                            cancelListeningWatchdog()
                            beepMuter.restoreNow()
                            destroyRecognizer()
                            MicOwnershipManager.release(MIC_OWNER_ID)
                            this@VoiceController.onRmsChanged(0f)
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Please try again."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap mic to speak."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                                SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error (mic may be held by another app)."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy — retrying shortly."
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs network connectivity."
                                else -> "Voice capture stopped (code $error)."
                            }
                            onRecognitionError(msg)
                        }
                    } catch (t: Throwable) {
                        MicOwnershipManager.release(MIC_OWNER_ID)
                        onRecognitionError("Voice capture error: ${t.javaClass.simpleName}")
                    }
                }

                override fun onResults(results: Bundle?) {
                    try {
                        if (captureSeq.get() != seq) return
                        val transcript = try {
                            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                        } catch (_: Throwable) {
                            ""
                        }
                        latestRmsValue.set(0f)
                        postMain {
                            if (captureSeq.get() != seq) return@postMain
                            cancelReadyWatchdog()
                            cancelListeningWatchdog()
                            beepMuter.restoreNow()
                            destroyRecognizer()
                            MicOwnershipManager.release(MIC_OWNER_ID)
                            this@VoiceController.onRmsChanged(0f)
                            if (transcript.isEmpty()) {
                                onRecognitionError("No speech recognized.")
                            } else {
                                onFinalResult(transcript)
                            }
                        }
                    } catch (t: Throwable) {
                        MicOwnershipManager.release(MIC_OWNER_ID)
                        onRecognitionError("Voice result error: ${t.javaClass.simpleName}")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    try {
                        if (captureSeq.get() != seq) return
                        val partial = try {
                            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                        } catch (_: Throwable) {
                            ""
                        }
                        if (partial.isNotEmpty()) {
                            postMain {
                                if (captureSeq.get() == seq) {
                                    onPartialResult(partial)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        } catch (t: Throwable) {
            destroyRecognizer()
            MicOwnershipManager.release(MIC_OWNER_ID)
            onRecognitionError("Unable to initialize speech listener: ${t.message ?: "error"}")
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 250L)
        }

        if (pipeSourcePcm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val pipe = ParcelFileDescriptor.createPipe()
                val readFd = pipe[0]
                val writeFd = pipe[1]
                activePipeReadFd = readFd
                writeFdRef.set(writeFd)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SpeakerFeatureExtractor.SAMPLE_RATE_HZ)
            } catch (_: Throwable) {
            }
        }

        scheduleReadyWatchdog(seq)
        scheduleListeningWatchdog(seq)
        try {
            if (muteBeeps) {
                beepMuter.muteBriefly(700L)
            }
            recognizer.startListening(intent)
            if (pipeSourcePcm != null) {
                mainHandler.postDelayed({ startPipeWriteOnce() }, 220L)
            }
        } catch (t: Throwable) {
            cancelReadyWatchdog()
            cancelListeningWatchdog()
            beepMuter.restoreNow()
            try {
                writeFdRef.getAndSet(null)?.close()
            } catch (_: Throwable) {
            }
            destroyRecognizer()
            MicOwnershipManager.release(MIC_OWNER_ID)
            onRecognitionError("Unable to start speech recognizer: ${t.message ?: "error"}")
        }
    }

    private fun registerVerifiedMicHandle() {
        MicOwnershipManager.registerActiveHandle(
            ownerId = MIC_OWNER_ID,
            closeAudioRecord = {
                val r = verifiedAudioRecord
                verifiedAudioRecord = null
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
            threadProvider = { verifiedRecordThread }
        )
    }

    private fun stopVerifiedCaptureOnly() {
        isCapturingVerified.set(false)
        forceFinishVerified.set(true)
        val rec = verifiedAudioRecord
        verifiedAudioRecord = null
        val t = verifiedRecordThread
        verifiedRecordThread = null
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
            contextLabel = "VoiceController.stopVerifiedCaptureOnly"
        )
        try {
            rec?.release()
        } catch (_: Exception) {
        }
        MicOwnershipManager.clearActiveHandle(MIC_OWNER_ID)
    }

    fun stopListening() {
        captureSeq.incrementAndGet()
        cancelReadyWatchdog()
        cancelListeningWatchdog()
        beepMuter.restoreNow()
        stopVerifiedCaptureOnly()
        postMain {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            destroyRecognizer()
            onRmsChanged(0f)
        }
        MicOwnershipManager.release(MIC_OWNER_ID)
    }

    fun speak(
        text: String,
        language: AppLanguage,
        voice: JarvisVoice = JarvisVoice.PUCK,
        flushExisting: Boolean = true,
        speechRateOverride: Float? = null,
        pitchOverride: Float? = null
    ) {
        val cleaned = text.replace("*", "").replace("#", "").trim()
        synchronized(ttsLock) {
            if (cleaned.isEmpty()) {
                if (activeUtteranceIds.isEmpty() && synchronized(pendingSpeakQueue) { pendingSpeakQueue.isEmpty() }) {
                    isTtsSpeaking.set(false)
                    postMain { onSpeakingStateChanged(false) }
                }
                return
            }

            if (!ttsReady || textToSpeech == null) {
                synchronized(pendingSpeakQueue) {
                    if (flushExisting) {
                        pendingSpeakQueue.clear()
                        activeUtteranceIds.clear()
                        pendingRetryByUtterance.clear()
                    }
                    pendingSpeakQueue.addLast(
                        SpeakRequest(
                            text = cleaned,
                            language = language,
                            voice = voice,
                            speechRateOverride = speechRateOverride,
                            pitchOverride = pitchOverride
                        )
                    )
                }
                isTtsSpeaking.set(true)
                postMain { onSpeakingStateChanged(true) }
                return
            }

            requestMediaAudioFocus()

            var resolvedLocale = when (language) {
                AppLanguage.ENGLISH -> Locale.US
                AppLanguage.BENGALI -> Locale.Builder().setLanguage("bn").setRegion("BD").build()
            }
            var langResult = try {
                textToSpeech?.setLanguage(resolvedLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (language == AppLanguage.BENGALI &&
                (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED)
            ) {
                val bnIn = Locale.Builder().setLanguage("bn").setRegion("IN").build()
                langResult = try {
                    textToSpeech?.setLanguage(bnIn) ?: TextToSpeech.LANG_NOT_SUPPORTED
                } catch (_: Exception) {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                if (langResult >= 0) {
                    resolvedLocale = bnIn
                    lastRequestedLanguageSupported = true
                } else {
                    val bnGeneric = Locale.Builder().setLanguage("bn").build()
                    langResult = try {
                        textToSpeech?.setLanguage(bnGeneric) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    } catch (_: Exception) {
                        TextToSpeech.LANG_NOT_SUPPORTED
                    }
                    if (langResult >= 0) {
                        resolvedLocale = bnGeneric
                        lastRequestedLanguageSupported = true
                    } else {
                        lastRequestedLanguageSupported = false
                        resolvedLocale = Locale.US
                        try {
                            textToSpeech?.setLanguage(resolvedLocale)
                        } catch (_: Exception) {
                        }
                    }
                }
            } else {
                lastRequestedLanguageSupported = langResult >= 0
            }

            textToSpeech?.let { tts ->
                try {
                    tts.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    if (langResult >= 0) {
                        applyMatchingTtsVoice(tts, resolvedLocale, voice)
                    }
                    tts.setPitch(pitchOverride ?: voice.ttsPitch)
                    tts.setSpeechRate(speechRateOverride ?: voice.ttsRate)
                } catch (_: Exception) {
                }
            }

            if (flushExisting) {
                activeUtteranceIds.clear()
                pendingRetryByUtterance.clear()
            }

            val utteranceId = UUID.randomUUID().toString()
            activeUtteranceIds.add(utteranceId)
            pendingRetryByUtterance[utteranceId] = SpeakRequest(
                text = cleaned,
                language = language,
                voice = voice,
                speechRateOverride = speechRateOverride,
                pitchOverride = pitchOverride
            )
            val queueMode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = try {
                textToSpeech?.speak(cleaned, queueMode, null, utteranceId) ?: TextToSpeech.ERROR
            } catch (_: Exception) {
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.ERROR) {
                activeUtteranceIds.remove(utteranceId)
                pendingRetryByUtterance.remove(utteranceId)
                val fallbackStarted = speakSafeFallbackRetry(
                    text = cleaned,
                    language = language,
                    voice = voice,
                    flushExisting = flushExisting,
                    speechRateOverride = speechRateOverride,
                    pitchOverride = pitchOverride
                )
                if (!fallbackStarted && activeUtteranceIds.isEmpty()) {
                    val retryReq = SpeakRequest(
                        text = cleaned,
                        language = language,
                        voice = voice,
                        speechRateOverride = speechRateOverride,
                        pitchOverride = pitchOverride
                    )
                    if (!tryFallbackEngineWithPending(pending = retryReq, errorCode = TextToSpeech.ERROR)) {
                        isTtsSpeaking.set(false)
                        cancelTtsWatchdog()
                        emitTtsFailure(
                            errorCode = TextToSpeech.ERROR,
                            detail = "Device TTS speak failed — check Android Speech output",
                            failedRequest = retryReq
                        )
                    }
                }
            } else {
                lastFailedSpeakRequest = null
                isTtsSpeaking.set(true)
                postMain {
                    scheduleTtsWatchdog()
                    onSpeakingStateChanged(true)
                }
            }
        }
    }

    private fun requestMediaAudioFocus() {
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (am.mode != AudioManager.MODE_NORMAL) {
                am.mode = AudioManager.MODE_NORMAL
            }
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        } catch (_: Exception) {
        }
    }

    private fun speakSafeFallbackRetry(
        text: String,
        language: AppLanguage,
        voice: JarvisVoice,
        flushExisting: Boolean,
        speechRateOverride: Float? = null,
        pitchOverride: Float? = null
    ): Boolean {
        val tts = textToSpeech ?: return false
        return try {
            requestMediaAudioFocus()
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            // Reset voice override so the default engine handles synthesis cleanly
            try {
                tts.defaultVoice?.let { tts.voice = it }
            } catch (_: Exception) {
            }
            val fallbackLocale = if (language == AppLanguage.BENGALI) {
                val bnBd = Locale.Builder().setLanguage("bn").setRegion("BD").build()
                val res = try { tts.setLanguage(bnBd) } catch (_: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
                if (res >= 0) bnBd else Locale.US
            } else {
                Locale.US
            }
            try {
                tts.setLanguage(fallbackLocale)
            } catch (_: Exception) {
            }
            tts.setPitch(pitchOverride ?: voice.ttsPitch)
            tts.setSpeechRate(speechRateOverride ?: voice.ttsRate)
            val retryId = UUID.randomUUID().toString()
            activeUtteranceIds.add(retryId)
            val queueMode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val res = tts.speak(text, queueMode, null, retryId)
            if (res == TextToSpeech.ERROR) {
                activeUtteranceIds.remove(retryId)
                false
            } else {
                isTtsSpeaking.set(true)
                postMain {
                    scheduleTtsWatchdog()
                    onSpeakingStateChanged(true)
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun applyMatchingTtsVoice(
        tts: TextToSpeech,
        targetLocale: Locale,
        desired: JarvisVoice
    ) {
        try {
            val voices = tts.voices ?: return
            val langPrefix = targetLocale.language
            val installedCandidates = voices.filter { v ->
                v.locale.language.equals(langPrefix, ignoreCase = true) &&
                    !v.isNetworkConnectionRequired &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true)
            }
            if (installedCandidates.isEmpty()) return

            val countryMatches = installedCandidates.filter {
                targetLocale.country.isBlank() || it.locale.country.equals(targetLocale.country, ignoreCase = true)
            }.ifEmpty { installedCandidates }

            val femaleMarkers = listOf(
                "female", "-f-", "_f_", "sfg", "sfb", "f00", "f01", "f02", "f03",
                "woman", "girl", "neural2-a", "neural2-c", "neural2-e", "neural2-f",
                "wavenet-a", "wavenet-c", "wavenet-e", "wavenet-f", "bnx", "bna"
            )
            val maleMarkers = listOf(
                "male", "-m-", "_m_", "iom", "iol", "m00", "m01", "m02", "m03",
                "man", "boy", "neural2-b", "neural2-d", "wavenet-b", "wavenet-d", "bnb", "bnd"
            )

            val matched = countryMatches.firstOrNull { candidate ->
                val lower = candidate.name.lowercase(Locale.ROOT)
                if (desired.isFemale) {
                    femaleMarkers.any { it in lower } && !maleMarkers.any { it in lower && it != "male" }
                } else {
                    !femaleMarkers.any { it in lower } && maleMarkers.any { it in lower }
                }
            } ?: countryMatches.firstOrNull { candidate ->
                val lower = candidate.name.lowercase(Locale.ROOT)
                if (desired.isFemale) {
                    femaleMarkers.any { it in lower }
                } else {
                    maleMarkers.any { it in lower }
                }
            } ?: countryMatches.firstOrNull()

            if (matched != null) {
                tts.voice = matched
            }
        } catch (_: Exception) {
        }
    }

    fun stopSpeaking() {
        synchronized(ttsLock) {
            isTtsSpeaking.set(false)
            activeUtteranceIds.clear()
            pendingRetryByUtterance.clear()
            synchronized(pendingSpeakQueue) { pendingSpeakQueue.clear() }
            cancelTtsWatchdog()
            try {
                textToSpeech?.stop()
            } catch (_: Exception) {
            }
        }
        postMain { onSpeakingStateChanged(false) }
    }

    private fun destroyRecognizer() {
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

    fun release() {
        captureSeq.incrementAndGet()
        cancelReadyWatchdog()
        cancelListeningWatchdog()
        cancelTtsWatchdog()
        beepMuter.restoreNow()
        stopVerifiedCaptureOnly()
        postMain { destroyRecognizer() }
        MicOwnershipManager.release(MIC_OWNER_ID)
        pendingSpeakQueue.clear()
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        textToSpeech = null
    }

    companion object {
        const val MIC_OWNER_ID = "voice_controller"

        fun classifyTtsError(
            errorCode: Int,
            hasAnyEngine: Boolean,
            languageSupported: Boolean
        ): TtsErrorReason {
            return when {
                !hasAnyEngine -> TtsErrorReason.MISSING_ENGINE
                !languageSupported || errorCode == TextToSpeech.LANG_NOT_SUPPORTED -> TtsErrorReason.MISSING_LANGUAGE
                errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET ||
                    errorCode == TextToSpeech.ERROR_SERVICE -> TtsErrorReason.MISSING_ENGINE
                else -> TtsErrorReason.SYNTHESIS_ERROR
            }
        }

        fun sanitizeAmplitude(value: Float): Float {
            return if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
        }

        fun normalizeSpeechRecognizerRms(rmsdB: Float): Float {
            if (!rmsdB.isFinite()) return 0f
            return sanitizeAmplitude((rmsdB + 2f) / 12f)
        }

        fun encodePcm16ToWav(pcm16: ByteArray, sampleRate: Int = 16000): ByteArray {
            val dataLen = pcm16.size
            val totalDataLen = dataLen + 36
            val byteRate = sampleRate * 2 // mono, 16-bit
            val header = ByteArray(44)
            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
            header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0
            header[20] = 1; header[21] = 0
            header[22] = 1; header[23] = 0
            header[24] = (sampleRate and 0xff).toByte()
            header[25] = ((sampleRate shr 8) and 0xff).toByte()
            header[26] = ((sampleRate shr 16) and 0xff).toByte()
            header[27] = ((sampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = 2; header[33] = 0
            header[34] = 16; header[35] = 0
            header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
            header[40] = (dataLen and 0xff).toByte()
            header[41] = ((dataLen shr 8) and 0xff).toByte()
            header[42] = ((dataLen shr 16) and 0xff).toByte()
            header[43] = ((dataLen shr 24) and 0xff).toByte()
            return header + pcm16
        }
    }
}
