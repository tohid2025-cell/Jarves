package com.example.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.VoiceSessionState
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanDeep
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SkyAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val MAX_HOLOGRAM_DOTS = 96
private const val MIN_HOLOGRAM_DOTS = 28

/**
 * Shared lifecycle/screen-aware hologram clock with adaptive particle budget (28..96 dots)
 * driven by rolling EMA frame render time so older or thermally throttled devices stay smooth.
 */
@Composable
private fun rememberHologramMotionState(
    voiceState: VoiceSessionState,
    audioAmplitude: Float,
    isLiveSpeaking: Boolean,
    strangerRejectedSeq: Int,
    adaptiveParticles: Boolean
): HologramMotionState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var isScreenOn by remember {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        mutableStateOf(pm?.isInteractive ?: true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> isScreenOn = false
                    Intent.ACTION_SCREEN_ON -> isScreenOn = true
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
        }
    }

    val crimsonBlend = remember { Animatable(0f) }
    LaunchedEffect(strangerRejectedSeq) {
        if (strangerRejectedSeq > 0) {
            crimsonBlend.snapTo(1f)
            delay(650L)
            crimsonBlend.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1150, easing = FastOutSlowInEasing)
            )
        }
    }

    val isListening = voiceState == VoiceSessionState.LISTENING ||
        voiceState == VoiceSessionState.LIVE_ACTIVE
    val isThinking = voiceState == VoiceSessionState.THINKING ||
        voiceState == VoiceSessionState.LIVE_CONNECTING
    val isSpeaking = voiceState == VoiceSessionState.SPEAKING || isLiveSpeaking
    val isHighActivity = isListening || isThinking || isSpeaking ||
        audioAmplitude > 0.05f || crimsonBlend.value > 0.01f

    val animSeconds = remember { mutableFloatStateOf(0f) }
    val smoothAmplitude = remember { mutableFloatStateOf(0f) }
    val activeDotCount = remember { mutableIntStateOf(64) }

    LaunchedEffect(isResumed, isScreenOn, isHighActivity, audioAmplitude, isListening, isThinking, isSpeaking) {
        if (!isResumed || !isScreenOn) return@LaunchedEffect
        var lastNs = System.nanoTime()
        var emaFrameMs = 16.0f
        var checkCounter = 0
        while (isActive) {
            if (isHighActivity || crimsonBlend.value > 0.01f) {
                withFrameNanos { nowNs ->
                    val rawDtMs = ((nowNs - lastNs).coerceIn(1_000_000L, 120_000_000L)) / 1_000_000f
                    val dt = rawDtMs / 1000f
                    lastNs = nowNs

                    if (adaptiveParticles) {
                        emaFrameMs = emaFrameMs * 0.88f + rawDtMs * 0.12f
                        checkCounter++
                        if (checkCounter >= 12) {
                            checkCounter = 0
                            val cur = activeDotCount.intValue
                            if (emaFrameMs > 23f && cur > MIN_HOLOGRAM_DOTS) {
                                activeDotCount.intValue = (cur - 8).coerceAtLeast(MIN_HOLOGRAM_DOTS)
                            } else if (emaFrameMs < 14f && cur < MAX_HOLOGRAM_DOTS) {
                                activeDotCount.intValue = (cur + 6).coerceAtMost(MAX_HOLOGRAM_DOTS)
                            }
                        }
                    }

                    val speed = when {
                        isThinking -> 2.8f
                        isSpeaking -> 2.15f
                        isListening -> 1.75f
                        else -> 1.15f
                    }
                    animSeconds.floatValue = (animSeconds.floatValue + dt * speed) % 3600f
                    val targetAmp = when {
                        isSpeaking -> (0.38f + 0.28f * sin(animSeconds.floatValue * 6.5f)
                            .let { (it + 1f) * 0.5f }).coerceIn(0f, 1f)
                        else -> audioAmplitude.coerceIn(0f, 1f)
                    }
                    smoothAmplitude.floatValue += (targetAmp - smoothAmplitude.floatValue) * 0.28f
                }
            } else {
                delay(55L) // ~18 fps throttled standby breathing
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs).coerceIn(0L, 250_000_000L)) / 1_000_000_000f
                lastNs = nowNs
                animSeconds.floatValue = (animSeconds.floatValue + dt * 0.8f) % 3600f
                smoothAmplitude.floatValue += (0f - smoothAmplitude.floatValue) * 0.2f
            }
        }
    }

    return remember(animSeconds, smoothAmplitude, crimsonBlend, activeDotCount) {
        HologramMotionState(
            animSeconds = animSeconds,
            smoothAmplitude = smoothAmplitude,
            crimsonBlend = crimsonBlend,
            activeDotCount = activeDotCount
        )
    }
}

