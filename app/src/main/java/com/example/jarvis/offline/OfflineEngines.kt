package com.example.jarvis.offline

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.StatFs
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import java.io.File
import java.util.Locale

/**
 * Replaceable on-device ASR contract (default slot: Sarvam Edge BN + EN).
 */
interface OfflineAsrEngine {
    val isLoaded: Boolean
    fun load(modelFile: File)
    fun transcribe(pcm16Mono: ShortArray, sampleRateHz: Int, languageCode: String): String
    fun release()
}

/**
 * Replaceable on-device LLM contract (default slot: Gemma 3 1B INT4 via MediaPipe LlmInference).
 */
interface OfflineLlmEngine {
    val isLoaded: Boolean
    fun load(modelFile: File)
    fun generateReply(systemPrompt: String, userText: String): String
    fun release()
}

/**
 * Replaceable on-device TTS contract (default slot: Sarvam Edge BN + EN).
 */
interface OfflineTtsEngine {
    val isLoaded: Boolean
    val sampleRateHz: Int
    fun load(modelFile: File)
    fun synthesizePcm16(text: String, languageCode: String): ShortArray
    fun release()
}

/**
 * Result of checking whether all 3 required offline model files exist in app-private storage.
 */
data class OfflineMissingComponentResult(
    val missingType: OfflineComponentType,
    val messageResId: Int
)

/**
 * Manages model files exclusively inside `context.filesDir/offline_models/`.
 * Never writes to or scans the user's music folder.
 */
class OfflineModelFileStore(private val context: Context) {

    fun modelsDir(): File {
        val dir = File(context.filesDir, OfflineModelConfig.MODELS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun modelFile(type: OfflineComponentType): File {
        val spec = OfflineModelConfig.specFor(type)
        return File(modelsDir(), spec.fileName)
    }

    fun partialFile(type: OfflineComponentType): File {
        val spec = OfflineModelConfig.specFor(type)
        return File(modelsDir(), "${spec.fileName}.part")
    }

    fun isInstalled(type: OfflineComponentType): Boolean {
        val f = modelFile(type)
        return f.exists() && f.isFile && f.length() > 0L
    }

    fun availableFreeBytes(): Long {
        return try {
            val stat = StatFs(modelsDir().absolutePath)
            stat.availableBytes.coerceAtLeast(0L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun findFirstMissingComponent(): OfflineMissingComponentResult? {
        for (type in listOf(OfflineComponentType.ASR, OfflineComponentType.LLM, OfflineComponentType.TTS)) {
            if (!isInstalled(type)) {
                return OfflineMissingComponentResult(
                    missingType = type,
                    messageResId = OfflineModelConfig.missingStringResFor(type)
                )
            }
        }
        return null
    }

    fun deleteModel(type: OfflineComponentType): Boolean {
        var deleted = false
        val mainFile = modelFile(type)
        val partFile = partialFile(type)
        if (mainFile.exists()) {
            deleted = mainFile.delete() || deleted
        }
        if (partFile.exists()) {
            deleted = partFile.delete() || deleted
        }
        return deleted
    }

    fun snapshotStatuses(
        activeDownloads: Map<OfflineComponentType, OfflineModelRuntimeState> = emptyMap()
    ): Map<OfflineComponentType, OfflineModelRuntimeState> {
        return OfflineComponentType.entries.associateWith { type ->
            val active = activeDownloads[type]
            if (active != null && (active.status == OfflineModelStatus.DOWNLOADING || active.status == OfflineModelStatus.FAILED)) {
                active
            } else {
                val f = modelFile(type)
                if (f.exists() && f.isFile && f.length() > 0L) {
                    OfflineModelRuntimeState(
                        type = type,
                        status = OfflineModelStatus.INSTALLED,
                        downloadedBytes = f.length(),
                        totalBytes = f.length(),
                        localFileSizeBytes = f.length()
                    )
                } else {
                    val part = partialFile(type)
                    OfflineModelRuntimeState(
                        type = type,
                        status = OfflineModelStatus.NOT_INSTALLED,
                        downloadedBytes = if (part.exists()) part.length() else 0L,
                        totalBytes = OfflineModelConfig.specFor(type).approxSizeBytes,
                        localFileSizeBytes = 0L
                    )
                }
            }
        }
    }

    /**
     * Imports a user-selected model file via SAF into app-private storage.
     * Validates SHA-256 when [expectedSha256] is provided; deletes the copied file on mismatch.
     */
    fun importFromUri(
        type: OfflineComponentType,
        uri: Uri,
        expectedSha256: String = ""
    ): Result<File> {
        val part = partialFile(type)
        val target = modelFile(type)
        return try {
            val resolver = context.contentResolver
            resolver.openInputStream(uri)?.use { input ->
                part.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: return Result.failure(IllegalStateException("Unable to open selected file"))

            if (part.length() <= 0L) {
                part.delete()
                return Result.failure(IllegalStateException("Selected file is empty"))
            }

            val actualSha = OfflineModelConfig.computeSha256(part)
            val cleanExpected = expectedSha256.trim().lowercase(Locale.US)
                .ifEmpty { OfflineModelConfig.specFor(type).expectedSha256.trim().lowercase(Locale.US) }
            if (cleanExpected.isNotEmpty()) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_VERIFY,
                    component = "OfflineModelFileStore",
                    message = "model=${type.logName} verifying SHA-256 actual=${actualSha.take(12)}..."
                )
                if (!OfflineModelConfig.verifySha256(actualSha, cleanExpected)) {
                    part.delete()
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.SERVICE,
                        stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                        component = "OfflineModelFileStore",
                        message = "model=${type.logName} imported SHA-256 mismatch; file deleted"
                    )
                    return Result.failure(IllegalStateException("SHA-256 verification failed"))
                }
            } else {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_VERIFY,
                    component = "OfflineModelFileStore",
                    message = "model=${type.logName} computed SHA-256=${actualSha.take(12)}... (no vendor hash published)"
                )
            }

            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_READY,
                component = "OfflineModelFileStore",
                message = "model=${type.logName} imported (${OfflineModelConfig.formatBytes(target.length())}) sha256=${actualSha.take(12)}..."
            )
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_INSTALLED,
                component = "OfflineModelFileStore",
                message = "Imported ${type.logName} (${OfflineModelConfig.formatBytes(target.length())})"
            )
            Result.success(target)
        } catch (t: Throwable) {
            try {
                if (part.exists()) part.delete()
            } catch (_: Throwable) {
            }
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                component = "OfflineModelFileStore",
                message = "Import ${type.logName} failed",
                throwable = t
            )
            Result.failure(t)
        }
    }
}

