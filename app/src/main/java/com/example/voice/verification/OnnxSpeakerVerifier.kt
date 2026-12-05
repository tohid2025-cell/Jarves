package com.example.voice.verification

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.nio.FloatBuffer

/**
 * Runs on-device speaker-embedding inference via ONNX Runtime Mobile (com.microsoft.onnxruntime).
 * No audio ever leaves the device.
 *
 * Looks for the ONNX model in app/src/main/assets/, defaulting to "speaker_embedding.onnx"
 * and falling back to common ECAPA-TDNN / WeSpeaker / 3D-Speaker ONNX filenames.
 */
class OnnxSpeakerVerifier(context: Context) {

    private val appContext = context.applicationContext
    private val sessionLock = Any()

    @Volatile
    private var cachedSession: OrtSession? = null
    @Volatile
    private var cachedAssetName: String? = null
    @Volatile
    private var cachedEnvironment: OrtEnvironment? = null

    fun findModelAssetName(): String? {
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

    fun isModelAvailable(): Boolean = findModelAssetName() != null

    fun computeEmbedding(samples: FloatArray): Result<FloatArray> {
        if (samples.size < SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 3) {
            return Result.failure(IllegalArgumentException("Speech segment too short for speaker verification."))
        }
        return runCatching {
            val env = cachedEnvironment ?: OrtEnvironment.getEnvironment().also {
                cachedEnvironment = it
            }
            val session = getOrCreateSession(env)
            val inputEntry = session.inputInfo.entries.firstOrNull()
                ?: error("ONNX model has no inputs.")
            val inputName = inputEntry.key
            val tensorInfo = inputEntry.value.info as? TensorInfo
            val shape = tensorInfo?.shape ?: longArrayOf(1L, -1L, 80L)

            val inputTensor = buildInputTensor(env, samples, shape)
            try {
                session.run(mapOf(inputName to inputTensor)).use { outputs ->
                    val outputValue = outputs[0]?.value
                        ?: error("ONNX model produced an empty output.")
                    val rawVector = extractFloatVector(outputValue)
                    if (rawVector.isEmpty()) {
                        error("ONNX speaker embedding vector is empty.")
                    }
                    SpeakerFeatureExtractor.l2Normalize(rawVector)
                }
            } finally {
                inputTensor.close()
            }
        }
    }

    private fun getOrCreateSession(env: OrtEnvironment): OrtSession {
        synchronized(sessionLock) {
            val existing = cachedSession
            if (existing != null) return existing

            val assetName = findModelAssetName()
                ?: error("Speaker ONNX model not found in app/src/main/assets/$CANONICAL_MODEL_FILENAME")

            val modelsDir = File(appContext.filesDir, "speaker_models").apply { mkdirs() }
            val safeFileName = assetName.substringAfterLast('/')
            val localFile = File(modelsDir, safeFileName)
            val assetBytesCount = try {
                appContext.assets.openFd(assetName).use { it.length }
            } catch (_: Exception) {
                -1L
            }
            if (!localFile.exists() || (assetBytesCount > 0L && localFile.length() != assetBytesCount)) {
                appContext.assets.open(assetName).use { input ->
                    localFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }

            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val created = env.createSession(localFile.absolutePath, options)
            cachedAssetName = assetName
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

    fun release() {
        synchronized(sessionLock) {
            try {
                cachedSession?.close()
            } catch (_: Exception) {
            }
            cachedSession = null
            cachedAssetName = null
        }
    }

    companion object {
        const val CANONICAL_MODEL_FILENAME = "speaker_embedding.onnx"
        private val PREFERRED_ASSET_NAMES = listOf(
            "speaker_embedding.onnx",
            "ecapa_tdnn.onnx",
            "wespeaker_en_voxceleb_ECAPA512.onnx",
            "wespeaker_en_voxceleb_ECAPA1024_LM.onnx",
            "voxceleb_ECAPA512.onnx",
            "3dspeaker_speech_eres2net_base_sv_zh-cn_3dspeaker_16k.onnx"
        )
    }
}
