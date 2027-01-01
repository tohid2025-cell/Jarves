package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.MayaBubbleDefaults
import com.example.model.VoiceSessionState
import com.example.ui.theme.JarvisMotion
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating chat-head Maya avatar bubble (v2.57):
 * - Single-finger drag freely to any edge; springs back smoothly on release (interruptible mid-flight).
 * - Two-finger pinch or settings preset resize animates with spring physics.
 * - Tap gives a light iOS spring bounce and opens/stops the active voice session.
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
    showSideSoundWaves: Boolean = false,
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
    var targetSizeDp by remember { mutableFloatStateOf(MayaBubbleDefaults.sanitizeSizeDp(bubbleSizeDp)) }
    var isDragging by remember { mutableStateOf(false) }
    var isPinching by remember { mutableStateOf(false) }
    var isPressed by remember { mutableStateOf(false) }

    LaunchedEffect(bubbleSizeDp) {
        if (!isPinching) {
            targetSizeDp = MayaBubbleDefaults.sanitizeSizeDp(bubbleSizeDp)
        }
    }

    val animatedSizeDp by animateFloatAsState(
        targetValue = MayaBubbleDefaults.sanitizeSizeDp(targetSizeDp),
        animationSpec = JarvisMotion.BubbleResizeSpring,
        label = "maya_bubble_spring_size"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !isDragging) 0.93f else 1f,
        animationSpec = JarvisMotion.ButtonBounceSpring,
        label = "maya_bubble_press_scale"
    )
    val safeSizeDp = MayaBubbleDefaults.sanitizeSizeDp(if (isPinching) targetSizeDp else animatedSizeDp)

    Box(
        modifier = modifier
            .offset {
                IntOffset(
                    x = offsetAnim.value.x.roundToInt(),
                    y = offsetAnim.value.y.roundToInt()
                )
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .testTag("maya_floating_bubble")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    var totalPan = Offset.Zero
                    var didDrag = false
                    var didPinch = false
                    var latestSize = targetSizeDp

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom.isFinite() && abs(zoom - 1f) > 0.005f) {
                                didPinch = true
                                isPinching = true
                                latestSize = MayaBubbleDefaults.sanitizeSizeDp(latestSize * zoom)
                                targetSizeDp = latestSize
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

                    isPressed = false
                    isPinching = false
                    if (didPinch) {
                        currentOnSizeChanged(latestSize)
                    }
                    isDragging = false
                    if (didDrag) {
                        // Interruptible spring snap-back to original home position on release
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = JarvisMotion.BubbleReturnSpring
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
                enableInternalClick = false,
                showSideSoundWaves = showSideSoundWaves
            )
        }
    }
}
