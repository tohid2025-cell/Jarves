package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.LiveStatusKind
import com.example.voice.LiveTranscriptMessage
import kotlin.math.sin

private val MayaBubbleAccent = Color(0xFFFF8AA6)
private val MayaBubbleBg = Color(0xFF2B1C2A)
private val UserBubbleBg = Color(0xFF152638)

/**
 * Compact sound-bar status indicator at the bottom of the Home screen (v2.44 PART 2).
 * - Speaking: animated multi-bar equalizer reacting to live audio level.
 * - Listening: small gentle idle bars.
 * - Off: dim flat line.
 */
@Composable
fun LiveStatusSoundBar(
    status: LiveStatusKind,
    amplitude: Float,
    modifier: Modifier = Modifier,
    isOfflineMode: Boolean = false
) {
    val infinite = rememberInfiniteTransition(label = "live_status_bars")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == LiveStatusKind.SPEAKING) 900 else 2200,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_bar_phase"
    )

    val labelRes = when (status) {
        LiveStatusKind.SPEAKING -> R.string.live_status_speaking
        LiveStatusKind.LISTENING -> R.string.live_status_listening
        LiveStatusKind.SILENT -> R.string.live_status_silent
        LiveStatusKind.OFF -> R.string.live_status_off
    }
    val accentColor = when (status) {
        LiveStatusKind.SPEAKING -> MayaBubbleAccent
        LiveStatusKind.LISTENING -> CyanPulse
        LiveStatusKind.SILENT -> Color(0xFFFFB74D)
        LiveStatusKind.OFF -> TextSecondary.copy(alpha = 0.45f)
    }
    val safeAmp = amplitude.coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (status == LiveStatusKind.OFF) com.example.ui.theme.JarvisGlassPalette.PillBorder else accentColor.copy(alpha = 0.65f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(com.example.ui.theme.JarvisGlassPalette.cardBrush())
            .testTag("live_status_sound_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (status == LiveStatusKind.OFF || status == LiveStatusKind.SILENT) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor)
                        .testTag(if (status == LiveStatusKind.SILENT) "live_status_silent_line" else "live_status_flat_line")
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .height(20.dp)
                        .testTag("live_status_bars_row")
                ) {
                    val barCount = 5
                    for (i in 0 until barCount) {
                        val wave = (sin(phase + i * 0.9f) + 1f) * 0.5f
                        val barHeightDp = when (status) {
                            LiveStatusKind.SPEAKING -> {
                                val dynamicBoost = (0.45f + safeAmp * 0.85f).coerceAtMost(1.25f)
                                (5f + wave * 12f * dynamicBoost).coerceIn(5f, 20f)
                            }
                            LiveStatusKind.LISTENING -> {
                                (4f + wave * 5f + safeAmp * 4f).coerceIn(4f, 12f)
                            }
                            LiveStatusKind.SILENT,
                            LiveStatusKind.OFF -> 2.5f
                        }
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(barHeightDp.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentColor)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            val modeLabel = stringResource(
                if (isOfflineMode) R.string.voice_mode_offline else R.string.voice_mode_online
            )
            Text(
                text = "$modeLabel · ${stringResource(labelRes)}",
                style = MaterialTheme.typography.labelLarge,
                color = if (status == LiveStatusKind.OFF) TextSecondary else TextPrimary,
                fontWeight = if (status == LiveStatusKind.OFF) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("live_status_label")
            )
        }
    }
}

/**
 * Claude-style two-sided session-only live transcript panel (v2.57 glassmorphic polish):
 * - User speech on the RIGHT in a subtle rounded bubble.
 * - Maya speech on the LEFT as plain full-width reading text (no heavy bordered box),
 *   highlighting the current word in step with actual AudioTrack playback.
 * - Session-only in memory; Clear empties it, Close hides it until the avatar is tapped again.
 */
