package com.example.voice.verification

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Centralized thresholds and safeguards for speaker verification & conservative
 * online voiceprint adaptation.
 */
object AdaptiveVoiceprintConfig {
    const val DEFAULT_ACCEPTANCE_THRESHOLD = 0.54f
    const val SENSITIVE_ACTION_THRESHOLD_BONUS = 0.06f
    const val SENSITIVE_ACTION_MIN_THRESHOLD = 0.60f

    /** Strictly higher than acceptance threshold so borderline matches never corrupt the print. */
    const val LEARNING_MIN_SCORE = 0.65f

    /** Slow 5% exponential moving average update rate toward verified clear speech. */
    const val LEARNING_BLEND_ALPHA = 0.05f

    /** Halt adaptive updates if learned embedding drifts below 0.72 similarity from original baseline. */
    const val MIN_BASELINE_SIMILARITY = 0.72f

    /** Minimum clear voiced duration required for adaptive learning (1.0s). */
    const val MIN_LEARNING_SPEECH_MS = 1000L

    /** If utterance >= 2.0s, 1st half vs 2nd half embedding similarity must pass this bar (single-speaker check). */
    const val MIN_SPLIT_HALF_CONSISTENCY = 0.58f
}

enum class SpeakerEvalStatus {
    MATCHED,
    REJECTED_STRANGER,
    SILENCE_NO_SPEECH,
    ERROR
}

data class SpeakerEvalResult(
    val status: SpeakerEvalStatus,
    val score: Float? = null,
    val threshold: Float = AdaptiveVoiceprintConfig.DEFAULT_ACCEPTANCE_THRESHOLD,
    val adaptationApplied: Boolean = false,
    val errorMessage: String? = null
) {
    val accepted: Boolean
        get() = status == SpeakerEvalStatus.MATCHED
}

/**
 * Pure-Kotlin helper implementing the adaptive voiceprint blend & baseline drift-lock logic.
 * Kept free of Android SDK dependencies for direct JVM unit testing.
 */
object AdaptiveVoiceprintEngine {

    sealed class AdaptStepResult {
        data class Updated(
            val newLearnedEmbedding: FloatArray,
            val newAdaptationCount: Int,
            val baselineSimilarity: Float
        ) : AdaptStepResult()

        data class Skipped(val reason: String) : AdaptStepResult()
        data class DriftLocked(val baselineSimilarity: Float) : AdaptStepResult()
    }

    fun evaluateAdaptation(
        originalEmbedding: FloatArray,
        currentLearnedEmbedding: FloatArray,
        sampleEmbedding: FloatArray,
        scoreAgainstLearned: Float,
        currentAdaptationCount: Int,
        alreadyDriftLocked: Boolean,
        activeSpeechMs: Long,
        isAssistantSpeaking: Boolean,
        isSingleCleanVoice: Boolean,
        minLearningScore: Float = AdaptiveVoiceprintConfig.LEARNING_MIN_SCORE,
        blendAlpha: Float = AdaptiveVoiceprintConfig.LEARNING_BLEND_ALPHA,
        minBaselineSimilarity: Float = AdaptiveVoiceprintConfig.MIN_BASELINE_SIMILARITY
    ): AdaptStepResult {
        if (alreadyDriftLocked) {
            return AdaptStepResult.Skipped("Drift lock active")
        }
        if (isAssistantSpeaking) {
            return AdaptStepResult.Skipped("Assistant audio active")
        }
        if (!isSingleCleanVoice) {
            return AdaptStepResult.Skipped("Overlapping/unclean speech")
        }
        if (activeSpeechMs < AdaptiveVoiceprintConfig.MIN_LEARNING_SPEECH_MS) {
            return AdaptStepResult.Skipped("Too short for adaptation")
        }
        if (scoreAgainstLearned < minLearningScore) {
            return AdaptStepResult.Skipped("Below high-confidence learning bar")
        }
        if (originalEmbedding.isEmpty() ||
            currentLearnedEmbedding.size != originalEmbedding.size ||
            sampleEmbedding.size != originalEmbedding.size
        ) {
            return AdaptStepResult.Skipped("Embedding dimension mismatch")
        }

        val candidate = SpeakerFeatureExtractor.blendL2Normalized(
            current = currentLearnedEmbedding,
            sample = sampleEmbedding,
            alpha = blendAlpha
        )
        val simToOriginal = SpeakerFeatureExtractor.cosineSimilarity(candidate, originalEmbedding)
        if (simToOriginal < minBaselineSimilarity) {
            return AdaptStepResult.DriftLocked(baselineSimilarity = simToOriginal)
        }
        return AdaptStepResult.Updated(
            newLearnedEmbedding = candidate,
            newAdaptationCount = currentAdaptationCount + 1,
            baselineSimilarity = simToOriginal
        )
    }
}

