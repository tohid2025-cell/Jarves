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

    /** Subtle tactile bounce on buttons, pills, and icon chips. */
    val ButtonBounceSpring = spring<Float>(
        dampingRatio = 0.58f,
        stiffness = Spring.StiffnessMedium
    )

    /** Smooth interruptible spring for panels, sheets, and live overlays. */
    val PanelSpringFloat = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth interruptible spring for vertical panel slide transitions. */
    val PanelSpringOffset = spring<IntOffset>(
        dampingRatio = 0.84f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Soft spring for Maya floating bubble snap-back on drag release. */
    val BubbleReturnSpring = spring<Offset>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth spring for Maya floating bubble resize & preset changes. */
    val BubbleResizeSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium
    )

    /** Shared-element-style screen expansion spring (Home -> Settings / Memory Hub). */
    val ScreenTransitionSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Smooth spring for sliding segmented thumbs (Jarvis / Maya switch, Language pill). */
    val SegmentThumbSpring = spring<Float>(
        dampingRatio = 0.74f,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * Computes a clamped spring press scale for callers/unit tests.
     */
    fun targetPressScale(isPressed: Boolean, pressedScale: Float = 0.94f): Float {
        return if (isPressed) pressedScale.coerceIn(0.80f, 1.0f) else 1f
    }
}

/**
 * Glassmorphic color palette matching the v2.57 reference screens
 * while leaving the app's background untouched.
 */
object JarvisGlassPalette {
    val CardTop = Color(0xD41B303C)
    val CardBottom = Color(0xCC101E28)
    val CardBorder = Color(0x478EDCF4)
    val CardBorderSoft = Color(0x2E8AD4EA)
    val PillTop = Color(0xCC243946)
    val PillBottom = Color(0xC2172731)
    val PillBorder = Color(0x3D9EDDF2)
    val ActiveCyanFill = Color(0x3316BBD8)
    val ActiveCyanBorder = Color(0xCC33E2FF)
    val CyanGlow = Color(0xFF33E2FF)
    val MayaCoralStart = Color(0xFFFF7A99)
    val MayaCoralEnd = Color(0xFFFF4067)
    val EndVoiceRedStart = Color(0xFFFF5F7E)
    val EndVoiceRedEnd = Color(0xFFFF2E55)
    val DividerSubtle = Color(0x249ED8EE)
    val IconTileTint = Color(0x2E2EC6E3)
    val BadgePillFill = Color(0x382EC6E3)
    val ShadowAmbient = Color(0x80000000)
    val ShadowCyanSpot = Color(0x3833E2FF)
    val ShadowCoralSpot = Color(0x4DFF4067)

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
 * Adds an iOS-smooth spring scale bounce whenever the user presses a button, chip, or card.
 * Always executes in [graphicsLayer] so it never triggers re-layout or drops frames.
 */
fun Modifier.springPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f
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
 * Translucent glassmorphic card modifier matching the v2.57 reference aesthetic
 * with zero expensive RenderEffect blur overhead.
 */
fun Modifier.refGlassCard(
    shape: Shape = RoundedCornerShape(22.dp),
    borderColor: Color = JarvisGlassPalette.CardBorder,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 12.dp,
    spotColor: Color = JarvisGlassPalette.ShadowCyanSpot
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = JarvisGlassPalette.ShadowAmbient,
        spotColor = spotColor
    )
    .clip(shape)
    .background(JarvisGlassPalette.cardBrush())
    .border(BorderStroke(borderWidth, borderColor), shape)

/**
 * Translucent glassmorphic pill modifier for floating controls, chips, and action buttons.
 */
fun Modifier.refGlassPill(
    shape: Shape = RoundedCornerShape(999.dp),
    borderColor: Color = JarvisGlassPalette.PillBorder,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 6.dp,
    spotColor: Color = JarvisGlassPalette.ShadowCyanSpot
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = JarvisGlassPalette.ShadowAmbient,
        spotColor = spotColor
    )
    .clip(shape)
    .background(JarvisGlassPalette.pillBrush())
    .border(BorderStroke(borderWidth, borderColor), shape)
