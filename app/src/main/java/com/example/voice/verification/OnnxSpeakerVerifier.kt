package com.example.voice.verification

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.nio.FloatBuffer

data class ResolvedSpeakerModel(
    val displayName: String,
    val localFile: File?,
    val assetName: String?,
    val sizeBytes: Long
)

/**
 * Runs on-device speaker-embedding inference via ONNX Runtime Mobile (com.microsoft.onnxruntime).
 * No audio ever leaves the device.
 *
 * Looks for the ONNX model in TWO places:
 * 1) Persistent internal storage (`filesDir/speaker_models/speaker_embedding.onnx`) — populated by
 *    in-app download or file import; protected from Clear Cache and persisted across app updates.
 * 2) Optional bundled asset in `app/src/main/assets/`.
 */
class OnnxSpeakerVerifier(context: Context) {

    private val appContext = context.applicationContext
    private val sessionLock = Any()

    @Volatile
    private var cachedSession: OrtSession? = null
    @Volatile
    private var cachedModelPath: String? = null
    @Volatile
    private var cachedEnvironment: OrtEnvironment? = null

    fun modelsDirectory(): File {
        return File(appContext.filesDir, MODELS_DIR_NAME).apply { mkdirs() }
    }

    fun canonicalLocalModelFile(): File {
        return File(modelsDirectory(), CANONICAL_MODEL_FILENAME)
    }