data class SpeakerVerificationSnapshot(
    val isModelPresent: Boolean = false,
    val modelAssetName: String? = null,
    val modelSizeBytes: Long = 0L,
    val isDownloadingModel: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val etaSeconds: Long? = null,
    val partialBytes: Long = 0L,
    val modelActionError: String? = null,
    val hasVoiceprint: Boolean = false,
    val hasBackupVoiceprint: Boolean = false,
    val enrolledPhraseCount: Int = 0,
    val enrollmentProgressCount: Int = 0,
    val enrolledAtMs: Long? = null,
    val enrolledMinScore: Float? = null,
    val enrolledMaxScore: Float? = null,
    val adaptationCount: Int = 0,
    val isDriftLocked: Boolean = false,
    val baselineSimilarity: Float = 1f,
    val enabled: Boolean = false,
    val threshold: Float = DEFAULT_SIMILARITY_THRESHOLD,
    val lastSimilarityScore: Float? = null,
    val lastAccepted: Boolean? = null,
    val lastCheckedAtMs: Long? = null,
    val lastStatusNote: String? = null
) {
    val modelSizeMb: Float
        get() = modelSizeBytes.toFloat() / (1024f * 1024f)

    companion object {
        const val DEFAULT_SIMILARITY_THRESHOLD = AdaptiveVoiceprintConfig.DEFAULT_ACCEPTANCE_THRESHOLD
    }
}

/**
 * Coordinates on-device speaker verification across Enrollment, Settings,
 * Phone Control Security, WakeWordController, LiveVoiceController, and VoiceController.
 */
class SpeakerVerificationCoordinator(context: Context) {

    private val verifier = OnnxSpeakerVerifier(context)
    private val modelManager = SpeakerModelManager(context, verifier)
    private val store = VoiceprintStore(context)

    @Volatile
    private var cachedRecord: VoiceprintRecord? = store.loadVoiceprint()

    @Volatile
    private var enabledFlag: Boolean = false

    @Volatile
    private var thresholdValue: Float = AdaptiveVoiceprintConfig.DEFAULT_ACCEPTANCE_THRESHOLD

    private val _state = MutableStateFlow(buildInitialSnapshot())
    val state: StateFlow<SpeakerVerificationSnapshot> = _state.asStateFlow()

    private fun buildInitialSnapshot(): SpeakerVerificationSnapshot {
        val resolved = verifier.resolveModel()
        val rec = cachedRecord
        val partBytes = if (resolved == null) modelManager.getPartialDownloadBytes() else 0L
        return SpeakerVerificationSnapshot(
            isModelPresent = resolved != null,
            modelAssetName = resolved?.displayName,
            modelSizeBytes = resolved?.sizeBytes ?: 0L,
            partialBytes = partBytes,
            hasVoiceprint = rec != null,
            hasBackupVoiceprint = store.hasBackup(),
            enrolledPhraseCount = rec?.phraseCount ?: 0,
            enrollmentProgressCount = if (rec != null) rec.enrollmentProgressCount.coerceIn(2, 20) else 0,
            enrolledAtMs = rec?.enrolledAtMs,
            enrolledMinScore = rec?.enrolledMinScore,
            enrolledMaxScore = rec?.enrolledMaxScore,
            adaptationCount = rec?.adaptationCount ?: 0,
            isDriftLocked = rec?.driftLocked ?: false,
            baselineSimilarity = rec?.baselineSimilarity ?: 1f,
            enabled = enabledFlag,
            threshold = thresholdValue
        )
    }

    fun refreshModelAndVoiceprintState() {
        val resolved = verifier.resolveModel()
        val rec = store.loadVoiceprint()
        val partBytes = if (resolved == null) modelManager.getPartialDownloadBytes() else 0L
        cachedRecord = rec
        _state.update {
            it.copy(
                isModelPresent = resolved != null,
                modelAssetName = resolved?.displayName,
                modelSizeBytes = resolved?.sizeBytes ?: 0L,
                partialBytes = partBytes,
                hasVoiceprint = rec != null,
                hasBackupVoiceprint = store.hasBackup(),
                enrolledPhraseCount = rec?.phraseCount ?: 0,
                enrollmentProgressCount = if (rec != null) rec.enrollmentProgressCount.coerceIn(2, 20) else 0,
                enrolledAtMs = rec?.enrolledAtMs,
                enrolledMinScore = rec?.enrolledMinScore,
                enrolledMaxScore = rec?.enrolledMaxScore,
                adaptationCount = rec?.adaptationCount ?: 0,
                isDriftLocked = rec?.driftLocked ?: false,
                baselineSimilarity = rec?.baselineSimilarity ?: 1f
            )
        }
    }

