package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.VoiceSessionState
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RoseAlert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

private val MayaRoseAccent = Color(0xFFFF8AA6)
private val MayaAmberGlow = Color(0xFFFFC285)

/**
 * Gently animated character artwork for Maya (no face required):
 * - Subtle breathing scale, soft vertical float, & gentle sway
 * - Shimmering warm aura sweep + voice-reactive outer pulse
 * - Supports custom user-selected image stored in filesDir with fallback to bundled character art
 */
@Composable
fun MayaAnimatedPortrait(
    voiceState: VoiceSessionState,
    amplitude: Float,
    customPortraitPath: String,
    contentDescriptionText: String,
    isStrangerRejected: Boolean = false,
    isSpeaking: Boolean = false,
    isDragging: Boolean = false,
    size: Dp = 188.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enableInternalClick: Boolean = true
) {
    // Decode custom user image off the main thread with safe downsampling to avoid jank/ANRs
    val customBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = customPortraitPath
    ) {
        value = if (customPortraitPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodeDownsampledPortrait(customPortraitPath, maxDimPx = 512)
            }
        }
    }

    val infinite = rememberInfiniteTransition(label = "maya_portrait")
    val breathe by infinite.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "maya_breathe"
    )
    val swayDegrees by infinite.animateFloat(
        initialValue = -1.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "maya_sway"
    )
    val floatOffsetPx by infinite.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "maya_float"
    )
    val shimmerAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "maya_shimmer"
    )

    val effectiveSpeaking = isSpeaking || voiceState == VoiceSessionState.SPEAKING
    val effectiveBreathe = if (isDragging) 1f else breathe
    val effectiveSway = if (isDragging) 0f else swayDegrees
    val effectiveFloat = if (isDragging) 0f else floatOffsetPx

    val ampBoost = amplitude.coerceIn(0f, 1f) * if (effectiveSpeaking) 0.14f else 0.08f
    val activeState = effectiveSpeaking ||
        voiceState == VoiceSessionState.LISTENING ||
        voiceState == VoiceSessionState.LIVE_ACTIVE ||
        voiceState == VoiceSessionState.LIVE_CONNECTING ||
        voiceState == VoiceSessionState.THINKING

    val ringPrimary = when {
        isStrangerRejected -> RoseAlert
        effectiveSpeaking -> MayaRoseAccent
        voiceState == VoiceSessionState.LISTENING ||
            voiceState == VoiceSessionState.LIVE_ACTIVE -> CyanPulse
        voiceState == VoiceSessionState.THINKING ||
            voiceState == VoiceSessionState.LIVE_CONNECTING -> MayaAmberGlow
        else -> MayaRoseAccent.copy(alpha = 0.72f)
    }
    val ringSecondary = when {
        isStrangerRejected -> RoseAlert.copy(alpha = 0.45f)
        else -> CyanPulse.copy(alpha = if (activeState) 0.78f else 0.42f)
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText }
            .testTag("maya_portrait_button")
            .let { base -> if (enableInternalClick) base.clickable(onClick = onClick) else base },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringPrimary.copy(alpha = if (activeState) 0.36f else 0.18f),
                        ringSecondary.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius
            )

            // Outer breathing halo ring
            val rad = Math.toRadians(shimmerAngle.toDouble())
            val sweepOffset = Offset(
                x = center.x + (cos(rad) * radius * 0.75f).toFloat(),
                y = center.y + (sin(rad) * radius * 0.75f).toFloat()
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(ringPrimary, ringSecondary, ringPrimary.copy(alpha = 0.25f)),
                    start = sweepOffset,
                    end = Offset(this.size.width - sweepOffset.x, this.size.height - sweepOffset.y)
                ),
                radius = radius * (0.86f + ampBoost * 0.5f),
                style = Stroke(width = if (activeState) 4.dp.toPx() else 2.dp.toPx())
            )
        }

        val innerSize = size * 0.76f
        Box(
            modifier = Modifier
                .size(innerSize)
                .scale(effectiveBreathe + ampBoost)
                .graphicsLayer {
                    rotationZ = effectiveSway
                    translationY = effectiveFloat
                }
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    color = ringPrimary.copy(alpha = 0.85f),
                    shape = CircleShape
                )
        ) {
            val localCustomBitmap = customBitmap
            if (localCustomBitmap != null) {
                Image(
                    bitmap = localCustomBitmap,
                    contentDescription = contentDescriptionText,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_maya_character_1798016612604),
                    contentDescription = contentDescriptionText,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Soft shimmering highlight veil over hair/rim
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rad = Math.toRadians(shimmerAngle.toDouble())
                val start = Offset(
                    x = this.size.width * (0.5f + 0.45f * cos(rad).toFloat()),
                    y = this.size.height * (0.15f + 0.25f * sin(rad).toFloat())
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (effectiveSpeaking) 0.18f else 0.08f),
                            Color.Transparent
                        ),
                        center = start,
                        radius = this.size.minDimension * 0.55f
                    )
                )
            }
        }
    }
}

private fun decodeDownsampledPortrait(
    path: String,
    maxDimPx: Int
): androidx.compose.ui.graphics.ImageBitmap? {
    val file = File(path)
    if (!file.exists() || file.length() <= 0L) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val outW = bounds.outWidth
        val outH = bounds.outHeight
        var sampleSize = 1
        if (outW > maxDimPx || outH > maxDimPx) {
            val halfW = outW / 2
            val halfH = outH / 2
            while ((halfW / sampleSize) >= maxDimPx && (halfH / sampleSize) >= maxDimPx) {
                sampleSize *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}
