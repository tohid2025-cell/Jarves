package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.music.AudioFormatDetector
import com.example.music.MediaPlaybackBus
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Frosted-glass floating mini music player synced directly with [MediaPlaybackBus].
 * - Full card: marquee song title, elapsed/total time, format & bitrate badge,
 *   and Previous / Play-Pause / Next / Stop buttons (all 48.dp touch targets).
 * - Tap card header to collapse to a compact pill; tap pill to expand.
 * - Logs MINI_PLAYER_SHOW and MINI_PLAYER_HIDE under MUSIC on visibility transitions.
 */
@Composable
fun HomeMiniMusicPlayer(
    modifier: Modifier = Modifier,
    screenLabel: String = "Home"
) {
    val context = LocalContext.current
    val mediaState by MediaPlaybackBus.state.collectAsState()
    val isVisible = mediaState.hasActiveTrack && !mediaState.currentTrackTitle.isNullOrBlank()

    var isCollapsed by rememberSaveable { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var totalMs by remember { mutableLongStateOf(0L) }
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekFraction by remember { mutableFloatStateOf(0f) }

    // Log show/hide transitions once per transition
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isVisible) {
        if (isVisible && !wasVisible) {
            isCollapsed = false
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_MINI_PLAYER_SHOW,
                component = "HomeMiniMusicPlayer",
                message = "MINI_PLAYER_SHOW title=${mediaState.currentTrackTitle.orEmpty()} format=${mediaState.formatBadge.ifBlank { "unknown" }}"
            )
        } else if (!isVisible && wasVisible) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_MINI_PLAYER_HIDE,
                component = "HomeMiniMusicPlayer",
                message = "MINI_PLAYER_HIDE reason=stopped_or_inactive"
            )
        }
        wasVisible = isVisible
    }

    DisposableEffect(Unit) {
        onDispose {
            if (wasVisible) {
                wasVisible = false
            }
        }
    }

    // Keep elapsed/total position synced with active MediaPlayer while playing or paused
    LaunchedEffect(isVisible, mediaState.isPlaying, mediaState.currentTrackUri, mediaState.durationMs) {
        if (!isVisible) {
            elapsedMs = 0L
            totalMs = 0L
            return@LaunchedEffect
        }
        val (initPos, initDur) = MediaPlaybackBus.pollPlaybackPosition()
        elapsedMs = initPos
        totalMs = if (initDur > 0L) initDur else mediaState.durationMs
        while (mediaState.isPlaying) {
            delay(500L)
            val (pos, dur) = MediaPlaybackBus.pollPlaybackPosition()
            elapsedMs = pos
            if (dur > 0L) totalMs = dur
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val title = mediaState.currentTrackTitle.orEmpty()
        val formatBadge = mediaState.formatBadge
        val progressFraction = if (isDraggingSeek) {
            dragSeekFraction.coerceIn(0f, 1f)
        } else if (totalMs > 0L) {
            (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val displayElapsedMs = if (isDraggingSeek && totalMs > 0L) {
            (dragSeekFraction.coerceIn(0f, 1f) * totalMs.toFloat()).toLong()
        } else {
            elapsedMs
        }
        val timeText = "${AudioFormatDetector.formatDurationMs(displayElapsedMs)} / ${AudioFormatDetector.formatDurationMs(totalMs)}"

        AnimatedContent(
            targetState = isCollapsed,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "mini_player_collapse"
        ) { collapsed ->
            if (collapsed) {
                // Collapsed floating frosted pill
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "MINI_PLAYER_EXPAND",
                            screen = screenLabel,
                            source = "$screenLabel > Mini Player Pill"
                        )
                        isCollapsed = false
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceCard.copy(alpha = 0.78f),
                    border = BorderStroke(1.2.dp, CyanPulse.copy(alpha = 0.58f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .widthIn(min = 180.dp, max = 300.dp)
                        .testTag("home_mini_player_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = MiniPlayerIcons.MusicNote,
                            contentDescription = null,
                            tint = CyanPulse,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .basicMarquee()
                        )
                        IconButton(
                            onClick = {
                                JarvisTerminalLog.recordUiTap(
                                    action = if (mediaState.isPlaying) "PAUSE_TAP" else "PLAY_TAP",
                                    screen = screenLabel,
                                    source = "$screenLabel > Mini Player Pill"
                                )
                                if (mediaState.isPlaying) {
                                    MediaPlaybackBus.pause(context)
                                } else {
                                    MediaPlaybackBus.resume(context)
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mini_player_pill_play_pause")
                        ) {
                            Icon(
                                imageVector = if (mediaState.isPlaying) MiniPlayerIcons.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    if (mediaState.isPlaying) R.string.music_mini_player_pause else R.string.music_mini_player_play
                                ),
                                tint = CyanPulse,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                // Expanded frosted-glass card
                val cardShape = RoundedCornerShape(20.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .clip(cardShape)
                        .testTag("home_mini_player_card")
                ) {
                    // Subtle frosted blur backing layer on Android 12+ (text/buttons remain unblurred above)
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Modifier.blur(18.dp)
                                } else {
                                    Modifier
                                }
                            )
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        SurfaceCard.copy(alpha = 0.80f),
                                        CyanPulse.copy(alpha = 0.14f),
                                        SurfaceCard.copy(alpha = 0.84f)
                                    )
                                )
                            )
                    )
                    Surface(
                        shape = cardShape,
                        color = SurfaceCard.copy(alpha = 0.62f),
                        border = BorderStroke(1.2.dp, CyanPulse.copy(alpha = 0.55f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
                        ) {
                            // Top row: tap to collapse; title + format badge + time
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            JarvisTerminalLog.recordUiTap(
                                                action = "MINI_PLAYER_COLLAPSE",
                                                screen = screenLabel,
                                                source = "$screenLabel > Mini Player Header"
                                            )
                                            isCollapsed = true
                                        }
                                    )
                                    .padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(CyanPulse.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MiniPlayerIcons.MusicNote,
                                        contentDescription = stringResource(R.string.music_mini_player_collapse_hint),
                                        tint = CyanPulse,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .basicMarquee()
                                            .testTag("mini_player_title")
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = timeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            modifier = Modifier.testTag("mini_player_time")
                                        )
                                        if (formatBadge.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = CyanPulse.copy(alpha = 0.16f),
                                                border = BorderStroke(0.6.dp, CyanPulse.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = formatBadge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = CyanPulse,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                                        .testTag("mini_player_format_badge")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(2.dp))

                            Slider(
                                value = progressFraction,
                                onValueChange = { fraction ->
                                    isDraggingSeek = true
                                    dragSeekFraction = fraction.coerceIn(0f, 1f)
                                },
                                onValueChangeFinished = {
                                    if (totalMs > 0L) {
                                        val targetMs = (dragSeekFraction.coerceIn(0f, 1f) * totalMs.toFloat()).toLong()
                                        elapsedMs = targetMs
                                        MediaPlaybackBus.seekTo(context, targetMs, source = "mini_player_slider")
                                    }
                                    isDraggingSeek = false
                                },
                                enabled = totalMs > 0L,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyanPulse,
                                    activeTrackColor = CyanPulse,
                                    inactiveTrackColor = SurfaceElevated.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 6.dp)
                                    .height(28.dp)
                                    .testTag("mini_player_seek_slider")
                            )

                            // Transport controls row: Previous, -10s, Play/Pause, +10s, Next, Stop
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "PREV_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        MediaPlaybackBus.playPrevious(context)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_prev_button")
                                ) {
                                    Icon(
                                        imageVector = MiniPlayerIcons.SkipPrevious,
                                        contentDescription = stringResource(R.string.music_mini_player_previous),
                                        tint = TextPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "SEEK_BACK_10S_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        val target = (elapsedMs - 10_000L).coerceAtLeast(0L)
                                        elapsedMs = target
                                        MediaPlaybackBus.seekRelative(context, -10_000L, source = "mini_player_back_10s")
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_seek_back_10s")
                                ) {
                                    Text(
                                        text = "-10",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = if (mediaState.isPlaying) "PAUSE_TAP" else "PLAY_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        if (mediaState.isPlaying) {
                                            MediaPlaybackBus.pause(context)
                                        } else {
                                            MediaPlaybackBus.resume(context)
                                        }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (mediaState.isPlaying) MiniPlayerIcons.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(
                                            if (mediaState.isPlaying) R.string.music_mini_player_pause else R.string.music_mini_player_play
                                        ),
                                        tint = CyanPulse,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "SEEK_FWD_10S_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        val raw = elapsedMs + 10_000L
                                        elapsedMs = if (totalMs > 0L) raw.coerceAtMost(totalMs) else raw
                                        MediaPlaybackBus.seekRelative(context, 10_000L, source = "mini_player_fwd_10s")
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_seek_fwd_10s")
                                ) {
                                    Text(
                                        text = "+10",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "NEXT_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        MediaPlaybackBus.playNext(context)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_next_button")
                                ) {
                                    Icon(
                                        imageVector = MiniPlayerIcons.SkipNext,
                                        contentDescription = stringResource(R.string.music_mini_player_next),
                                        tint = TextPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "STOP_TAP",
                                            screen = screenLabel,
                                            source = "$screenLabel > Mini Player"
                                        )
                                        MediaPlaybackBus.stop(context)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mini_player_stop_button")
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.Stop,
                                        contentDescription = stringResource(R.string.music_mini_player_stop),
                                        tint = RoseAlert,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private object MiniPlayerIcons {
    val MusicNote: ImageVector by lazy {
        ImageVector.Builder(
            name = "MusicNote",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(12f, 3f)
            verticalLineTo(13.55f)
            curveTo(11.41f, 13.21f, 10.73f, 13f, 10f, 13f)
            curveTo(7.79f, 13f, 6f, 14.79f, 6f, 17f)
            curveTo(6f, 19.21f, 7.79f, 21f, 10f, 21f)
            curveTo(12.21f, 21f, 14f, 19.21f, 14f, 17f)
            verticalLineTo(7f)
            horizontalLineTo(18f)
            verticalLineTo(3f)
            horizontalLineTo(12f)
            close()
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(6f, 19f)
            horizontalLineTo(10f)
            verticalLineTo(5f)
            horizontalLineTo(6f)
            verticalLineTo(19f)
            close()
            moveTo(14f, 5f)
            verticalLineTo(19f)
            horizontalLineTo(18f)
            verticalLineTo(5f)
            horizontalLineTo(14f)
            close()
        }.build()
    }

    val SkipPrevious: ImageVector by lazy {
        ImageVector.Builder(
            name = "SkipPrevious",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(6f, 6f)
            horizontalLineTo(8f)
            verticalLineTo(18f)
            horizontalLineTo(6f)
            close()
            moveTo(9.5f, 12f)
            lineTo(18f, 18f)
            verticalLineTo(6f)
            close()
        }.build()
    }

    val SkipNext: ImageVector by lazy {
        ImageVector.Builder(
            name = "SkipNext",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(fill = SolidColor(Color.White)) {
            moveTo(6f, 18f)
            lineTo(14.5f, 12f)
            lineTo(6f, 6f)
            verticalLineTo(18f)
            close()
            moveTo(16f, 6f)
            verticalLineTo(18f)
            horizontalLineTo(18f)
            verticalLineTo(6f)
            horizontalLineTo(16f)
            close()
        }.build()
    }
}
