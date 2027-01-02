package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanPulse
import kotlin.math.roundToInt

/**
 * Pure math helper for clamping draggable active indicator coordinates
 * so it stays cleanly within screen bounds and never hides off-screen.
 */
object ActiveIndicatorBounds {
    const val DEFAULT_X_FRACTION = 0.88f
    const val DEFAULT_Y_FRACTION = 0.18f
    const val MIN_FRACTION = 0.04f
    const val MAX_FRACTION = 0.96f

    fun clampFraction(raw: Float): Float {
        if (!raw.isFinite()) return 0.5f
        return raw.coerceIn(MIN_FRACTION, MAX_FRACTION)
    }

    fun shouldShow(
        enabled: Boolean,
        isSessionActive: Boolean,
        isSilenced: Boolean
    ): Boolean = enabled && isSessionActive && !isSilenced
}

/**
 * Small draggable spinning circular dot shown while Maya/Jarvis is actively listening/speaking.
 * - Hidden immediately when silenced ("চুপ") or when disabled in Settings.
 * - User can drag anywhere inside screen bounds; position stays where released and is persisted.
 * - Compact footprint so surrounding controls and text stay unobstructed.
 */
@Composable
fun ActiveIndicatorDotOverlay(
    enabled: Boolean,
    isSessionActive: Boolean,
    isSilenced: Boolean,
    isMayaPersona: Boolean,
    savedXFraction: Float,
    savedYFraction: Float,
    contentDescriptionText: String,
    onPositionSaved: (xFraction: Float, yFraction: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = ActiveIndicatorBounds.shouldShow(
        enabled = enabled,
        isSessionActive = isSessionActive,
        isSilenced = isSilenced
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160)),
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val dotSizeDp = 34.dp
            val dotSizePx = with(density) { dotSizeDp.toPx() }
            val marginPx = with(density) { 8.dp.toPx() }
            val maxW = (constraints.maxWidth.toFloat() - dotSizePx - marginPx).coerceAtLeast(marginPx)
            val maxH = (constraints.maxHeight.toFloat() - dotSizePx - marginPx).coerceAtLeast(marginPx)

            var isDragging by remember { mutableStateOf(false) }
            var xFrac by remember { mutableFloatStateOf(ActiveIndicatorBounds.clampFraction(savedXFraction)) }
            var yFrac by remember { mutableFloatStateOf(ActiveIndicatorBounds.clampFraction(savedYFraction)) }

            LaunchedEffect(savedXFraction, savedYFraction) {
                if (!isDragging) {
                    xFrac = ActiveIndicatorBounds.clampFraction(savedXFraction)
                    yFrac = ActiveIndicatorBounds.clampFraction(savedYFraction)
                }
            }

            val infinite = rememberInfiniteTransition(label = "active_indicator_spin")
            val spinAngle by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "active_dot_angle"
            )

            val accent = if (isMayaPersona) Color(0xFFFF7AA2) else CyanPulse
            val xPx = (xFrac * maxW).coerceIn(marginPx, maxW)
            val yPx = (yFrac * maxH).coerceIn(marginPx, maxH)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .size(dotSizeDp)
                    .clip(CircleShape)
                    .background(Color(0xB309111B))
                    .pointerInput(maxW, maxH) {
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = {
                                isDragging = false
                                onPositionSaved(
                                    ActiveIndicatorBounds.clampFraction(xFrac),
                                    ActiveIndicatorBounds.clampFraction(yFrac)
                                )
                            },
                            onDragCancel = { isDragging = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val nextX = ((xFrac * maxW) + dragAmount.x).coerceIn(marginPx, maxW)
                                val nextY = ((yFrac * maxH) + dragAmount.y).coerceIn(marginPx, maxH)
                                xFrac = (nextX / maxW).coerceIn(
                                    ActiveIndicatorBounds.MIN_FRACTION,
                                    ActiveIndicatorBounds.MAX_FRACTION
                                )
                                yFrac = (nextY / maxH).coerceIn(
                                    ActiveIndicatorBounds.MIN_FRACTION,
                                    ActiveIndicatorBounds.MAX_FRACTION
                                )
                            }
                        )
                    }
                    .semantics { contentDescription = contentDescriptionText }
                    .testTag("active_indicator_dot")
            ) {
                Canvas(
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { rotationZ = spinAngle }
                ) {
                    val strokeW = 2.6.dp.toPx()
                    drawCircle(
                        color = accent.copy(alpha = 0.22f),
                        style = Stroke(width = strokeW)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, accent.copy(alpha = 0.65f), accent)
                        ),
                        startAngle = 0f,
                        sweepAngle = 210f,
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    drawCircle(
                        color = accent,
                        radius = 3.2.dp.toPx()
                    )
                }
            }
        }
    }
}
