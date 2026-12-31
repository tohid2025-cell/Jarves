package com.example.music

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
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.diagnostics.BatteryOptimizationHelper
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileNotFoundException
import java.io.IOException

data class MediaPlaybackState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isPreparing: Boolean = false,
    val currentTrackUri: String? = null,
    val currentTrackTitle: String? = null,
    val currentTrackFormat: String = "",
    val currentTrackBitrateKbps: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastError: String? = null,
    val playlist: List<LocalAudioTrack> = emptyList(),
    val currentIndex: Int = -1
) {
    val hasActiveTrack: Boolean
        get() = !currentTrackUri.isNullOrBlank() && (isPlaying || isPaused || isPreparing)

    val formatBadge: String
        get() = AudioFormatDetector.formatBadge(currentTrackFormat, currentTrackBitrateKbps)
}

/**
 * Pure playlist navigation helper kept unit-testable outside Android framework classes.
 */
object MediaPlaylistNavigator {
    fun nextIndex(currentIndex: Int, size: Int): Int {
        if (size <= 0) return -1
        return if (currentIndex in 0 until size) (currentIndex + 1) % size else 0
    }

    fun previousIndex(currentIndex: Int, size: Int): Int {
        if (size <= 0) return -1
        return if (currentIndex in 0 until size) (currentIndex - 1 + size) % size else size - 1
    }

    /**
     * Finds the next track strictly after [currentIndex] whose URI is not in [failedUris].
     * Returns -1 when the end of the queue is reached or no valid track remains.
     */
    fun findNextValidIndex(
        currentIndex: Int,
        playlistUris: List<String>,
        failedUris: Set<String>
    ): Int {
        if (playlistUris.isEmpty()) return -1
        val start = if (currentIndex >= 0) currentIndex + 1 else 0
        for (i in start until playlistUris.size) {
            val uri = playlistUris[i]
            if (uri.isNotBlank() && uri !in failedUris) {
                return i
            }
        }
        return -1
    }
}

/**
 * Process-scoped state & command bus for [MediaPlaybackService].
 * All in-app buttons, notification buttons, and MediaSession/Bluetooth headset callbacks route
 * through this single controller so playback state stays synchronized everywhere.
 */
object MediaPlaybackBus {
    private val _state = MutableStateFlow(MediaPlaybackState())
    val state: StateFlow<MediaPlaybackState> = _state.asStateFlow()

    @Volatile
    internal var activeService: MediaPlaybackService? = null

    fun setPlaylist(tracks: List<LocalAudioTrack>) {
        val prev = _state.value
        val newIdx = prev.currentTrackUri?.let { uri ->
            tracks.indexOfFirst { it.uriString == uri }
        } ?: -1
        _state.value = prev.copy(playlist = tracks, currentIndex = newIdx)
    }

    internal fun updateState(transform: (MediaPlaybackState) -> MediaPlaybackState) {
        _state.value = transform(_state.value)
    }

    fun clearError() {
        _state.value = _state.value.copy(lastError = null)
    }

