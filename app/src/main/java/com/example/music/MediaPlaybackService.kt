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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.diagnostics.TerminalStatus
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
    val lastError: String? = null,
    val playlist: List<LocalAudioTrack> = emptyList(),
    val currentIndex: Int = -1
) {
    val hasActiveTrack: Boolean
        get() = !currentTrackUri.isNullOrBlank() && (isPlaying || isPaused || isPreparing)
}

/**
 * Process-scoped state & command bus for [MediaPlaybackService].
 * Keeps playback alive across Activity pause, Home screen navigation, and ViewModel recreation.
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

    fun playTrack(context: Context, track: LocalAudioTrack) {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.PERMISSION,
                message = "POST_NOTIFICATIONS not granted; media notification may be hidden",
                reason = "Enable notifications for media controls"
            )
        }
        val intent = Intent(appCtx, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_PLAY_TRACK
            putExtra(MediaPlaybackService.EXTRA_TRACK_URI, track.uriString)
            putExtra(MediaPlaybackService.EXTRA_TRACK_TITLE, track.title)
            putExtra(MediaPlaybackService.EXTRA_TRACK_DISPLAY_NAME, track.displayName)
        }
        startOrDeliver(appCtx, intent, allowStartForeground = true)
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
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = false)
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
        return startOrDeliver(context.applicationContext, intent, allowStartForeground = true)
    }

    fun playNext(context: Context): LocalAudioTrack? {
        val cur = _state.value
        val list = cur.playlist
        if (list.isEmpty()) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                message = "Cannot skip to next track: playlist is empty"
            )
            return null
        }
        val nextIndex = if (cur.currentIndex in list.indices) {
            (cur.currentIndex + 1) % list.size
        } else {
            0
        }
        val nextTrack = list[nextIndex]
        val svc = activeService
        if (svc != null) {
            svc.handlePlayTrack(nextTrack)
        } else {
            playTrack(context, nextTrack)
        }
        return nextTrack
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
        allowStartForeground: Boolean
    ): Boolean {
        return try {
            if (allowStartForeground) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
            true
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message ?: "Unable to start MediaPlaybackService"}"
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                message = "Failed to start MediaPlaybackService",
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
}

/**
 * Proper foreground Service (`foregroundServiceType="mediaPlayback"`) owning local offline SAF
 * audio playback, AudioFocus, MediaSession, and notification transport controls.
 *
 * Strictly manual pick + play; voice commands only send pause/resume/next via MediaSession.
 */
class MediaPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var pausedByTransientFocusLoss = false
    private var isForegroundStarted = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Audio focus regained; resuming playback")
                    handleResume()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
                JarvisTerminalLog.recordWarn(TerminalCategory.MUSIC, "Audio focus ducked")
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlayerActuallyPlaying()) {
                    pausedByTransientFocusLoss = true
                    pauseInternal(keepNotification = true)
                    JarvisTerminalLog.recordWarn(TerminalCategory.MUSIC, "Paused temporarily: transient audio focus loss")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                if (isPlayerActuallyPlaying()) {
                    pauseInternal(keepNotification = true)
                    JarvisTerminalLog.recordWarn(TerminalCategory.MUSIC, "Paused: audio focus lost")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        MediaPlaybackBus.activeService = this
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ensureNotificationChannel()
        initMediaSession()
        JarvisTerminalLog.recordOk(TerminalCategory.SERVICE, "MediaPlaybackService created")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MediaPlaybackBus.activeService = this
        when (intent?.action) {
            ACTION_PLAY_TRACK -> {
                val uri = intent.getStringExtra(EXTRA_TRACK_URI).orEmpty()
                val title = intent.getStringExtra(EXTRA_TRACK_TITLE).orEmpty()
                val displayName = intent.getStringExtra(EXTRA_TRACK_DISPLAY_NAME).orEmpty()
                if (uri.isBlank()) {
                    reportError(
                        trackTitle = title.ifBlank { "unknown" },
                        throwable = IllegalArgumentException("Empty track URI"),
                        reason = "Cannot play track because its URI is empty"
                    )
                    promoteForegroundOrStop(title = title.ifBlank { getString(R.string.music_notif_idle_title) }, isPlaying = false)
                } else {
                    val track = LocalAudioTrack(
                        uriString = uri,
                        displayName = displayName.ifBlank { title.ifBlank { "track" } },
                        title = title.ifBlank { displayName.ifBlank { "Track" } }
                    )
                    promoteForegroundOrStop(title = track.title, isPlaying = true)
                    handlePlayTrack(track)
                }
            }
            ACTION_PAUSE -> handlePause()
            ACTION_RESUME -> handleResume()
            ACTION_NEXT -> {
                val next = MediaPlaybackBus.playNext(this)
                if (next == null && !MediaPlaybackBus.state.value.hasActiveTrack) {
                    handleStop()
                }
            }
            ACTION_STOP -> handleStop()
            else -> {
                val cur = MediaPlaybackBus.state.value
                if (!cur.hasActiveTrack) {
                    stopForegroundAndSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing if user swipes or navigates home while music is active.
        if (!MediaPlaybackBus.state.value.isPlaying) {
            super.onTaskRemoved(rootIntent)
        }
    }

    override fun onDestroy() {
        releasePlayer()
        abandonAudioFocus()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        if (MediaPlaybackBus.activeService === this) {
            MediaPlaybackBus.activeService = null
        }
        JarvisTerminalLog.recordOk(TerminalCategory.SERVICE, "MediaPlaybackService destroyed")
        super.onDestroy()
    }

    private fun initMediaSession() {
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

                    override fun onStop() {
                        JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "MediaSession onStop")
                        handleStop()
                    }
                })
                isActive = true
            }
            mediaSession = session
            updateMediaSessionState(title = null, isPlaying = false, isPaused = false)
            JarvisTerminalLog.recordOk(TerminalCategory.MEDIA_SESSION, "Local MediaSession ready")
        }.onFailure { t ->
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MEDIA_SESSION,
                message = "Failed to initialize MediaSession",
                throwable = t
            )
        }
    }

    internal fun handlePlayTrack(track: LocalAudioTrack) {
        releasePlayer()
        pausedByTransientFocusLoss = false

        val playlist = MediaPlaybackBus.state.value.playlist
        val idx = playlist.indexOfFirst { it.uriString == track.uriString }

        MediaPlaybackBus.updateState {
            it.copy(
                isPlaying = false,
                isPaused = false,
                isPreparing = true,
                currentTrackUri = track.uriString,
                currentTrackTitle = track.title,
                lastError = null,
                currentIndex = if (idx >= 0) idx else it.currentIndex
            )
        }

        val parsedUri = try {
            Uri.parse(track.uriString)
        } catch (e: Exception) {
            reportError(track.title, e, "Invalid file URI syntax")
            return
        }

        val pfd = try {
            contentResolver.openFileDescriptor(parsedUri, "r")
        } catch (e: SecurityException) {
            reportError(
                track.title,
                e,
                "Folder permission lost or denied. Please re-pick your Music folder in Settings."
            )
            return
        } catch (e: FileNotFoundException) {
            reportError(
                track.title,
                e,
                "Audio file not found (moved or deleted): ${track.displayName}"
            )
            return
        } catch (e: IllegalArgumentException) {
            reportError(
                track.title,
                e,
                "Invalid SAF document URI: ${e.message ?: track.displayName}"
            )
            return
        } catch (e: Exception) {
            reportError(
                track.title,
                e,
                "Could not open audio file: ${e.message ?: track.displayName}"
            )
            return
        }

        if (pfd == null) {
            reportError(
                track.title,
                IOException("openFileDescriptor returned null"),
                "System returned empty handle for ${track.displayName}"
            )
            return
        }

        if (!requestAudioFocus()) {
            runCatching { pfd.close() }
            reportError(
                track.title,
                IllegalStateException("Audio focus denied"),
                "Another app is holding audio focus"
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
                pfd.use { descriptor ->
                    setDataSource(descriptor.fileDescriptor)
                }
                setOnPreparedListener { preparedPlayer ->
                    if (mediaPlayer !== preparedPlayer) return@setOnPreparedListener
                    try {
                        preparedPlayer.start()
                        MediaPlaybackBus.updateState {
                            it.copy(
                                isPlaying = true,
                                isPaused = false,
                                isPreparing = false,
                                lastError = null
                            )
                        }
                        promoteForegroundOrStop(title = track.title, isPlaying = true)
                        updateMediaSessionState(title = track.title, isPlaying = true, isPaused = false)
                        JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Playing: ${track.title}")
                    } catch (e: Exception) {
                        reportError(track.title, e, "Failed to start MediaPlayer")
                    }
                }
                setOnCompletionListener { completedPlayer ->
                    if (mediaPlayer !== completedPlayer) return@setOnCompletionListener
                    JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Track finished: ${track.title}")
                    val curList = MediaPlaybackBus.state.value.playlist
                    if (curList.size > 1) {
                        MediaPlaybackBus.playNext(this@MediaPlaybackService)
                    } else {
                        MediaPlaybackBus.updateState {
                            it.copy(isPlaying = false, isPaused = false, isPreparing = false)
                        }
                        updateMediaSessionState(title = track.title, isPlaying = false, isPaused = false)
                        refreshNotification(title = track.title, isPlaying = false)
                    }
                }
                setOnErrorListener { erroredPlayer, what, extra ->
                    if (mediaPlayer !== erroredPlayer) return@setOnErrorListener true
                    val reason = describeMediaPlayerError(what, extra)
                    releasePlayer()
                    reportError(track.title, IllegalStateException("MediaPlayer($what/$extra)"), reason)
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Preparing track: ${track.title}")
        } catch (e: Exception) {
            runCatching { pfd.close() }
            releasePlayer()
            reportError(track.title, e, "Failed to prepare audio file: ${e.message ?: track.displayName}")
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
            updateMediaSessionState(title = title, isPlaying = false, isPaused = true)
            if (keepNotification && !title.isNullOrBlank()) {
                refreshNotification(title = title, isPlaying = false)
            }
            JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Paused: ${title ?: "track"}")
        } catch (e: Exception) {
            reportError(title ?: "track", e, "Failed to pause MediaPlayer")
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
                JarvisTerminalLog.recordWarn(TerminalCategory.MUSIC, "Resume ignored: no track loaded")
            }
            return
        }
        if (!requestAudioFocus()) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                message = "Cannot resume: audio focus denied",
                reason = "Another app is holding audio focus"
            )
            return
        }
        try {
            if (!mp.isPlaying) {
                mp.start()
            }
            pausedByTransientFocusLoss = false
            MediaPlaybackBus.updateState {
                it.copy(isPlaying = true, isPaused = false, isPreparing = false, lastError = null)
            }
            val title = cur.currentTrackTitle ?: getString(R.string.music_notif_idle_title)
            promoteForegroundOrStop(title = title, isPlaying = true)
            updateMediaSessionState(title = title, isPlaying = true, isPaused = false)
            JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Resumed: $title")
        } catch (e: Exception) {
            reportError(cur.currentTrackTitle ?: "track", e, "Failed to resume MediaPlayer")
        }
    }

    internal fun handleStop() {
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
                currentIndex = -1
            )
        }
        updateMediaSessionState(title = null, isPlaying = false, isPaused = false)
        JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Local music stopped")
        stopForegroundAndSelf()
    }

    private fun reportError(trackTitle: String, throwable: Throwable, reason: String) {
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
            message = "Playback failed ($trackTitle)",
            throwable = throwable,
            reason = reason
        )
        updateMediaSessionState(title = trackTitle, isPlaying = false, isPaused = false)
        refreshNotification(title = trackTitle, isPlaying = false)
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
        return granted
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
    }

    private fun updateMediaSessionState(title: String?, isPlaying: Boolean, isPaused: Boolean) {
        val session = mediaSession ?: return
        runCatching {
            val stateCode = when {
                isPlaying -> PlaybackState.STATE_PLAYING
                isPaused -> PlaybackState.STATE_PAUSED
                else -> PlaybackState.STATE_STOPPED
            }
            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_STOP
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (isPlaying) 1.0f else 0.0f)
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
            session.isActive = isPlaying || isPaused
        }
    }

    private fun promoteForegroundOrStop(title: String, isPlaying: Boolean) {
        val notification = buildNotification(title, isPlaying)
        if (isForegroundStarted) {
            refreshNotification(title, isPlaying)
            return
        }
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            isForegroundStarted = true
            JarvisTerminalLog.recordOk(TerminalCategory.SERVICE, "MediaPlaybackService foreground started")
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.SERVICE,
                message = "Could not promote MediaPlaybackService to foreground",
                throwable = t
            )
            // Keep player running in service fallback if foreground start fails transiently,
            // while surfacing the real error in Terminal.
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
        val playPauseAction = if (isPlaying) {
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_pause,
                getString(R.string.music_notif_action_pause),
                servicePendingIntent(1, ACTION_PAUSE)
            ).build()
        } else {
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_play,
                getString(R.string.music_notif_action_play),
                servicePendingIntent(2, ACTION_RESUME)
            ).build()
        }
        val nextAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_media_next,
            getString(R.string.music_notif_action_next),
            servicePendingIntent(3, ACTION_NEXT)
        ).build()
        val stopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.music_notif_action_stop),
            servicePendingIntent(4, ACTION_STOP)
        ).build()

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { getString(R.string.music_notif_idle_title) })
            .setContentText(
                getString(
                    if (isPlaying) R.string.music_notif_playing else R.string.music_notif_paused
                )
            )
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)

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
        const val ACTION_STOP = "com.example.music.ACTION_STOP"
        const val EXTRA_TRACK_URI = "extra_track_uri"
        const val EXTRA_TRACK_TITLE = "extra_track_title"
        const val EXTRA_TRACK_DISPLAY_NAME = "extra_track_display_name"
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
