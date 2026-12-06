package com.example.voice.verification

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.example.voice.MicOwnershipManager
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Records 16kHz PCM16 mono audio snippets during enrollment (4 phrases of ~4-5s = ~16-20s total),
 * acquires exclusive microphone ownership via MicOwnershipManager so no background WakeWord/LiveVoice
 * controller competes for the mic, and returns normalized FloatArray samples for on-device ONNX inference.
 */
class EnrollmentRecorder {

    private val isRecordingFlag = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private val pcmStream = ByteArrayOutputStream()
    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastError: String? = null

    init {
        MicOwnershipManager.registerReleaser(OWNER_ID) {
            stopRecordingInternal()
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
    fun startRecording(
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        // Ensure ALL other mic consumers (WakeWord / LiveVoice / VoiceController) are 100% stopped first
        MicOwnershipManager.acquireExclusive(OWNER_ID, settleDelayMs = 110L)
        stopRecordingInternal(keepOwnership = true)
        lastError = null

        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

        var initFailureReason: String? = null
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
            } catch (t: Throwable) {
                initFailureReason = "${t.javaClass.simpleName}: ${t.message ?: "init failed"}"
                null
            }
        }

        if (recorder == null) {
            MicOwnershipManager.release(OWNER_ID)
            val msg = if (!initFailureReason.isNullOrBlank()) {
                "Mic init failed: $initFailureReason"
            } else {
                "Microphone is busy or unavailable (another session or app may hold the mic)."
            }
            lastError = msg
            postMain { onError(msg) }
            return false
        }

        synchronized(lock) {
            pcmStream.reset()
            audioRecord = recorder
        }

        return try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                stopRecordingInternal()
                val msg = "Microphone refused to start recording (mic busy or blocked by system)."
                lastError = msg
                postMain { onError(msg) }
                return false
            }
            isRecordingFlag.set(true)
            recordThread = thread(start = true, name = "VoiceEnrollmentRecord") {
                val buf = ByteArray(640) // 20ms @ 16kHz
                var lastAmpMs = 0L
                var silentZeroReads = 0
                var sawNonZeroAudio = false
                try {
                    while (isRecordingFlag.get() &&
                        recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    ) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (!isRecordingFlag.get()) break
                        if (read > 0) {
                            synchronized(lock) {
                                if (pcmStream.size() < 256_000) {
                                    pcmStream.write(buf, 0, read)
                                }
                            }
                            val rms = SpeakerFeatureExtractor.computeRmsPcm16(buf, read)
                            if (rms > 0.0001f) {
                                sawNonZeroAudio = true
                            } else if (!sawNonZeroAudio) {
                                silentZeroReads++
                                if (silentZeroReads == 40) {
                                    lastError = "Mic is open but receiving 0 signal (mic muted or held by Android)."
                                }
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastAmpMs >= 45L) {
                                lastAmpMs = now
                                val norm = (rms / 0.18f).coerceIn(0f, 1f)
                                postMain { onAmplitude(norm) }
                            }
                        } else if (read < 0) {
                            val errMsg = "AudioRecord read failed (error code $read)."
                            lastError = errMsg
                            postMain { onError(errMsg) }
                            break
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
            true
        } catch (t: Throwable) {
            stopRecordingInternal()
            val msg = "Failed to start recording: ${t.message ?: t.javaClass.simpleName}"
            lastError = msg
            postMain { onError(msg) }
            false
        }
    }

    fun stopAndExtractSamples(): FloatArray {
        val rawBytes = stopRecordingInternal()
        if (rawBytes.isEmpty()) {
            if (lastError.isNullOrBlank()) {
                lastError = "No microphone audio captured (0 bytes). Another voice session may be holding the mic."
            }
            return FloatArray(0)
        }
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(rawBytes)
        val trimmed = SpeakerFeatureExtractor.trimSilence(floats, 0.004f)
        if (trimmed.size >= SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 3) {
            return trimmed
        }
        val overallRms = SpeakerFeatureExtractor.computeRms(floats)
        if (overallRms < 0.0005f) {
            lastError = "Only silence recorded (0 signal) — speak closer or restart mic."
            return FloatArray(0)
        }
        return floats
    }

    private fun stopRecordingInternal(keepOwnership: Boolean = false): ByteArray {
        isRecordingFlag.set(false)
        val rec = synchronized(lock) {
            val r = audioRecord
            audioRecord = null
            r
        }
        val t = recordThread
        recordThread = null

        try {
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Exception) {
        }
        try {
            t?.join(450)
        } catch (_: Exception) {
        }
        try {
            rec?.release()
        } catch (_: Exception) {
        }
        if (!keepOwnership) {
            MicOwnershipManager.release(OWNER_ID)
        }

        return synchronized(lock) {
            val bytes = pcmStream.toByteArray()
            pcmStream.reset()
            bytes
        }
    }

    fun release() {
        stopRecordingInternal()
    }

    companion object {
        private const val OWNER_ID = "enrollment"
    }
}
