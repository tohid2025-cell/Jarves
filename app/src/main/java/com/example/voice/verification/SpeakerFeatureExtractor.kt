package com.example.voice.verification

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin DSP pipeline for on-device speaker verification:
 * - Converts 16kHz PCM16 mono bytes to normalized [-1f, 1f] floats
 * - Computes 80-bin Log-Mel Filterbank features (25ms frame, 10ms hop, 512-pt FFT, utterance CMVN)
 *   matching standard WeSpeaker / Sherpa-ONNX / SpeechBrain ECAPA-TDNN ONNX speaker models
 * - Provides L2 normalization, embedding averaging, and cosine similarity
 */
object SpeakerFeatureExtractor {

    const val SAMPLE_RATE_HZ = 16000
    const val FRAME_LENGTH_SAMPLES = 400 // 25 ms at 16kHz
    const val FRAME_SHIFT_SAMPLES = 160  // 10 ms at 16kHz
    const val FFT_SIZE = 512
    const val NUM_MEL_BINS = 80
    private const val PRE_EMPHASIS = 0.97f
    private const val LOW_FREQ_HZ = 20.0
    private const val HIGH_FREQ_HZ = 7600.0
    // Kaldi FLT_EPSILON (1.1920929e-7) with PCM16 [-32768, 32767] scale preserves high-frequency formants
    private const val MIN_LOG_ENERGY = 1.1920929e-7f
    private const val KALDI_PCM_SCALE = 32768f

    private val hammingWindow: FloatArray by lazy {
        FloatArray(FRAME_LENGTH_SAMPLES) { n ->
            (0.54 - 0.46 * cos(2.0 * PI * n / (FRAME_LENGTH_SAMPLES - 1))).toFloat()
        }
    }

    private val melFilterbank: Array<FloatArray> by lazy {
        buildMelFilterbank(
            numMelBins = NUM_MEL_BINS,
            fftSize = FFT_SIZE,
            sampleRate = SAMPLE_RATE_HZ,
            lowFreqHz = LOW_FREQ_HZ,
            highFreqHz = HIGH_FREQ_HZ
        )
    }

