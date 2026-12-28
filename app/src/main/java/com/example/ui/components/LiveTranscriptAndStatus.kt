package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
    modifier: Modifier = Modifier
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
        LiveStatusKind.OFF -> R.string.live_status_off
    }
    val accentColor = when (status) {
        LiveStatusKind.SPEAKING -> MayaBubbleAccent
        LiveStatusKind.LISTENING -> CyanPulse
        LiveStatusKind.OFF -> TextSecondary.copy(alpha = 0.45f)
    }
    val safeAmp = amplitude.coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = SurfaceCard.copy(alpha = if (status == LiveStatusKind.OFF) 0.56f else 0.84f),
        border = BorderStroke(
            width = 1.dp,
            color = if (status == LiveStatusKind.OFF) BorderSubtle.copy(alpha = 0.55f) else accentColor.copy(alpha = 0.65f)
        ),
        modifier = modifier.testTag("live_status_sound_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (status == LiveStatusKind.OFF) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor)
                        .testTag("live_status_flat_line")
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
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelLarge,
                color = if (status == LiveStatusKind.OFF) TextSecondary else TextPrimary,
                fontWeight = if (status == LiveStatusKind.OFF) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.testTag("live_status_label")
            )
        }
    }
}

/**
 * Claude-style two-sided session-only live transcript panel (v2.44 PART 3):
 * - User speech on the LEFT in a cool slate bubble.
 * - Maya speech on the RIGHT in a highlighted rose-tinted bubble, highlighting the current words while speaking.
 * - Session-only in memory; Clear empties it, Close hides it until the avatar is tapped again.
 */
@Composable
fun LiveTranscriptPanel(
    messages: List<LiveTranscriptMessage>,
    transcriptMissing: Boolean,
    isMayaPersona: Boolean,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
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

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = SurfaceCard.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.35f)),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .testTag("live_transcript_panel")
    ) {
        Column(
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.live_transcript_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = CyanPulse,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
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
                Text(
                    text = stringResource(R.string.live_transcript_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary.copy(alpha = 0.8f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 230.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.isUser) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 6.dp,
                                        topEnd = 18.dp,
                                        bottomEnd = 18.dp,
                                        bottomStart = 18.dp
                                    ),
                                    color = UserBubbleBg,
                                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = if (msg.isFinal) 0.35f else 0.7f)),
                                    modifier = Modifier
                                        .widthIn(max = 280.dp)
                                        .testTag("live_transcript_user_bubble")
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = stringResource(R.string.live_transcript_user_label),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanPulse,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 6.dp,
                                        bottomEnd = 18.dp,
                                        bottomStart = 18.dp
                                    ),
                                    color = if (msg.isFinal) MayaBubbleBg else MayaBubbleBg.copy(alpha = 0.98f),
                                    border = BorderStroke(
                                        width = if (msg.isFinal) 1.dp else 1.5.dp,
                                        color = if (msg.isFinal) MayaBubbleAccent.copy(alpha = 0.5f) else MayaBubbleAccent
                                    ),
                                    modifier = Modifier
                                        .widthIn(max = 280.dp)
                                        .testTag("live_transcript_maya_bubble")
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = assistantName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MayaBubbleAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = highlightSpokenWords(
                                                text = msg.text,
                                                spokenProgress = msg.spokenProgress,
                                                isStreaming = !msg.isFinal || msg.spokenProgress < 0.99f
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary
                                        )
                                    }
                                }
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
                    style = SpanStyle(color = TextPrimary, fontWeight = FontWeight.Medium),
                    start = range.first,
                    end = range.last + 1
                )
            }
            i == spokenCount - 1 -> {
                addStyle(
                    style = SpanStyle(
                        color = MayaBubbleAccent,
                        fontWeight = FontWeight.SemiBold,
                        background = MayaBubbleAccent.copy(alpha = 0.18f)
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
