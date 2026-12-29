package com.example.jarvis.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Process-wide state bus for offline model downloads and local statuses.
 */
object OfflineModelDownloadBus {
    private val _states = MutableStateFlow<Map<OfflineComponentType, OfflineModelRuntimeState>>(emptyMap())
    val states: StateFlow<Map<OfflineComponentType, OfflineModelRuntimeState>> = _states.asStateFlow()

    fun refreshFromDisk(context: Context) {
        val store = OfflineModelFileStore(context.applicationContext)
        _states.update { current -> store.snapshotStatuses(current) }
    }

    internal fun updateState(state: OfflineModelRuntimeState) {
        _states.update { it + (state.type to state) }
    }

    fun markInstalled(context: Context, type: OfflineComponentType, verifiedSha256: String? = null) {
        val store = OfflineModelFileStore(context.applicationContext)
        val file = store.modelFile(type)
        updateState(
            OfflineModelRuntimeState(
                type = type,
                status = OfflineModelStatus.INSTALLED,
                downloadedBytes = file.length(),
                totalBytes = file.length(),
                localFileSizeBytes = file.length(),
                errorMessage = null,
                verifiedSha256 = verifiedSha256
            )
        )
    }

    fun markDeleted(context: Context, type: OfflineComponentType) {
        val spec = OfflineModelConfig.specFor(type)
        updateState(
            OfflineModelRuntimeState(
                type = type,
                status = OfflineModelStatus.NOT_INSTALLED,
                downloadedBytes = 0L,
                totalBytes = spec.approxSizeBytes,
                localFileSizeBytes = 0L,
                errorMessage = null
            )
        )
    }

    fun markFailed(type: OfflineComponentType, errorMessage: String) {
        val spec = OfflineModelConfig.specFor(type)
        updateState(
            OfflineModelRuntimeState(
                type = type,
                status = OfflineModelStatus.FAILED,
                downloadedBytes = 0L,
                totalBytes = spec.approxSizeBytes,
                localFileSizeBytes = 0L,
                errorMessage = errorMessage
            )
        )
    }
}

/**
 * Foreground service (dataSync) for resumable, Wi-Fi-only-by-default, SHA-256-verified
 * offline model downloads saved strictly inside `context.filesDir/offline_models/`.
 */
class OfflineModelDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    @Volatile
    private var cancelled: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            activeJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val type = OfflineComponentType.fromId(intent?.getStringExtra(EXTRA_COMPONENT_TYPE))
        if (type == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val url = intent?.getStringExtra(EXTRA_URL).orEmpty().trim()
        val expectedSha = intent?.getStringExtra(EXTRA_SHA256).orEmpty().trim()
        val wifiOnly = intent?.getBooleanExtra(EXTRA_WIFI_ONLY, true) ?: true

        startAsForeground(buildProgressNotification(type, 0, indeterminate = true))
        cancelled = false
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            try {
                runDownload(type, url, expectedSha, wifiOnly)
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cancelled = true
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun runDownload(
        type: OfflineComponentType,
        overrideUrl: String,
        overrideSha256: String,
        wifiOnly: Boolean
    ) {
        val spec = OfflineModelConfig.specFor(type)
        val url = overrideUrl.ifBlank { spec.downloadUrl }
        val expectedSha = overrideSha256.ifBlank { spec.expectedSha256 }
        val store = OfflineModelFileStore(applicationContext)

        if (url.isBlank() || !url.startsWith("https://", ignoreCase = true)) {
            val msg = getString(R.string.offline_model_url_required)
            OfflineModelDownloadBus.markFailed(type, msg)
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                component = "OfflineModelDownloadService",
                message = "${type.logName} download skipped: no valid HTTPS URL configured"
            )
            return
        }

        if (wifiOnly && !isOnUnmeteredOrWifi()) {
            val msg = getString(R.string.offline_model_wifi_required)
            OfflineModelDownloadBus.markFailed(type, msg)
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                component = "OfflineModelDownloadService",
                message = "${type.logName} download blocked: Wi-Fi only is enabled"
            )
            return
        }

        val freeBytes = store.availableFreeBytes()
        val storageCheck = OfflineModelConfig.checkFreeStorage(freeBytes, spec.approxSizeBytes)
        if (!storageCheck.ok) {
            val freeLabel = OfflineModelConfig.formatBytes(storageCheck.freeBytes)
            val neededLabel = OfflineModelConfig.formatBytes(storageCheck.neededBytes)
            val msg = getString(R.string.offline_storage_insufficient_fmt, neededLabel, freeLabel)
            OfflineModelDownloadBus.markFailed(type, msg)
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                component = "OfflineModelDownloadService",
                message = "model=${type.logName} reason=storage free=$freeLabel needed=$neededLabel"
            )
            return
        }

        val partFile = store.partialFile(type)
        val finalFile = store.modelFile(type)
        val hfToken = if (url.contains("huggingface.co", ignoreCase = true)) {
            HuggingFaceTokenStore(applicationContext).readAccessToken()
        } else {
            null
        }
        var attempt = 0
        val maxAttempts = 3
        while (!cancelled && attempt < maxAttempts) {
            attempt++
            val existingOffset = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L
            if (attempt == 1) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_DOWNLOAD_START,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} resumeOffset=$existingOffset wifiOnly=$wifiOnly"
                )
            } else {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_DOWNLOAD_START,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} resumeAttempt=$attempt resumeOffset=$existingOffset"
                )
            }

            OfflineModelDownloadBus.updateState(
                OfflineModelRuntimeState(
                    type = type,
                    status = OfflineModelStatus.DOWNLOADING,
                    downloadedBytes = existingOffset,
                    totalBytes = spec.approxSizeBytes
                )
            )

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    if (!hfToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $hfToken")
                    }
                    if (existingOffset > 0L) {
                        setRequestProperty("Range", "bytes=$existingOffset-")
                    }
                }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                    val msg = getString(R.string.hf_license_not_accepted)
                    OfflineModelDownloadBus.markFailed(type, msg)
                    HuggingFaceOAuthBus.updateState {
                        it.copy(licenseState = HfLicenseState.NOT_ACCEPTED, isCheckingLicense = false)
                    }
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.SERVICE,
                        stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                        component = "OfflineModelDownloadService",
                        message = "model=${type.logName} reason=license http=$code"
                    )
                    return
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IllegalStateException("HTTP $code")
                }

                val resuming = (code == HttpURLConnection.HTTP_PARTIAL && existingOffset > 0L)
                val contentLength = conn.contentLengthLong.coerceAtLeast(0L)
                val totalBytes = when {
                    resuming && contentLength > 0L -> existingOffset + contentLength
                    contentLength > 0L -> contentLength
                    else -> spec.approxSizeBytes
                }

                var downloaded = if (resuming) existingOffset else 0L
                var lastLoggedBucket = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt() / 10 * 10 else -1

                conn.inputStream.buffered().use { input ->
                    FileOutputStream(partFile, resuming).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (!cancelled) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            OfflineModelDownloadBus.updateState(
                                OfflineModelRuntimeState(
                                    type = type,
                                    status = OfflineModelStatus.DOWNLOADING,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes
                                )
                            )
                            val nextBucket = OfflineModelConfig.progressBucketToLog(lastLoggedBucket, downloaded, totalBytes)
                            if (nextBucket != null) {
                                lastLoggedBucket = nextBucket
                                JarvisTerminalLog.recordOk(
                                    category = TerminalCategory.SERVICE,
                                    stage = OfflineModelConfig.STAGE_MODEL_PROGRESS,
                                    component = "OfflineModelDownloadService",
                                    message = "model=${type.logName} progress=$nextBucket% ($downloaded/$totalBytes)"
                                )
                                updateNotification(buildProgressNotification(type, nextBucket, indeterminate = false))
                            }
                        }
                        output.flush()
                    }
                }

                if (cancelled) {
                    OfflineModelDownloadBus.markFailed(type, getString(R.string.offline_model_status_failed))
                    return
                }

                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_VERIFY,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} bytes=${partFile.length()}"
                )

                val actualSha = OfflineModelConfig.computeSha256(partFile)
                if (expectedSha.isNotBlank()) {
                    if (!OfflineModelConfig.verifySha256(actualSha, expectedSha)) {
                        partFile.delete()
                        val msg = getString(R.string.offline_model_sha_mismatch)
                        OfflineModelDownloadBus.markFailed(type, msg)
                        JarvisTerminalLog.recordFailure(
                            category = TerminalCategory.SERVICE,
                            stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                            component = "OfflineModelDownloadService",
                            message = "model=${type.logName} reason=checksum SHA-256 mismatch; deleted file"
                        )
                        return
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                OfflineModelDownloadBus.markInstalled(applicationContext, type, actualSha)
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_READY,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} size=${OfflineModelConfig.formatBytes(finalFile.length())} sha256=${actualSha.take(12)}..."
                )
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_INSTALLED,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} size=${OfflineModelConfig.formatBytes(finalFile.length())}"
                )
                return
            } catch (t: Throwable) {
                val isTransient = t is java.io.IOException && !cancelled && attempt < maxAttempts
                if (isTransient) {
                    try {
                        Thread.sleep(1_500L * attempt)
                    } catch (_: InterruptedException) {
                    }
                    continue
                }
                val msg = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                val reasonTag = "network"
                OfflineModelDownloadBus.markFailed(type, msg)
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.SERVICE,
                    stage = OfflineModelConfig.STAGE_MODEL_FAILED,
                    component = "OfflineModelDownloadService",
                    message = "model=${type.logName} reason=$reasonTag error=$msg",
                    throwable = t
                )
                return
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun isOnUnmeteredOrWifi(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } catch (_: Throwable) {
            false
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.offline_download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        type: OfflineComponentType,
        percent: Int,
        indeterminate: Boolean
    ): Notification {
        val spec = OfflineModelConfig.specFor(type)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(spec.displayNameEn)
            .setContentText(
                if (indeterminate) getString(R.string.offline_model_status_downloading)
                else "${getString(R.string.offline_model_status_downloading)} ($percent%)"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, indeterminate)
            .build()
    }

    private fun updateNotification(notification: Notification) {
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "jarvis_offline_model_downloads"
        const val NOTIFICATION_ID = 4701
        const val EXTRA_COMPONENT_TYPE = "extra_component_type"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_SHA256 = "extra_sha256"
        const val EXTRA_WIFI_ONLY = "extra_wifi_only"
        const val ACTION_CANCEL = "com.example.jarvis.offline.CANCEL_DOWNLOAD"

        fun startDownload(
            context: Context,
            type: OfflineComponentType,
            customUrl: String = "",
            customSha256: String = "",
            wifiOnly: Boolean = true
        ) {
            val intent = Intent(context, OfflineModelDownloadService::class.java).apply {
                putExtra(EXTRA_COMPONENT_TYPE, type.id)
                putExtra(EXTRA_URL, customUrl)
                putExtra(EXTRA_SHA256, customSha256)
                putExtra(EXTRA_WIFI_ONLY, wifiOnly)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelDownload(context: Context) {
            val intent = Intent(context, OfflineModelDownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }
}