    fun pcm16ToFloatArray(pcm: ByteArray, length: Int = pcm.size): FloatArray {
        val sampleCount = length.coerceAtMost(pcm.size) / 2
        if (sampleCount <= 0) return FloatArray(0)
        val out = FloatArray(sampleCount)
        var i = 0
        var s = 0
        while (s < sampleCount) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort()
            out[s] = sample / 32768f
            i += 2
            s++
        }
        return out
    }

    fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (v in samples) {
            if (v.isFinite()) {
                sum += v * v
            }
        }
        val rms = sqrt(sum / samples.size).toFloat()
        return if (rms.isFinite()) rms else 0f
    }

    fun computeRmsPcm16(pcm: ByteArray, length: Int = pcm.size): Float {
        val count = length.coerceAtMost(pcm.size) / 2
        if (count <= 0) return 0f
        var sum = 0.0
        var i = 0
        var s = 0
        while (s < count) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort() / 32768.0
            sum += sample * sample
            i += 2
            s++
        }
        val rms = sqrt(sum / count).toFloat()
        return if (rms.isFinite()) rms else 0f
    }

    /**
     * Trims leading and trailing low-energy frames while keeping 140ms padding on both sides.
     * Lower threshold preserves quiet conversational consonants and short words.
     */
    fun trimSilence(samples: FloatArray, energyThreshold: Float = 0.004f): FloatArray {
        if (samples.size <= FRAME_LENGTH_SAMPLES) return samples
        val step = FRAME_SHIFT_SAMPLES
        var firstActive = -1
        var lastActive = -1
        var offset = 0
        while (offset + step <= samples.size) {
            var sum = 0.0
            for (k in offset until offset + step) {
                val v = samples[k]
                sum += v * v
            }
            val rms = sqrt(sum / step).toFloat()
            if (rms >= energyThreshold) {
                if (firstActive == -1) firstActive = offset
                lastActive = offset + step
            }
            offset += step
        }
        if (firstActive == -1 || lastActive <= firstActive) return samples
        val pad = (SAMPLE_RATE_HZ * 14) / 100 // 140ms
        val start = (firstActive - pad).coerceAtLeast(0)
        val end = (lastActive + pad).coerceAtMost(samples.size)
        return samples.copyOfRange(start, end)
    }

    /**
     * Computes [numFrames, numMelBins] Kaldi-compatible Log-Mel Filterbank features with per-utterance CMVN.
     */
    fun computeLogMelFbank80(
        samples: FloatArray,
        numMelBins: Int = NUM_MEL_BINS,
        applyCmvn: Boolean = true
    ): Array<FloatArray> {
        if (samples.size < FRAME_LENGTH_SAMPLES) {
            return emptyArray()
        }
        val numFrames = 1 + (samples.size - FRAME_LENGTH_SAMPLES) / FRAME_SHIFT_SAMPLES
        if (numFrames <= 0) return emptyArray()

        val filters = if (numMelBins == NUM_MEL_BINS) {
            melFilterbank
        } else {
            buildMelFilterbank(
                numMelBins = numMelBins,
                fftSize = FFT_SIZE,
                sampleRate = SAMPLE_RATE_HZ,
                lowFreqHz = LOW_FREQ_HZ,
                highFreqHz = HIGH_FREQ_HZ
            )
        }

        val numBinsHalf = FFT_SIZE / 2 + 1
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val power = FloatArray(numBinsHalf)
        val fbank = Array(numFrames) { FloatArray(numMelBins) }

        for (frameIdx in 0 until numFrames) {
            val start = frameIdx * FRAME_SHIFT_SAMPLES
            real.fill(0f)
            imag.fill(0f)

            // Match Kaldi's per-frame DC offset removal + [-32768, 32767] scale before pre-emphasis
            var frameMean = 0f
            for (i in 0 until FRAME_LENGTH_SAMPLES) {
                frameMean += samples[start + i] * KALDI_PCM_SCALE
            }
            frameMean /= FRAME_LENGTH_SAMPLES.toFloat()

            var prev = ((if (start > 0) samples[start - 1] else samples[start]) * KALDI_PCM_SCALE) - frameMean
            for (i in 0 until FRAME_LENGTH_SAMPLES) {
                val cur = (samples[start + i] * KALDI_PCM_SCALE) - frameMean
                val preEmph = cur - PRE_EMPHASIS * prev
                prev = cur
                real[i] = preEmph * hammingWindow[i]
            }

            fftRadix2(real, imag)

            for (k in 0 until numBinsHalf) {
                val re = real[k]
                val im = imag[k]
                power[k] = re * re + im * im
            }

            val frameOut = fbank[frameIdx]
            for (m in 0 until numMelBins) {
                val weights = filters[m]
                var energy = 0f
                for (k in 0 until numBinsHalf) {
                    energy += power[k] * weights[k]
                }
                frameOut[m] = ln(max(energy, MIN_LOG_ENERGY))
            }
        }

        if (applyCmvn && numFrames > 1) {
            val mean = FloatArray(numMelBins)
            for (t in 0 until numFrames) {
                val row = fbank[t]
                for (m in 0 until numMelBins) {
                    mean[m] += row[m]
                }
            }
            for (m in 0 until numMelBins) {
                mean[m] /= numFrames.toFloat()
            }
            for (t in 0 until numFrames) {
                val row = fbank[t]
                for (m in 0 until numMelBins) {
                    row[m] -= mean[m]
                }
            }
        }

        return fbank
    }

    fun l2Normalize(vector: FloatArray): FloatArray {
        if (vector.isEmpty()) return FloatArray(0)
        var sumSq = 0.0
        for (v in vector) {
            sumSq += v * v
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-12f) return vector.copyOf()
        return FloatArray(vector.size) { i -> vector[i] / norm }
    }

    fun averageEmbeddings(embeddings: List<FloatArray>): FloatArray {
        if (embeddings.isEmpty()) return FloatArray(0)
        val dim = embeddings.first().size
        if (dim == 0) return FloatArray(0)
        val sum = FloatArray(dim)
        var validCount = 0
        for (emb in embeddings) {
            if (emb.size != dim) continue
            val normEmb = l2Normalize(emb)
            for (i in 0 until dim) {
                sum[i] += normEmb[i]
            }
            validCount++
        }
        if (validCount == 0) return FloatArray(0)
        for (i in 0 until dim) {
            sum[i] /= validCount.toFloat()
        }
        return l2Normalize(sum)
    }

    /**
     * Computes the (min, max) cosine similarity of each enrolled sample against [centroid].
     * Returns null when [embeddings] or [centroid] is empty or has mismatched dimensions.
     */
    fun computeScoreRange(
        embeddings: List<FloatArray>,
        centroid: FloatArray
    ): Pair<Float, Float>? {
        if (embeddings.isEmpty() || centroid.isEmpty()) return null
        val normCentroid = l2Normalize(centroid)
        var minScore = Float.MAX_VALUE
        var maxScore = -Float.MAX_VALUE
        var count = 0
        for (emb in embeddings) {
            if (emb.size != normCentroid.size) continue
            val score = cosineSimilarity(l2Normalize(emb), normCentroid).coerceIn(0f, 1f)
            if (score < minScore) minScore = score
            if (score > maxScore) maxScore = score
            count++
        }
        return if (count > 0) minScore to maxScore else null
    }

    data class SpeechActivityAnalysis(
        val hasClearSpeech: Boolean,
        val activeFrameCount: Int,
        val totalFrameCount: Int,
        val activeDurationMs: Long,
        val peakRms: Float,
        val meanActiveRms: Float
    )

    /**
     * Pure-Kotlin Voice Activity Detection (VAD) gate.
     * Prevents silence, fan hum, and mic startup clicks from ever reaching ONNX scoring
     * and triggering false stranger rejections.
     */
    fun analyzeVoiceActivity(
        samples: FloatArray,
        frameRmsThreshold: Float = 0.0115f,
        minActiveMs: Long = 300L,
        minPeakRms: Float = 0.017f
    ): SpeechActivityAnalysis {
        val frameSize = SAMPLE_RATE_HZ / 50 // 320 samples = 20ms
        if (samples.size < frameSize) {
            return SpeechActivityAnalysis(false, 0, 0, 0L, 0f, 0f)
        }
        var totalFrames = 0
        var activeFrames = 0
        var peakRms = 0f
        var activeRmsSum = 0.0
        var offset = 0
        while (offset + frameSize <= samples.size) {
            var sumSq = 0.0
            for (k in offset until offset + frameSize) {
                val s = samples[k].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / frameSize).toFloat()
            if (rms > peakRms) peakRms = rms
            if (rms >= frameRmsThreshold) {
                activeFrames++
                activeRmsSum += rms
            }
            totalFrames++
            offset += frameSize
        }
        val activeDurationMs = activeFrames * 20L
        val meanActiveRms = if (activeFrames > 0) (activeRmsSum / activeFrames).toFloat() else 0f
        val hasClearSpeech = activeDurationMs >= minActiveMs &&
            peakRms >= minPeakRms &&
            meanActiveRms >= frameRmsThreshold
        return SpeechActivityAnalysis(
            hasClearSpeech = hasClearSpeech,
            activeFrameCount = activeFrames,
            totalFrameCount = totalFrames,
            activeDurationMs = activeDurationMs,
            peakRms = peakRms,
            meanActiveRms = meanActiveRms
        )
    }

    /**
     * Exponential moving average blend of [current] and [sample], followed by L2 normalization.
     * Used for conservative online adaptive voiceprint learning.
     */
    fun blendL2Normalized(
        current: FloatArray,
        sample: FloatArray,
        alpha: Float
    ): FloatArray {
        if (current.isEmpty() || current.size != sample.size) return current.copyOf()
        val a = alpha.coerceIn(0f, 1f)
        val normCurrent = l2Normalize(current)
        val normSample = l2Normalize(sample)
        val blended = FloatArray(current.size) { i ->
            (1f - a) * normCurrent[i] + a * normSample[i]
        }
        return l2Normalize(blended)
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val va = a[i].toDouble()
            val vb = b[i].toDouble()
            dot += va * vb
            normA += va * va
            normB += vb * vb
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-12) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterbank(
        numMelBins: Int,
        fftSize: Int,
        sampleRate: Int,
        lowFreqHz: Double,
        highFreqHz: Double
    ): Array<FloatArray> {
        val numBinsHalf = fftSize / 2 + 1
        val lowMel = hzToMel(lowFreqHz)
        val highMel = hzToMel(highFreqHz.coerceAtMost(sampleRate / 2.0))
        val melStep = (highMel - lowMel) / (numMelBins + 1)

        val fftFreqStep = sampleRate.toDouble() / fftSize
        val filterCentersHz = DoubleArray(numMelBins + 2) { i ->
            melToHz(lowMel + i * melStep)
        }

        return Array(numMelBins) { m ->
            val leftHz = filterCentersHz[m]
            val centerHz = filterCentersHz[m + 1]
            val rightHz = filterCentersHz[m + 2]
            FloatArray(numBinsHalf) { bin ->
                val freq = bin * fftFreqStep
                when {
                    freq <= leftHz || freq >= rightHz -> 0f
                    freq <= centerHz && centerHz > leftHz ->
                        ((freq - leftHz) / (centerHz - leftHz)).toFloat()
                    rightHz > centerHz ->
                        ((rightHz - freq) / (rightHz - centerHz)).toFloat()
                    else -> 0f
                }
            }
        }
    }

    /**
     * In-place Cooley-Tukey Radix-2 FFT on length == power of 2 (512).
     */
    private fun fftRadix2(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tmpR = real[i]
                val tmpI = imag[i]
                real[i] = real[j]
                imag[i] = imag[j]
                real[j] = tmpR
                imag[j] = tmpI
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angleStep = -2.0 * PI / len
            for (start in 0 until n step len) {
                for (k in 0 until halfLen) {
                    val angle = k * angleStep
                    val wRe = cos(angle).toFloat()
                    val wIm = sin(angle).toFloat()

                    val evenIdx = start + k
                    val oddIdx = evenIdx + halfLen
                    val tRe = wRe * real[oddIdx] - wIm * imag[oddIdx]
                    val tIm = wRe * imag[oddIdx] + wIm * real[oddIdx]

                    real[oddIdx] = real[evenIdx] - tRe
                    imag[oddIdx] = imag[evenIdx] - tIm
                    real[evenIdx] += tRe
                    imag[evenIdx] += tIm
                }
            }
            len = len shl 1
        }
    }
}
