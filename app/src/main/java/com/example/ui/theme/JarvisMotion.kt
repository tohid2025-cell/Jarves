package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Shared iOS-inspired spring physics and glassmorphic design tokens (v2.57).
 *
 * Uses GPU-accelerated [graphicsLayer] transforms and lightweight translucent
 * gradient borders (no expensive per-frame RenderEffect blur on animated panels)
 * so transitions stay fluid at 60–120 Hz and safely interrupt/reverse mid-flight.
 */
object JarvisMotion {

    /** Crisp, fast tactile bounce on buttons, pills, and icon chips (60 FPS GPU transform). */
    val ButtonBounceSpring = spring<Float>(
        dampingRatio = 0.68f,
        stiffness = 620f
    )

    /** Smooth interruptible spring for panels, sheets, and live overlays. */
    val PanelSpringFloat = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth interruptible spring for vertical panel slide transitions. */
    val PanelSpringOffset = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Soft spring for Maya floating bubble snap-back on drag release. */
    val BubbleReturnSpring = spring<Offset>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth spring for Maya floating bubble resize & preset changes. */
    val BubbleResizeSpring = spring<Float>(
        dampingRatio = 0.74f,
        stiffness = Spring.StiffnessMedium
    )

    /** Shared-element-style screen expansion spring (Home -> Settings / Memory Hub). */
    val ScreenTransitionSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth spring for sliding segmented thumbs (Jarvis / Maya switch, Language pill). */
    val SegmentThumbSpring = spring<Float>(
        dampingRatio = 0.76f,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * Computes a clamped spring press scale for callers/unit tests.
     */
    fun targetPressScale(isPressed: Boolean, pressedScale: Float = 0.95f): Float {
        return if (isPressed) pressedScale.coerceIn(0.80f, 1.0f) else 1f
    }
}

/**
 * Lightweight deep-obsidian glassmorphic color palette (v2.58).
 * Relies on crisp translucent fills and thin high-clarity borders instead of
 * heavy multi-layer shadows or full-screen RenderEffect blurs so phones stay at 60 FPS.
 */
object JarvisGlassPalette {
    val CardTop = Color(0xDC13212B)
    val CardBottom = Color(0xD60C151D)
    val CardBorder = Color(0x3D8EDCF4)
    val CardBorderSoft = Color(0x268AD4EA)
    val PillTop = Color(0xD61B2D39)
    val PillBottom = Color(0xCC121F28)
    val PillBorder = Color(0x389EDDF2)
    val ActiveCyanFill = Color(0x2E16BBD8)
    val ActiveCyanBorder = Color(0xBD33E2FF)
    val CyanGlow = Color(0xFF33E2FF)
    val MayaCoralStart = Color(0xFFFF7A99)
    val MayaCoralEnd = Color(0xFFFF4067)
    val EndVoiceRedStart = Color(0xFFFF5F7E)
    val EndVoiceRedEnd = Color(0xFFFF2E55)
    val DividerSubtle = Color(0x1F9ED8EE)
    val IconTileTint = Color(0x292EC6E3)
    val BadgePillFill = Color(0x332EC6E3)
    val ShadowAmbient = Color(0x4D000000)
    val ShadowCyanSpot = Color(0x2633E2FF)
    val ShadowCoralSpot = Color(0x33FF4067)

    fun cardBrush(): Brush = Brush.verticalGradient(
        colors = listOf(CardTop, CardBottom)
    )

    fun pillBrush(): Brush = Brush.verticalGradient(
        colors = listOf(PillTop, PillBottom)
    )

    fun mayaGradient(): Brush = Brush.horizontalGradient(
        colors = listOf(MayaCoralStart, MayaCoralEnd)
    )

    fun endVoiceGradient(): Brush = Brush.horizontalGradient(
        colors = listOf(EndVoiceRedStart, EndVoiceRedEnd)
    )

    fun jarvisGradient(): Brush = Brush.horizontalGradient(
        colors = listOf(Color(0xFF28E7FF), Color(0xFF00B4D8))
    )
}

/**
 * Adds a fast, light GPU spring scale bounce whenever the user presses a button, chip, or card.
 * Always executes in [graphicsLayer] so it never triggers re-layout or drops frames.
 */
fun Modifier.springPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = JarvisMotion.targetPressScale(isPressed, pressedScale),
        animationSpec = JarvisMotion.ButtonBounceSpring,
        label = "spring_press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight deep-obsidian glassmorphic card modifier.
 * Avoids heavy multi-layer shadows/blur so scrolling lists stay smooth at 60 FPS.
 */
fun Modifier.refGlassCard(
    shape: Shape = RoundedCornerShape(22.dp),
    borderColor: Color = JarvisGlassPalette.CardBorder,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 0.dp,
    spotColor: Color = JarvisGlassPalette.ShadowCyanSpot
): Modifier = (if (elevation > 0.dp) {
    this.shadow(
        elevation = elevation.coerceAtMost(6.dp),
        shape = shape,
        clip = false,
        ambientColor = JarvisGlassPalette.ShadowAmbient,
        spotColor = spotColor
    )
} else this)
    .clip(shape)
    .background(JarvisGlassPalette.cardBrush())
    .border(BorderStroke(borderWidth, borderColor), shape)

/**
 * Lightweight deep-obsidian glassmorphic pill modifier for floating controls, chips, and buttons.
 */
fun Modifier.refGlassPill(
    shape: Shape = RoundedCornerShape(999.dp),
    borderColor: Color = JarvisGlassPalette.PillBorder,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 0.dp,
    spotColor: Color = JarvisGlassPalette.ShadowCyanSpot
): Modifier = (if (elevation > 0.dp) {
    this.shadow(
        elevation = elevation.coerceAtMost(4.dp),
        shape = shape,
        clip = false,
        ambientColor = JarvisGlassPalette.ShadowAmbient,
        spotColor = spotColor
    )
} else this)
    .clip(shape)
    .background(JarvisGlassPalette.pillBrush())
    .border(BorderStroke(borderWidth, borderColor), shape)
