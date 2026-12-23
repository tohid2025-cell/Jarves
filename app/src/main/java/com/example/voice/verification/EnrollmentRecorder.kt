package com.example.voice.verification

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.example.voice.MicOwnershipManager
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class EnrollmentCaptureProgress(
    val waitingForSpeech: Boolean,
    val speechElapsedMs: Long,
    val clearSpeechMs: Long,
    val silenceAfterSpeechMs: Long,
    val amplitude: Float
)

data class EnrollmentExtractionResult(
    val samples: FloatArray,
    val clearSpeechMs: Long,
    val error: String?
)

/**
 * Single-mic (`MicOwnershipManager`) 16kHz PCM16 recorder for Voice Enrollment.
 *
 * Timing rules:
 * - Pre-speech silence does NOT consume recording time; retains a 240ms rolling pre-roll.
 * - Counts up to `MAX_SPEECH_DURATION_MS` (10s) starting from the first detected speech frame.
 * - Auto-stops once `AUTO_STOP_SILENCE_MS` (1.5s) of silence follows speech onset.
 * - Tracks `clearSpeechMs` so phrases shorter than 3.0s clear speech can be rejected cleanly.
 * - Falls back automatically from VOICE_RECOGNITION -> MIC if 0-signal dead audio is detected,
 *   and surfaces real errors if mic stays dead or busy.
 */
class EnrollmentRecorder {

    private val isRecordingFlag = AtomicBoolean(false)
    private val autoStopNotified = AtomicBoolean(false)