/**
 * Pure helper used by tests & controller to evaluate missing components without Android I/O.
 */
object OfflineMissingComponentChecker {
    fun check(
        hasAsr: Boolean,
        hasLlm: Boolean,
        hasTts: Boolean
    ): OfflineMissingComponentResult? {
        return when {
            !hasAsr -> OfflineMissingComponentResult(OfflineComponentType.ASR, OfflineModelConfig.missingStringResFor(OfflineComponentType.ASR))
            !hasLlm -> OfflineMissingComponentResult(OfflineComponentType.LLM, OfflineModelConfig.missingStringResFor(OfflineComponentType.LLM))
            !hasTts -> OfflineMissingComponentResult(OfflineComponentType.TTS, OfflineModelConfig.missingStringResFor(OfflineComponentType.TTS))
            else -> null
        }
    }
}

/**
 * MediaPipe LLM Inference adapter (Gemma 3 1B INT4 .task bundle).
 * Uses dynamic class lookup so the base APK stays well under 25 MB when native MediaPipe
 * libraries are not bundled; if absent, throws an honest error so the kill switch cleanly
 * falls back to Online without crashing or faking replies.
 */
class MediaPipeGemmaLlmEngine(private val context: Context) : OfflineLlmEngine {
    private var llmInstance: Any? = null

    override val isLoaded: Boolean
        get() = llmInstance != null

    override fun load(modelFile: File) {
        release()
        if (!modelFile.exists() || modelFile.length() <= 0L) {
            throw IllegalStateException("Offline language model missing: ${modelFile.name}")
        }
        val llmClass = try {
            Class.forName("com.google.mediapipe.tasks.genai.llminference.LlmInference")
        } catch (t: Throwable) {
            throw IllegalStateException(
                "MediaPipe LLM runtime not bundled in this APK (add tasks-genai to enable local Gemma inference).",
                t
            )
        }
        val optionsClass = Class.forName(
            "com.google.mediapipe.tasks.genai.llminference.LlmInference\$LlmInferenceOptions"
        )
        val builderMethod = optionsClass.getMethod("builder")
        val builder = builderMethod.invoke(null)
        val builderClass = builder.javaClass
        builderClass.getMethod("setModelPath", String::class.java).invoke(builder, modelFile.absolutePath)
        runCatching {
            builderClass.getMethod("setMaxTokens", Int::class.javaPrimitiveType).invoke(builder, 512)
        }
        val options = builderClass.getMethod("build").invoke(builder)
        val createMethod = llmClass.getMethod("createFromOptions", Context::class.java, optionsClass)
        llmInstance = createMethod.invoke(null, context.applicationContext, options)
    }

