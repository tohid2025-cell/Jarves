package com.example.data.resources

import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class DownloadProgressUpdate(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val etaSeconds: Long?
)

class ChecksumMismatchException(
    val expectedSha256: String,
    val actualSha256: String
) : IllegalStateException(
    "SHA-256 checksum mismatch! File deleted for safety (expected ${expectedSha256.take(12)}..., got ${actualSha256.take(12)}...)."
)

class InsufficientStorageException(
    val requiredMb: Float,
    val freeMb: Float
) : IllegalStateException(
    String.format(
        java.util.Locale.US,
        "Not enough free phone storage (need %.1f MB, free %.1f MB).",
        requiredMb,
        freeMb
    )
)

/**
 * Shared HTTP Range-resumable downloader with real-time ETA calculation,
 * StatFs low-storage guard, and SHA-256 integrity verification.
 *
 * - Writes to `<fileName>.part` and appends via `Range: bytes=<offset>-` on HTTP 206.
 * - Preserves `.part` on pause/cancellation or network drop so user can resume from exact byte.
 * - Deletes `.part` automatically if SHA-256 checksum fails after download completes.
 */
object ResumableFileDownloader {

    private const val STORAGE_SAFETY_MARGIN_BYTES = 16L * 1024L * 1024L // 16 MB safety cushion