private class HologramMotionState(
    val animSeconds: androidx.compose.runtime.MutableFloatState,
    val smoothAmplitude: androidx.compose.runtime.MutableFloatState,
    val crimsonBlend: Animatable<Float, *>,
    val activeDotCount: androidx.compose.runtime.MutableIntState
)

/**
 * Full-screen transparent holographic backdrop stretched across TalkScreen behind all cards.
 * Zero per-frame allocations inside `Canvas`: uses pre-allocated FloatArray particle pools.
 * Automatically scales dot count between 28 and 96 based on device frame rate.
 */
@Composable
fun JarvisFullScreenHologramBackdrop(
    voiceState: VoiceSessionState,
    audioAmplitude: Float,
    isWakeWordStandby: Boolean,
    isLiveSpeaking: Boolean,
    strangerRejectedSeq: Int,
    modifier: Modifier = Modifier
) {
    val motion = rememberHologramMotionState(
        voiceState = voiceState,
        audioAmplitude = audioAmplitude,
        isLiveSpeaking = isLiveSpeaking,
        strangerRejectedSeq = strangerRejectedSeq,
        adaptiveParticles = true
    )

    // Pre-allocated deterministic particle pool (96 particles, zero allocations per frame)
    val particleBaseAngles = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i -> (i * 2.3999632f) } }
    val particleBaseDistRatio = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i -> 0.14f + ((i * 37) % 100) / 115f } }
    val particleAngularSpeed = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i ->
        val dir = if (i % 2 == 0) 1f else -1f
        dir * (0.08f + ((i * 19) % 45) / 160f)
    } }
    val particleSizeDp = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i -> 1.4f + ((i * 13) % 24) / 10f } }
    val particlePhase = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i -> (i * 0.71f) % (2f * PI.toFloat()) } }

    val isListening = voiceState == VoiceSessionState.LISTENING ||
        voiceState == VoiceSessionState.LIVE_ACTIVE
    val isThinking = voiceState == VoiceSessionState.THINKING ||
        voiceState == VoiceSessionState.LIVE_CONNECTING
    val isSpeaking = voiceState == VoiceSessionState.SPEAKING || isLiveSpeaking

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.minDimension <= 1f || size.width <= 1f || size.height <= 1f) return@Canvas
        val cx = size.width * 0.5f
        val cy = size.height * 0.44f
        val center = Offset(cx, cy)
        val diagRadius = hypot(size.width.toDouble(), size.height.toDouble()).toFloat()
            .times(0.55f)
            .coerceAtLeast(2f)
        val t = motion.animSeconds.floatValue
        val amp = motion.smoothAmplitude.floatValue
        val redMix = motion.crimsonBlend.value.coerceIn(0f, 1f)
        val dotLimit = motion.activeDotCount.intValue

        val standbyTint = if (isWakeWordStandby && !isListening && !isThinking && !isSpeaking) {
            lerp(CyanPulse, EmeraldOk, 0.30f)
        } else {
            CyanPulse
        }
        val primaryGlow = lerp(standbyTint, RoseAlert, redMix)
        val accentGlow = lerp(SkyAccent, RoseAlert, redMix * 0.85f)

        // Subtle wide cosmic vignette aura that stays transparent so cards remain high-contrast
        val auraRadius = (diagRadius * (0.72f + amp * 0.15f)).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryGlow.copy(alpha = (0.14f + amp * 0.18f + redMix * 0.14f).coerceAtMost(0.42f)),
                    CyanDeep.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = center,
                radius = auraRadius
            ),
            radius = auraRadius,
            center = center
        )

        // Radiating light beams reaching toward all screen corners
        val rayCount = 16
        val raySpin = t * (if (isThinking) 0.36f else 0.08f)
        for (r in 0 until rayCount) {
            val angle = raySpin + r * (2f * PI.toFloat() / rayCount)
            val cosA = cos(angle.toDouble()).toFloat()
            val sinA = sin(angle.toDouble()).toFloat()
            val innerR = size.minDimension * 0.16f
            val outerR = diagRadius * (0.78f + amp * 0.20f + 0.08f * sin(t * 1.4f + r))
            val rayAlpha = ((if (r % 2 == 0) 0.10f else 0.05f) + amp * 0.12f).coerceAtMost(0.28f)
            drawLine(
                color = primaryGlow.copy(alpha = rayAlpha),
                start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                strokeWidth = if (r % 2 == 0) 1.5.dp.toPx() else 0.9.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Large screen-spanning orbital HUD arcs at low alpha
        val bigOrbit1 = size.minDimension * (0.48f + amp * 0.04f)
        val rot1 = (t * if (isThinking) 42f else 12f) % 360f
        for (seg in 0 until 4) {
            drawArc(
                color = primaryGlow.copy(alpha = (0.13f + amp * 0.12f).coerceAtMost(0.32f)),
                startAngle = rot1 + seg * 90f,
                sweepAngle = 54f,
                useCenter = false,
                topLeft = Offset(cx - bigOrbit1, cy - bigOrbit1),
                size = Size(bigOrbit1 * 2f, bigOrbit1 * 2f),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        val bigOrbit2 = size.minDimension * (0.68f + amp * 0.06f)
        val rot2 = -(t * if (isThinking) 30f else 8f) % 360f
        for (seg in 0 until 3) {
            drawArc(
                color = accentGlow.copy(alpha = (0.09f + amp * 0.10f).coerceAtMost(0.25f)),
                startAngle = rot2 + seg * 120f,
                sweepAngle = 42f,
                useCenter = false,
                topLeft = Offset(cx - bigOrbit2, cy - bigOrbit2),
                size = Size(bigOrbit2 * 2f, bigOrbit2 * 2f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Floating / orbiting / scattering holographic particles across the entire screen
        val speedFactor = if (isListening || isSpeaking || isThinking) 1.6f + amp * 1.4f else 0.7f
        val scatterFactor = 1f + amp * 0.24f + if (isSpeaking) 0.08f * sin(t * 5f) else 0f
        for (i in 0 until dotLimit) {
            val angle = particleBaseAngles[i] + t * particleAngularSpeed[i] * speedFactor
            val drift = 0.035f * sin(t * 1.35f + particlePhase[i])
            val dist = (particleBaseDistRatio[i] + drift) * diagRadius * scatterFactor
            val px = cx + cos(angle.toDouble()).toFloat() * dist
            val py = cy + sin(angle.toDouble()).toFloat() * dist
            if (px < -12f || px > size.width + 12f || py < -12f || py > size.height + 12f) continue

            val twinkle = 0.45f + 0.55f * ((sin(t * 2.4f + particlePhase[i]) + 1f) * 0.5f)
            val baseAlpha = (0.14f + amp * 0.30f + redMix * 0.22f) * twinkle
            val radiusPx = particleSizeDp[i].dp.toPx() * (1f + amp * 0.45f)
            val dotColor = if (i % 4 == 0) accentGlow else primaryGlow

            // Soft outer halo on brighter particles
            if (i % 3 == 0) {
                drawCircle(
                    color = dotColor.copy(alpha = (baseAlpha * 0.30f).coerceAtMost(0.22f)),
                    radius = radiusPx * 2.6f,
                    center = Offset(px, py)
                )
            }
            drawCircle(
                color = dotColor.copy(alpha = baseAlpha.coerceIn(0.08f, 0.70f)),
                radius = radiusPx,
                center = Offset(px, py)
            )
        }
    }
}

/**
 * Centerpiece clickable holographic J.A.R.V.I.S. core button.
 */
@Composable
fun JarvisHologramOrb(
    voiceState: VoiceSessionState,
    audioAmplitude: Float,
    isWakeWordStandby: Boolean,
    isLiveSpeaking: Boolean,
    strangerRejectedSeq: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = rememberHologramMotionState(
        voiceState = voiceState,
        audioAmplitude = audioAmplitude,
        isLiveSpeaking = isLiveSpeaking,
        strangerRejectedSeq = strangerRejectedSeq,
        adaptiveParticles = false
    )

    val isListening = voiceState == VoiceSessionState.LISTENING ||
        voiceState == VoiceSessionState.LIVE_ACTIVE
    val isThinking = voiceState == VoiceSessionState.THINKING ||
        voiceState == VoiceSessionState.LIVE_CONNECTING
    val isSpeaking = voiceState == VoiceSessionState.SPEAKING || isLiveSpeaking

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(172.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = CyanPulse),
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                this.contentDescription = contentDescription
            }
            .testTag("mic_button")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (size.minDimension <= 1f || size.width <= 1f || size.height <= 1f) return@Canvas
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val maxR = (size.minDimension * 0.5f).coerceAtLeast(2f)
            val t = motion.animSeconds.floatValue
            val amp = motion.smoothAmplitude.floatValue
            val redMix = motion.crimsonBlend.value.coerceIn(0f, 1f)

            val baseCyan = if (isWakeWordStandby && !isListening && !isThinking && !isSpeaking) {
                lerp(CyanPulse, EmeraldOk, 0.28f)
            } else {
                CyanPulse
            }
            val primaryGlow = lerp(baseCyan, RoseAlert, redMix)
            val secondaryGlow = lerp(CyanDeep, RoseAlert.copy(alpha = 0.85f), redMix)
            val rimAccent = lerp(SkyAccent, Color(0xFFFF8FA3), redMix)

            val idleBreath = 0.96f + 0.04f * sin(t * 1.9f)
            val voicePulse = if (isListening || isSpeaking || (isWakeWordStandby && amp > 0.05f)) {
                1f + amp * 0.16f
            } else {
                idleBreath
            }

            // 1. Soft atmospheric radial aura
            val haloRadius = (maxR * 0.96f * voicePulse).coerceAtMost(maxR).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = (0.30f + amp * 0.26f + redMix * 0.18f).coerceAtMost(0.68f)),
                        secondaryGlow.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )

            // 2. Outer HUD 24-tick radar ring
            val outerTickRingR = maxR * (0.80f + amp * 0.08f)
            val tickRotationDeg = (t * if (isThinking) 55f else 14f) % 360f
            val tickCount = 24
            for (i in 0 until tickCount) {
                val angleRad = ((i * (360f / tickCount)) + tickRotationDeg) * (PI / 180.0)
                val cosA = cos(angleRad).toFloat()
                val sinA = sin(angleRad).toFloat()
                val waveBoost = if (isListening || isSpeaking) {
                    val harmonic = (sin(angleRad * 3.0 + t * 5.0).toFloat() + 1f) * 0.5f
                    amp * maxR * 0.09f * harmonic
                } else 0f
                val inner = outerTickRingR - maxR * 0.035f
                val outer = outerTickRingR + maxR * 0.03f + waveBoost
                val isMajor = i % 3 == 0
                drawLine(
                    color = primaryGlow.copy(alpha = if (isMajor) 0.76f else 0.32f),
                    start = Offset(cx + cosA * inner, cy + sinA * inner),
                    end = Offset(cx + cosA * outer, cy + sinA * outer),
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 3. Geometric rotating orbital arcs (Iron Man HUD rings)
            val orbit1R = maxR * 0.68f
            val orbit1Start = (t * if (isThinking) 170f else 42f) % 360f
            for (seg in 0 until 3) {
                drawArc(
                    color = primaryGlow.copy(alpha = if (isThinking) 0.92f else 0.68f),
                    startAngle = orbit1Start + seg * 120f,
                    sweepAngle = if (isThinking) 84f else 68f,
                    useCenter = false,
                    topLeft = Offset(cx - orbit1R, cy - orbit1R),
                    size = Size(orbit1R * 2f, orbit1R * 2f),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Counter-rotating inner telemetry ring
            val orbit2R = maxR * (0.56f + amp * 0.04f)
            val orbit2Start = -(t * if (isThinking) 220f else 64f) % 360f
            for (seg in 0 until 4) {
                drawArc(
                    color = rimAccent.copy(alpha = 0.78f),
                    startAngle = orbit2Start + seg * 90f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(cx - orbit2R, cy - orbit2R),
                    size = Size(orbit2R * 2f, orbit2R * 2f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 4. Inner energy ring modulated when speaking or listening
            val innerRingR = (maxR * (0.43f + amp * 0.06f + if (isSpeaking) 0.025f * sin(t * 8f) else 0f))
                .coerceAtLeast(1f)
            drawCircle(
                color = primaryGlow.copy(alpha = 0.88f),
                radius = innerRingR,
                center = center,
                style = Stroke(width = 2.6.dp.toPx())
            )

            // 5. Glowing Arc-Reactor Core
            val coreR = (maxR * (0.37f + amp * 0.04f)).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lerp(Color(0xFFE0FCFF), Color(0xFFFFD6DF), redMix).copy(alpha = 0.96f),
                        primaryGlow.copy(alpha = 0.90f),
                        secondaryGlow.copy(alpha = 0.75f),
                        BgObsidian.copy(alpha = 0.92f)
                    ),
                    center = center,
                    radius = coreR
                ),
                radius = coreR,
                center = center
            )

            // Crisp rim on the core
            drawCircle(
                color = rimAccent.copy(alpha = 0.85f),
                radius = coreR,
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Crisp subtle center glyph inside the luminous orb core
        val iconTint = BgObsidian
        val icon = when (voiceState) {
            VoiceSessionState.LISTENING,
            VoiceSessionState.LIVE_ACTIVE -> JarvisIcons.Stop
            VoiceSessionState.SPEAKING -> JarvisIcons.GraphicEq
            VoiceSessionState.THINKING,
            VoiceSessionState.LIVE_CONNECTING -> JarvisIcons.Sync
            VoiceSessionState.IDLE -> if (isLiveSpeaking) JarvisIcons.GraphicEq else JarvisIcons.Mic
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(30.dp)
        )
    }
}