@Composable
fun LiveTranscriptPanel(
    messages: List<LiveTranscriptMessage>,
    transcriptMissing: Boolean,
    isMayaPersona: Boolean,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isLiveSpeaking: Boolean = false,
    audioAmplitude: Float = 0f
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text, messages.lastOrNull()?.spokenProgress, transcriptMissing) {
        val targetIndex = messages.size + (if (transcriptMissing) 1 else 0) - 1
        if (targetIndex >= 0) {
            listState.animateScrollToItem(targetIndex)
        }
    }

    val assistantName = stringResource(
        if (isMayaPersona) R.string.str_persona_maya else R.string.str_persona_jarvis
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .let { base ->
                with(com.example.ui.theme.JarvisGlassPalette) {
                    base
                        .clip(RoundedCornerShape(24.dp))
                        .background(cardBrush())
                }
            }
            .background(Color.Transparent)
            .testTag("live_transcript_panel")
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, com.example.ui.theme.JarvisGlassPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
        Column(
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.live_transcript_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = com.example.ui.theme.JarvisGlassPalette.CyanGlow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(com.example.ui.theme.JarvisGlassPalette.CyanGlow)
                    )
                }
                TextButton(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "LIVE_TRANSCRIPT_CLEAR",
                            screen = "Home",
                            source = "Home > Live Transcript Panel"
                        )
                        onClear()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("live_transcript_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.live_transcript_clear),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                IconButton(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "LIVE_TRANSCRIPT_CLOSE",
                            screen = "Home",
                            source = "Home > Live Transcript Panel"
                        )
                        onClose()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("live_transcript_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.live_transcript_close),
                        tint = TextSecondary
                    )
                }
            }

            if (messages.isEmpty() && !transcriptMissing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.live_transcript_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary.copy(alpha = 0.88f)
                    )
                    LiveTranscriptWaveform(
                        isSpeaking = isLiveSpeaking,
                        amplitude = audioAmplitude,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 250.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val displayText = com.example.voice.LiveThoughtFilter.stripMarkdown(msg.text)
                        if (msg.isUser) {
                            // User speech on RIGHT side inside a subtle rounded bubble
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomEnd = 6.dp,
                                        bottomStart = 18.dp
                                    ),
                                    color = UserBubbleBg.copy(alpha = 0.92f),
                                    border = BorderStroke(
                                        width = 0.8.dp,
                                        color = CyanPulse.copy(alpha = if (msg.isFinal) 0.25f else 0.55f)
                                    ),
                                    modifier = Modifier
                                        .widthIn(max = 280.dp)
                                        .testTag("live_transcript_user_bubble")
                                ) {
                                    Text(
                                        text = displayText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        } else {
                            // Maya speech on LEFT side: plain full-width reading text, NO heavy bordered box
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 12.dp)
                                    .testTag("live_transcript_maya_text"),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Text(
                                    text = assistantName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MayaBubbleAccent.copy(alpha = 0.85f),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                                Text(
                                    text = highlightSpokenWords(
                                        text = displayText,
                                        spokenProgress = msg.spokenProgress,
                                        isStreaming = !msg.isFinal || msg.spokenProgress < 0.99f
                                    ),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.12f
                                    ),
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    if (transcriptMissing) {
                        item(key = "transcript_missing_note") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceElevated.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_transcript_missing_note")
                            ) {
                                Text(
                                    text = stringResource(R.string.live_transcript_not_available),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberWarn,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
                LiveTranscriptWaveform(
                    isSpeaking = isLiveSpeaking,
                    amplitude = audioAmplitude,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(top = 6.dp)
                        .height(22.dp)
                )
            }
        }
    }
    }
}

/**
 * Pure deterministic math helper for the 60 FPS live transcript waveform & dots.
 */
object LiveWaveformMath {
    const val DEFAULT_BAR_COUNT = 29

    fun barNormalizedHeight(
        index: Int,
        totalBars: Int,
        phaseRad: Float,
        amplitude: Float,
        isSpeaking: Boolean
    ): Float {
        if (totalBars <= 1) return 0.25f
        val safeAmp = if (amplitude.isFinite()) amplitude.coerceIn(0f, 1f) else 0f
        val center = (totalBars - 1) * 0.5f
        val dist = kotlin.math.abs(index - center) / center.coerceAtLeast(1f)
        // Smooth bell envelope peaking at center, tapering down to rhythmic dots at edges
        val envelope = (1f - dist * dist).coerceIn(0.08f, 1f)
        val speed = if (isSpeaking) 1.0f else 0.65f
        val wave = (sin(phaseRad * speed + index * 0.58f) + 1f) * 0.5f
        val secondary = (sin(phaseRad * 1.4f - index * 0.35f) + 1f) * 0.5f
        val combined = wave * 0.65f + secondary * 0.35f
        val energy = if (isSpeaking) (0.58f + safeAmp * 0.42f) else (0.28f + safeAmp * 0.55f)
        return (0.10f + envelope * combined * energy).coerceIn(0.08f, 1.0f)
    }