    fun getAvailableBytes(dir: File): Long {
        return try {
            dir.mkdirs()
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    fun hasEnoughStorage(
        availableBytes: Long,
        expectedTotalBytes: Long,
        alreadyDownloadedPartBytes: Long
    ): Boolean {
        if (availableBytes <= 0L) return false
        val remaining = (expectedTotalBytes - alreadyDownloadedPartBytes).coerceAtLeast(0L)
        return availableBytes >= remaining + STORAGE_SAFETY_MARGIN_BYTES
    }

    fun computeEtaSeconds(
        sessionBytesCopied: Long,
        elapsedMs: Long,
        remainingBytes: Long
    ): Long? {
        if (remainingBytes <= 0L) return 0L
        if (elapsedMs < 600L || sessionBytesCopied < 16L * 1024L) return null
        val bytesPerSec = (sessionBytesCopied.toDouble() * 1000.0) / elapsedMs.toDouble()
        if (bytesPerSec <= 1.0) return null
        return (remainingBytes.toDouble() / bytesPerSec).toLong().coerceAtLeast(1L)
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun downloadWithResumeAndChecksum(
        client: OkHttpClient,
        urls: List<String>,
        targetDir: File,
        targetFileName: String,
        approxTotalBytes: Long,
        expectedSha256: String?,
        sha256AppliesOnlyToPrimaryUrl: Boolean = false,
        onProgress: (DownloadProgressUpdate) -> Unit,
        extraValidator: (File) -> Result<Unit> = { Result.success(Unit) }
    ): Result<File> {
        targetDir.mkdirs()
        val partFile = File(targetDir, "$targetFileName.part")
        val targetFile = File(targetDir, targetFileName)

        // Pre-download free storage check
        val existingPartSize = if (partFile.exists()) partFile.length() else 0L
        val availableBytes = getAvailableBytes(targetDir)
        if (!hasEnoughStorage(availableBytes, approxTotalBytes, existingPartSize)) {
            val neededMb = ((approxTotalBytes - existingPartSize).coerceAtLeast(0L) + STORAGE_SAFETY_MARGIN_BYTES) / (1024f * 1024f)
            val freeMb = availableBytes / (1024f * 1024f)
            return Result.failure(InsufficientStorageException(neededMb, freeMb))
        }

        var lastError: Throwable? = null
        var succeeded = false
        var usedUrlIndex = -1

        for ((index, url) in urls.withIndex()) {
            try {
                currentCoroutineContext().ensureActive()
                val existingBytes = if (partFile.exists()) partFile.length() else 0L

                val reqBuilder = Request.Builder()
                    .url(url)
                    .addHeader("Cache-Control", "no-cache")
                    .addHeader("User-Agent", "Jarvis-Android-App")

                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    when (response.code) {
                        416 -> {
                            // Server says requested range exceeds file size. Check Content-Range: bytes */<total>
                            val cr = response.header("Content-Range").orEmpty()
                            val totalFromCr = cr.substringAfter('/', "").trim().toLongOrNull()
                            if (totalFromCr != null && totalFromCr > 0L && existingBytes == totalFromCr) {
                                onProgress(DownloadProgressUpdate(existingBytes, totalFromCr, 0L))
                                succeeded = true
                                usedUrlIndex = index
                            } else {
                                // Restart cleanly if local part is larger/invalid for this URL
                                if (partFile.exists()) partFile.delete()
                                error("Server rejected resume offset (HTTP 416); cleared partial file.")
                            }
                        }
                        206 -> {
                            val body = response.body ?: error("Empty download response (HTTP 206).")
                            val cr = response.header("Content-Range").orEmpty()
                            val totalFromCr = cr.substringAfter('/', "").trim().toLongOrNull()
                            val bodyLen = body.contentLength()
                            val totalBytes = when {
                                totalFromCr != null && totalFromCr > 0L -> totalFromCr
                                bodyLen > 0L -> existingBytes + bodyLen
                                else -> approxTotalBytes
                            }
                            copyStream(
                                input = body.byteStream(),
                                outFile = partFile,
                                append = true,
                                startOffset = existingBytes,
                                totalBytes = totalBytes,
                                onProgress = onProgress
                            )
                            succeeded = true
                            usedUrlIndex = index
                        }
                        in 200..299 -> {
                            val body = response.body ?: error("Empty download response.")
                            val totalBytes = body.contentLength().let { if (it > 0L) it else approxTotalBytes }
                            copyStream(
                                input = body.byteStream(),
                                outFile = partFile,
                                append = false,
                                startOffset = 0L,
                                totalBytes = totalBytes,
                                onProgress = onProgress
                            )
                            succeeded = true
                            usedUrlIndex = index
                        }
                        else -> {
                            error("Server returned HTTP ${response.code} for $targetFileName")
                        }
                    }
                }
                if (succeeded) break
            } catch (ce: CancellationException) {
                // Keep .part file intact when paused/cancelled so next attempt resumes!
                throw ce
            } catch (t: Throwable) {
                lastError = t
                // Preserve .part file on transient network failure unless URL was 416 / invalid
            }
        }

        if (!succeeded || !partFile.exists() || partFile.length() == 0L) {
            return Result.failure(
                lastError ?: IllegalStateException("Download failed for $targetFileName.")
            )
        }

        // SHA-256 verification
        val normalizedExpected = expectedSha256?.trim()?.lowercase()?.takeIf { it.length == 64 }
        if (normalizedExpected != null && (!sha256AppliesOnlyToPrimaryUrl || usedUrlIndex == 0)) {
            val actualSha = try {
                computeSha256Hex(partFile).lowercase()
            } catch (t: Throwable) {
                return Result.failure(IllegalStateException("Could not compute SHA-256 checksum: ${t.message}", t))
            }
            if (actualSha != normalizedExpected) {
                // Requirement: on checksum mismatch, delete corrupted file and return error
                partFile.delete()
                if (targetFile.exists()) targetFile.delete()
                return Result.failure(ChecksumMismatchException(normalizedExpected, actualSha))
            }
        }

        // Format/content validation (e.g. ONNX load check or JSON parse)
        extraValidator(partFile).getOrElse { err ->
            partFile.delete()
            return Result.failure(err)
        }

        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        return Result.success(targetFile)
    }

    private suspend fun copyStream(
        input: java.io.InputStream,
        outFile: File,
        append: Boolean,
        startOffset: Long,
        totalBytes: Long,
        onProgress: (DownloadProgressUpdate) -> Unit
    ) {
        val startedAtMs = System.currentTimeMillis()
        var sessionCopied = 0L
        var totalCopied = startOffset
        var lastReportAtBytes = totalCopied
        var lastReportAtMs = startedAtMs
        val buffer = ByteArray(16 * 1024)

        input.use { stream ->
            FileOutputStream(outFile, append).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    sessionCopied += read
                    totalCopied += read
                    val now = System.currentTimeMillis()
                    if (totalCopied - lastReportAtBytes >= 64 * 1024 || now - lastReportAtMs >= 350L) {
                        lastReportAtBytes = totalCopied
                        lastReportAtMs = now
                        val remaining = if (totalBytes > totalCopied) totalBytes - totalCopied else 0L
                        val eta = if (totalBytes > 0L) {
                            computeEtaSeconds(sessionCopied, now - startedAtMs, remaining)
                        } else null
                        onProgress(DownloadProgressUpdate(totalCopied, totalBytes, eta))
                    }
                }
                output.flush()
            }
        }
        onProgress(DownloadProgressUpdate(totalCopied, totalBytes, 0L))
    }
}