    fun getPartialModelBytes(): Long = modelManager.getPartialDownloadBytes()

    suspend fun downloadDefaultModel(
        customUrls: List<String>? = null,
        expectedSha256: String? = SpeakerModelManager.DEFAULT_PRIMARY_SHA256,
        approxSizeBytes: Long = SpeakerModelManager.DEFAULT_MODEL_SIZE_BYTES,
        onProgressCallback: ((Float?, Float, Float, Long?) -> Unit)? = null
    ): Result<Long> {
        if (_state.value.isDownloadingModel) {
            return Result.failure(IllegalStateException("Model download already in progress."))
        }
        val startPart = modelManager.getPartialDownloadBytes()
        _state.update {
            it.copy(
                isDownloadingModel = true,
                downloadProgress = if (startPart > 0L && approxSizeBytes > 0L) {
                    (startPart.toFloat() / approxSizeBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f,
                downloadedMb = startPart.toFloat() / (1024f * 1024f),
                totalMb = approxSizeBytes.toFloat() / (1024f * 1024f),
                etaSeconds = null,
                partialBytes = startPart,
                modelActionError = null
            )
        }
        val result = modelManager.downloadDefaultModel(
            customUrls = customUrls,
            expectedSha256 = expectedSha256,
            approxSizeBytes = approxSizeBytes
        ) { progressUpdate ->
            val downloadedMb = progressUpdate.downloadedBytes.toFloat() / (1024f * 1024f)
            val totalMb = if (progressUpdate.totalBytes > 0L) {
                progressUpdate.totalBytes.toFloat() / (1024f * 1024f)
            } else {
                approxSizeBytes.toFloat() / (1024f * 1024f)
            }
            val progress = if (progressUpdate.totalBytes > 0L) {
                (progressUpdate.downloadedBytes.toFloat() / progressUpdate.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
            _state.update {
                it.copy(
                    downloadProgress = progress,
                    downloadedMb = downloadedMb,
                    totalMb = totalMb,
                    etaSeconds = progressUpdate.etaSeconds,
                    partialBytes = progressUpdate.downloadedBytes
                )
            }
            onProgressCallback?.invoke(progress, downloadedMb, totalMb, progressUpdate.etaSeconds)
        }
        result.fold(
            onSuccess = {
                val resolved = verifier.resolveModel()
                _state.update {
                    it.copy(
                        isDownloadingModel = false,
                        downloadProgress = 1f,
                        etaSeconds = 0L,
                        partialBytes = 0L,
                        isModelPresent = resolved != null,
                        modelAssetName = resolved?.displayName,
                        modelSizeBytes = resolved?.sizeBytes ?: it.modelSizeBytes,
                        modelActionError = null
                    )
                }
            },
            onFailure = { err ->
                val partNow = modelManager.getPartialDownloadBytes()
                val isCancelled = err is kotlinx.coroutines.CancellationException
                _state.update {
                    it.copy(
                        isDownloadingModel = false,
                        downloadProgress = if (partNow > 0L && approxSizeBytes > 0L) {
                            (partNow.toFloat() / approxSizeBytes.toFloat()).coerceIn(0f, 1f)
                        } else null,
                        etaSeconds = null,
                        partialBytes = partNow,
                        modelActionError = if (isCancelled) null else (err.message ?: "Failed to download model.")
                    )
                }
            }
        )
        return result
    }

    fun markModelDownloadPaused() {
        val partNow = modelManager.getPartialDownloadBytes()
        val approxTotal = SpeakerModelManager.DEFAULT_MODEL_SIZE_BYTES.toFloat() / (1024f * 1024f)
        _state.update {
            it.copy(
                isDownloadingModel = false,
                etaSeconds = null,
                partialBytes = partNow,
                downloadedMb = partNow.toFloat() / (1024f * 1024f),
                totalMb = if (it.totalMb > 0f) it.totalMb else approxTotal
            )
        }
    }

    suspend fun importModelFromUri(uri: Uri): Result<Long> {
        if (_state.value.isDownloadingModel) {
            return Result.failure(IllegalStateException("Model download already in progress."))
        }
        _state.update {
            it.copy(
                isDownloadingModel = true,
                downloadProgress = null,
                modelActionError = null
            )
        }
        val result = modelManager.importModelFromUri(uri)
        result.fold(
            onSuccess = {
                val resolved = verifier.resolveModel()
                _state.update {
                    it.copy(
                        isDownloadingModel = false,
                        downloadProgress = 1f,
                        isModelPresent = resolved != null,
                        modelAssetName = resolved?.displayName,
                        modelSizeBytes = resolved?.sizeBytes ?: it.modelSizeBytes,
                        modelActionError = null
                    )
                }
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        isDownloadingModel = false,
                        downloadProgress = null,
                        modelActionError = err.message ?: "Failed to import ONNX file."
                    )
                }
            }
        )
        return result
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

    fun isReadyToVerify(): Boolean {
        return cachedRecord != null && _state.value.isModelPresent
    }

    /** Higher security bar required before sensitive Phone Calls or Screen Lock commands. */
    fun sensitiveThreshold(): Float {
        return maxOf(
            thresholdValue + AdaptiveVoiceprintConfig.SENSITIVE_ACTION_THRESHOLD_BONUS,
            AdaptiveVoiceprintConfig.SENSITIVE_ACTION_MIN_THRESHOLD
        ).coerceAtMost(0.88f)
    }

    fun computePhraseEmbedding(samples: FloatArray): Result<FloatArray> {
        return verifier.computeEmbedding(samples)
    }

    fun preloadModel(): Result<Unit> {
        val res = verifier.warmupModel()
        res.fold(
            onSuccess = {
                _state.update { it.copy(modelActionError = null) }
            },
            onFailure = { err ->
                _state.update {
                    it.copy(modelActionError = err.message ?: "Failed to load speaker ONNX model.")
                }
            }
        )
        return res
    }

    fun saveEnrolledEmbeddings(embeddings: List<FloatArray>): Result<VoiceprintRecord> {
        val avg = SpeakerFeatureExtractor.averageEmbeddings(embeddings)
        if (avg.isEmpty()) {
            return Result.failure(IllegalStateException("Could not compute voiceprint from recorded phrases."))
        }
        val scoreRange = SpeakerFeatureExtractor.computeScoreRange(embeddings, avg)
        val resolved = verifier.resolveModel()
        val assetName = resolved?.displayName ?: OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME
        val saved = store.saveVoiceprint(
            embedding = avg,
            phraseCount = embeddings.size,
            modelAssetName = assetName,
            enrolledMinScore = scoreRange?.first,
            enrolledMaxScore = scoreRange?.second
        )
        cachedRecord = saved
        _state.update {
            it.copy(
                hasVoiceprint = true,
                hasBackupVoiceprint = store.hasBackup(),
                enrolledPhraseCount = saved.phraseCount,
                enrollmentProgressCount = saved.enrollmentProgressCount.coerceIn(2, 20),
                enrolledAtMs = saved.enrolledAtMs,
                enrolledMinScore = saved.enrolledMinScore,
                enrolledMaxScore = saved.enrolledMaxScore,
                adaptationCount = 0,
                isDriftLocked = false,
                baselineSimilarity = 1f,
                modelAssetName = assetName,
                modelSizeBytes = resolved?.sizeBytes ?: it.modelSizeBytes,
                isModelPresent = verifier.isModelAvailable()
            )
        }
        return Result.success(saved)
    }

    fun updateEnrollmentProgressCount(progressCount: Int) {
        val clamped = progressCount.coerceIn(2, 20)
        val updated = store.updateEnrollmentProgressCount(clamped) ?: return
        cachedRecord = updated
        _state.update {
            it.copy(enrollmentProgressCount = updated.enrollmentProgressCount.coerceIn(2, 20))
        }
    }

    fun backupCurrentVoiceprint(): Boolean {
        val ok = store.backupCurrentVoiceprint()
        _state.update { it.copy(hasBackupVoiceprint = store.hasBackup()) }
        return ok
    }

    fun restoreBackupVoiceprint(): Result<VoiceprintRecord> {
        val restored = store.restoreBackup()
            ?: return Result.failure(IllegalStateException("No backup voiceprint found."))
        cachedRecord = restored
        _state.update {
            it.copy(
                hasVoiceprint = true,
                hasBackupVoiceprint = store.hasBackup(),
                enrolledPhraseCount = restored.phraseCount,
                enrollmentProgressCount = restored.enrollmentProgressCount.coerceIn(2, 20),
                enrolledAtMs = restored.enrolledAtMs,
                enrolledMinScore = restored.enrolledMinScore,
                enrolledMaxScore = restored.enrolledMaxScore,
                adaptationCount = restored.adaptationCount,
                isDriftLocked = restored.driftLocked,
                baselineSimilarity = restored.baselineSimilarity,
                lastStatusNote = "Restored backup voiceprint"
            )
        }
        return Result.success(restored)
    }

    @Volatile
    var speakingAloneLearningEnabled: Boolean = false

    @Volatile
    var autoEnrollmentIncomplete: Boolean = true

    fun shouldCaptureForAutoEnrollment(): Boolean {
        return speakingAloneLearningEnabled && autoEnrollmentIncomplete && _state.value.isModelPresent
    }

    @Volatile
    var onUncertainVoiceSample: ((embedding: FloatArray, score: Float) -> Unit)? = null

    fun confirmBlendVoiceSample(sampleEmbedding: FloatArray): Result<VoiceprintRecord> {
        val enrolled = cachedRecord
            ?: return Result.failure(IllegalStateException("No enrolled voiceprint found."))
        val normalized = SpeakerFeatureExtractor.l2Normalize(sampleEmbedding)
        if (normalized.size != enrolled.learnedEmbedding.size) {
            return Result.failure(IllegalStateException("Voice sample dimensions do not match."))
        }
        val blended = SpeakerFeatureExtractor.l2Normalize(
            FloatArray(enrolled.learnedEmbedding.size) { i ->
                enrolled.learnedEmbedding[i] * 0.85f + normalized[i] * 0.15f
            }
        )
        val persisted = store.updateLearnedEmbedding(
            newLearnedEmbedding = blended,
            adaptationCount = enrolled.adaptationCount + 1,
            driftLocked = false
        ) ?: return Result.failure(IllegalStateException("Failed to persist blended voiceprint."))
        cachedRecord = persisted
        _state.update {
            it.copy(
                adaptationCount = persisted.adaptationCount,
                isDriftLocked = persisted.driftLocked,
                baselineSimilarity = persisted.baselineSimilarity,
                lastStatusNote = "Confirmed owner sample blended (#${persisted.adaptationCount})"
            )
        }
        return Result.success(persisted)
    }

    fun resetLearnedVoiceprint(): Result<VoiceprintRecord> {
        val reset = store.resetToOriginalVoiceprint()
            ?: return Result.failure(IllegalStateException("No enrolled voiceprint to reset."))
        cachedRecord = reset
        _state.update {
            it.copy(
                hasVoiceprint = true,
                enrolledPhraseCount = reset.phraseCount,
                enrolledAtMs = reset.enrolledAtMs,
                adaptationCount = 0,
                isDriftLocked = false,
                baselineSimilarity = 1f,
                lastStatusNote = "Reset to original voiceprint"
            )
        }
        return Result.success(reset)
    }

    fun deleteModel() {
        verifier.deleteLocalModels()
        refreshModelAndVoiceprintState()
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
                enrolledMinScore = null,
                enrolledMaxScore = null,
                adaptationCount = 0,
                isDriftLocked = false,
                baselineSimilarity = 1f,
                enabled = false,
                lastSimilarityScore = null,
                lastAccepted = null,
                lastCheckedAtMs = null,
                lastStatusNote = null
            )
        }
    }

    fun evaluatePcm16(pcmBytes: ByteArray): Boolean {
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcmBytes)
        return evaluateSamples(floats)
    }