    fun barAlpha(index: Int, totalBars: Int, phaseRad: Float, isSpeaking: Boolean): Float {
        if (totalBars <= 1) return 0.5f
        val center = (totalBars - 1) * 0.5f
        val dist = kotlin.math.abs(index - center) / center.coerceAtLeast(1f)
        val pulse = (sin(phaseRad + index * 0.45f) + 1f) * 0.5f
        val base = if (dist < 0.42f) 0.80f else 0.32f
        val boost = if (isSpeaking) 0.16f * pulse else 0.10f * pulse
        return (base + boost).coerceIn(0.22f, 0.96f)
    }
}

/**
 * Single-pass GPU-accelerated Canvas waveform with rhythmic outer dots (60 FPS, zero Box churn).
 */
@Composable
fun LiveTranscriptWaveform(
    isSpeaking: Boolean,
    amplitude: Float,
    modifier: Modifier = Modifier,
    barCount: Int = LiveWaveformMath.DEFAULT_BAR_COUNT
) {
    val infinite = rememberInfiniteTransition(label = "live_transcript_wave")
    val phaseRad by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isSpeaking) 1100 else 1900,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_transcript_wave_phase"
    )
    val desc = stringResource(R.string.live_transcript_waveform_desc)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .testTag("live_transcript_waveform")
    ) {
        val count = barCount.coerceAtLeast(7)
        val step = (size.width / (count + 1)).coerceAtLeast(5.dp.toPx())
        val totalSpan = step * (count - 1)
        val startX = (size.width - totalSpan) * 0.5f
        val centerY = size.height * 0.5f
        val maxHalfH = (size.height * 0.44f).coerceAtLeast(3.dp.toPx())
        val strokeW = 2.6.dp.toPx()
        val dotRadius = 1.6.dp.toPx()

        for (i in 0 until count) {
            val x = startX + i * step
            val isEdgeDot = i <= 3 || i >= count - 4
            val alpha = LiveWaveformMath.barAlpha(i, count, phaseRad, isSpeaking)
            val tint = if (isSpeaking && i in (count / 3)..(count * 2 / 3)) {
                lerp(TextPrimary, CyanPulse, 0.55f)
            } else {
                TextPrimary
            }
            if (isEdgeDot) {
                val dotPulse = 0.78f + 0.34f * ((sin(phaseRad + i * 0.8f) + 1f) * 0.5f)
                drawCircle(
                    color = tint.copy(alpha = (alpha * 0.88f).coerceIn(0.2f, 0.9f)),
                    radius = dotRadius * dotPulse,
                    center = Offset(x, centerY)
                )
            } else {
                val norm = LiveWaveformMath.barNormalizedHeight(i, count, phaseRad, amplitude, isSpeaking)
                val halfH = (maxHalfH * norm).coerceAtLeast(1.8.dp.toPx())
                drawLine(
                    color = tint.copy(alpha = alpha),
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun highlightSpokenWords(
    text: String,
    spokenProgress: Float,
    isStreaming: Boolean
) = buildAnnotatedString {
    append(text)
    if (!isStreaming || text.isBlank()) return@buildAnnotatedString
    val wordRanges = Regex("\\S+").findAll(text).map { it.range }.toList()
    if (wordRanges.isEmpty()) return@buildAnnotatedString
    val spokenCount = com.example.voice.LiveTranscriptReducer.computeSpokenWordCount(
        totalWords = wordRanges.size,
        progress = spokenProgress
    )
    val dimColor = TextSecondary.copy(alpha = 0.42f)
    for (i in wordRanges.indices) {
        val range = wordRanges[i]
        when {
            i < spokenCount - 1 -> {
                addStyle(
                    style = SpanStyle(color = TextPrimary),
                    start = range.first,
                    end = range.last + 1
                )
            }
            i == spokenCount - 1 -> {
                addStyle(
                    style = SpanStyle(
                        color = MayaBubbleAccent,
                        fontWeight = FontWeight.SemiBold,
                        background = MayaBubbleAccent.copy(alpha = 0.16f)
                    ),
                    start = range.first,
                    end = range.last + 1
                )
            }
            else -> {
                addStyle(
                    style = SpanStyle(color = dimColor),
                    start = range.first,
                    end = range.last + 1
                )
            }
        }
    }
}
