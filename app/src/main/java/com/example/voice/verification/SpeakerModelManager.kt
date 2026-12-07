package com.example.voice.verification

import android.content.Context
import android.net.Uri
import com.example.data.network.EthernetAwareHttpFactory
import com.example.data.resources.DownloadProgressUpdate
import com.example.data.resources.ResumableFileDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Downloads (with HTTP Range resume, ETA, low-storage guard, and SHA-256 verification)
 * or imports the on-device ECAPA-TDNN ONNX speaker model into persistent app-internal
 * storage (`filesDir/speaker_models/speaker_embedding.onnx`).
 *
 * Stored separately from Room chat cache (`ChatMessageEntity`) and `cacheDir` so
 * Clear Cache / Android cache cleanup never removes the downloaded voice model.
 */
class SpeakerModelManager(
    context: Context,
    private val verifier: OnnxSpeakerVerifier
) {
    private val appContext = context.applicationContext

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = appContext,
        connectTimeoutSeconds = 25,
        readTimeoutSeconds = 180
    )
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getPartialDownloadBytes(): Long {
        val partFile = File(verifier.modelsDirectory(), "${OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME}.part")
        return if (partFile.isFile) partFile.length() else 0L
    }

    fun clearPartialDownload() {
        val partFile = File(verifier.modelsDirectory(), "${OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME}.part")
        if (partFile.exists()) partFile.delete()
    }

    suspend fun downloadDefaultModel(
        customUrls: List<String>? = null,
        expectedSha256: String? = DEFAULT_PRIMARY_SHA256,
        approxSizeBytes: Long = DEFAULT_MODEL_SIZE_BYTES,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        val dir = verifier.modelsDirectory()
        val urls = customUrls?.takeIf { it.isNotEmpty() } ?: DEFAULT_MODEL_URLS
        val applyShaOnlyToPrimary = customUrls.isNullOrEmpty() && urls.size > 1

        val result = ResumableFileDownloader.downloadWithResumeAndChecksum(
            client = client,
            urls = urls,
            targetDir = dir,
            targetFileName = OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME,
            approxTotalBytes = approxSizeBytes,
            expectedSha256 = expectedSha256,
            sha256AppliesOnlyToPrimaryUrl = applyShaOnlyToPrimary,
            onProgress = onProgress,
            extraValidator = { downloadedFile ->
                verifier.resetSession()
                verifier.validateModelFile(downloadedFile)
            }
        )

        result.map { it.length() }
    }

    suspend fun importModelFromUri(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        val dir = verifier.modelsDirectory()
        val targetFile = verifier.canonicalLocalModelFile()
        val tempFile = File(dir, "${OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME}.import.tmp")

        try {
            if (tempFile.exists()) {
                tempFile.delete()
            }
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to open selected file."))

            input.use { stream ->
                FileOutputStream(tempFile).use { output ->
                    stream.copyTo(output)
                    output.flush()
                }
            }

            verifier.validateModelFile(tempFile).getOrElse { err ->
                tempFile.delete()
                return@withContext Result.failure(err)
            }

            verifier.resetSession()
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            clearPartialDownload()
            Result.success(targetFile.length())
        } catch (t: Throwable) {
            if (tempFile.exists()) tempFile.delete()
            Result.failure(t)
        }
    }

    companion object {
        const val DEFAULT_PRIMARY_SHA256 =
            "d71b85d9b48058ef68004f04f1b78acebefb9dfcf542e19b976a12a5ad1f10b0"
        const val DEFAULT_MODEL_SIZE_BYTES = 24_861_931L

        // Primary & fallback official WeSpeaker ECAPA-TDNN512 ONNX URLs (Apache-2.0 licensed)
        private val DEFAULT_MODEL_URLS = listOf(
            "https://huggingface.co/Wespeaker/wespeaker-ecapa-tdnn512-LM/resolve/main/voxceleb_ECAPA512_LM.onnx",
            "https://huggingface.co/Wespeaker/wespeaker-voxceleb-ecapa-tdnn512/resolve/main/voxceleb_ECAPA512.onnx"
        )
    }
}
