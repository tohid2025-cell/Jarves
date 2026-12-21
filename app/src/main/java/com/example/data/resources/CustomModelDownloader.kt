package com.example.data.resources

import android.content.Context
import com.example.data.network.EthernetAwareHttpFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class SavedCustomModel(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val sha256: String
)

sealed class CustomModelDownloadState {
    data object Idle : CustomModelDownloadState()
    data class Downloading(
        val fileName: String,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : CustomModelDownloadState()
    data class Success(
        val model: SavedCustomModel,
        val hashVerified: Boolean
    ) : CustomModelDownloadState()
    data object HashMismatch : CustomModelDownloadState()
    data object InvalidUrl : CustomModelDownloadState()
    data class Failed(val detail: String) : CustomModelDownloadState()
}

class CustomModelDownloader(private val context: Context) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 20,
        readTimeoutSeconds = 90
    ).build()

    private val storageDir: File
        get() = File(context.filesDir, "resources/custom_models").apply { mkdirs() }

    private val _downloadState = MutableStateFlow<CustomModelDownloadState>(CustomModelDownloadState.Idle)
    val downloadState: StateFlow<CustomModelDownloadState> = _downloadState.asStateFlow()

    private val _savedModels = MutableStateFlow<List<SavedCustomModel>>(emptyList())
    val savedModels: StateFlow<List<SavedCustomModel>> = _savedModels.asStateFlow()

    init {
        refreshSavedModels()
    }

    fun refreshSavedModels() {
        val dir = storageDir
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".sha256") }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val sidecar = File(dir, "${file.name}.sha256")
                SavedCustomModel(
                    fileName = file.name,
                    absolutePath = file.absolutePath,
                    sizeBytes = file.length(),
                    sha256 = if (sidecar.exists()) sidecar.readText().trim() else ""
                )
            }
        _savedModels.value = files
    }

    fun deleteModel(fileName: String) {
        val safe = sanitizeFileName(fileName)
        val file = File(storageDir, safe)
        if (file.exists()) file.delete()
        val sidecar = File(storageDir, "$safe.sha256")
        if (sidecar.exists()) sidecar.delete()
        refreshSavedModels()
    }

    suspend fun downloadModel(rawUrl: String, expectedSha256: String = "") = withContext(Dispatchers.IO) {
        val trimmedUrl = rawUrl.trim()
        val cleanHash = expectedSha256.trim().lowercase()
        if (!isValidDownloadUrl(trimmedUrl)) {
            _downloadState.value = CustomModelDownloadState.InvalidUrl
            return@withContext
        }

        val fileName = deriveSafeFileName(trimmedUrl)
        val targetFile = File(storageDir, fileName)
        val tempFile = File(storageDir, "$fileName.part")
        if (tempFile.exists()) tempFile.delete()

        _downloadState.value = CustomModelDownloadState.Downloading(
            fileName = fileName,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = -1L
        )

        try {
            val request = Request.Builder()
                .url(trimmedUrl)
                .addHeader("User-Agent", "Jarvis-Android-App")
                .build()

            val digest = MessageDigest.getInstance("SHA-256")

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    _downloadState.value = CustomModelDownloadState.Failed("HTTP ${response.code}")
                    return@withContext
                }
                val body = response.body ?: run {
                    _downloadState.value = CustomModelDownloadState.Failed("Empty response")
                    return@withContext
                }
                val total = body.contentLength()
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)
                var lastEmit = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || (total > 0 && downloaded >= total)) {
                                lastEmit = now
                                val pct = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                _downloadState.value = CustomModelDownloadState.Downloading(
                                    fileName = fileName,
                                    progress = pct,
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            val computedSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (cleanHash.isNotEmpty() && computedSha != cleanHash) {
                tempFile.delete()
                _downloadState.value = CustomModelDownloadState.HashMismatch
                return@withContext
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            File(storageDir, "$fileName.sha256").writeText(computedSha)

            val saved = SavedCustomModel(
                fileName = targetFile.name,
                absolutePath = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                sha256 = computedSha
            )
            refreshSavedModels()
            _downloadState.value = CustomModelDownloadState.Success(
                model = saved,
                hashVerified = cleanHash.isNotEmpty()
            )
        } catch (e: Exception) {
            tempFile.delete()
            _downloadState.value = CustomModelDownloadState.Failed(
                e.message ?: e.javaClass.simpleName
            )
        }
    }

    companion object {
        fun isValidDownloadUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            return (lower.startsWith("https://") || lower.startsWith("http://")) &&
                !lower.contains(" ") &&
                lower.length > 10
        }

        fun deriveSafeFileName(url: String): String {
            val pathPart = url.substringBefore("?").substringBefore("#").substringAfterLast('/')
            val cleaned = sanitizeFileName(pathPart)
            return if (cleaned.isNotBlank() && cleaned != "model") cleaned else "voice_model_${System.currentTimeMillis()}.onnx"
        }

        fun sanitizeFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.')
            return if (cleaned.isBlank()) "model.bin" else cleaned
        }

        fun matchesSha256(expected: String, actual: String): Boolean {
            val e = expected.trim().lowercase()
            if (e.isEmpty()) return true
            return e == actual.trim().lowercase()
        }
    }
}
