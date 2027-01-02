package com.example.data.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

sealed class ApkUpdateUiState {
    data object Idle : ApkUpdateUiState()
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : ApkUpdateUiState()
    data class ReadyToInstall(val apkFile: File) : ApkUpdateUiState()
    data class NeedsInstallPermission(val apkFile: File) : ApkUpdateUiState()
    data object NoInternet : ApkUpdateUiState()
    data class Failed(val detail: String) : ApkUpdateUiState()
}

class InAppApkUpdater(private val context: Context) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 20,
        readTimeoutSeconds = 60
    ).build()

    private val _state = MutableStateFlow<ApkUpdateUiState>(ApkUpdateUiState.Idle)
    val state: StateFlow<ApkUpdateUiState> = _state.asStateFlow()

    fun reset() {
        _state.value = ApkUpdateUiState.Idle
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun downloadAndInstall(downloadUrl: String) = withContext(Dispatchers.IO) {
        if (!EthernetAwareHttpFactory.isInternetAvailable(context)) {
            _state.value = ApkUpdateUiState.NoInternet
            return@withContext
        }

        // v2.56 FIX 5 #3: Allow APK downloads ONLY from GitHub hosts (user's own repo)
        val lowerUrl = downloadUrl.trim().lowercase()
        val isAllowedGithubHost = lowerUrl.startsWith("https://raw.githubusercontent.com/") ||
            lowerUrl.startsWith("https://github.com/") ||
            lowerUrl.startsWith("https://objects.githubusercontent.com/")
        if (!isAllowedGithubHost) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.UPDATE,
                stage = UpdateLogStages.STAGE_UPDATE_DOWNLOAD_START,
                component = "InAppApkUpdater",
                message = "Blocked non-GitHub update source",
                reason = "non_github_host"
            )
            _state.value = ApkUpdateUiState.Failed("Update allowed only from GitHub repository")
            return@withContext
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "Jarvis-update.apk")
        val tempFile = File(updatesDir, "Jarvis-update.apk.part")
        if (tempFile.exists()) tempFile.delete()

        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UPDATE,
            stage = UpdateLogStages.STAGE_UPDATE_DOWNLOAD_START,
            component = "InAppApkUpdater",
            message = "UPDATE_DOWNLOAD_START"
        )
        _state.value = ApkUpdateUiState.Downloading(0f, 0L, -1L)

        try {
            val request = Request.Builder()
                .url(downloadUrl)
                .addHeader("User-Agent", "Jarvis-Android-App")
                .addHeader("Cache-Control", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    _state.value = ApkUpdateUiState.Failed("HTTP ${response.code}")
                    return@withContext
                }
                val body = response.body ?: run {
                    _state.value = ApkUpdateUiState.Failed("Empty response")
                    return@withContext
                }
                val total = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastEmit = 0L
                var lastLoggedBucket = 0

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || (total > 0 && downloaded >= total)) {
                                lastEmit = now
                                val pct = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                val bucket = ((pct * 100f).toInt() / 10) * 10
                                if (total > 0 && bucket >= lastLoggedBucket + 10 && bucket <= 100) {
                                    lastLoggedBucket = bucket
                                    JarvisTerminalLog.recordOk(
                                        category = TerminalCategory.UPDATE,
                                        stage = UpdateLogStages.STAGE_UPDATE_PROGRESS,
                                        component = "InAppApkUpdater",
                                        message = "UPDATE_PROGRESS ${bucket}%"
                                    )
                                }
                                _state.value = ApkUpdateUiState.Downloading(pct, downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() < 1024L) {
                tempFile.delete()
                _state.value = ApkUpdateUiState.Failed("Incomplete APK file")
                return@withContext
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            JarvisTerminalLog.recordOk(
                category = TerminalCategory.UPDATE,
                stage = UpdateLogStages.STAGE_UPDATE_READY,
                component = "InAppApkUpdater",
                message = "UPDATE_READY bytes=${targetFile.length()}"
            )
            if (!canInstallPackages()) {
                _state.value = ApkUpdateUiState.NeedsInstallPermission(targetFile)
                return@withContext
            }

            // v2.56 FIX 5 #2: Never auto-install! Show Install button in front of the user.
            _state.value = ApkUpdateUiState.ReadyToInstall(targetFile)
        } catch (e: Exception) {
            tempFile.delete()
            if (!EthernetAwareHttpFactory.isInternetAvailable(context)) {
                _state.value = ApkUpdateUiState.NoInternet
            } else {
                _state.value = ApkUpdateUiState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun retryInstallIfReady(): Boolean {
        val current = _state.value
        val file = when (current) {
            is ApkUpdateUiState.NeedsInstallPermission -> current.apkFile
            is ApkUpdateUiState.ReadyToInstall -> current.apkFile
            else -> File(context.cacheDir, "updates/Jarvis-update.apk").takeIf { it.exists() }
        } ?: return false

        return if (!canInstallPackages()) {
            _state.value = ApkUpdateUiState.NeedsInstallPermission(file)
            false
        } else {
            _state.value = ApkUpdateUiState.ReadyToInstall(file)
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.UPDATE,
                stage = UpdateLogStages.STAGE_UPDATE_INSTALL_PROMPT,
                component = "InAppApkUpdater",
                message = "UPDATE_INSTALL_PROMPT user_tapped_install"
            )
            launchSystemInstaller(file)
        }
    }

    private fun launchSystemInstaller(apkFile: File): Boolean {
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            _state.value = ApkUpdateUiState.Failed(e.message ?: "Installer launch failed")
            false
        }
    }
}