    @Volatile
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var recordThread: Thread? = null
    private val pcmStream = ByteArrayOutputStream()
    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val releaseExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "EnrollmentMicRelease").apply { isDaemon = true }
    }

    @Volatile
    private var lastError: String? = null
    @Volatile
    private var recordedClearSpeechMs: Long = 0L

    init {
        MicOwnershipManager.registerReleaser(OWNER_ID) {
            stopRecordingInternal(keepOwnership = true)
        }
    }

    fun isRecording(): Boolean = isRecordingFlag.get()

    fun getLastError(): String? = lastError

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    @SuppressLint("MissingPermission")
    private fun openBestAudioRecord(preferredSource: Int? = null): Pair<AudioRecord?, String?> {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

        val sources = if (preferredSource != null) {
            listOf(preferredSource)
        } else {
            listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        }

        var lastReason: String? = null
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
                    cand.startRecording()
                    if (cand.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        return cand to null
                    }
                    lastReason = "AudioSource($src) refused to enter recording state."
                    cand.stop()
                    cand.release()
                } else {
                    lastReason = "AudioSource($src) failed initialization (state=${cand.state})."
                    cand.release()
                }
            } catch (t: Throwable) {
                lastReason = "${t.javaClass.simpleName}: ${t.message ?: "init failed"}"
            }
        }
        return null to lastReason
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        maxSpeechMs: Long = MAX_SPEECH_DURATION_MS,
        autoStopSilenceMs: Long = AUTO_STOP_SILENCE_MS,
        enableVadTiming: Boolean = true,
        onProgress: (EnrollmentCaptureProgress) -> Unit = {},
        onAutoStop: (noSpeechTimeout: Boolean) -> Unit = {},
        onError: (String) -> Unit
    ): Boolean {
        val prevOwner = MicOwnershipManager.activeOwner()
        MicOwnershipManager.acquireExclusive(OWNER_ID, settleDelayMs = 120L)
        stopRecordingInternal(keepOwnership = true)
        lastError = null
        recordedClearSpeechMs = 0L
        autoStopNotified.set(false)

        val (initialRec, initErr) = openBestAudioRecord()
        if (initialRec == null) {
            MicOwnershipManager.release(OWNER_ID)
            val holderNote = if (!prevOwner.isNullOrBlank() && prevOwner != OWNER_ID) {
                " (mic previously held by $prevOwner)"
            } else ""
            val msg = if (!initErr.isNullOrBlank()) {
                "Mic unavailable$holderNote: $initErr"
            } else {
                "Microphone is busy or unavailable$holderNote."
            }
            lastError = msg
            postMain { onError(msg) }
            return false
        }

        synchronized(lock) {
            pcmStream.reset()
            audioRecord = initialRec
        }
        registerCurrentMicHandle()

        isRecordingFlag.set(true)
        recordThread = thread(start = true, name = "VoiceEnrollmentRecord") {
            var currentRec: AudioRecord = initialRec
            var retriedWithMicFallback = false
            val buf = ByteArray(640) // 20ms @ 16kHz
            val preRoll = ArrayDeque<ByteArray>()
            var lastUiReportMs = 0L
            var silentZeroReads = 0
            var sawNonZeroAudio = false

            // Calibration & speech timing state
            val openTimeMs = System.currentTimeMillis()
            var noiseFloorAccum = 0.0
            var noiseSamples = 0
            var noiseFloor = 0.004f
            var hasSpeechStarted = false
            var speechStartTimeMs = 0L
            var lastVoicedTimeMs = 0L
            var hangoverMs = 0L
            var clearSpeechMs = 0L

            try {
                while (isRecordingFlag.get()) {
                    val read = currentRec.read(buf, 0, buf.size)
                    if (!isRecordingFlag.get()) break

                    if (read < 0) {
                        val errMsg = "AudioRecord read failed (error code $read)."
                        lastError = errMsg
                        postMain { onError(errMsg) }
                        break
                    }
                    if (read == 0) continue

                    val rms = SpeakerFeatureExtractor.computeRmsPcm16(buf, read)
                    if (rms > 0.0001f) {
                        sawNonZeroAudio = true
                        silentZeroReads = 0
                    } else if (!sawNonZeroAudio) {
                        silentZeroReads++
                        if (silentZeroReads == 25 &&
                            !retriedWithMicFallback &&
                            currentRec.audioSource != MediaRecorder.AudioSource.MIC
                        ) {
                            // Some devices mute VOICE_RECOGNITION stream silently; retry once with raw MIC
                            retriedWithMicFallback = true
                            try {
                                currentRec.stop()
                                currentRec.release()
                            } catch (_: Exception) {
                            }
                            val (fallbackRec, fallbackErr) = openBestAudioRecord(MediaRecorder.AudioSource.MIC)
                            if (fallbackRec == null) {
                                val errMsg = "Mic open failed after 0-signal fallback: ${fallbackErr ?: "busy"}"
                                lastError = errMsg
                                postMain { onError(errMsg) }
                                break
                            }
                            synchronized(lock) {
                                audioRecord = fallbackRec
                            }
                            registerCurrentMicHandle()
                            currentRec = fallbackRec
                            silentZeroReads = 0
                            continue
                        }
                        if (silentZeroReads >= 40) {
                            val errMsg = "Mic is open but receiving 0 signal (muted or occupied by another app)."
                            lastError = errMsg
                            postMain { onError(errMsg) }
                            break
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (!hasSpeechStarted) {
                        // Save rolling 240ms pre-roll (12 chunks)
                        if (preRoll.size >= 12) preRoll.removeFirst()
                        preRoll.addLast(buf.copyOf(read))

                        if (noiseSamples < 8) {
                            noiseFloorAccum += rms
                            noiseSamples++
                            noiseFloor = (noiseFloorAccum / noiseSamples).toFloat().coerceIn(0.002f, 0.018f)
                        }
                    }

                    val speechThreshold = maxOf(0.0075f, noiseFloor * 2.1f).coerceAtMost(0.032f)

                    if (!enableVadTiming) {
                        // Simple fixed-duration capture mode (e.g., 3s Quick Test)
                        synchronized(lock) {
                            if (pcmStream.size() < MAX_BUFFER_BYTES) {
                                pcmStream.write(buf, 0, read)
                            }
                        }
                        if (now - lastUiReportMs >= 50L) {
                            lastUiReportMs = now
                            val amp = (rms / 0.16f).coerceIn(0f, 1f)
                            postMain {
                                onProgress(
                                    EnrollmentCaptureProgress(
                                        waitingForSpeech = false,
                                        speechElapsedMs = now - openTimeMs,
                                        clearSpeechMs = now - openTimeMs,
                                        silenceAfterSpeechMs = 0L,
                                        amplitude = amp
                                    )
                                )
                            }
                        }
                        continue
                    }

                    if (!hasSpeechStarted) {
                        if (rms >= speechThreshold) {
                            hasSpeechStarted = true
                            speechStartTimeMs = now
                            lastVoicedTimeMs = now
                            hangoverMs = HANGOVER_WINDOW_MS
                            clearSpeechMs = CHUNK_MS
                            recordedClearSpeechMs = clearSpeechMs

                            synchronized(lock) {
                                while (preRoll.isNotEmpty() && pcmStream.size() < MAX_BUFFER_BYTES) {
                                    pcmStream.write(preRoll.removeFirst())
                                }
                            }
                        } else {
                            // Pre-speech silence does NOT count toward the 10s speech limit;
                            // guard only against an abandoned open mic after 15s of total silence.
                            if (now - openTimeMs >= MAX_PRE_SPEECH_WAIT_MS) {
                                if (autoStopNotified.compareAndSet(false, true)) {
                                    postMain { onAutoStop(true) }
                                }
                                break
                            }
                            if (now - lastUiReportMs >= 60L) {
                                lastUiReportMs = now
                                val amp = (rms / 0.16f).coerceIn(0f, 1f)
                                postMain {
                                    onProgress(
                                        EnrollmentCaptureProgress(
                                            waitingForSpeech = true,
                                            speechElapsedMs = 0L,
                                            clearSpeechMs = 0L,
                                            silenceAfterSpeechMs = 0L,
                                            amplitude = amp
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        synchronized(lock) {
                            if (pcmStream.size() < MAX_BUFFER_BYTES) {
                                pcmStream.write(buf, 0, read)
                            }
                        }
                        val speechElapsedMs = now - speechStartTimeMs
                        val silenceMs: Long
                        if (rms >= speechThreshold) {
                            lastVoicedTimeMs = now
                            hangoverMs = HANGOVER_WINDOW_MS
                            clearSpeechMs += CHUNK_MS
                            silenceMs = 0L
                        } else {
                            silenceMs = now - lastVoicedTimeMs
                            if (hangoverMs > 0L) {
                                hangoverMs = (hangoverMs - CHUNK_MS).coerceAtLeast(0L)
                                clearSpeechMs += CHUNK_MS
                            }
                        }
                        recordedClearSpeechMs = clearSpeechMs

                        if (now - lastUiReportMs >= 55L) {
                            lastUiReportMs = now
                            val amp = (rms / 0.16f).coerceIn(0f, 1f)
                            val cs = clearSpeechMs
                            postMain {
                                onProgress(
                                    EnrollmentCaptureProgress(
                                        waitingForSpeech = false,
                                        speechElapsedMs = speechElapsedMs,
                                        clearSpeechMs = cs,
                                        silenceAfterSpeechMs = silenceMs,
                                        amplitude = amp
                                    )
                                )
                            }
                        }

                        if (silenceMs >= autoStopSilenceMs || speechElapsedMs >= maxSpeechMs) {
                            if (autoStopNotified.compareAndSet(false, true)) {
                                postMain { onAutoStop(false) }
                            }
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (isRecordingFlag.get()) {
                    val errMsg = "Microphone stream interrupted: ${t.message ?: t.javaClass.simpleName}"
                    lastError = errMsg
                    postMain { onError(errMsg) }
                }
            }
        }
        return true
    }

    fun stopAndExtractDetailed(requireMinClearSpeechMs: Long = MIN_CLEAR_SPEECH_MS): EnrollmentExtractionResult {
        val clearMs = recordedClearSpeechMs
        val rawBytes = stopRecordingInternal()
        if (rawBytes.isEmpty()) {
            val err = lastError ?: "No microphone audio captured (0 bytes)."
            lastError = err
            return EnrollmentExtractionResult(FloatArray(0), clearMs, err)
        }
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(rawBytes)
        val trimmed = SpeakerFeatureExtractor.trimSilence(floats, 0.004f)
        val overallRms = SpeakerFeatureExtractor.computeRms(trimmed)
        if (overallRms < 0.0008f) {
            val err = "Only silence recorded (0 signal) — speak closer or restart mic."
            lastError = err
            return EnrollmentExtractionResult(FloatArray(0), 0L, err)
        }
        // Estimated voiced duration combines detected clear speech frames & trimmed envelope length
        val trimmedMs = (trimmed.size * 1000L) / SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val effectiveClearMs = maxOf(clearMs, if (overallRms >= 0.004f) minOf(trimmedMs, clearMs + 300L) else clearMs)
        if (requireMinClearSpeechMs > 0L && effectiveClearMs < requireMinClearSpeechMs) {
            return EnrollmentExtractionResult(
                samples = FloatArray(0),
                clearSpeechMs = effectiveClearMs,
                error = null // handled as "আবার বলুন" retry prompt in UI
            )
        }
        val usable = if (trimmed.size >= SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 3) trimmed else floats
        return EnrollmentExtractionResult(
            samples = usable,
            clearSpeechMs = effectiveClearMs,
            error = null
        )
    }

    fun stopAndExtractSamples(): FloatArray {
        val res = stopAndExtractDetailed(requireMinClearSpeechMs = 0L)
        return res.samples
    }

    private fun registerCurrentMicHandle() {
        MicOwnershipManager.registerActiveHandle(
            ownerId = OWNER_ID,
            closeAudioRecord = {
                val rec = synchronized(lock) {
                    val r = audioRecord
                    audioRecord = null
                    r
                }
                if (rec != null) {
                    try {
                        if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            rec.stop()
                        }
                    } catch (_: Throwable) {
                    }
                    try {
                        rec.release()
                    } catch (_: Throwable) {
                    }
                }
            },
            threadProvider = { recordThread }
        )
    }

    private fun stopRecordingInternal(keepOwnership: Boolean = false): ByteArray {
        isRecordingFlag.set(false)
        val rec: AudioRecord?
        val t: Thread?
        synchronized(lock) {
            rec = audioRecord
            audioRecord = null
            t = recordThread
            recordThread = null
        }

        try {
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            MicOwnershipManager.joinThreadBounded(
                thread = t,
                ownerId = OWNER_ID,
                timeoutMs = MicOwnershipManager.DEFAULT_THREAD_JOIN_TIMEOUT_MS,
                contextLabel = "EnrollmentRecorder.stop"
            )
        } catch (_: Throwable) {
        }
        try {
            rec?.release()
        } catch (_: Throwable) {
        }
        MicOwnershipManager.clearActiveHandle(OWNER_ID)
        if (!keepOwnership) {
            MicOwnershipManager.release(OWNER_ID)
        }

        return synchronized(lock) {
            val bytes = pcmStream.toByteArray()
            pcmStream.reset()
            bytes
        }
    }

    /**
     * Non-blocking teardown safe to call from `onDispose` on the Main thread.
     * Repeated/concurrent calls are idempotent and never throw.
     */
    fun releaseAsync() {
        isRecordingFlag.set(false)
        try {
            releaseExecutor.execute {
                try {
                    stopRecordingInternal()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
            // Executor unavailable; fail safely without blocking Main thread.
        }
    }

    /**
     * Synchronous, idempotent release for background callers and tests.
     */
    fun release() {
        try {
            stopRecordingInternal()
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val OWNER_ID = "enrollment"
        const val MAX_SPEECH_DURATION_MS = 10_000L
        const val AUTO_STOP_SILENCE_MS = 1_500L
        const val MIN_CLEAR_SPEECH_MS = 3_000L
        private const val MAX_PRE_SPEECH_WAIT_MS = 15_000L
        private const val CHUNK_MS = 20L
        private const val HANGOVER_WINDOW_MS = 280L
        private const val MAX_BUFFER_BYTES = 420_000 // ~13.1s @ 16kHz PCM16
    }
}
