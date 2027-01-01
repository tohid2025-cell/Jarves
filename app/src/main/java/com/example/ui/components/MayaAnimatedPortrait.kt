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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
    enableInternalClick: Boolean = true,
    showSideSoundWaves: Boolean = false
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
        val wavePath = remember { Path() }
        val innerWavePath = remember { Path() }
        val violetAura = Color(0xFF9E7BFF)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val rad = Math.toRadians(shimmerAngle.toDouble())
            val phaseF = rad.toFloat()

            // Soft layered ambient glow (lightweight radial gradient, no blur)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CyanPulse.copy(alpha = if (activeState) 0.30f else 0.14f),
                        violetAura.copy(alpha = if (activeState) 0.14f else 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.18f
                ),
                radius = radius * 1.18f
            )

            // Horizontal symmetrical cyan-to-violet soundwave rays on Home (Ref Image 1)
            if (showSideSoundWaves && (activeState || safePositiveAmp(amplitude) > 0.05f)) {
                val barCount = 12
                val barGap = 4.5.dp.toPx()
                val startOffset = radius * 0.88f
                val maxBarHalf = radius * (if (effectiveSpeaking) 0.28f else 0.16f) * (0.55f + amplitude.coerceIn(0f, 1f) * 0.7f)
                val strokeW = 2.5.dp.toPx()
                for (side in -1..1 step 2) {
                    for (i in 0 until barCount) {
                        val t = i.toFloat() / (barCount - 1)
                        val env = sin((1f - t) * Math.PI).toFloat().coerceAtLeast(0.15f)
                        val osc = ((sin(phaseF * (if (effectiveSpeaking) 5f else 2.5f) - i * 0.72f) + 1f) * 0.5f)
                        val h = (2.dp.toPx() + maxBarHalf * env * (0.28f + 0.72f * osc))
                        val x = center.x + side * (startOffset + i * barGap)
                        val barColor = if (side < 0) CyanPulse else lerp(CyanPulse, MayaRoseAccent, t * 0.85f)
                        drawLine(
                            color = barColor.copy(alpha = (0.85f * (1f - t * 0.55f)).coerceIn(0.2f, 0.9f)),
                            start = Offset(x, center.y - h),
                            end = Offset(x, center.y + h),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            // Undulating organic multi-layer glowing aura wave ring (Ref Image 2)
            if (activeState) {
                val waveAmp = (if (effectiveSpeaking) 0.065f else 0.032f) + amplitude.coerceIn(0f, 1f) * 0.045f
                val outerBase = radius * 0.98f
                val innerBase = radius * 0.89f
                val segments = 48
                wavePath.reset()
                innerWavePath.reset()
                for (i in 0..segments) {
                    val theta = (i.toFloat() / segments) * (Math.PI * 2.0).toFloat()
                    val harmonic = sin(theta * 6f + phaseF * 3f) * 0.6f + cos(theta * 4f - phaseF * 2f) * 0.4f
                    val rOut = outerBase * (1f + waveAmp * harmonic)
                    val rIn = innerBase * (1f + waveAmp * 0.65f * -harmonic)
                    val ox = center.x + cos(theta) * rOut
                    val oy = center.y + sin(theta) * rOut
                    val ix = center.x + cos(theta) * rIn
                    val iy = center.y + sin(theta) * rIn
                    if (i == 0) {
                        wavePath.moveTo(ox, oy)
                        innerWavePath.moveTo(ix, iy)
                    } else {
                        wavePath.lineTo(ox, oy)
                        innerWavePath.lineTo(ix, iy)
                    }
                }
                wavePath.close()
                innerWavePath.close()
                drawPath(
                    path = wavePath,
                    brush = Brush.sweepGradient(
                        colors = listOf(CyanPulse, violetAura, MayaRoseAccent, CyanPulse),
                        center = center
                    ),
                    style = Stroke(width = 2.dp.toPx()),
                    alpha = 0.62f
                )
                drawPath(
                    path = innerWavePath,
                    brush = Brush.sweepGradient(
                        colors = listOf(violetAura, CyanPulse, MayaRoseAccent, violetAura),
                        center = center
                    ),
                    style = Stroke(width = 1.6.dp.toPx()),
                    alpha = 0.46f
                )
            }

            // Outer breathing halo ring
            val sweepOffset = Offset(
                x = center.x + (cos(rad) * radius * 0.75f).toFloat(),
                y = center.y + (sin(rad) * radius * 0.75f).toFloat()
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(ringPrimary, ringSecondary, violetAura.copy(alpha = 0.55f), ringPrimary.copy(alpha = 0.25f)),
                    start = sweepOffset,
                    end = Offset(this.size.width - sweepOffset.x, this.size.height - sweepOffset.y)
                ),
                radius = radius * (0.83f + ampBoost * 0.42f),
                style = Stroke(width = if (activeState) 3.dp.toPx() else 2.dp.toPx())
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

private fun safePositiveAmp(amp: Float): Float = if (amp.isFinite()) amp.coerceIn(0f, 1f) else 0f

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
