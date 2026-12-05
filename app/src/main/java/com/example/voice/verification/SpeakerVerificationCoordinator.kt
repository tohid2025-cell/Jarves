package com.example.voice.verification

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SpeakerVerificationSnapshot(
    val isModelPresent: Boolean = false,
    val modelAssetName: String? = null,
    val hasVoiceprint: Boolean = false,
    val enrolledPhraseCount: Int = 0,
    val enrolledAtMs: Long? = null,
    val enabled: Boolean = false,
    val threshold: Float = DEFAULT_SIMILARITY_THRESHOLD,
    val lastSimilarityScore: Float? = null,
    val lastAccepted: Boolean? = null,
    val lastCheckedAtMs: Long? = null
) {
    companion object {
        const val DEFAULT_SIMILARITY_THRESHOLD = 0.62f
    }
}

/**
 * Coordinates on-device speaker verification across Enrollment, Settings,
 * LiveVoiceController, and VoiceController.
 */
class SpeakerVerificationCoordinator(context: Context) {

    private val verifier = OnnxSpeakerVerifier(context)
    private val store = VoiceprintStore(context)

    @Volatile
    private var cachedRecord: VoiceprintRecord? = store.loadVoiceprint()

    @Volatile
    private var enabledFlag: Boolean = false

    @Volatile
    private var thresholdValue: Float = SpeakerVerificationSnapshot.DEFAULT_SIMILARITY_THRESHOLD

    private val _state = MutableStateFlow(buildInitialSnapshot())
    val state: StateFlow<SpeakerVerificationSnapshot> = _state.asStateFlow()

    private fun buildInitialSnapshot(): SpeakerVerificationSnapshot {
        val asset = verifier.findModelAssetName()
        val rec = cachedRecord
        return SpeakerVerificationSnapshot(
            isModelPresent = asset != null,
            modelAssetName = asset,
            hasVoiceprint = rec != null,
            enrolledPhraseCount = rec?.phraseCount ?: 0,
            enrolledAtMs = rec?.enrolledAtMs,
            enabled = enabledFlag,
            threshold = thresholdValue
        )
    }

    fun refreshModelAndVoiceprintState() {
        val asset = verifier.findModelAssetName()
        val rec = store.loadVoiceprint()
        cachedRecord = rec
        _state.update {
            it.copy(
                isModelPresent = asset != null,
                modelAssetName = asset,
                hasVoiceprint = rec != null,
                enrolledPhraseCount = rec?.phraseCount ?: 0,
                enrolledAtMs = rec?.enrolledAtMs
            )
        }
    }

    fun syncPreferences(enabled: Boolean, threshold: Float) {
        val clampedThreshold = threshold.coerceIn(0.30f, 0.90f)
        val hasPrint = cachedRecord != null
        val effectiveEnabled = enabled && hasPrint
        enabledFlag = effectiveEnabled
        thresholdValue = clampedThreshold
        _state.update {
            it.copy(
                enabled = effectiveEnabled,
                threshold = clampedThreshold
            )
        }
    }

    fun shouldGateSpeech(): Boolean {
        return enabledFlag && cachedRecord != null && _state.value.isModelPresent
    }

    fun computePhraseEmbedding(samples: FloatArray): Result<FloatArray> {
        return verifier.computeEmbedding(samples)
    }

    fun saveEnrolledEmbeddings(embeddings: List<FloatArray>): Result<VoiceprintRecord> {
        val avg = SpeakerFeatureExtractor.averageEmbeddings(embeddings)
        if (avg.isEmpty()) {
            return Result.failure(IllegalStateException("Could not compute voiceprint from recorded phrases."))
        }
        val assetName = verifier.findModelAssetName() ?: OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME
        val saved = store.saveVoiceprint(
            embedding = avg,
            phraseCount = embeddings.size,
            modelAssetName = assetName
        )
        cachedRecord = saved
        _state.update {
            it.copy(
                hasVoiceprint = true,
                enrolledPhraseCount = saved.phraseCount,
                enrolledAtMs = saved.enrolledAtMs,
                modelAssetName = assetName,
                isModelPresent = verifier.isModelAvailable()
            )
        }
        return Result.success(saved)
    }

    fun deleteVoiceprint() {
        store.deleteVoiceprint()
        cachedRecord = null
        enabledFlag = false
        _state.update {
            it.copy(
                hasVoiceprint = false,
                enrolledPhraseCount = 0,
                enrolledAtMs = null,
                enabled = false,
                lastSimilarityScore = null,
                lastAccepted = null,
                lastCheckedAtMs = null
            )
        }
    }

    /**
     * Evaluates 16kHz PCM16 mono bytes against the enrolled voiceprint on-device.
     * Records lastSimilarityScore & lastAccepted for the Settings debug line.
     */
    fun evaluatePcm16(pcmBytes: ByteArray): Boolean {
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcmBytes)
        return evaluateSamples(floats)
    }

    fun evaluateSamples(samples: FloatArray): Boolean {
        val enrolled = cachedRecord ?: return false
        val trimmed = SpeakerFeatureExtractor.trimSilence(samples)
        val embResult = verifier.computeEmbedding(trimmed)
        val embedding = embResult.getOrNull() ?: return false
        val score = SpeakerFeatureExtractor.cosineSimilarity(embedding, enrolled.embedding)
        val accepted = score >= thresholdValue
        _state.update {
            it.copy(
                lastSimilarityScore = score,
                lastAccepted = accepted,
                lastCheckedAtMs = System.currentTimeMillis()
            )
        }
        return accepted
    }

    fun release() {
        verifier.release()
    }
}
