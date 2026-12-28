package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.MayaBubbleDefaults
import com.example.model.VoiceSessionState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating chat-head Maya avatar bubble (v2.37):
 * - Single-finger drag freely to any edge; springs back to its home position on release.
 * - Two-finger pinch to resize smoothly between [MayaBubbleDefaults.MIN_SIZE_DP] and [MAX_SIZE_DP].
 * - Tap to start/stop the active voice session.
 */
@Composable
fun MayaAvatarBubble(
    voiceState: VoiceSessionState,
    amplitude: Float,
    customPortraitPath: String,
    bubbleSizeDp: Float,
    contentDescriptionText: String,
    isStrangerRejected: Boolean,
    onTap: () -> Unit,
    onBubbleSizeChanged: (Float) -> Unit,
    maxDragXFractionPx: Float,
    maxDragYFractionPx: Float,
    modifier: Modifier = Modifier,
    isSpeaking: Boolean = false,
    avatarContent: (@Composable (sizeDp: Float) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSizeChanged by rememberUpdatedState(onBubbleSizeChanged)
    val currentMaxX by rememberUpdatedState(maxDragXFractionPx)
    val currentMaxY by rememberUpdatedState(maxDragYFractionPx)

    val offsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var liveSizeDp by remember { mutableFloatStateOf(MayaBubbleDefaults.sanitizeSizeDp(bubbleSizeDp)) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(bubbleSizeDp) {
        liveSizeDp = MayaBubbleDefaults.sanitizeSizeDp(bubbleSizeDp)
    }

    val safeSizeDp = MayaBubbleDefaults.sanitizeSizeDp(liveSizeDp)

    Box(
        modifier = modifier
            .offset {
                IntOffset(
                    x = offsetAnim.value.x.roundToInt(),
                    y = offsetAnim.value.y.roundToInt()
                )
            }
            .testTag("maya_floating_bubble")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var totalPan = Offset.Zero
                    var didDrag = false
                    var didPinch = false
                    var latestSize = liveSizeDp

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom.isFinite() && abs(zoom - 1f) > 0.005f) {
                                didPinch = true
                                latestSize = MayaBubbleDefaults.sanitizeSizeDp(latestSize * zoom)
                                liveSizeDp = latestSize
                                event.changes.forEach { it.consume() }
                            }
                        } else if (pressedCount == 1 && !didPinch) {
                            val pan = event.calculatePan()
                            if (pan != Offset.Zero) {
                                totalPan += pan
                                if (!didDrag && totalPan.getDistance() > touchSlop) {
                                    didDrag = true
                                    isDragging = true
                                }
                                if (didDrag) {
                                    val bubbleHalfPx = with(density) { (latestSize / 2f).dp.toPx() }
                                    val limitX = (currentMaxX - bubbleHalfPx * 0.45f).coerceAtLeast(80f)
                                    val limitY = (currentMaxY - bubbleHalfPx * 0.45f).coerceAtLeast(80f)
                                    val next = Offset(
                                        x = (offsetAnim.value.x + pan.x).coerceIn(-limitX, limitX),
                                        y = (offsetAnim.value.y + pan.y).coerceIn(-limitY, limitY)
                                    )
                                    scope.launch {
                                        offsetAnim.snapTo(next)
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (didPinch) {
                        currentOnSizeChanged(latestSize)
                    }
                    isDragging = false
                    if (didDrag) {
                        // Return smoothly to original home position on release
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    } else if (!didPinch) {
                        currentOnTap()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (avatarContent != null) {
            avatarContent(safeSizeDp)
        } else {
            MayaAnimatedPortrait(
                voiceState = voiceState,
                amplitude = amplitude,
                customPortraitPath = customPortraitPath,
                contentDescriptionText = contentDescriptionText,
                isStrangerRejected = isStrangerRejected,
                isSpeaking = isSpeaking,
                isDragging = isDragging,
                size = safeSizeDp.dp,
                onClick = {},
                enableInternalClick = false
            )
        }
    }
}
