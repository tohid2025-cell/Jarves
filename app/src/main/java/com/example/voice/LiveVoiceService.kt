package com.example.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object LiveVoiceServiceBus {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isLiveSessionActive = MutableStateFlow(false)
    val isLiveSessionActive: StateFlow<Boolean> = _isLiveSessionActive.asStateFlow()

    private val _isWakeWordStandby = MutableStateFlow(false)
    val isWakeWordStandby: StateFlow<Boolean> = _isWakeWordStandby.asStateFlow()

    @Volatile
    var onStopLiveRequested: (() -> Unit)? = null

    @Volatile
    internal var activeService: LiveVoiceService? = null

    internal fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun hasMicrophonePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startIfPermitted(context: Context) {
        if (!hasMicrophonePermission(context)) return
        val intent = Intent(context, LiveVoiceService::class.java).apply {
            action = LiveVoiceService.ACTION_START
            putExtra(LiveVoiceService.EXTRA_LIVE_ACTIVE, _isLiveSessionActive.value)
            putExtra(LiveVoiceService.EXTRA_WAKE_STANDBY, _isWakeWordStandby.value)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (_: Exception) {
        }
    }

    fun updateLiveState(context: Context, isLiveActive: Boolean) {
        _isLiveSessionActive.value = isLiveActive
        pushNotificationState(context)
    }

    fun updateWakeStandby(context: Context, isStandby: Boolean) {
        _isWakeWordStandby.value = isStandby
        if (isStandby && !_isServiceRunning.value) {
            startIfPermitted(context)
        } else {
            pushNotificationState(context)
        }
    }

    private fun pushNotificationState(context: Context) {
        if (!hasMicrophonePermission(context)) return
        val isLive = _isLiveSessionActive.value
        val isWake = _isWakeWordStandby.value
        val runningService = activeService
        if (runningService != null) {
            runningService.refreshNotification(isLive, isWake)
            return
        }
        if (!_isServiceRunning.value && !isLive && !isWake) return
        val intent = Intent(context, LiveVoiceService::class.java).apply {
            action = LiveVoiceService.ACTION_UPDATE_STATE
            putExtra(LiveVoiceService.EXTRA_LIVE_ACTIVE, isLive)
            putExtra(LiveVoiceService.EXTRA_WAKE_STANDBY, isWake)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (_: Exception) {
        }
    }

    fun bringAppToFrontOnWake(context: Context) {
        try {
            val intent = Intent(context.applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
            context.applicationContext.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun stop(context: Context) {
        _isLiveSessionActive.value = false
        _isWakeWordStandby.value = false
        val runningService = activeService
        if (runningService != null) {
            runningService.stopFromBus()
            return
        }
        if (!_isServiceRunning.value) return
        val intent = Intent(context, LiveVoiceService::class.java).apply {
            action = LiveVoiceService.ACTION_STOP
        }
        try {
            context.startService(intent)
        } catch (_: Exception) {
            try {
                context.stopService(Intent(context, LiveVoiceService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * Foreground service with foregroundServiceType="microphone" that keeps Gemini Live
 * WebSocket audio streaming and playback alive when the app moves into the background.
 */
class LiveVoiceService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                LiveVoiceServiceBus.onStopLiveRequested?.invoke()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START,
            ACTION_UPDATE_STATE,
            null -> {
                if (!LiveVoiceServiceBus.hasMicrophonePermission(this)) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                val isLiveActive = intent?.getBooleanExtra(
                    EXTRA_LIVE_ACTIVE,
                    LiveVoiceServiceBus.isLiveSessionActive.value
                ) ?: LiveVoiceServiceBus.isLiveSessionActive.value
                val isWakeStandby = intent?.getBooleanExtra(
                    EXTRA_WAKE_STANDBY,
                    LiveVoiceServiceBus.isWakeWordStandby.value
                ) ?: LiveVoiceServiceBus.isWakeWordStandby.value

                ensureNotificationChannel()
                val notification = buildOngoingNotification(isLiveActive, isWakeStandby)
                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                try {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                    LiveVoiceServiceBus.activeService = this
                    LiveVoiceServiceBus.setServiceRunning(true)
                } catch (_: SecurityException) {
                    stopForegroundAndSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    internal fun refreshNotification(isLiveActive: Boolean, isWakeStandby: Boolean = false) {
        try {
            ensureNotificationChannel()
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildOngoingNotification(isLiveActive, isWakeStandby))
        } catch (_: Exception) {
        }
    }

    internal fun stopFromBus() {
        stopForegroundAndSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!LiveVoiceServiceBus.isLiveSessionActive.value &&
            !LiveVoiceServiceBus.isWakeWordStandby.value
        ) {
            stopForegroundAndSelf()
        }
    }

    override fun onDestroy() {
        if (LiveVoiceServiceBus.activeService === this) {
            LiveVoiceServiceBus.activeService = null
        }
        LiveVoiceServiceBus.setServiceRunning(false)
        super.onDestroy()
    }

    private fun stopForegroundAndSelf() {
        if (LiveVoiceServiceBus.activeService === this) {
            LiveVoiceServiceBus.activeService = null
        }
        LiveVoiceServiceBus.setServiceRunning(false)
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.live_voice_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.live_voice_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildOngoingNotification(
        isLiveActive: Boolean,
        isWakeStandby: Boolean = false
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LiveVoiceService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val contentText = when {
            isLiveActive -> getString(R.string.live_voice_notification_active)
            isWakeStandby -> getString(R.string.live_voice_notification_wake)
            else -> getString(R.string.live_voice_notification_ready)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.live_voice_notification_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.live_voice_notification_stop),
                stopIntent
            )
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.voice.ACTION_START_LIVE_VOICE_SERVICE"
        const val ACTION_UPDATE_STATE = "com.example.voice.ACTION_UPDATE_LIVE_VOICE_SERVICE"
        const val ACTION_STOP = "com.example.voice.ACTION_STOP_LIVE_VOICE_SERVICE"
        const val EXTRA_LIVE_ACTIVE = "extra_live_active"
        const val EXTRA_WAKE_STANDBY = "extra_wake_standby"
        private const val CHANNEL_ID = "jarvis_live_voice_mic"
        private const val NOTIFICATION_ID = 4103
    }
}
