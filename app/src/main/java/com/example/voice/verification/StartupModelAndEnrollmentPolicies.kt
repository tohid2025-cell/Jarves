package com.example.voice.verification

import kotlin.math.sqrt

/**
 * First-launch voice model download posture for non-blocking startup UX.
 * Auto-starts silently on Wi-Fi/Ethernet (unmetered); requests user permission
 * on metered mobile data; degrades gracefully when offline.
 */
enum class StartupModelDownloadAction {
    READY,
    AUTO_START_WIFI,
    AWAIT_METERED_PERMISSION,
    OFFLINE_MISSING
}

object StartupModelDownloadPolicy {
    fun evaluate(
        isModelPresent: Boolean,
        isOnline: Boolean,
        isMetered: Boolean,
        isDownloading: Boolean,
        userDeferredThisSession: Boolean
    ): StartupModelDownloadAction {
        if (isModelPresent) return StartupModelDownloadAction.READY
        if (isDownloading) return StartupModelDownloadAction.AUTO_START_WIFI
        if (!isOnline) return StartupModelDownloadAction.OFFLINE_MISSING
        if (isMetered) {
            return if (userDeferredThisSession) {
                StartupModelDownloadAction.OFFLINE_MISSING
            } else {
                StartupModelDownloadAction.AWAIT_METERED_PERMISSION
            }
        }
        return if (userDeferredThisSession) {
            StartupModelDownloadAction.OFFLINE_MISSING
        } else {
            StartupModelDownloadAction.AUTO_START_WIFI
        }
    }
}

sealed class EnrollmentConsistencyResult {
    data class Accepted(val similarityToSession: Float?) : EnrollmentConsistencyResult()
    data class RejectedOtherVoice(val similarityToSession: Float) : EnrollmentConsistencyResult()
    data object RejectedInvalidEmbedding : EnrollmentConsistencyResult()
}

/**
 * Balanced voice-consistency gate for Voice Enrollment.
 * Ensures the enrollment progress bar advances ONLY when verified speech matching
 * the same enrolled speaker is detected (rejecting different voices or heavy noise),
 * while tolerating natural tone variation (soft, quick, slightly farther away).
 */
object EnrollmentConsistencyGate {
    /**
     * Balanced threshold chosen to reject noticeably different speakers or noisy
     * utterances without falsely rejecting the owner's natural tone changes.
     */
    const val BALANCED_MIN_COSINE = 0.48f

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            if (!av.isFinite() || !bv.isFinite()) return 0f
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-12) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    fun computeNormalizedCentroid(embeddings: List<FloatArray>): FloatArray? {
        if (embeddings.isEmpty()) return null
        val dim = embeddings.first().size
        if (dim == 0 || embeddings.any { it.size != dim }) return null
        val sum = DoubleArray(dim)
        for (emb in embeddings) {
            for (i in 0 until dim) {
                val v = emb[i].toDouble()
                if (!v.isFinite()) return null
                sum[i] += v
            }
        }
        var normSq = 0.0
        for (v in sum) normSq += v * v
        val norm = sqrt(normSq)
        if (norm <= 1e-12) return null
        return FloatArray(dim) { i -> (sum[i] / norm).toFloat() }
    }

    fun evaluatePhrase(
        candidate: FloatArray,
        acceptedEmbeddings: List<FloatArray>,
        minCosine: Float = BALANCED_MIN_COSINE
    ): EnrollmentConsistencyResult {
        if (candidate.isEmpty()) return EnrollmentConsistencyResult.RejectedInvalidEmbedding
        var magSq = 0.0
        for (v in candidate) {
            val dv = v.toDouble()
            if (!dv.isFinite()) return EnrollmentConsistencyResult.RejectedInvalidEmbedding
            magSq += dv * dv
        }
        if (magSq <= 1e-12) return EnrollmentConsistencyResult.RejectedInvalidEmbedding

        // First phrase anchors the user's baseline (already gated by >=3.0s clear VAD speech)
        if (acceptedEmbeddings.isEmpty()) {
            return EnrollmentConsistencyResult.Accepted(similarityToSession = null)
        }

        val centroid = computeNormalizedCentroid(acceptedEmbeddings)
            ?: return EnrollmentConsistencyResult.Accepted(similarityToSession = null)
        val sim = cosineSimilarity(candidate, centroid)
        return if (sim >= minCosine) {
            EnrollmentConsistencyResult.Accepted(similarityToSession = sim)
        } else {
            EnrollmentConsistencyResult.RejectedOtherVoice(similarityToSession = sim)
        }
    }

    fun computeVerifiedProgress(acceptedCount: Int, totalPhrases: Int): Float {
        if (totalPhrases <= 0) return 0f
        return (acceptedCount.toFloat() / totalPhrases.toFloat()).coerceIn(0f, 1f)
    }
}
