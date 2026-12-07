package com.example.voice.verification

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
    val enrolledPhraseCount: Int = 0,
    val enrolledAtMs: Long? = null,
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
        const val DEFAULT_SIMILARITY_THRESHOLD = 0.54f
    }
}

/**
 * Coordinates on-device speaker verification across Enrollment, Settings,
 * LiveVoiceController, and VoiceController.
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
    private var thresholdValue: Float = SpeakerVerificationSnapshot.DEFAULT_SIMILARITY_THRESHOLD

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
            enrolledPhraseCount = rec?.phraseCount ?: 0,
            enrolledAtMs = rec?.enrolledAtMs,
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
                enrolledPhraseCount = rec?.phraseCount ?: 0,
                enrolledAtMs = rec?.enrolledAtMs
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
        val resolved = verifier.resolveModel()
        val assetName = resolved?.displayName ?: OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME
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
                modelSizeBytes = resolved?.sizeBytes ?: it.modelSizeBytes,
                isModelPresent = verifier.isModelAvailable()
            )
        }
        return Result.success(saved)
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
                enabled = false,
                lastSimilarityScore = null,
                lastAccepted = null,
                lastCheckedAtMs = null,
                lastStatusNote = null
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
        val outcome = evaluateDetailed(samples)
        return outcome.getOrNull()?.second == true
    }

    /**
     * Computes (cosineSimilarity, isAccepted) and updates the Settings/Enrollment debug status.
     */
    fun evaluateDetailed(samples: FloatArray): Result<Pair<Float, Boolean>> {
        val enrolled = cachedRecord ?: return Result.failure(IllegalStateException("No voiceprint enrolled."))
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
            return Result.failure(err)
        }
        val score = SpeakerFeatureExtractor.cosineSimilarity(embedding, enrolled.embedding)
        val accepted = score >= thresholdValue
        _state.update {
            it.copy(
                lastSimilarityScore = score,
                lastAccepted = accepted,
                lastCheckedAtMs = System.currentTimeMillis(),
                lastStatusNote = if (accepted) "Matched" else "Rejected (${String.format("%.2f", score)} < ${String.format("%.2f", thresholdValue)})"
            )
        }
        return Result.success(score to accepted)
    }

    fun release() {
        verifier.release()
    }
}
