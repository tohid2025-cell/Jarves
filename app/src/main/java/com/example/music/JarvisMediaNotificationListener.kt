package com.example.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings

enum class MediaTransportAction {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    STOP
}

/**
 * Android NotificationListenerService that lets Jarvis & Maya send Play / Pause / Next
 * transport controls to active media apps (e.g., YouTube Music, Spotify) via MediaSessionManager.
 *
 * Strictly zero notification reading/storage beyond locating active MediaSession controllers.
 */
class JarvisMediaNotificationListener : android.service.notification.NotificationListenerService() {

    companion object {
        private val PREFERRED_MEDIA_PACKAGES = setOf(
            "com.google.android.apps.youtube.music",
            "com.spotify.music",
            "com.apple.android.music",
            "com.amazon.mp3",
            "deezer.android.app",
            "com.soundcloud.android"
        )

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, JarvisMediaNotificationListener::class.java)
            return flat.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == target
            }
        }

        fun openNotificationAccessSettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun getActiveMediaLabel(context: Context): String? {
            val controller = findPreferredController(context) ?: return null
            return controller.packageName
        }

        fun sendTransportAction(context: Context, action: MediaTransportAction): Boolean {
            val controller = findPreferredController(context) ?: return false
            val controls = controller.transportControls
            return try {
                when (action) {
                    MediaTransportAction.PLAY -> controls.play()
                    MediaTransportAction.PAUSE -> controls.pause()
                    MediaTransportAction.NEXT -> controls.skipToNext()
                    MediaTransportAction.PREVIOUS -> controls.skipToPrevious()
                    MediaTransportAction.STOP -> controls.stop()
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun findPreferredController(context: Context): MediaController? {
            if (!isNotificationAccessEnabled(context)) return null
            return try {
                val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    ?: return null
                val component = ComponentName(context, JarvisMediaNotificationListener::class.java)
                val sessions = manager.getActiveSessions(component)
                if (sessions.isEmpty()) return null
                sessions.firstOrNull { it.packageName in PREFERRED_MEDIA_PACKAGES }
                    ?: sessions.firstOrNull()
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            }
        }
    }
}
