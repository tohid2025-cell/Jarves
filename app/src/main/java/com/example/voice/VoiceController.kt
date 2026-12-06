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
import com.example.voice.verification.SpeakerFeatureExtractor
import com.example.voice.verification.SpeakerVerificationCoordinator
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.max

class VoiceController(
    private val context: Context,
    private val speakerVerifier: SpeakerVerificationCoordinator? = null,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onVerifiedAudioCaptured: ((wavBytes: ByteArray, pcmBytes: ByteArray) -> Unit)? = null,
    private val onVerificationRejected: () -> Unit = {},
    private val onRmsChanged: (Float) -> Unit,
    private val onRecognitionError: (String) -> Unit,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
    private val onStatusEvent: (String) -> Unit = {}
) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    private val pendingSpeakQueue = ArrayDeque<Triple<String, AppLanguage, JarvisVoice>>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val verifyExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VoiceControllerVerify").apply { isDaemon = true }
    }
    private val captureSeq = AtomicInteger(0)
    private val isCapturingVerified = AtomicBoolean(false)
    private val forceFinishVerified = AtomicBoolean(false)
    private var verifiedAudioRecord: AudioRecord? = null
    private var verifiedRecordThread: Thread? = null
    private var pipeWriteThread: Thread? = null

    private var listeningWatchdogRunnable: Runnable? = null
    private var ttsWatchdogRunnable: Runnable? = null

    init {
        initTts()
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    try {
                        textToSpeech?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                postMain {
                                    scheduleTtsWatchdog()
                                    onSpeakingStateChanged(true)
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                postMain {
                                    cancelTtsWatchdog()
                                    onSpeakingStateChanged(false)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                postMain {
                                    cancelTtsWatchdog()
                                    onSpeakingStateChanged(false)
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                postMain {
                                    cancelTtsWatchdog()
                                    onSpeakingStateChanged(false)
                                }
                            }
                        })
                    } catch (_: Exception) {
                    }
                    postMain {
                        while (pendingSpeakQueue.isNotEmpty()) {
                            val (txt, lang, voice) = pendingSpeakQueue.removeFirst()
                            speak(txt, lang, voice, flushExisting = false)
                        }
                    }
                } else {
                    ttsReady = false
                    pendingSpeakQueue.clear()
                    postMain {
                        onStatusEvent("Device TTS unavailable (code $status)")
                        onSpeakingStateChanged(false)
                    }
                }
            }
        } catch (e: Exception) {
            ttsReady = false
            postMain { onStatusEvent("TTS init failed: ${e.message ?: "error"}") }
        }
    }

    private fun scheduleTtsWatchdog() {
        cancelTtsWatchdog()
        val runnable = Runnable {
            onSpeakingStateChanged(false)
        }
        ttsWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, 25_000L)
    }

    private fun cancelTtsWatchdog() {
        ttsWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsWatchdogRunnable = null
    }

    private fun scheduleListeningWatchdog(seq: Int) {
        cancelListeningWatchdog()
        val runnable = Runnable {
            if (captureSeq.get() == seq) {
                destroyRecognizer()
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
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun startListening(language: AppLanguage) {
        stopSpeaking()
        stopVerifiedCaptureOnly()
        destroyRecognizer()
        cancelListeningWatchdog()

        val seq = captureSeq.incrementAndGet()
        val shouldVerify = speakerVerifier?.shouldGateSpeech() == true

        if (shouldVerify) {
            // Single-mic capture FIRST -> verify speaker on-device -> forward ONLY verified audio.
            // Eliminates dual AudioRecord + SpeechRecognizer microphone contention completely.
            startVerifiedTurnRecording(seq, language)
        } else {
            startRecognizerInternal(seq, language, pipeSourcePcm = null)
        }
    }

    /**
     * Used after on-device speaker verification succeeds when a non-Gemini provider needs STT.
     * On API 33+ feeds the already-recorded PCM16 bytes through a ParcelFileDescriptor pipe;
     * on older APIs falls back cleanly to single-mic SpeechRecognizer.
     */
    fun transcribeVerifiedPcm(pcmBytes: ByteArray, language: AppLanguage) {
        destroyRecognizer()
        cancelListeningWatchdog()
        val seq = captureSeq.incrementAndGet()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && pcmBytes.isNotEmpty()) {
            startRecognizerInternal(seq, language, pipeSourcePcm = pcmBytes)
        } else {
            startRecognizerInternal(seq, language, pipeSourcePcm = null)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startVerifiedTurnRecording(seq: Int, language: AppLanguage) {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

        val recorder = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        ).firstNotNullOfOrNull { src ->
            try {
                val cand = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (cand.state == AudioRecord.STATE_INITIALIZED) cand else {
                    cand.release()
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

        if (recorder == null) {
            postMain {
                onRecognitionError("Microphone is currently busy. Please tap again.")
            }
            return
        }

        verifiedAudioRecord = recorder
        forceFinishVerified.set(false)
        isCapturingVerified.set(true)

        try {
            recorder.startRecording()
        } catch (e: Exception) {
            stopVerifiedCaptureOnly()
            postMain {
                onRecognitionError("Could not start microphone (${e.message ?: "busy"}). Please try again.")
            }
            return
        }

        postMain { onStatusEvent("Listening (voiceprint lock ON)...") }

        verifiedRecordThread = thread(start = true, name = "VerifiedTurnMic") {
            val buf = ByteArray(640) // 20ms @ 16kHz PCM16 mono
            val preRoll = ArrayDeque<ByteArray>()
            val capturedSpeech = ByteArrayOutputStream()
            var ambientRms = 0.004f
            var speechStarted = false
            var quietChunksAfterSpeech = 0
            var totalChunks = 0
            var lastUiAmpMs = 0L

            try {
                while (isCapturingVerified.get() &&
                    captureSeq.get() == seq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (!isCapturingVerified.get() || captureSeq.get() != seq) break
                    if (read <= 0) {
                        if (read < 0) break
                        continue
                    }

                    totalChunks++
                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)

                    val now = System.currentTimeMillis()
                    if (now - lastUiAmpMs >= 45L) {
                        lastUiAmpMs = now
                        val normAmp = (rms / 0.18f).coerceIn(0f, 1f)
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

                        val onsetThresh = max(0.0085f, ambientRms * 2.3f).coerceAtMost(0.024f)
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
                        } else if (totalChunks >= 425 || forceFinishVerified.get()) { // ~8.5s wait timeout
                            break
                        }
                    } else {
                        capturedSpeech.write(chunk)
                        if (rms >= 0.0055f) {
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
            } catch (_: Throwable) {
            }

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

            postMain { onRmsChanged(0f) }

            if (captureSeq.get() != seq) return@thread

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

            // Evaluate on-device before any audio leaves phone
            val activeVerifier = speakerVerifier
            if (activeVerifier != null && activeVerifier.shouldGateSpeech()) {
                postMain { onStatusEvent("Checking voiceprint...") }
                verifyExecutor.execute {
                    if (captureSeq.get() != seq) return@execute
                    val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcmBytes)
                    val detailed = try {
                        activeVerifier.evaluateDetailed(floats)
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                    val accepted = detailed.getOrNull()?.second == true
                    val score = detailed.getOrNull()?.first
                    val errMsg = detailed.exceptionOrNull()?.message
                    postMain {
                        if (captureSeq.get() != seq) return@postMain
                        if (accepted) {
                            if (score != null) {
                                onStatusEvent(String.format(Locale.US, "Speaker matched (%.2f)", score))
                            }
                            val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate)
                            if (onVerifiedAudioCaptured != null) {
                                onVerifiedAudioCaptured.invoke(wavBytes, pcmBytes)
                            } else {
                                transcribeVerifiedPcm(pcmBytes, language)
                            }
                        } else {
                            val rejectNote = when {
                                score != null -> String.format(Locale.US, "Voice ignored (%.2f)", score)
                                !errMsg.isNullOrBlank() -> "Voice check failed: $errMsg"
                                else -> "Voice not recognized"
                            }
                            onStatusEvent(rejectNote)
                            onVerificationRejected()
                        }
                    }
                }
            } else {
                postMain {
                    val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate)
                    onVerifiedAudioCaptured?.invoke(wavBytes, pcmBytes) ?: transcribeVerifiedPcm(pcmBytes, language)
                }
            }
        }
    }

    private fun startRecognizerInternal(
        seq: Int,
        language: AppLanguage,
        pipeSourcePcm: ByteArray?
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onRecognitionError("Speech recognition service is not available on this device.")
            return
        }

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                postMain { onRmsChanged(normalized) }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                postMain { onRmsChanged(0f) }
            }

            override fun onError(error: Int) {
                if (captureSeq.get() != seq) return
                cancelListeningWatchdog()
                destroyRecognizer()
                postMain {
                    onRmsChanged(0f)
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Please try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap mic to speak."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs network connectivity."
                        else -> "Voice capture stopped (code $error)."
                    }
                    onRecognitionError(msg)
                }
            }

            override fun onResults(results: Bundle?) {
                if (captureSeq.get() != seq) return
                cancelListeningWatchdog()
                destroyRecognizer()
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = list?.firstOrNull()?.trim().orEmpty()
                postMain {
                    onRmsChanged(0f)
                    if (transcript.isEmpty()) {
                        onRecognitionError("No speech recognized.")
                    } else {
                        onFinalResult(transcript)
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (captureSeq.get() != seq) return
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = list?.firstOrNull()?.trim().orEmpty()
                if (partial.isNotEmpty()) {
                    postMain { onPartialResult(partial) }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 350L)
        }

        if (pipeSourcePcm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val pipe = ParcelFileDescriptor.createPipe()
                val readFd = pipe[0]
                val writeFd = pipe[1]
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SpeakerFeatureExtractor.SAMPLE_RATE_HZ)

                pipeWriteThread = thread(start = true, name = "SpeechPipeWriter") {
                    try {
                        ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { out ->
                            out.write(pipeSourcePcm)
                            out.flush()
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
        }

        scheduleListeningWatchdog(seq)
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            cancelListeningWatchdog()
            destroyRecognizer()
            onRecognitionError("Unable to start speech recognizer: ${e.message ?: "error"}")
        }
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
        try {
            t?.join(300)
        } catch (_: Exception) {
        }
        try {
            rec?.release()
        } catch (_: Exception) {
        }
    }

    fun stopListening() {
        captureSeq.incrementAndGet()
        cancelListeningWatchdog()
        stopVerifiedCaptureOnly()
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        destroyRecognizer()
    }

    fun speak(
        text: String,
        language: AppLanguage,
        voice: JarvisVoice = JarvisVoice.PUCK,
        flushExisting: Boolean = true
    ) {
        val cleaned = text.replace("*", "").replace("#", "").trim()
        if (cleaned.isEmpty()) {
            postMain { onSpeakingStateChanged(false) }
            return
        }

        if (!ttsReady || textToSpeech == null) {
            if (flushExisting) pendingSpeakQueue.clear()
            pendingSpeakQueue.addLast(Triple(cleaned, language, voice))
            // Do not lock the UI orb into SPEAKING while waiting on TTS initialization
            postMain { onSpeakingStateChanged(false) }
            return
        }

        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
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

        val targetLocale = when (language) {
            AppLanguage.ENGLISH -> Locale.US
            AppLanguage.BENGALI -> Locale.Builder().setLanguage("bn").setRegion("BD").build()
        }
        val langResult = try {
            textToSpeech?.setLanguage(targetLocale)
        } catch (_: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (language == AppLanguage.BENGALI &&
            (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED)
        ) {
            try {
                textToSpeech?.setLanguage(Locale.Builder().setLanguage("bn").setRegion("IN").build())
            } catch (_: Exception) {
            }
        }

        textToSpeech?.let { tts ->
            try {
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                applyMatchingTtsVoice(tts, language, voice)
                tts.setPitch(voice.ttsPitch)
                tts.setSpeechRate(voice.ttsRate)
            } catch (_: Exception) {
            }
        }

        val utteranceId = UUID.randomUUID().toString()
        val queueMode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val result = try {
            textToSpeech?.speak(cleaned, queueMode, null, utteranceId) ?: TextToSpeech.ERROR
        } catch (_: Exception) {
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            cancelTtsWatchdog()
            postMain {
                onStatusEvent("Device TTS speak failed — check Android Speech output")
                onSpeakingStateChanged(false)
            }
        } else {
            postMain { scheduleTtsWatchdog() }
        }
    }

    private fun applyMatchingTtsVoice(
        tts: TextToSpeech,
        language: AppLanguage,
        desired: JarvisVoice
    ) {
        try {
            val voices = tts.voices ?: return
            val langPrefix = if (language == AppLanguage.BENGALI) "bn" else "en"
            val installedCandidates = voices.filter { v ->
                v.locale.language.equals(langPrefix, ignoreCase = true) &&
                    !v.isNetworkConnectionRequired &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true)
            }.ifEmpty {
                voices.filter { v ->
                    v.locale.language.equals(langPrefix, ignoreCase = true) &&
                        !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true)
                }
            }
            if (installedCandidates.isEmpty()) return

            val matched = installedCandidates.firstOrNull { candidate ->
                val lower = candidate.name.lowercase()
                if (desired.isFemale) {
                    "female" in lower || "-f-" in lower || "sfg" in lower || "sfb" in lower
                } else {
                    "male" in lower || "-m-" in lower || "iom" in lower || "iol" in lower
                }
            } ?: installedCandidates.firstOrNull()

            if (matched != null) {
                tts.voice = matched
            }
        } catch (_: Exception) {
        }
    }

    fun stopSpeaking() {
        pendingSpeakQueue.clear()
        cancelTtsWatchdog()
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        postMain { onSpeakingStateChanged(false) }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun release() {
        captureSeq.incrementAndGet()
        cancelListeningWatchdog()
        cancelTtsWatchdog()
        stopVerifiedCaptureOnly()
        destroyRecognizer()
        pendingSpeakQueue.clear()
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        textToSpeech = null
    }

    companion object {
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
