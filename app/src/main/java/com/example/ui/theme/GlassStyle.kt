package com.example.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared frosted-glass styling tokens for Jarvis (inspired by translucent glass cards).
 * Uses RenderEffect blur on Android 12+ (API 31+) inside a dedicated background layer
 * so foreground text always remains crisp, and falls back to translucent tint + light
 * border + soft shadow on older Android versions with zero crash risk.
 */
object JarvisGlass {
    val FillTop = Color.White.copy(alpha = 0.17f)
    val FillBottom = Color.White.copy(alpha = 0.10f)
    val BorderLight = Color.White.copy(alpha = 0.24f)
    val BorderHighlight = Color.White.copy(alpha = 0.34f)
    val NavFillTop = Color.White.copy(alpha = 0.15f)
    val NavFillBottom = Color.White.copy(alpha = 0.08f)
    val DefaultRadius = 20.dp
    val DefaultElevation = 10.dp

    fun backgroundBrush(tint: Color = Color.Transparent): Brush {
        val baseTop = if (tint == Color.Transparent) {
            FillTop
        } else {
            tint.copy(alpha = (tint.alpha * 0.65f + 0.10f).coerceAtMost(0.32f))
        }
        val baseBottom = if (tint == Color.Transparent) {
            FillBottom
        } else {
            tint.copy(alpha = (tint.alpha * 0.38f + 0.06f).coerceAtMost(0.22f))
        }
        return Brush.verticalGradient(
            colors = listOf(baseTop, baseBottom)
        )
    }
}

/**
 * Frosted glass container whose background layer applies API 31+ RenderEffect blur
 * while keeping child text and controls sharp and WCAG AA legible.
 */
@Composable
fun GlassContainer(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(JarvisGlass.DefaultRadius),
    borderColor: Color = JarvisGlass.BorderLight,
    borderWidth: Dp = 1.dp,
    tint: Color = Color.Transparent,
    elevation: Dp = JarvisGlass.DefaultElevation,
    blurRadiusDp: Float = 18f,
    content: @Composable BoxScope.() -> Unit
) {
    val bgBrush = JarvisGlass.backgroundBrush(tint)
    Box(
        modifier = modifier
            .shadow(elevation = elevation, shape = shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = CyanPulse.copy(alpha = 0.12f))
            .clip(shape)
    ) {
        // Dedicated backdrop layer: blurred on API 31+, clean translucent glass fallback on API < 31
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(BgObsidian.copy(alpha = 0.42f))
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadiusDp > 0f) {
                        Modifier.graphicsLayer {
                            val px = blurRadiusDp * density
                            renderEffect = RenderEffect.createBlurEffect(
                                px,
                                px,
                                Shader.TileMode.CLAMP
                            ).asComposeRenderEffect()
                        }
                    } else {
                        Modifier
                    }
                )
                .background(bgBrush)
        )
        // Thin luminous glass border + crisp content
        Box(
            modifier = Modifier
                .border(BorderStroke(borderWidth, borderColor), shape),
            content = content
        )
    }
}

/**
 * Lightweight Modifier variant for cards/bars that already host their own Surface/Card structure.
 */
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(JarvisGlass.DefaultRadius),
    borderColor: Color = JarvisGlass.BorderLight,
    borderWidth: Dp = 1.dp,
    tint: Color = Color.Transparent,
    elevation: Dp = 8.dp
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = 0.45f),
        spotColor = CyanPulse.copy(alpha = 0.10f)
    )
    .clip(shape)
    .background(BgObsidian.copy(alpha = 0.42f))
    .background(JarvisGlass.backgroundBrush(tint))
    .border(BorderStroke(borderWidth, borderColor), shape)
