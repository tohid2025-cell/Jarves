package com.example.voice

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Briefly mutes Google SpeechRecognizer start/stop chime streams (notification/music/system)
 * ONLY around SpeechRecognizer transitions so hands-free standby and voice turns stay silent.
 * Always auto-restores original stream states via a failsafe timer so volume never stays muted.
 */
class SpeechBeepMuter(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val mutedStreams = mutableSetOf<Int>()
    private var unmuteRunnable: Runnable? = null

    fun muteBriefly(durationMs: Long = 750L) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        synchronized(lock) {
            cancelPendingRestoreLocked()
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            for (stream in TARGET_STREAMS) {
                try {
                    val alreadyMuted = try {
                        am.isStreamMute(stream)
                    } catch (_: Throwable) {
                        false
                    }
                    if (!alreadyMuted) {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                        mutedStreams.add(stream)
                    }
                } catch (_: SecurityException) {
                    // Some devices with active DND block muting STREAM_NOTIFICATION; ignore gracefully
                } catch (_: Throwable) {
                }
            }

            if (mutedStreams.isNotEmpty()) {
                val runnable = Runnable { restoreNow() }
                unmuteRunnable = runnable
                mainHandler.postDelayed(runnable, durationMs.coerceIn(250L, 1200L))
            }
        }
    }

    fun restoreAfterReady(delayMs: Long = 260L) {
        synchronized(lock) {
            if (mutedStreams.isEmpty()) return
            cancelPendingRestoreLocked()
            val runnable = Runnable { restoreNow() }
            unmuteRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs.coerceIn(80L, 500L))
        }
    }

    fun restoreNow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        synchronized(lock) {
            cancelPendingRestoreLocked()
            if (mutedStreams.isEmpty()) return
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                for (stream in mutedStreams) {
                    try {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                    } catch (_: SecurityException) {
                    } catch (_: Throwable) {
                    }
                }
            }
            mutedStreams.clear()
        }
    }

    private fun cancelPendingRestoreLocked() {
        unmuteRunnable?.let { mainHandler.removeCallbacks(it) }
        unmuteRunnable = null
    }

    companion object {
        private val TARGET_STREAMS = intArrayOf(
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_SYSTEM
        )
    }
}