    fun resolveModel(): ResolvedSpeakerModel? {
        // 1. Check persistent app-internal filesDir/speaker_models first (survives Clear Cache)
        val dir = modelsDirectory()
        val localFiles = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".onnx", ignoreCase = true) && it.length() >= MIN_VALID_MODEL_BYTES }
            .orEmpty()
        if (localFiles.isNotEmpty()) {
            val chosen = PREFERRED_ASSET_NAMES
                .firstNotNullOfOrNull { preferred -> localFiles.firstOrNull { it.name.equals(preferred, ignoreCase = true) } }
                ?: localFiles.maxByOrNull { it.lastModified() }
            if (chosen != null) {
                return ResolvedSpeakerModel(
                    displayName = chosen.name,
                    localFile = chosen,
                    assetName = null,
                    sizeBytes = chosen.length()
                )
            }
        }

        // 2. Fallback to bundled asset if present in APK
        val assetName = findBundledAssetName() ?: return null
        val assetBytes = try {
            appContext.assets.openFd(assetName).use { it.length }
        } catch (_: Exception) {
            0L
        }
        return ResolvedSpeakerModel(
            displayName = assetName.substringAfterLast('/'),
            localFile = null,
            assetName = assetName,
            sizeBytes = assetBytes
        )
    }

    private fun findBundledAssetName(): String? {
        return try {
            val rootFiles = appContext.assets.list("")?.toList().orEmpty()
            val preferredMatch = PREFERRED_ASSET_NAMES.firstOrNull { it in rootFiles }
            if (preferredMatch != null) return preferredMatch

            val anyRootOnnx = rootFiles.firstOrNull { it.endsWith(".onnx", ignoreCase = true) }
            if (anyRootOnnx != null) return anyRootOnnx

            val modelsDirFiles = appContext.assets.list("models")?.toList().orEmpty()
            val nestedOnnx = modelsDirFiles.firstOrNull { it.endsWith(".onnx", ignoreCase = true) }
            if (nestedOnnx != null) "models/$nestedOnnx" else null
        } catch (_: Exception) {
            null
        }
    }

    fun findModelAssetName(): String? = resolveModel()?.displayName

    fun isModelAvailable(): Boolean = resolveModel() != null

    fun validateModelFile(file: File): Result<Unit> {
        if (!file.exists() || file.length() < MIN_VALID_MODEL_BYTES) {
            return Result.failure(
                IllegalArgumentException("Model file is incomplete or too small (${file.length()} bytes).")
            )
        }
        return try {
            val env = cachedEnvironment ?: OrtEnvironment.getEnvironment().also {
                cachedEnvironment = it
            }
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }
            env.createSession(file.absolutePath, options).use { session ->
                if (session.inputInfo.isEmpty() || session.outputInfo.isEmpty()) {
                    error("ONNX model is missing required input or output tensors.")
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    "ONNX validation failed: ${t.message ?: t.javaClass.simpleName}",
                    t
                )
            )
        }
    }

    fun warmupModel(): Result<Unit> {
        return try {
            val env = cachedEnvironment ?: OrtEnvironment.getEnvironment().also {
                cachedEnvironment = it
            }
            getOrCreateSession(env)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message ?: "Failed to load speaker ONNX model (${t.javaClass.simpleName}).",
                    t
                )
            )
        }
    }

    fun deleteLocalModels(): Boolean {
        resetSession()
        val files = modelsDirectory().listFiles().orEmpty()
        var deleted = false
        for (f in files) {
            if (f.isFile && f.delete()) {
                deleted = true
            }
        }
        return deleted
    }

    fun computeEmbedding(samples: FloatArray): Result<FloatArray> {
        val minRequired = SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 4 // 0.25s minimum
        if (samples.size < minRequired) {
            return Result.failure(IllegalArgumentException("Speech segment too short (${samples.size} samples)."))
        }
        val targetMinSamples = SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 2 // 0.50s optimal window
        val preparedSamples = if (samples.size < targetMinSamples) {
            FloatArray(targetMinSamples).also { padded ->
                System.arraycopy(samples, 0, padded, 0, samples.size)
            }
        } else {
            samples
        }
        return try {
            val env = cachedEnvironment ?: OrtEnvironment.getEnvironment().also {
                cachedEnvironment = it
            }
            val session = getOrCreateSession(env)
            val inputEntry = session.inputInfo.entries.firstOrNull()
                ?: error("ONNX model has no inputs.")
            val inputName = inputEntry.key
            val tensorInfo = inputEntry.value.info as? TensorInfo
            val shape = tensorInfo?.shape ?: longArrayOf(1L, -1L, 80L)

            val inputTensor = buildInputTensor(env, preparedSamples, shape)
            try {
                session.run(mapOf(inputName to inputTensor)).use { outputs ->
                    val outputValue = outputs[0]?.value
                        ?: error("ONNX model produced an empty output.")
                    val rawVector = extractFloatVector(outputValue)
                    if (rawVector.isEmpty()) {
                        error("ONNX speaker embedding vector is empty.")
                    }
                    Result.success(SpeakerFeatureExtractor.l2Normalize(rawVector))
                }
            } finally {
                inputTensor.close()
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun getOrCreateSession(env: OrtEnvironment): OrtSession {
        synchronized(sessionLock) {
            val resolved = resolveModel()
                ?: error("Speaker ONNX model not downloaded or bundled yet.")

            val targetFile = if (resolved.localFile != null) {
                resolved.localFile
            } else {
                val assetName = resolved.assetName!!
                val localFile = File(modelsDirectory(), resolved.displayName)
                if (!localFile.exists() || (resolved.sizeBytes > 0L && localFile.length() != resolved.sizeBytes)) {
                    appContext.assets.open(assetName).use { input ->
                        localFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                localFile
            }

            val existing = cachedSession
            if (existing != null && cachedModelPath == targetFile.absolutePath) {
                return existing
            }
            try {
                existing?.close()
            } catch (_: Exception) {
            }

            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }
            val created = try {
                env.createSession(targetFile.absolutePath, options)
            } catch (t: Throwable) {
                throw IllegalStateException(
                    "Model load failed (${targetFile.name}, ${targetFile.length() / 1024} KB): ${t.message ?: t.javaClass.simpleName}",
                    t
                )
            }
            cachedModelPath = targetFile.absolutePath
            cachedSession = created
            return created
        }
    }

    private fun buildInputTensor(
        env: OrtEnvironment,
        samples: FloatArray,
        expectedShape: LongArray
    ): OnnxTensor {
        // Raw 1D/2D waveform model: [1, numSamples]
        if (expectedShape.size == 2) {
            val buffer = FloatBuffer.wrap(samples)
            return OnnxTensor.createTensor(env, buffer, longArrayOf(1L, samples.size.toLong()))
        }

        // Standard 3D spectral feature model: [1, numFrames, 80] or [1, 80, numFrames]
        val channelFirst = expectedShape.size >= 3 &&
            expectedShape[1] > 0L &&
            (expectedShape[2] <= 0L || expectedShape[2] != expectedShape[1])
        val nMels = when {
            channelFirst && expectedShape[1] in 20L..128L -> expectedShape[1].toInt()
            expectedShape.size >= 3 && expectedShape[2] in 20L..128L -> expectedShape[2].toInt()
            else -> SpeakerFeatureExtractor.NUM_MEL_BINS
        }

        val fbank = SpeakerFeatureExtractor.computeLogMelFbank80(
            samples = samples,
            numMelBins = nMels,
            applyCmvn = true
        )
        if (fbank.isEmpty()) {
            error("Unable to extract acoustic features from speech segment.")
        }
        val numFrames = fbank.size

        return if (channelFirst) {
            val flat = FloatArray(nMels * numFrames)
            for (m in 0 until nMels) {
                val rowBase = m * numFrames
                for (t in 0 until numFrames) {
                    flat[rowBase + t] = fbank[t][m]
                }
            }
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(flat),
                longArrayOf(1L, nMels.toLong(), numFrames.toLong())
            )
        } else {
            val flat = FloatArray(numFrames * nMels)
            for (t in 0 until numFrames) {
                System.arraycopy(fbank[t], 0, flat, t * nMels, nMels)
            }
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(flat),
                longArrayOf(1L, numFrames.toLong(), nMels.toLong())
            )
        }
    }

    private fun extractFloatVector(outputValue: Any): FloatArray {
        return when (outputValue) {
            is FloatArray -> outputValue
            is Array<*> -> {
                val first = outputValue.firstOrNull() ?: return FloatArray(0)
                when (first) {
                    is FloatArray -> first
                    is Array<*> -> extractFloatVector(first)
                    else -> FloatArray(0)
                }
            }
            else -> FloatArray(0)
        }
    }

    fun resetSession() {
        synchronized(sessionLock) {
            try {
                cachedSession?.close()
            } catch (_: Exception) {
            }
            cachedSession = null
            cachedModelPath = null
        }
    }

    fun release() {
        resetSession()
    }

    companion object {
        const val CANONICAL_MODEL_FILENAME = "speaker_embedding.onnx"
        const val MODELS_DIR_NAME = "speaker_models"
        const val MIN_VALID_MODEL_BYTES = 512L * 1024L // 512 KB sanity floor
        private val PREFERRED_ASSET_NAMES = listOf(
            "speaker_embedding.onnx",
            "voxceleb_ECAPA512_LM.onnx",
            "voxceleb_ECAPA512.onnx",
            "ecapa_tdnn.onnx",
            "wespeaker_en_voxceleb_ECAPA512.onnx",
            "wespeaker_en_voxceleb_ECAPA1024_LM.onnx",
            "3dspeaker_speech_eres2net_base_sv_zh-cn_3dspeaker_16k.onnx"
        )
    }
}