    fun logPlayTap(
        track: LocalAudioTrack,
        source: String,
        isLiveVoiceActive: Boolean = false,
        isVoiceSpeaking: Boolean = false,
        isMusicListLoading: Boolean = false
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.MUSIC,
            stage = STAGE_PLAY_TAP,
            component = source,
            message = "PLAY_TAP title=${track.title} uri=${track.uriString.take(160)}"
        )
        if (isLiveVoiceActive) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = STAGE_PLAY_TAP,
                component = source,
                message = "Play tapped while live voice is active (speaking=$isVoiceSpeaking); allowing playback alongside live voice",
                reason = if (isVoiceSpeaking) "voice_speaking_ducking" else "live_voice_active"
            )
        }
        if (isMusicListLoading) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = STAGE_PLAY_TAP,
                component = source,
                message = "Play tapped while music list is still loading; proceeding with selected track",
                reason = "playlist_loading"
            )
        }
    }

    fun playTrack(
        context: Context,
        track: LocalAudioTrack,
        logTap: Boolean = true,
        startPositionMs: Long = 0L
    ) {
        JarvisTerminalLog.recordDebug(
            component = "MediaPlaybackBus",
            function = "playTrack",
            stage = STAGE_PLAY_TAP,
            message = "enter title=${track.title} startPositionMs=$startPositionMs"
        )
        try {
            val appCtx = context.applicationContext
            if (logTap) {
                logPlayTap(track = track, source = "MediaPlaybackBus")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.PERMISSION,
                    stage = STAGE_SERVICE_START,
                    component = "MediaPlaybackBus",
                    message = "POST_NOTIFICATIONS not granted; media notification may be hidden",
                    reason = "Enable notifications for media controls"
                )
            }
            val intent = try {
                Intent(appCtx, MediaPlaybackService::class.java).apply {
                    action = MediaPlaybackService.ACTION_PLAY_TRACK
                    putExtra(MediaPlaybackService.EXTRA_TRACK_URI, track.uriString)
                    putExtra(MediaPlaybackService.EXTRA_TRACK_TITLE, track.title)
                    putExtra(MediaPlaybackService.EXTRA_TRACK_DISPLAY_NAME, track.displayName)
                    putExtra(MediaPlaybackService.EXTRA_TRACK_FORMAT, track.formatLabel)
                    putExtra(MediaPlaybackService.EXTRA_TRACK_BITRATE, track.bitrateKbps)
                    putExtra(MediaPlaybackService.EXTRA_TRACK_DURATION, track.durationMs)
                    if (startPositionMs > 0L) {
                        putExtra(MediaPlaybackService.EXTRA_START_POSITION_MS, startPositionMs)
                    }
                }
            } catch (t: Throwable) {
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.MUSIC,
                    stage = STAGE_SERVICE_START,
                    component = "MediaPlaybackBus",
                    message = "PLAY: build intent failed",
                    throwable = t
                )
                return
            }
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackBus",
                function = "playTrack",
                stage = STAGE_SERVICE_START,
                message = "PLAY: before service start title=${track.title}"
            )
            startOrDeliver(appCtx, intent, allowStartForeground = true, actionLabel = "ACTION_PLAY_TRACK")
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = STAGE_SERVICE_START,
                component = "MediaPlaybackBus",
                message = "PLAY: unexpected error in MediaPlaybackBus.playTrack",
                throwable = t
            )
            _state.value = _state.value.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = false,
                lastError = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            )
        } finally {
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackBus",
                function = "playTrack",
                stage = STAGE_SERVICE_START,
                message = "exit title=${track.title}"
            )
        }
    }

    fun pause(context: Context): Boolean {
        val svc = activeService
        if (svc != null) {
            svc.handlePause()
            return true
        }
        if (!_state.value.hasActiveTrack) return false
        val intent = Intent(context.applicationContext, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_PAUSE
        }
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = false, actionLabel = "ACTION_PAUSE")
    }

    fun resume(context: Context): Boolean {
        val svc = activeService
        if (svc != null && (_state.value.isPaused || _state.value.isPlaying)) {
            svc.handleResume()
            return true
        }
        if (!_state.value.hasActiveTrack) return false
        val intent = Intent(context.applicationContext, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_RESUME
        }
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = true, actionLabel = "ACTION_RESUME")
    }

    fun seekTo(context: Context, positionMs: Long, source: String = "mini_player"): Boolean {
        val clampedTarget = positionMs.coerceAtLeast(0L)
        val svc = activeService
        if (svc != null) {
            return svc.handleSeekTo(clampedTarget, source = source, deltaMs = null)
        }
        val cur = _state.value
        if (!cur.hasActiveTrack) return false
        val intent = Intent(context.applicationContext, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_SEEK
            putExtra(MediaPlaybackService.EXTRA_SEEK_POSITION_MS, clampedTarget)
            putExtra(MediaPlaybackService.EXTRA_SEEK_SOURCE, source)
        }
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = false, actionLabel = "ACTION_SEEK")
    }

    fun seekRelative(context: Context, deltaMs: Long, source: String = "mini_player"): Boolean {
        val (curPos, curDur) = pollPlaybackPosition()
        val rawTarget = (curPos + deltaMs).coerceAtLeast(0L)
        val target = if (curDur > 0L) rawTarget.coerceAtMost(curDur) else rawTarget
        val svc = activeService
        if (svc != null) {
            return svc.handleSeekTo(target, source = source, deltaMs = deltaMs)
        }
        val cur = _state.value
        if (!cur.hasActiveTrack) return false
        val intent = Intent(context.applicationContext, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_SEEK
            putExtra(MediaPlaybackService.EXTRA_SEEK_POSITION_MS, target)
            putExtra(MediaPlaybackService.EXTRA_SEEK_DELTA_MS, deltaMs)
            putExtra(MediaPlaybackService.EXTRA_SEEK_SOURCE, source)
        }
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = false, actionLabel = "ACTION_SEEK")
    }

    fun playNext(context: Context): LocalAudioTrack? = skipRelative(context, forward = true)

    fun playPrevious(context: Context): LocalAudioTrack? = skipRelative(context, forward = false)

    private fun skipRelative(context: Context, forward: Boolean): LocalAudioTrack? {
        val cur = _state.value
        val list = cur.playlist
        val direction = if (forward) "next" else "previous"
        if (list.isEmpty()) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = STAGE_PLAY_TAP,
                component = "MediaPlaybackBus",
                message = "Cannot skip to $direction track: playlist is empty"
            )
            return null
        }
        val targetIndex = if (forward) {
            MediaPlaylistNavigator.nextIndex(cur.currentIndex, list.size)
        } else {
            MediaPlaylistNavigator.previousIndex(cur.currentIndex, list.size)
        }
        val targetTrack = list[targetIndex]
        val svc = activeService
        if (svc != null) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = STAGE_PLAY_TAP,
                component = "MediaPlaybackBus",
                message = "SKIP_${direction.uppercase()} title=${targetTrack.title} uri=${targetTrack.uriString.take(160)}"
            )
            svc.clearFailedTrackHistory()
            svc.promoteForegroundOrLog(title = targetTrack.title, isPlaying = true)
            svc.handlePlayTrack(targetTrack, isAutoAdvance = false)
        } else {
            playTrack(context, targetTrack)
        }
        return targetTrack
    }

    fun stop(context: Context) {
        val svc = activeService
        if (svc != null) {
            svc.handleStop()
            return
        }
        _state.value = _state.value.copy(
            isPlaying = false,
            isPaused = false,
            isPreparing = false,
            currentTrackUri = null,
            currentTrackTitle = null,
            currentIndex = -1
        )
        runCatching {
            context.applicationContext.stopService(Intent(context.applicationContext, MediaPlaybackService::class.java))
        }
    }

    private fun startOrDeliver(
        context: Context,
        intent: Intent,
        allowStartForeground: Boolean,
        actionLabel: String
    ): Boolean {
        val useFgs = allowStartForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        return try {
            if (useFgs) {
                ContextCompat.startForegroundService(context, intent)
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.MUSIC,
                    stage = STAGE_SERVICE_START,
                    component = "MediaPlaybackBus",
                    message = "SERVICE_START startForegroundService succeeded action=$actionLabel"
                )
            } else {
                val component = context.startService(intent)
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.MUSIC,
                    stage = STAGE_SERVICE_START,
                    component = "MediaPlaybackBus",
                    message = "SERVICE_START startService action=$actionLabel component=${component?.shortClassName ?: "null"}"
                )
            }
            true
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message ?: "Unable to start MediaPlaybackService"}"
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = STAGE_SERVICE_START,
                component = "MediaPlaybackBus",
                message = "SERVICE_START failed action=$actionLabel",
                throwable = t,
                reason = reason
            )
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = STAGE_SERVICE_START,
                component = "MediaPlaybackBus",
                message = "Failed to start MediaPlaybackService ($actionLabel)",
                throwable = t,
                reason = reason
            )
            _state.value = _state.value.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = false,
                lastError = reason
            )
            false
        }
    }

    fun pollPlaybackPosition(): Pair<Long, Long> {
        val svc = activeService
        if (svc != null) {
            return svc.currentPositionAndDuration()
        }
        val cur = _state.value
        return cur.positionMs to cur.durationMs
    }

    const val STAGE_PLAY_TAP = "PLAY_TAP"
    const val STAGE_SERVICE_START = "SERVICE_START"
    const val STAGE_SERVICE_STOPPED = "SERVICE_STOPPED"
    const val STAGE_FGS_START = "FGS_START"
    const val STAGE_PREPARE = "PREPARE"
    const val STAGE_PLAY_START = "PLAY_START"
    const val STAGE_PLAY_FAILED = "PLAY_FAILED"
    const val STAGE_AUTO_NEXT = "AUTO_NEXT"
    const val STAGE_QUEUE_FINISHED = "QUEUE_FINISHED"
    const val STAGE_AUDIO_FOCUS_GAIN = "AUDIO_FOCUS_GAIN"
    const val STAGE_AUDIO_FOCUS_LOSS = "AUDIO_FOCUS_LOSS"
    const val STAGE_MINI_PLAYER_SHOW = "MINI_PLAYER_SHOW"
    const val STAGE_MINI_PLAYER_HIDE = "MINI_PLAYER_HIDE"
    const val STAGE_MUSIC_SEEK = MusicVoiceCommands.STAGE_MUSIC_SEEK
}

/**
 * Foreground Service (`foregroundServiceType="mediaPlayback"`) owning local offline SAF
 * audio playback, AudioFocus, MediaSession, and MediaStyle notification transport controls
 * (Previous, Play/Pause, Next, Stop).
 *
 * Strictly manual pick + play; voice commands only send transport controls via MediaSession.
 */
class MediaPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var pausedByTransientFocusLoss = false
    @Volatile
    private var stoppedByUser = false
    private var isForegroundStarted = false
    private val failedUrisInSession = mutableSetOf<String>()
    private var attemptToken = 0L
    private var lastHandledFailureToken = -1L
    @Volatile
    private var pendingStartPositionMs = 0L

    internal fun clearFailedTrackHistory() {
        failedUrisInSession.clear()
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.MUSIC,
                    stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_GAIN,
                    component = "MediaPlaybackService",
                    message = "Audio focus regained (stoppedByUser=$stoppedByUser, resume=$pausedByTransientFocusLoss)"
                )
                if (pausedByTransientFocusLoss && !stoppedByUser) {
                    pausedByTransientFocusLoss = false
                    handleResume()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Keep music playing softly when live voice uses AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK.
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.MUSIC,
                    stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_LOSS,
                    component = "MediaPlaybackService",
                    message = "Audio focus ducked to 25% (transient can duck)"
                )
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlayerActuallyPlaying()) {
                    pausedByTransientFocusLoss = true
                    pauseInternal(keepNotification = true)
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.MUSIC,
                        stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_LOSS,
                        component = "MediaPlaybackService",
                        message = "Paused temporarily: transient audio focus loss"
                    )
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                if (isPlayerActuallyPlaying()) {
                    pauseInternal(keepNotification = true)
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.MUSIC,
                        stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_LOSS,
                        component = "MediaPlaybackService",
                        message = "Paused: permanent audio focus lost"
                    )
                } else {
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.MUSIC,
                        stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_LOSS,
                        component = "MediaPlaybackService",
                        message = "Audio focus lost"
                    )
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        MediaPlaybackBus.activeService = this
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ensureNotificationChannel()
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.SERVICE,
            stage = MediaPlaybackBus.STAGE_SERVICE_START,
            component = "MediaPlaybackService",
            message = "MediaPlaybackService created"
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        JarvisTerminalLog.recordDebug(
            component = "MediaPlaybackService",
            function = "onStartCommand",
            stage = MediaPlaybackBus.STAGE_SERVICE_START,
            message = "enter action=${intent?.action ?: "null"} startId=$startId sdk=${Build.VERSION.SDK_INT}"
        )
        MediaPlaybackBus.activeService = this
        try {
            ensureNotificationChannel()
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "PLAY: ensureNotificationChannel failed",
                throwable = t
            )
        }
        val action = intent?.action.orEmpty()
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.SERVICE,
            stage = MediaPlaybackBus.STAGE_SERVICE_START,
            component = "MediaPlaybackService",
            message = "onStartCommand action=${action.ifBlank { "null" }} startId=$startId"
        )
        when (action) {
            ACTION_PLAY_TRACK -> {
                try {
                    val uri = intent?.getStringExtra(EXTRA_TRACK_URI).orEmpty()
                    val title = intent?.getStringExtra(EXTRA_TRACK_TITLE).orEmpty()
                    val displayName = intent?.getStringExtra(EXTRA_TRACK_DISPLAY_NAME).orEmpty()
                    if (uri.isBlank()) {
                        promoteForegroundOrLog(
                            title = title.ifBlank { getString(R.string.music_notif_idle_title) },
                            isPlaying = false
                        )
                        reportPrepareFailureAndAdvance(
                            trackUri = "",
                            trackTitle = title.ifBlank { "unknown" },
                            throwable = IllegalArgumentException("Empty track URI"),
                            reason = "step=empty_uri Cannot play track because its URI is empty",
                            stepName = "empty_uri",
                            token = ++attemptToken
                        )
                    } else {
                        val track = LocalAudioTrack(
                            uriString = uri,
                            displayName = displayName.ifBlank { title.ifBlank { "track" } },
                            title = title.ifBlank { displayName.ifBlank { "Track" } },
                            formatLabel = intent?.getStringExtra(EXTRA_TRACK_FORMAT).orEmpty(),
                            bitrateKbps = intent?.getIntExtra(EXTRA_TRACK_BITRATE, 0) ?: 0,
                            durationMs = intent?.getLongExtra(EXTRA_TRACK_DURATION, 0L) ?: 0L
                        )
                        // Manual play starts a fresh failure-skip set and clears stop guard.
                        stoppedByUser = false
                        clearFailedTrackHistory()
                        val startPosMs = (intent?.getLongExtra(EXTRA_START_POSITION_MS, 0L) ?: 0L).coerceAtLeast(0L)
                        // Activate single MediaSession and promote to foreground immediately (within 5s window).
                        promoteForegroundOrLog(title = track.title, isPlaying = true, sessionState = PlaybackState.STATE_BUFFERING)
                        handlePlayTrack(track, isAutoAdvance = false, startPositionMs = startPosMs)
                    }
                } catch (t: Throwable) {
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.MUSIC,
                        stage = MediaPlaybackBus.STAGE_FGS_START,
                        component = "MediaPlaybackService",
                        message = "PLAY: onStartCommand ACTION_PLAY_TRACK failed",
                        throwable = t
                    )
                }
            }
            ACTION_PAUSE -> handlePause()
            ACTION_RESUME -> {
                val curTitle = MediaPlaybackBus.state.value.currentTrackTitle
                    ?: getString(R.string.music_notif_idle_title)
                promoteForegroundOrLog(title = curTitle, isPlaying = true, sessionState = PlaybackState.STATE_BUFFERING)
                handleResume()
            }
            ACTION_NEXT -> {
                val next = MediaPlaybackBus.playNext(this)
                if (next == null && !MediaPlaybackBus.state.value.hasActiveTrack) {
                    handleStop()
                }
            }
            ACTION_PREVIOUS -> {
                val prev = MediaPlaybackBus.playPrevious(this)
                if (prev == null && !MediaPlaybackBus.state.value.hasActiveTrack) {
                    handleStop()
                }
            }
            ACTION_SEEK -> {
                val targetPos = (intent?.getLongExtra(EXTRA_SEEK_POSITION_MS, 0L) ?: 0L).coerceAtLeast(0L)
                val deltaExtra = if (intent?.hasExtra(EXTRA_SEEK_DELTA_MS) == true) {
                    intent.getLongExtra(EXTRA_SEEK_DELTA_MS, 0L)
                } else {
                    null
                }
                val source = intent?.getStringExtra(EXTRA_SEEK_SOURCE).orEmpty().ifBlank { "intent" }
                handleSeekTo(targetPos, source = source, deltaMs = deltaExtra)
            }
            ACTION_STOP -> handleStop()
            else -> {
                val cur = MediaPlaybackBus.state.value
                if (!cur.hasActiveTrack) {
                    stopForegroundAndSelf()
                }
            }
        }
        JarvisTerminalLog.recordDebug(
            component = "MediaPlaybackService",
            function = "onStartCommand",
            stage = MediaPlaybackBus.STAGE_SERVICE_START,
            message = "exit action=${action.ifBlank { "null" }}"
        )
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing if user swipes or navigates home while music is active.
        if (!MediaPlaybackBus.state.value.isPlaying) {
            super.onTaskRemoved(rootIntent)
        }
    }

    override fun onDestroy() {
        val prevState = MediaPlaybackBus.state.value
        val unexpectedStop = !stoppedByUser && (prevState.isPlaying || prevState.isPreparing)
        val miuiRisk = BatteryOptimizationHelper.isMiuiManufacturer()
        if (unexpectedStop) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.SERVICE,
                stage = MediaPlaybackBus.STAGE_SERVICE_STOPPED,
                component = "MediaPlaybackService",
                message = "SERVICE_STOPPED unexpected while playing=${prevState.isPlaying} miuiRisk=$miuiRisk title=${prevState.currentTrackTitle.orEmpty()}",
                reason = if (miuiRisk) "miui_background_stop" else "service_destroyed_while_active"
            )
        }
        releasePlayer()
        abandonAudioFocus()
        releaseMediaSession(reason = "service_destroyed")
        if (MediaPlaybackBus.activeService === this) {
            MediaPlaybackBus.activeService = null
        }
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.SERVICE,
            component = "MediaPlaybackService",
            message = "MediaPlaybackService destroyed unexpected=$unexpectedStop miuiRisk=$miuiRisk"
        )
        super.onDestroy()
    }

    private fun initMediaSession() {
        if (mediaSession != null) return
        runCatching {
            val session = MediaSession(this, "JarvisLocalMusic").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onPlay")
                        handleResume()
                    }

                    override fun onPause() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onPause")
                        handlePause()
                    }

                    override fun onSkipToNext() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onSkipToNext")
                        MediaPlaybackBus.playNext(this@MediaPlaybackService)
                    }

                    override fun onSkipToPrevious() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onSkipToPrevious")
                        MediaPlaybackBus.playPrevious(this@MediaPlaybackService)
                    }

                    override fun onSeekTo(pos: Long) {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onSeekTo pos=$pos")
                        handleSeekTo(pos, source = "media_session", deltaMs = null)
                    }

                    override fun onStop() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onStop")
                        handleStop()
                    }
                })
                isActive = true
            }
            mediaSession = session
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_CREATE",
                component = "MediaPlaybackService",
                message = "MediaSession created and activated (isActive=true)"
            )
            updateMediaSessionState(
                title = MediaPlaybackBus.state.value.currentTrackTitle,
                isPlaying = false,
                isPaused = false,
                keepActive = true
            )
        }.onFailure { t ->
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_CREATE",
                component = "MediaPlaybackService",
                message = "Failed to initialize MediaSession: ${t.javaClass.simpleName}",
                reason = t.message.orEmpty()
            )
        }
    }

    private fun ensureMediaSessionActive() {
        if (mediaSession == null) {
            initMediaSession()
            return
        }
        runCatching {
            val session = mediaSession ?: return
            if (!session.isActive) {
                session.isActive = true
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.MEDIA_SESSION,
                    stage = "SESSION_ACTIVE",
                    component = "MediaPlaybackService",
                    message = "MediaSession activated (isActive=true)"
                )
            }
        }.onFailure { t ->
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_ACTIVE",
                component = "MediaPlaybackService",
                message = "Failed to activate MediaSession: ${t.javaClass.simpleName}",
                reason = t.message.orEmpty()
            )
        }
    }

    private fun releaseMediaSession(reason: String) {
        val session = mediaSession ?: return
        mediaSession = null
        runCatching {
            session.isActive = false
            session.release()
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_RELEASE",
                component = "MediaPlaybackService",
                message = "MediaSession released (reason=$reason)"
            )
        }.onFailure { t ->
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_RELEASE",
                component = "MediaPlaybackService",
                message = "Failed to release MediaSession: ${t.javaClass.simpleName}",
                reason = t.message.orEmpty()
            )
        }
    }

    internal fun handlePlayTrack(
        track: LocalAudioTrack,
        isAutoAdvance: Boolean = false,
        startPositionMs: Long = 0L
    ) {
        val currentToken = ++attemptToken
        pendingStartPositionMs = startPositionMs.coerceAtLeast(0L)
        JarvisTerminalLog.recordDebug(
            component = "MediaPlaybackService",
            function = "handlePlayTrack",
            stage = MediaPlaybackBus.STAGE_PREPARE,
            message = "enter title=${track.title} autoAdvance=$isAutoAdvance startPositionMs=$pendingStartPositionMs token=$currentToken"
        )
        try {
            releasePlayer()
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_PREPARE,
                component = "MediaPlaybackService",
                message = "PLAY: releasePlayer before prepare failed",
                throwable = t
            )
        }
        if (!isAutoAdvance) {
            stoppedByUser = false
        }
        pausedByTransientFocusLoss = false

        val playlist = MediaPlaybackBus.state.value.playlist
        val idx = playlist.indexOfFirst { it.uriString == track.uriString }
        val resolvedFormat = track.formatLabel.ifBlank { AudioFormatDetector.formatFromExtension(track.displayName) }

        MediaPlaybackBus.updateState {
            it.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = true,
                currentTrackUri = track.uriString,
                currentTrackTitle = track.title,
                currentTrackFormat = resolvedFormat,
                currentTrackBitrateKbps = track.bitrateKbps,
                positionMs = 0L,
                durationMs = track.durationMs,
                lastError = if (isAutoAdvance) it.lastError else null,
                currentIndex = if (idx >= 0) idx else it.currentIndex
            )
        }

        JarvisTerminalLog.recordOk(
            category = TerminalCategory.MUSIC,
            stage = MediaPlaybackBus.STAGE_PREPARE,
            component = "MediaPlaybackService",
            message = "PREPARE started title=${track.title} uri=${track.uriString.take(160)}"
        )

        val parsedUri = try {
            Uri.parse(track.uriString)
        } catch (e: Exception) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "PLAY: parse SAF URI failed - Invalid file URI syntax",
                stepName = "parse_uri",
                token = currentToken
            )
            return
        }

        val hasPersistedGrant = try {
            contentResolver.persistedUriPermissions.any {
                it.isReadPermission && parsedUri.toString().startsWith(it.uri.toString().substringBeforeLast("/document/"))
            }
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.PERMISSION,
                stage = MediaPlaybackBus.STAGE_PREPARE,
                component = "MediaPlaybackService",
                message = "PLAY: check persistedUriPermissions failed",
                throwable = t
            )
            false
        }
        val hasDirectUriGrant = runCatching {
            checkUriPermission(
                parsedUri,
                Process.myPid(),
                Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val persistedCount = runCatching { contentResolver.persistedUriPermissions.size }.getOrDefault(-1)
        if (!hasPersistedGrant && !hasDirectUriGrant) {
            FilePickAndPermissionLogger.logPermissionMissing(
                permissionName = "saf_music_uri",
                source = "MediaPlaybackService.handlePlayTrack"
            )
            MusicPlaybackGuard.logPlayFailed(
                trackTitle = track.title,
                reason = "missing_saf_permission",
                component = "MediaPlaybackService.handlePlayTrack"
            )
            reportError(
                track.title,
                SecurityException("Missing SAF read permission"),
                getString(R.string.music_perm_saf_required),
                stage = MediaPlaybackBus.STAGE_PLAY_FAILED,
                errorCode = -1001
            )
            return
        }
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.MUSIC,
            stage = MediaPlaybackBus.STAGE_PREPARE,
            component = "MediaPlaybackService",
            message = "PREPARE opening SAF fd persistedGrant=$hasPersistedGrant directGrant=$hasDirectUriGrant persistedCount=$persistedCount title=${track.title}"
        )

        val pfd = try {
            contentResolver.openFileDescriptor(parsedUri, "r")
        } catch (e: SecurityException) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "errorCode=SECURITY_EXCEPTION Folder permission lost or denied (${e.message ?: "no detail"}). Please re-pick your Music folder in Settings.",
                stepName = "open_fd_security",
                token = currentToken,
                errorCode = -1001
            )
            return
        } catch (e: FileNotFoundException) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "errorCode=FILE_NOT_FOUND Audio file not found (moved or deleted): ${track.displayName}",
                stepName = "open_fd_not_found",
                token = currentToken,
                errorCode = -1002
            )
            return
        } catch (e: IllegalArgumentException) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "errorCode=INVALID_URI Invalid SAF document URI: ${e.message ?: track.displayName}",
                stepName = "open_fd_invalid_uri",
                token = currentToken,
                errorCode = -1003
            )
            return
        } catch (e: Exception) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "errorCode=OPEN_FD_ERROR Could not open audio file descriptor: ${e.javaClass.simpleName}: ${e.message ?: track.displayName}",
                stepName = "open_fd",
                token = currentToken,
                errorCode = -1004
            )
            return
        }

        if (pfd == null) {
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = IOException("openFileDescriptor returned null"),
                reason = "errorCode=NULL_PFD System returned null ParcelFileDescriptor for ${track.displayName}",
                stepName = "open_fd_null",
                token = currentToken,
                errorCode = -1005
            )
            return
        }
        if (runCatching { pfd.statSize }.getOrDefault(-1L) == 0L) {
            runCatching { pfd.close() }
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = IOException("0-byte audio file"),
                reason = "skipped: 0 bytes (${track.displayName})",
                stepName = "zero_bytes_check",
                token = currentToken,
                errorCode = -1006
            )
            return
        }
        activePfd = pfd

        if (!requestAudioFocusWithRetry()) {
            releaseActivePfd()
            reportError(
                track.title,
                IllegalStateException("Audio focus denied"),
                getString(R.string.music_audio_focus_busy),
                stage = MediaPlaybackBus.STAGE_PLAY_FAILED
            )
            return
        }

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                // Keep ParcelFileDescriptor alive until prepared/error/release (fixes API 29 SAF IO races).
                setDataSource(pfd.fileDescriptor)
                setOnPreparedListener { preparedPlayer ->
                    if (mediaPlayer !== preparedPlayer || attemptToken != currentToken) return@setOnPreparedListener
                    releaseActivePfd()
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.MUSIC,
                        stage = MediaPlaybackBus.STAGE_PREPARE,
                        component = "MediaPlaybackService",
                        message = "PREPARE succeeded title=${track.title} durationMs=${runCatching { preparedPlayer.duration }.getOrDefault(-1)}"
                    )
                    JarvisTerminalLog.recordDebug(
                        component = "MediaPlaybackService",
                        function = "onPrepared",
                        stage = MediaPlaybackBus.STAGE_PLAY_START,
                        message = "enter title=${track.title}"
                    )
                    try {
                        val preparedDur = runCatching { preparedPlayer.duration.toLong() }.getOrDefault(0L).coerceAtLeast(0L)
                        val startPos = pendingStartPositionMs
                        pendingStartPositionMs = 0L
                        val clampedStart = if (startPos > 0L) {
                            if (preparedDur > 0L) startPos.coerceAtMost((preparedDur - 250L).coerceAtLeast(0L)) else startPos
                        } else {
                            0L
                        }
                        if (clampedStart > 0L) {
                            runCatching { preparedPlayer.seekTo(clampedStart.toInt()) }
                            MusicVoiceCommands.logMusicSeek(positionMs = clampedStart, source = "deferred_start")
                        }
                        preparedPlayer.setVolume(1.0f, 1.0f)
                        preparedPlayer.start()
                        MediaPlaybackBus.updateState {
                            it.copy(
                                isPlaying = true,
                                isPaused = false,
                                isPreparing = false,
                                positionMs = clampedStart,
                                durationMs = if (preparedDur > 0L) preparedDur else it.durationMs,
                                lastError = null
                            )
                        }
                        ensureMediaSessionActive()
                        updateMediaSessionState(title = track.title, isPlaying = true, isPaused = false, keepActive = true)
                        promoteForegroundOrLog(title = track.title, isPlaying = true)
                        val miuiRisk = BatteryOptimizationHelper.isMiuiManufacturer()
                        JarvisTerminalLog.recordOk(
                            category = TerminalCategory.MUSIC,
                            stage = MediaPlaybackBus.STAGE_PLAY_START,
                            component = "MediaPlaybackService",
                            message = "PLAY_START audible playback started title=${track.title} miuiBgRisk=$miuiRisk"
                        )
                    } catch (e: Exception) {
                        reportError(track.title, e, "PLAY: Failed to start MediaPlayer", stage = MediaPlaybackBus.STAGE_PLAY_START)
                    } finally {
                        JarvisTerminalLog.recordDebug(
                            component = "MediaPlaybackService",
                            function = "onPrepared",
                            stage = MediaPlaybackBus.STAGE_PLAY_START,
                            message = "exit title=${track.title}"
                        )
                    }
                }
                setOnCompletionListener { completedPlayer ->
                    if (mediaPlayer !== completedPlayer || attemptToken != currentToken) return@setOnCompletionListener
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.MUSIC,
                        component = "MediaPlaybackService",
                        message = "Track finished: ${track.title}"
                    )
                    val curList = MediaPlaybackBus.state.value.playlist
                    if (curList.size > 1) {
                        MediaPlaybackBus.playNext(this@MediaPlaybackService)
                    } else {
                        MediaPlaybackBus.updateState {
                            it.copy(isPlaying = false, isPaused = false, isPreparing = false)
                        }
                        updateMediaSessionState(title = track.title, isPlaying = false, isPaused = false, keepActive = true)
                        refreshNotification(title = track.title, isPlaying = false)
                    }
                }
                setOnErrorListener { erroredPlayer, what, extra ->
                    if (mediaPlayer !== erroredPlayer || attemptToken != currentToken) return@setOnErrorListener true
                    val reason = describeMediaPlayerError(what, extra)
                    releasePlayer()
                    reportPrepareFailureAndAdvance(
                        trackUri = track.uriString,
                        trackTitle = track.title,
                        throwable = IllegalStateException("MediaPlayer($what/$extra)"),
                        reason = reason,
                        stepName = "media_player_error",
                        token = currentToken,
                        errorCode = extra
                    )
                    true
                }
                JarvisTerminalLog.recordDebug(
                    component = "MediaPlaybackService",
                    function = "handlePlayTrack",
                    stage = MediaPlaybackBus.STAGE_PREPARE,
                    message = "PLAY: before prepareAsync title=${track.title}"
                )
                prepareAsync()
            }
            mediaPlayer = mp
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackService",
                function = "handlePlayTrack",
                stage = MediaPlaybackBus.STAGE_PREPARE,
                message = "exit (prepareAsync dispatched) title=${track.title}"
            )
        } catch (e: Exception) {
            releasePlayer()
            reportPrepareFailureAndAdvance(
                trackUri = track.uriString,
                trackTitle = track.title,
                throwable = e,
                reason = "PLAY: Failed to prepare audio file: ${e.javaClass.simpleName}: ${e.message ?: track.displayName}",
                stepName = "set_data_source_or_prepare",
                token = currentToken
            )
        }
    }

    internal fun handlePause() {
        pausedByTransientFocusLoss = false
        pauseInternal(keepNotification = true)
    }

    private fun pauseInternal(keepNotification: Boolean) {
        val mp = mediaPlayer
        val title = MediaPlaybackBus.state.value.currentTrackTitle
        if (mp == null) {
            MediaPlaybackBus.updateState { it.copy(isPlaying = false, isPaused = false, isPreparing = false) }
            return
        }
        try {
            if (mp.isPlaying) {
                mp.pause()
            }
            MediaPlaybackBus.updateState { it.copy(isPlaying = false, isPaused = true, isPreparing = false) }
            updateMediaSessionState(title = title, isPlaying = false, isPaused = true, keepActive = true)
            if (keepNotification && !title.isNullOrBlank()) {
                refreshNotification(title = title, isPlaying = false)
            }
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                component = "MediaPlaybackService",
                message = "Paused: ${title ?: "track"}"
            )
        } catch (e: Exception) {
            reportError(title ?: "track", e, "Failed to pause MediaPlayer", stage = MediaPlaybackBus.STAGE_PLAY_START)
        }
    }

    internal fun handleResume() {
        val cur = MediaPlaybackBus.state.value
        val mp = mediaPlayer
        if (mp == null) {
            val uri = cur.currentTrackUri
            val title = cur.currentTrackTitle
            if (!uri.isNullOrBlank() && !title.isNullOrBlank()) {
                handlePlayTrack(LocalAudioTrack(uri, title, title))
            } else {
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.MUSIC,
                    stage = MediaPlaybackBus.STAGE_PLAY_START,
                    component = "MediaPlaybackService",
                    message = "Resume ignored: no track loaded"
                )
            }
            return
        }
        if (!requestAudioFocusWithRetry()) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_PLAY_FAILED,
                component = "MediaPlaybackService",
                message = "PLAY_FAILED Cannot resume: audio focus denied",
                reason = getString(R.string.music_audio_focus_busy)
            )
            return
        }
        try {
            mp.setVolume(1.0f, 1.0f)
            if (!mp.isPlaying) {
                mp.start()
            }
            pausedByTransientFocusLoss = false
            MediaPlaybackBus.updateState {
                it.copy(isPlaying = true, isPaused = false, isPreparing = false, lastError = null)
            }
            val title = cur.currentTrackTitle ?: getString(R.string.music_notif_idle_title)
            ensureMediaSessionActive()
            updateMediaSessionState(title = title, isPlaying = true, isPaused = false, keepActive = true)
            promoteForegroundOrLog(title = title, isPlaying = true)
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_PLAY_START,
                component = "MediaPlaybackService",
                message = "PLAY_START resumed title=$title"
            )
        } catch (e: Exception) {
            reportError(cur.currentTrackTitle ?: "track", e, "Failed to resume MediaPlayer", stage = MediaPlaybackBus.STAGE_PLAY_START)
        }
    }

    internal fun handleSeekTo(
        positionMs: Long,
        source: String = "player",
        deltaMs: Long? = null
    ): Boolean {
        val mp = mediaPlayer
        val cur = MediaPlaybackBus.state.value
        val dur = if (mp != null) {
            runCatching { mp.duration.toLong() }.getOrDefault(cur.durationMs).coerceAtLeast(0L)
        } else {
            cur.durationMs.coerceAtLeast(0L)
        }
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        if (mp == null) {
            if (!cur.hasActiveTrack) return false
            pendingStartPositionMs = clamped
            MediaPlaybackBus.updateState { it.copy(positionMs = clamped) }
            MusicVoiceCommands.logMusicSeek(positionMs = clamped, deltaMs = deltaMs, source = source)
            return true
        }
        return try {
            mp.seekTo(clamped.toInt())
            MediaPlaybackBus.updateState { it.copy(positionMs = clamped) }
            updateMediaSessionState(
                title = cur.currentTrackTitle,
                isPlaying = cur.isPlaying,
                isPaused = cur.isPaused,
                keepActive = cur.hasActiveTrack
            )
            MusicVoiceCommands.logMusicSeek(positionMs = clamped, deltaMs = deltaMs, source = source)
            true
        } catch (e: Exception) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_MUSIC_SEEK,
                component = "MediaPlaybackService",
                message = "Seek failed source=$source: ${e.javaClass.simpleName}",
                reason = e.message.orEmpty()
            )
            false
        }
    }

    internal fun handleStop() {
        stoppedByUser = true
        attemptToken++
        pausedByTransientFocusLoss = false
        clearFailedTrackHistory()
        releasePlayer()
        abandonAudioFocus()
        MediaPlaybackBus.updateState {
            it.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = false,
                currentTrackUri = null,
                currentTrackTitle = null,
                currentTrackFormat = "",
                currentTrackBitrateKbps = 0,
                positionMs = 0L,
                durationMs = 0L,
                currentIndex = -1
            )
        }
        updateMediaSessionState(title = null, isPlaying = false, isPaused = false, keepActive = false)
        releaseMediaSession(reason = "playback_stopped")
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.MUSIC,
            component = "MediaPlaybackService",
            message = "Local music stopped"
        )
        stopForegroundAndSelf()
    }

    private fun reportPrepareFailureAndAdvance(
        trackUri: String,
        trackTitle: String,
        throwable: Throwable,
        reason: String,
        stepName: String,
        token: Long,
        errorCode: Int? = null
    ) {
        // Ensure auto-next is called at most once per failed prepare attempt.
        if (lastHandledFailureToken == token) return
        lastHandledFailureToken = token

        if (trackUri.isNotBlank()) {
            failedUrisInSession.add(trackUri)
        }
        val curState = MediaPlaybackBus.state.value
        val activeFmt = curState.currentTrackFormat.ifBlank {
            AudioFormatDetector.formatFromExtension(trackTitle)
        }.ifBlank { "UNKNOWN" }
        val skippedUiMessage = getString(R.string.music_format_unsupported)
        MediaPlaybackBus.updateState {
            it.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = false,
                lastError = skippedUiMessage
            )
        }
        JarvisTerminalLog.recordFailure(
            category = TerminalCategory.MUSIC,
            stage = AudioFormatDetector.STAGE_FORMAT_UNSUPPORTED,
            component = "MediaPlaybackService",
            message = "format=$activeFmt step=$stepName ($trackTitle): ${throwable.javaClass.simpleName} ${throwable.message.orEmpty()}".trim(),
            throwable = throwable,
            reason = reason,
            httpStatusOrCloseCode = errorCode
        )

        if (stoppedByUser) {
            return
        }
        val playlist = curState.playlist
        val nextValidIdx = MediaPlaylistNavigator.findNextValidIndex(
            currentIndex = curState.currentIndex,
            playlistUris = playlist.map { it.uriString },
            failedUris = failedUrisInSession
        )
        if (nextValidIdx in playlist.indices) {
            val nextTrack = playlist[nextValidIdx]
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_AUTO_NEXT,
                component = "MediaPlaybackService",
                message = "AUTO_NEXT skipping failed track ($trackTitle) -> ${nextTrack.title} (idx=$nextValidIdx)"
            )
            MediaPlaybackBus.updateState { it.copy(currentIndex = nextValidIdx) }
            promoteForegroundOrLog(
                title = nextTrack.title,
                isPlaying = true,
                sessionState = PlaybackState.STATE_BUFFERING
            )
            handlePlayTrack(nextTrack, isAutoAdvance = true)
        } else {
            pausedByTransientFocusLoss = false
            releasePlayer()
            abandonAudioFocus()
            MediaPlaybackBus.updateState {
                it.copy(
                    isPlaying = false,
                    isPaused = false,
                    isPreparing = false,
                    currentTrackUri = null,
                    currentTrackTitle = null,
                    currentIndex = -1,
                    lastError = skippedUiMessage
                )
            }
            updateMediaSessionState(title = null, isPlaying = false, isPaused = false, keepActive = false)
            releaseMediaSession(reason = "queue_finished")
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_QUEUE_FINISHED,
                component = "MediaPlaybackService",
                message = "queue finished"
            )
            stopForegroundAndSelf()
        }
    }

    private fun reportError(
        trackTitle: String,
        throwable: Throwable,
        reason: String,
        stage: String = MediaPlaybackBus.STAGE_PREPARE,
        errorCode: Int? = null
    ) {
        val formatted = "${throwable.javaClass.simpleName}: $reason"
        MediaPlaybackBus.updateState {
            it.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = false,
                lastError = formatted
            )
        }
        JarvisTerminalLog.recordFailure(
            category = TerminalCategory.MUSIC,
            stage = MediaPlaybackBus.STAGE_PLAY_FAILED,
            component = "MediaPlaybackService",
            message = "PLAY_FAILED title=$trackTitle reason=$reason (${throwable.javaClass.simpleName} ${throwable.message.orEmpty().trim()})",
            throwable = throwable,
            reason = reason,
            httpStatusOrCloseCode = errorCode
        )
        updateMediaSessionState(title = trackTitle, isPlaying = false, isPaused = false, keepActive = false)
        refreshNotification(title = trackTitle, isPlaying = false)
    }

    /**
     * v2.55 FIX 2: Requests USAGE_MEDIA audio focus, retrying once after a brief yield
     * so local music can still start cleanly even if the Live mic session held focus.
     */
    private fun requestAudioFocusWithRetry(): Boolean {
        if (requestAudioFocus()) return true
        runCatching { Thread.sleep(120L) }
        return requestAudioFocus()
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
                .also { focusRequest = it }
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        hasAudioFocus = granted
        if (granted) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_GAIN,
                component = "MediaPlaybackService",
                message = "Audio focus granted (USAGE_MEDIA / AUDIOFOCUS_GAIN)"
            )
        } else {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_AUDIO_FOCUS_LOSS,
                component = "MediaPlaybackService",
                message = "Audio focus denied (USAGE_MEDIA)"
            )
        }
        return granted
    }

    internal fun currentPositionAndDuration(): Pair<Long, Long> {
        val mp = mediaPlayer ?: return (MediaPlaybackBus.state.value.positionMs to MediaPlaybackBus.state.value.durationMs)
        val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L).coerceAtLeast(0L)
        val dur = runCatching { mp.duration.toLong() }.getOrDefault(MediaPlaybackBus.state.value.durationMs).coerceAtLeast(0L)
        return pos to dur
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
        }
        hasAudioFocus = false
    }

    private fun isPlayerActuallyPlaying(): Boolean = try {
        mediaPlayer?.isPlaying == true
    } catch (_: Exception) {
        false
    }

    private fun releaseActivePfd() {
        val pfd = activePfd
        activePfd = null
        if (pfd != null) {
            runCatching { pfd.close() }
        }
    }

    private fun releasePlayer() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { mp.setOnPreparedListener(null) }
            runCatching { mp.setOnCompletionListener(null) }
            runCatching { mp.setOnErrorListener(null) }
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        releaseActivePfd()
    }

    private fun updateMediaSessionState(
        title: String?,
        isPlaying: Boolean,
        isPaused: Boolean,
        keepActive: Boolean
    ) {
        val session = mediaSession ?: return
        runCatching {
            val stateCode = when {
                isPlaying -> PlaybackState.STATE_PLAYING
                isPaused -> PlaybackState.STATE_PAUSED
                keepActive -> PlaybackState.STATE_BUFFERING
                else -> PlaybackState.STATE_STOPPED
            }
            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_STOP
            val pos = MediaPlaybackBus.state.value.positionMs.coerceAtLeast(0L)
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, pos, if (isPlaying) 1.0f else 0.0f)
                    .build()
            )
            if (!title.isNullOrBlank()) {
                session.setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.app_name))
                        .build()
                )
            }
            val stateLabel = when (stateCode) {
                PlaybackState.STATE_PLAYING -> "PLAYING"
                PlaybackState.STATE_PAUSED -> "PAUSED"
                PlaybackState.STATE_BUFFERING -> "BUFFERING"
                else -> "STOPPED"
            }
            val activeAfter = keepActive || isPlaying || isPaused
            session.isActive = activeAfter
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_STATE",
                component = "MediaPlaybackService",
                message = "MediaSession state=$stateLabel isActive=$activeAfter title=${title.orEmpty().ifBlank { "(none)" }}"
            )
        }.onFailure { t ->
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MEDIA_SESSION,
                stage = "SESSION_STATE",
                component = "MediaPlaybackService",
                message = "Failed to update MediaSession state: ${t.javaClass.simpleName}",
                reason = t.message.orEmpty()
            )
        }
    }

    internal fun promoteForegroundOrLog(
        title: String,
        isPlaying: Boolean,
        sessionState: Int? = null
    ) {
        JarvisTerminalLog.recordDebug(
            component = "MediaPlaybackService",
            function = "promoteForegroundOrLog",
            stage = MediaPlaybackBus.STAGE_FGS_START,
            message = "enter title=$title isPlaying=$isPlaying isForegroundStarted=$isForegroundStarted"
        )
        ensureNotificationChannel()
        ensureMediaSessionActive()
        if (sessionState != null) {
            updateMediaSessionState(
                title = title,
                isPlaying = sessionState == PlaybackState.STATE_PLAYING,
                isPaused = sessionState == PlaybackState.STATE_PAUSED,
                keepActive = sessionState != PlaybackState.STATE_STOPPED
            )
        } else if (mediaSession?.isActive != true) {
            updateMediaSessionState(
                title = title,
                isPlaying = isPlaying,
                isPaused = !isPlaying && MediaPlaybackBus.state.value.isPaused,
                keepActive = true
            )
        }
        if (isForegroundStarted) {
            refreshNotification(title, isPlaying)
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackService",
                function = "promoteForegroundOrLog",
                stage = MediaPlaybackBus.STAGE_FGS_START,
                message = "exit (refreshed existing foreground notification)"
            )
            return
        }
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackService",
                function = "promoteForegroundOrLog",
                stage = MediaPlaybackBus.STAGE_FGS_START,
                message = "PLAY: before startForeground fgType=$fgType"
            )
            val notification = buildNotification(title, isPlaying)
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            isForegroundStarted = true
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "FGS_START foreground started notifId=$NOTIFICATION_ID fgType=$fgType title=$title"
            )
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.SERVICE,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "MediaPlaybackService foreground started (notifId=$NOTIFICATION_ID)"
            )
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message ?: "startForeground failed"}"
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "PLAY: FGS_START failed: $reason",
                throwable = t,
                reason = reason
            )
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "Could not promote MediaPlaybackService to foreground",
                throwable = t,
                reason = reason
            )
        } finally {
            JarvisTerminalLog.recordDebug(
                component = "MediaPlaybackService",
                function = "promoteForegroundOrLog",
                stage = MediaPlaybackBus.STAGE_FGS_START,
                message = "exit isForegroundStarted=$isForegroundStarted"
            )
        }
    }

    private fun refreshNotification(title: String, isPlaying: Boolean) {
        try {
            ensureNotificationChannel()
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildNotification(title, isPlaying))
        } catch (e: Exception) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.SERVICE,
                stage = MediaPlaybackBus.STAGE_FGS_START,
                component = "MediaPlaybackService",
                message = "Notification update failed: ${e.javaClass.simpleName}",
                reason = e.message.orEmpty()
            )
        }
    }

    private fun buildNotification(title: String, isPlaying: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            getString(R.string.music_notif_action_previous),
            servicePendingIntent(5, ACTION_PREVIOUS)
        ).build()
        val playPauseAction = if (isPlaying) {
            Notification.Action.Builder(
                android.R.drawable.ic_media_pause,
                getString(R.string.music_notif_action_pause),
                servicePendingIntent(1, ACTION_PAUSE)
            ).build()
        } else {
            Notification.Action.Builder(
                android.R.drawable.ic_media_play,
                getString(R.string.music_notif_action_play),
                servicePendingIntent(2, ACTION_RESUME)
            ).build()
        }
        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            getString(R.string.music_notif_action_next),
            servicePendingIntent(3, ACTION_NEXT)
        ).build()
        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.music_notif_action_stop),
            servicePendingIntent(4, ACTION_STOP)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { getString(R.string.music_notif_idle_title) })
            .setContentText(
                getString(
                    if (isPlaying) R.string.music_notif_playing else R.string.music_notif_paused
                )
            )
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(openAppIntent)
            .setStyle(mediaStyle)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder.build()
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.music_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.music_notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundAndSelf() {
        isForegroundStarted = false
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    companion object {
        const val ACTION_PLAY_TRACK = "com.example.music.ACTION_PLAY_TRACK"
        const val ACTION_PAUSE = "com.example.music.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.music.ACTION_RESUME"
        const val ACTION_NEXT = "com.example.music.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.music.ACTION_PREVIOUS"
        const val ACTION_STOP = "com.example.music.ACTION_STOP"
        const val ACTION_SEEK = "com.example.music.ACTION_SEEK"
        const val EXTRA_TRACK_URI = "extra_track_uri"
        const val EXTRA_TRACK_TITLE = "extra_track_title"
        const val EXTRA_TRACK_DISPLAY_NAME = "extra_track_display_name"
        const val EXTRA_TRACK_FORMAT = "extra_track_format"
        const val EXTRA_TRACK_BITRATE = "extra_track_bitrate"
        const val EXTRA_TRACK_DURATION = "extra_track_duration"
        const val EXTRA_START_POSITION_MS = "extra_start_position_ms"
        const val EXTRA_SEEK_POSITION_MS = "extra_seek_position_ms"
        const val EXTRA_SEEK_DELTA_MS = "extra_seek_delta_ms"
        const val EXTRA_SEEK_SOURCE = "extra_seek_source"
        private const val CHANNEL_ID = "jarvis_media_playback"
        private const val NOTIFICATION_ID = 4108

        fun describeMediaPlayerError(what: Int, extra: Int): String {
            val whatLabel = when (what) {
                MediaPlayer.MEDIA_ERROR_SERVER_DIED -> "Media server died"
                else -> "Player error ($what)"
            }
            val extraLabel = when (extra) {
                MediaPlayer.MEDIA_ERROR_IO -> "file read/IO error"
                MediaPlayer.MEDIA_ERROR_MALFORMED -> "corrupted or malformed audio"
                MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> "unsupported audio format/codec"
                MediaPlayer.MEDIA_ERROR_TIMED_OUT -> "read timed out"
                else -> "code $extra"
            }
            return "$whatLabel: $extraLabel"
        }
    }
}
