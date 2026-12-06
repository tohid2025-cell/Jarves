package com.example.voice.verification

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Records 16kHz PCM16 mono audio snippets during enrollment (e.g. 4 phrases of ~4-5s = ~16-20s total),
 * trims silence, and returns normalized FloatArray samples for on-device ONNX embedding computation.
 */
class EnrollmentRecorder {

    private val isRecordingFlag = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private val pcmStream = ByteArrayOutputStream()
    private val lock = Any()

    @Volatile
    private var lastError: String? = null

    fun isRecording(): Boolean = isRecordingFlag.get()

    fun getLastError(): String? = lastError

    @SuppressLint("MissingPermission")
    fun startRecording(
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stopRecordingInternal()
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
                initFailureReason = t.message
                null
            }
        }

        if (recorder == null) {
            val msg = if (!initFailureReason.isNullOrBlank()) {
                "Could not initialize microphone: $initFailureReason"
            } else {
                "Could not initialize microphone (may be in use by another app or call)."
            }
            lastError = msg
            onError(msg)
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
                val msg = "Microphone refused to start recording (mic may be busy)."
                lastError = msg
                onError(msg)
                return false
            }
            isRecordingFlag.set(true)
            recordThread = thread(start = true, name = "VoiceEnrollmentRecord") {
                val buf = ByteArray(640) // 20ms @ 16kHz
                var lastAmpMs = 0L
                try {
                    while (isRecordingFlag.get() &&
                        recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    ) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (!isRecordingFlag.get()) break
                        if (read > 0) {
                            synchronized(lock) {
                                // Cap single phrase at 8 seconds (16000 * 2 * 8 = 256,000 bytes)
                                if (pcmStream.size() < 256_000) {
                                    pcmStream.write(buf, 0, read)
                                }
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastAmpMs >= 50L) {
                                lastAmpMs = now
                                val rms = SpeakerFeatureExtractor.computeRmsPcm16(buf, read)
                                onAmplitude((rms / 0.25f).coerceIn(0f, 1f))
                            }
                        } else if (read < 0) {
                            lastError = "AudioRecord read failed (code $read)."
                            break
                        }
                    }
                } catch (t: Throwable) {
                    if (isRecordingFlag.get()) {
                        lastError = "Microphone stream interrupted: ${t.message ?: t.javaClass.simpleName}"
                    }
                }
            }
            true
        } catch (t: Throwable) {
            stopRecordingInternal()
            val msg = "Failed to start recording: ${t.message ?: t.javaClass.simpleName}"
            lastError = msg
            onError(msg)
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
            lastError = "Only silence was recorded — please speak closer to the microphone."
            return FloatArray(0)
        }
        return floats
    }

    private fun stopRecordingInternal(): ByteArray {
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
            t?.join(600)
        } catch (_: Exception) {
        }
        try {
            rec?.release()
        } catch (_: Exception) {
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
}