    fun evaluateSamples(samples: FloatArray): Boolean {
        return evaluateWithOutcome(samples).accepted
    }

    /**
     * Full speaker verification pipeline with VAD silence filtering & optional
     * conservative online voiceprint adaptation:
     * - Silence / ambient noise returns [SpeakerEvalStatus.SILENCE_NO_SPEECH] WITHOUT
     *   calling ONNX and WITHOUT triggering false stranger rejections.
     * - Real speech is compared against `learnedEmbedding`.
     * - If accepted with score >= 0.65f during single-speaker clean audio while Jarvis
     *   isn't speaking, blends 5% into `learnedEmbedding` (preserving `originalEmbedding`).
     */
    fun evaluateWithOutcome(
        samples: FloatArray,
        thresholdOverride: Float? = null,
        allowAdaptiveLearning: Boolean = true,
        isAssistantSpeaking: Boolean = false
    ): SpeakerEvalResult {
        val enrolled = cachedRecord ?: return SpeakerEvalResult(
            status = SpeakerEvalStatus.ERROR,
            errorMessage = "No voiceprint enrolled."
        )
        val effThreshold = (thresholdOverride ?: thresholdValue).coerceIn(0.30f, 0.90f)

        // 1. Voice Activity Detection gate: skip silence / fan / clicks completely
        val vad = SpeakerFeatureExtractor.analyzeVoiceActivity(samples)
        if (!vad.hasClearSpeech) {
            return SpeakerEvalResult(
                status = SpeakerEvalStatus.SILENCE_NO_SPEECH,
                threshold = effThreshold
            )
        }

        val trimmed = SpeakerFeatureExtractor.trimSilence(samples, 0.004f)
        val candidate = if (trimmed.size >= SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 2) trimmed else samples
        val embResult = verifier.computeEmbedding(candidate)
        val embedding = embResult.getOrElse { err ->
            _state.update {
                it.copy(
                    lastAccepted = false,
                    lastCheckedAtMs = System.currentTimeMillis(),
                    lastStatusNote = err.message ?: "Speaker verification skipped"
                )
            }
            return SpeakerEvalResult(
                status = SpeakerEvalStatus.ERROR,
                threshold = effThreshold,
                errorMessage = err.message ?: "Speaker verification error"
            )
        }

        val score = SpeakerFeatureExtractor.cosineSimilarity(embedding, enrolled.learnedEmbedding)
        val accepted = score >= effThreshold

        // 2. Conservative online adaptive learning gated by "Speaking Alone" mode
        var adaptationApplied = false
        var updatedRec = enrolled
        if (speakingAloneLearningEnabled &&
            !isAssistantSpeaking &&
            !enrolled.driftLocked &&
            vad.activeDurationMs >= AdaptiveVoiceprintConfig.MIN_LEARNING_SPEECH_MS
        ) {
            if (accepted && com.example.voice.SpeakingAlonePolicy.shouldLearnSilently(true, score)) {
                val isSingleVoice = checkSingleSpeakerConsistency(candidate)
                when (
                    val step = AdaptiveVoiceprintEngine.evaluateAdaptation(
                        originalEmbedding = enrolled.originalEmbedding,
                        currentLearnedEmbedding = enrolled.learnedEmbedding,
                        sampleEmbedding = embedding,
                        scoreAgainstLearned = score,
                        currentAdaptationCount = enrolled.adaptationCount,
                        alreadyDriftLocked = enrolled.driftLocked,
                        activeSpeechMs = vad.activeDurationMs,
                        isAssistantSpeaking = isAssistantSpeaking,
                        isSingleCleanVoice = isSingleVoice
                    )
                ) {
                    is AdaptiveVoiceprintEngine.AdaptStepResult.Updated -> {
                        val persisted = store.updateLearnedEmbedding(
                            newLearnedEmbedding = step.newLearnedEmbedding,
                            adaptationCount = step.newAdaptationCount,
                            driftLocked = false
                        )
                        if (persisted != null) {
                            cachedRecord = persisted
                            updatedRec = persisted
                            adaptationApplied = true
                        }
                    }
                    is AdaptiveVoiceprintEngine.AdaptStepResult.DriftLocked -> {
                        val locked = store.markDriftLocked(true)
                        if (locked != null) {
                            cachedRecord = locked
                            updatedRec = locked
                        }
                    }
                    is AdaptiveVoiceprintEngine.AdaptStepResult.Skipped -> Unit
                }
            } else if (score in com.example.voice.SpeakingAlonePolicy.UNCERTAIN_LOW_SCORE..<com.example.voice.SpeakingAlonePolicy.CLEAN_LEARN_MIN_SCORE) {
                onUncertainVoiceSample?.invoke(embedding.copyOf(), score)
            }
        }

        _state.update {
            it.copy(
                lastSimilarityScore = score,
                lastAccepted = accepted,
                lastCheckedAtMs = System.currentTimeMillis(),
                adaptationCount = updatedRec.adaptationCount,
                isDriftLocked = updatedRec.driftLocked,
                baselineSimilarity = updatedRec.baselineSimilarity,
                lastStatusNote = when {
                    accepted && adaptationApplied ->
                        String.format(Locale.US, "Matched (%.2f) • Adapted #%d", score, updatedRec.adaptationCount)
                    accepted ->
                        String.format(Locale.US, "Matched (%.2f)", score)
                    else ->
                        String.format(Locale.US, "Rejected (%.2f < %.2f)", score, effThreshold)
                }
            )
        }

        return SpeakerEvalResult(
            status = if (accepted) SpeakerEvalStatus.MATCHED else SpeakerEvalStatus.REJECTED_STRANGER,
            score = score,
            threshold = effThreshold,
            adaptationApplied = adaptationApplied
        )
    }

