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

    fun isRecording(): Boolean = isRecordingFlag.get()

    @SuppressLint("MissingPermission")
    fun startRecording(
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stopRecordingInternal()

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
            onError("Could not initialize microphone for enrollment.")
            return false
        }

        synchronized(lock) {
            pcmStream.reset()
            audioRecord = recorder
        }

        return try {
            recorder.startRecording()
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
                            break
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            true
        } catch (e: Exception) {
            stopRecordingInternal()
            onError("Failed to start recording: ${e.message}")
            false
        }
    }

    fun stopAndExtractSamples(): FloatArray {
        val rawBytes = stopRecordingInternal()
        if (rawBytes.isEmpty()) return FloatArray(0)
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(rawBytes)
        return SpeakerFeatureExtractor.trimSilence(floats)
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
            t?.join(400)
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
