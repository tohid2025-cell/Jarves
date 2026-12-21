package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.example.voice.verification.SpeakerEvalStatus
import com.example.voice.verification.SpeakerFeatureExtractor
import com.example.voice.verification.SpeakerVerificationCoordinator
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Lightweight microphone listener active ONLY while standard TTS is speaking and
 * "Interrupt when I speak" (barge-in) is ON.
 *
 * - Attaches AcousticEchoCanceler + NoiseSuppressor so Jarvis does not hear its own speaker.
 * - Verifies speech against the enrolled voiceprint before interrupting:
 *   - MATCHED  -> invokes [onVerifiedBargeIn] immediately (~300ms after onset window).
 *   - REJECTED -> keeps TTS speaking, invokes [onStrangerRejected] so the red box appears.
 * - Yields immediately whenever another component acquires [MicOwnershipManager].
 */
class BargeInListener(
    private val speakerVerifier: SpeakerVerificationCoordinator,
    private val onVerifiedBargeIn: (score: Float?) -> Unit,
    private val onStrangerRejected: (score: Float, threshold: Float) -> Unit,
    private val onDiagnosticEvent: (String) -> Unit = {}
) {
    private val mainHandler: Handler? = try {
        Handler(Looper.getMainLooper())
    } catch (_: Throwable) {
        null
    }
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BargeInLifecycle").apply { isDaemon = true }
    }
    private val verifyExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BargeInVerify").apply { isDaemon = true }
    }

    private val seq = AtomicInteger(0)
    private val isActive = AtomicBoolean(false)

    @Volatile
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile
    private var monitorThread: Thread? = null

    init {
        MicOwnershipManager.registerReleaser(MIC_OWNER_ID) {
            forceReleaseSync()
        }
    }

    fun isRunning(): Boolean = isActive.get()

    fun start() {
        val currentSeq = seq.incrementAndGet()
        isActive.set(true)
        lifecycleExecutor.execute {
            cleanupHardwareSync()
            if (seq.get() != currentSeq || !isActive.get()) return@execute
            MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 45L)
            if (seq.get() != currentSeq || !isActive.get()) {
                MicOwnershipManager.release(MIC_OWNER_ID)
                return@execute
            }
            startCaptureLoop(currentSeq)
        }
    }

    fun stop() {
        seq.incrementAndGet()
        if (!isActive.getAndSet(false)) return
        lifecycleExecutor.execute {
            cleanupHardwareSync()
            MicOwnershipManager.release(MIC_OWNER_ID)
        }
    }

    fun release() {
        stop()
    }

    private fun forceReleaseSync() {
        seq.incrementAndGet()
        isActive.set(false)
        cleanupHardwareSync()
        MicOwnershipManager.release(MIC_OWNER_ID)
    }

    private fun postMain(block: () -> Unit) {
        val h = mainHandler
        if (h == null || Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            h.post(block)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCaptureLoop(currentSeq: Int) {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        var recorder: AudioRecord? = null
        for (src in sources) {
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
                    break
                } else {
                    cand.release()
                }
            } catch (_: SecurityException) {
                isActive.set(false)
                MicOwnershipManager.release(MIC_OWNER_ID)
                return
            } catch (_: Exception) {
            }
        }

        if (recorder == null) {
            isActive.set(false)
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        if (seq.get() != currentSeq || !isActive.get()) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        audioRecord = recorder
        attachEchoAndNoiseEffects(recorder)

        try {
            recorder.startRecording()
        } catch (_: Exception) {
            cleanupHardwareSync()
            isActive.set(false)
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        monitorThread = thread(start = true, name = "BargeInMonitor") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }

            val buf = ByteArray(CHUNK_BYTES)
            val preRoll = ArrayDeque<ByteArray>()
            val speechBuf = ByteArrayOutputStream()
            var ambientRms = 0.008f
            var inSpeech = false
            var verifying = false
            var waitingSilence = false
            var quietChunks = 0

            try {
                while (isActive.get() &&
                    seq.get() == currentSeq &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (!isActive.get() || seq.get() != currentSeq) break
                    if (read <= 0) continue

                    val chunk = buf.copyOf(read)
                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, read)
                    val onsetThresh = max(SPEECH_ONSET_RMS, ambientRms * 2.4f).coerceAtMost(0.065f)

                    if (waitingSilence) {
                        if (rms < SPEECH_CONTINUE_RMS) {
                            quietChunks++
                            if (quietChunks >= SILENCE_RESET_CHUNKS) {
                                waitingSilence = false
                                quietChunks = 0
                            }
                        } else {
                            quietChunks = 0
                        }
                        continue
                    }

                    if (verifying) {
                        continue
                    }

                    if (!inSpeech) {
                        if (rms < 0.03f) {
                            ambientRms = (ambientRms * 0.94f + rms * 0.06f).coerceIn(0.004f, 0.025f)
                        }
                        preRoll.addLast(chunk)
                        while (preRoll.size > PRE_ROLL_CHUNKS) preRoll.removeFirst()

                        if (rms >= onsetThresh) {
                            inSpeech = true
                            quietChunks = 0
                            speechBuf.reset()
                            for (pre in preRoll) speechBuf.write(pre)
                            preRoll.clear()
                        }
                    } else {
                        speechBuf.write(chunk)
                        if (rms >= SPEECH_CONTINUE_RMS) {
                            quietChunks = 0
                        } else {
                            quietChunks++
                        }

                        val readyToVerify = speechBuf.size() >= BARGE_IN_VERIFY_BYTES
                        val shortPauseDone = quietChunks >= SHORT_PAUSE_CHUNKS && speechBuf.size() >= MIN_VERIFY_BYTES
                        val droppedTooShort = quietChunks >= SHORT_PAUSE_CHUNKS && speechBuf.size() < MIN_VERIFY_BYTES

                        if (droppedTooShort) {
                            inSpeech = false
                            quietChunks = 0
                            speechBuf.reset()
                            preRoll.clear()
                        } else if (readyToVerify || shortPauseDone) {
                            val pcm = speechBuf.toByteArray()
                            inSpeech = false
                            quietChunks = 0
                            speechBuf.reset()
                            preRoll.clear()
                            verifying = true

                            verifyExecutor.execute {
                                try {
                                    if (!isActive.get() || seq.get() != currentSeq) return@execute
                                    val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcm)
                                    if (speakerVerifier.shouldGateSpeech()) {
                                        val eval = speakerVerifier.evaluateWithOutcome(
                                            samples = floats,
                                            allowAdaptiveLearning = false,
                                            isAssistantSpeaking = true
                                        )
                                        if (!isActive.get() || seq.get() != currentSeq) return@execute
                                        when (eval.status) {
                                            SpeakerEvalStatus.MATCHED -> {
                                                // Stop monitor first, then interrupt TTS immediately
                                                val sc = eval.score
                                                if (isActive.compareAndSet(true, false)) {
                                                    seq.incrementAndGet()
                                                    postMain {
                                                        onDiagnosticEvent("Barge-in matched (%.2f)".format(sc ?: 0f))
                                                        onVerifiedBargeIn(sc)
                                                    }
                                                }
                                            }
                                            SpeakerEvalStatus.REJECTED_STRANGER -> {
                                                // Keep Jarvis speaking — show red rejected box only
                                                waitingSilence = true
                                                quietChunks = 0
                                                postMain {
                                                    onStrangerRejected(eval.score ?: 0f, eval.threshold)
                                                }
                                            }
                                            SpeakerEvalStatus.SILENCE_NO_SPEECH,
                                            SpeakerEvalStatus.ERROR -> {
                                                // Ignore ambient sound or speaker bleed
                                            }
                                        }
                                    } else {
                                        val vad = SpeakerFeatureExtractor.analyzeVoiceActivity(floats)
                                        if (vad.hasClearSpeech && vad.meanActiveRms >= UNGATED_BARGE_IN_MIN_RMS) {
                                            if (isActive.compareAndSet(true, false)) {
                                                seq.incrementAndGet()
                                                postMain {
                                                    onDiagnosticEvent("Barge-in detected (voice gate OFF)")
                                                    onVerifiedBargeIn(null)
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    verifying = false
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                if (audioRecord === recorder) {
                    cleanupHardwareSync()
                }
            }
        }
    }

    private fun attachEchoAndNoiseEffects(recorder: AudioRecord) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (_: Exception) {
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun cleanupHardwareSync() {
        val rec = audioRecord
        audioRecord = null
        val t = monitorThread
        monitorThread = null

        try {
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Exception) {
        }

        if (t != null && t !== Thread.currentThread()) {
            try {
                t.join(250L)
            } catch (_: Exception) {
            }
        }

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
            rec?.release()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val MIC_OWNER_ID = "barge_in_listener"
        private const val CHUNK_BYTES = 640 // 20ms PCM16 mono @ 16kHz
        private const val PRE_ROLL_CHUNKS = 8 // 160ms pre-roll
        private const val BARGE_IN_VERIFY_BYTES = 16_000 // ~500ms window for fast barge-in
        private const val MIN_VERIFY_BYTES = 9_600 // ~300ms minimum
        private const val SHORT_PAUSE_CHUNKS = 10 // 200ms pause
        private const val SILENCE_RESET_CHUNKS = 14 // 280ms silence reset
        private const val SPEECH_ONSET_RMS = 0.032f
        private const val SPEECH_CONTINUE_RMS = 0.018f
        private const val UNGATED_BARGE_IN_MIN_RMS = 0.050f
    }
}