    /**
     * Checks that a longer speech utterance looks like one consistent speaker rather than
     * two overlapping voices before updating the learned voiceprint.
     */
    private fun checkSingleSpeakerConsistency(candidateSamples: FloatArray): Boolean {
        val twoSeconds = SpeakerFeatureExtractor.SAMPLE_RATE_HZ * 2
        if (candidateSamples.size < twoSeconds) return true
        val mid = candidateSamples.size / 2
        val firstHalf = candidateSamples.copyOfRange(0, mid)
        val secondHalf = candidateSamples.copyOfRange(mid, candidateSamples.size)
        if (!SpeakerFeatureExtractor.analyzeVoiceActivity(firstHalf, minActiveMs = 160L).hasClearSpeech ||
            !SpeakerFeatureExtractor.analyzeVoiceActivity(secondHalf, minActiveMs = 160L).hasClearSpeech
        ) {
            return true
        }
        val emb1 = verifier.computeEmbedding(firstHalf).getOrNull() ?: return true
        val emb2 = verifier.computeEmbedding(secondHalf).getOrNull() ?: return true
        val consistency = SpeakerFeatureExtractor.cosineSimilarity(emb1, emb2)
        return consistency >= AdaptiveVoiceprintConfig.MIN_SPLIT_HALF_CONSISTENCY
    }