    override fun generateReply(systemPrompt: String, userText: String): String {
        val engine = llmInstance ?: throw IllegalStateException("Offline LLM not loaded")
        val prompt = buildString {
            append("<start_of_turn>user\n")
            append(systemPrompt.trim())
            append("\n\nUser: ")
            append(userText.trim())
            append("<end_of_turn>\n<start_of_turn>model\n")
        }
        val method = engine.javaClass.getMethod("generateResponse", String::class.java)
        val result = method.invoke(engine, prompt) as? String
        return result.orEmpty().trim()
    }

    override fun release() {
        val current = llmInstance ?: return
        llmInstance = null
        try {
            current.javaClass.getMethod("close").invoke(current)
        } catch (_: Throwable) {
        }
    }
}

/**
 * Replaceable Sarvam Edge on-device ASR adapter (BN + EN).
 * Validates model presence in app-private storage; loads lazily only in Offline mode.
 */
class SarvamEdgeAsrEngine : OfflineAsrEngine {
    private var loadedModelFile: File? = null

    override val isLoaded: Boolean
        get() = loadedModelFile != null

    override fun load(modelFile: File) {
        release()
        if (!modelFile.exists() || modelFile.length() <= 0L) {
            throw IllegalStateException("Offline speech-to-text model missing: ${modelFile.name}")
        }
        // Fail honestly until the Sarvam Edge mobile native runtime AAR is linked in.
        val runtimeAvailable = try {
            Class.forName("ai.sarvam.edge.SarvamAsrEngine")
            true
        } catch (_: Throwable) {
            false
        }
        if (!runtimeAvailable) {
            throw IllegalStateException(
                "Sarvam Edge ASR runtime library is not linked in this build."
            )
        }
        loadedModelFile = modelFile
    }

    override fun transcribe(pcm16Mono: ShortArray, sampleRateHz: Int, languageCode: String): String {
        check(loadedModelFile != null) { "Sarvam Edge ASR not loaded" }
        throw IllegalStateException("Sarvam Edge ASR runtime call requires linked vendor AAR.")
    }

    override fun release() {
        loadedModelFile = null
    }
}

/**
 * Replaceable Sarvam Edge on-device TTS adapter (BN + EN).
 * Validates model presence in app-private storage; loads lazily only in Offline mode.
 */
class SarvamEdgeTtsEngine : OfflineTtsEngine {
    private var loadedModelFile: File? = null

    override val isLoaded: Boolean
        get() = loadedModelFile != null

    override val sampleRateHz: Int = 22_050

    override fun load(modelFile: File) {
        release()
        if (!modelFile.exists() || modelFile.length() <= 0L) {
            throw IllegalStateException("Offline voice model missing: ${modelFile.name}")
        }
        val runtimeAvailable = try {
            Class.forName("ai.sarvam.edge.SarvamTtsEngine")
            true
        } catch (_: Throwable) {
            false
        }
        if (!runtimeAvailable) {
            throw IllegalStateException(
                "Sarvam Edge TTS runtime library is not linked in this build."
            )
        }
        loadedModelFile = modelFile
    }

    override fun synthesizePcm16(text: String, languageCode: String): ShortArray {
        check(loadedModelFile != null) { "Sarvam Edge TTS not loaded" }
        throw IllegalStateException("Sarvam Edge TTS runtime call requires linked vendor AAR.")
    }

    override fun release() {
        loadedModelFile = null
    }
}

/**
 * Lightweight AudioTrack player for offline synthesized 16-bit mono PCM audio.
 */
class OfflineAudioTrackPlayer {
    @Volatile
    private var activeTrack: AudioTrack? = null

    fun playPcm16Blocking(
        samples: ShortArray,
        sampleRateHz: Int,
        onAmplitude: (Float) -> Unit
    ) {
        if (samples.isEmpty()) return
        stop()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(sampleRateHz / 5 * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRateHz)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf)
            .build()

        activeTrack = track
        try {
            track.play()
            var offset = 0
            val chunk = 1024
            while (offset < samples.size && activeTrack === track) {
                val count = minOf(chunk, samples.size - offset)
                track.write(samples, offset, count)
                var sumSq = 0.0
                for (i in offset until (offset + count)) {
                    val v = samples[i] / 32768.0
                    sumSq += v * v
                }
                val rms = kotlin.math.sqrt(sumSq / count).toFloat().coerceIn(0f, 1f)
                onAmplitude((rms * 3.5f).coerceIn(0f, 1f))
                offset += count
            }
        } finally {
            onAmplitude(0f)
            if (activeTrack === track) {
                activeTrack = null
            }
            try {
                track.stop()
            } catch (_: Throwable) {
            }
            try {
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun stop() {
        val current = activeTrack ?: return
        activeTrack = null
        try {
            current.pause()
        } catch (_: Throwable) {
        }
        try {
            current.flush()
        } catch (_: Throwable) {
        }
        try {
            current.stop()
        } catch (_: Throwable) {
        }
        try {
            current.release()
        } catch (_: Throwable) {
        }
    }
}
