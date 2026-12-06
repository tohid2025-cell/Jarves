package com.example.voice.verification

import android.content.Context
import android.net.Uri
import com.example.data.network.EthernetAwareHttpFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * Downloads or imports the on-device ECAPA-TDNN ONNX speaker model into persistent
 * app-internal storage (`filesDir/speaker_models/speaker_embedding.onnx`).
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

    suspend fun downloadDefaultModel(
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        val dir = verifier.modelsDirectory()
        val targetFile = verifier.canonicalLocalModelFile()
        val tempFile = File(dir, "${OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME}.tmp")

        try {
            if (tempFile.exists()) {
                tempFile.delete()
            }

            var lastError: Throwable? = null
            var downloadedSuccessfully = false

            for (url in DEFAULT_MODEL_URLS) {
                try {
                    val request = Request.Builder()
                        .url(url)
                        .addHeader("User-Agent", "Jarvis-Android-App")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            error("Download failed (HTTP ${response.code}).")
                        }
                        val body = response.body ?: error("Empty download response.")
                        val totalBytes = body.contentLength()
                        var copied = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tempFile).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var lastReportedAt = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    copied += read
                                    if (copied - lastReportedAt >= 128 * 1024 || read == 0) {
                                        lastReportedAt = copied
                                        onProgress(copied, totalBytes)
                                    }
                                }
                                output.flush()
                            }
                        }
                        onProgress(copied, totalBytes)
                        downloadedSuccessfully = true
                    }
                    if (downloadedSuccessfully) break
                } catch (t: Throwable) {
                    lastError = t
                    if (tempFile.exists()) tempFile.delete()
                }
            }

            if (!downloadedSuccessfully) {
                return@withContext Result.failure(
                    lastError ?: IllegalStateException("Could not download speaker verification model.")
                )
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
            Result.success(targetFile.length())
        } catch (t: Throwable) {
            if (tempFile.exists()) tempFile.delete()
            Result.failure(t)
        }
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
            Result.success(targetFile.length())
        } catch (t: Throwable) {
            if (tempFile.exists()) tempFile.delete()
            Result.failure(t)
        }
    }

    companion object {
        // Primary & fallback official WeSpeaker ECAPA-TDNN512 ONNX URLs (Apache-2.0 licensed)
        private val DEFAULT_MODEL_URLS = listOf(
            "https://huggingface.co/Wespeaker/wespeaker-ecapa-tdnn512-LM/resolve/main/voxceleb_ECAPA512_LM.onnx",
            "https://huggingface.co/Wespeaker/wespeaker-voxceleb-ecapa-tdnn512/resolve/main/voxceleb_ECAPA512.onnx"
        )
    }
}