    /**
     * Evaluates a captured conversational utterance for automatic 0/20 enrollment progression
     * when "Speaking Alone" is enabled. Unlike [evaluateWithOutcome], this works from 0/20
     * with NO saved voiceprint yet and reports the exact reason when a sentence cannot count.
     */
    fun evaluateTurnForAutoEnrollment(
        source: String,
        samples: FloatArray,
        acceptedSessionEmbeddings: List<FloatArray>,
        sentenceLengthMode: com.example.voice.EnrollmentSentenceLengthMode =
            com.example.voice.EnrollmentSentenceLengthMode.DEFAULT
    ): com.example.voice.AutoEnrollmentEvalOutcome {
        val sampleRate = SpeakerFeatureExtractor.SAMPLE_RATE_HZ
        val durationMs = if (sampleRate > 0) (samples.size * 1000L) / sampleRate else 0L
        if (acceptedSessionEmbeddings.size >= com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET) {
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = com.example.voice.AutoEnrollmentRejectionReason.ALREADY_COMPLETE,
                metrics = com.example.voice.AutoEnrollmentMetrics(source = source, durationMs = durationMs)
            )
        }
        if (!verifier.isModelAvailable()) {
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = com.example.voice.AutoEnrollmentRejectionReason.MODEL_MISSING,
                metrics = com.example.voice.AutoEnrollmentMetrics(source = source, durationMs = durationMs)
            )
        }
        val vad = SpeakerFeatureExtractor.analyzeVoiceActivity(
            samples = samples,
            frameRmsThreshold = com.example.voice.ConversationalEnrollmentPolicy.MIN_MEAN_ACTIVE_RMS,
            minActiveMs = com.example.voice.ConversationalEnrollmentPolicy.MIN_ACTIVE_SPEECH_MS,
            minPeakRms = com.example.voice.ConversationalEnrollmentPolicy.MIN_PEAK_RMS
        )
        val baseMetrics = com.example.voice.AutoEnrollmentMetrics(
            source = source,
            durationMs = durationMs,
            activeSpeechMs = vad.activeDurationMs,
            peakRms = vad.peakRms,
            meanActiveRms = vad.meanActiveRms
        )
        val qualityRejection = com.example.voice.ConversationalEnrollmentPolicy.checkQualityGate(
            durationMs = durationMs,
            activeSpeechMs = vad.activeDurationMs,
            peakRms = vad.peakRms,
            meanActiveRms = vad.meanActiveRms,
            hasClearSpeech = vad.hasClearSpeech
        )
        if (qualityRejection != null) {
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = qualityRejection,
                metrics = baseMetrics
            )
        }
        // Apply user-selected Sentence Length mode window (v2.33)
        val lengthRejection = sentenceLengthMode.validateDurationMs(vad.activeDurationMs)
        if (lengthRejection != null) {
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = lengthRejection,
                metrics = baseMetrics
            )
        }

        val trimmed = SpeakerFeatureExtractor.trimSilence(samples, 0.004f)
        val candidate = if (trimmed.size >= sampleRate / 2) trimmed else samples
        if (!checkSingleSpeakerConsistency(candidate)) {
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = com.example.voice.AutoEnrollmentRejectionReason.MULTI_SPEAKER_NOISE,
                metrics = baseMetrics
            )
        }

        val embedding = verifier.computeEmbedding(candidate).getOrElse { err ->
            return com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                reason = com.example.voice.AutoEnrollmentRejectionReason.EMBEDDING_ERROR,
                metrics = baseMetrics.copy(errorDetail = err.message ?: "embedding failed")
            )
        }
        val forceTickForShort = sentenceLengthMode.requiresConfirmationTick(vad.activeDurationMs)

        // v2.31/v2.32/v2.33: When an initial voiceprint exists, match Speaking Alone turns against it.
        // Short sentences (or uncertain / other-voice utterances) hold for one-tap confirmation.
        val existingPrint = cachedRecord
        if (existingPrint != null) {
            val similarityToOwner = SpeakerFeatureExtractor.cosineSimilarity(
                embedding,
                existingPrint.originalEmbedding
            )
            val requiredMatch = thresholdValue.coerceIn(0.45f, 0.72f)
            return if (similarityToOwner >= requiredMatch && !forceTickForShort) {
                com.example.voice.AutoEnrollmentEvalOutcome.Accepted(
                    embedding = embedding,
                    metrics = baseMetrics.copy(similarityScore = similarityToOwner)
                )
            } else {
                com.example.voice.AutoEnrollmentEvalOutcome.NeedsConfirmation(
                    embedding = embedding,
                    reason = com.example.voice.AutoEnrollmentRejectionReason.OTHER_VOICE,
                    metrics = baseMetrics.copy(similarityScore = similarityToOwner)
                )
            }
        }

        return when (
            val gate = EnrollmentConsistencyGate.evaluatePhrase(
                candidate = embedding,
                acceptedEmbeddings = acceptedSessionEmbeddings
            )
        ) {
            is EnrollmentConsistencyResult.Accepted ->
                if (forceTickForShort) {
                    com.example.voice.AutoEnrollmentEvalOutcome.NeedsConfirmation(
                        embedding = embedding,
                        reason = com.example.voice.AutoEnrollmentRejectionReason.OTHER_VOICE,
                        metrics = baseMetrics.copy(similarityScore = gate.similarityToSession)
                    )
                } else {
                    com.example.voice.AutoEnrollmentEvalOutcome.Accepted(
                        embedding = embedding,
                        metrics = baseMetrics.copy(similarityScore = gate.similarityToSession)
                    )
                }
            is EnrollmentConsistencyResult.RejectedOtherVoice ->
                com.example.voice.AutoEnrollmentEvalOutcome.NeedsConfirmation(
                    embedding = embedding,
                    reason = com.example.voice.AutoEnrollmentRejectionReason.OTHER_VOICE,
                    metrics = baseMetrics.copy(similarityScore = gate.similarityToSession)
                )
            EnrollmentConsistencyResult.RejectedInvalidEmbedding ->
                com.example.voice.AutoEnrollmentEvalOutcome.Rejected(
                    reason = com.example.voice.AutoEnrollmentRejectionReason.EMBEDDING_ERROR,
                    metrics = baseMetrics.copy(errorDetail = "invalid embedding")
                )
        }
    }

    /**
     * Legacy compatibility helper used by VoiceEnrollment quick test.
     */
    fun evaluateDetailed(samples: FloatArray, thresholdOverride: Float? = null): Result<Pair<Float, Boolean>> {
        val res = evaluateWithOutcome(
            samples = samples,
            thresholdOverride = thresholdOverride,
            allowAdaptiveLearning = false
        )
        return when (res.status) {
            SpeakerEvalStatus.MATCHED,
            SpeakerEvalStatus.REJECTED_STRANGER -> Result.success((res.score ?: 0f) to res.accepted)
            SpeakerEvalStatus.SILENCE_NO_SPEECH -> Result.failure(NoClearSpeechException())
            SpeakerEvalStatus.ERROR -> Result.failure(IllegalStateException(res.errorMessage ?: "Speaker verification error"))
        }
    }

    fun release() {
        verifier.release()
    }
}

class NoClearSpeechException : Exception("No clear speech detected.")
