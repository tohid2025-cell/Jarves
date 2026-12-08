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

private const val MAX_HOLOGRAM_DOTS = 240
private const val INITIAL_HOLOGRAM_DOTS = 168
private const val MIN_HOLOGRAM_DOTS = 84

private fun finiteUnit(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

/**
 * Shared lifecycle/screen-aware hologram clock with adaptive particle budget (84..240 dots)
 * driven by rolling EMA frame render time so older or thermally throttled devices stay smooth,
 * lower FPS (~17 fps) during quiet standby, and zero work when backgrounded or screen off.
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
    val safeInputAmp = finiteUnit(audioAmplitude)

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
        safeInputAmp > 0.04f || crimsonBlend.value > 0.01f

    val animSeconds = remember { mutableFloatStateOf(0f) }
    val smoothAmplitude = remember { mutableFloatStateOf(0f) }
    val scatterImpulse = remember { mutableFloatStateOf(0f) }
    val activeDotCount = remember { mutableIntStateOf(INITIAL_HOLOGRAM_DOTS) }

    LaunchedEffect(isResumed, isScreenOn, isHighActivity, safeInputAmp, isListening, isThinking, isSpeaking) {
        if (!isResumed || !isScreenOn) return@LaunchedEffect
        var lastNs = System.nanoTime()
        var emaFrameMs = 16.0f
        var checkCounter = 0
        while (isActive) {
            if (isHighActivity || crimsonBlend.value > 0.01f || scatterImpulse.floatValue > 0.01f) {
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
                            if (emaFrameMs > 23.5f && cur > MIN_HOLOGRAM_DOTS) {
                                activeDotCount.intValue = (cur - 16).coerceAtLeast(MIN_HOLOGRAM_DOTS)
                            } else if (emaFrameMs < 14.5f && cur < MAX_HOLOGRAM_DOTS) {
                                activeDotCount.intValue = (cur + 12).coerceAtMost(MAX_HOLOGRAM_DOTS)
                            }
                        }
                    }

                    val amp = smoothAmplitude.floatValue
                    val speed = when {
                        isThinking -> 3.0f
                        isSpeaking -> 2.1f + amp * 1.4f
                        isListening -> 1.65f + amp * 1.3f
                        else -> 0.9f
                    }
                    animSeconds.floatValue = (animSeconds.floatValue + dt * speed) % 3600f

                    val targetAmp = when {
                        isSpeaking && safeInputAmp > 0.03f -> safeInputAmp
                        isSpeaking -> (0.36f + 0.30f * sin(animSeconds.floatValue * 6.5f)
                            .let { (it + 1f) * 0.5f }).coerceIn(0f, 1f)
                        else -> safeInputAmp
                    }
                    val nextAmp = smoothAmplitude.floatValue + (targetAmp - smoothAmplitude.floatValue) * 0.28f
                    smoothAmplitude.floatValue = finiteUnit(nextAmp)

                    val targetScatter = when {
                        isSpeaking || isListening -> (0.20f + targetAmp * 0.80f).coerceIn(0f, 1f)
                        isThinking -> 0.28f
                        else -> 0f
                    }
                    val scatterRate = if (targetScatter > scatterImpulse.floatValue) 0.22f else 0.08f
                    scatterImpulse.floatValue = finiteUnit(
                        scatterImpulse.floatValue + (targetScatter - scatterImpulse.floatValue) * scatterRate
                    )
                }
            } else {
                delay(58L) // ~17 fps low-power calm breathing when quiet
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs).coerceIn(0L, 250_000_000L)) / 1_000_000_000f
                lastNs = nowNs
                animSeconds.floatValue = (animSeconds.floatValue + dt * 0.65f) % 3600f
                smoothAmplitude.floatValue = finiteUnit(smoothAmplitude.floatValue * 0.82f)
                scatterImpulse.floatValue = finiteUnit(scatterImpulse.floatValue * 0.84f)
            }
        }
    }

    return remember(animSeconds, smoothAmplitude, scatterImpulse, crimsonBlend, activeDotCount) {
        HologramMotionState(
            animSeconds = animSeconds,
            smoothAmplitude = smoothAmplitude,
            scatterImpulse = scatterImpulse,
            crimsonBlend = crimsonBlend,
            activeDotCount = activeDotCount
        )
    }
}

private class HologramMotionState(
    val animSeconds: androidx.compose.runtime.MutableFloatState,
    val smoothAmplitude: androidx.compose.runtime.MutableFloatState,
    val scatterImpulse: androidx.compose.runtime.MutableFloatState,
    val crimsonBlend: Animatable<Float, *>,
    val activeDotCount: androidx.compose.runtime.MutableIntState
)

/**
 * Full-screen transparent holographic backdrop stretched across TalkScreen behind all cards.
 * Concentric HUD rings & corner-reaching light beams radiate from the luminous center while
 * 84..240 stardust dots orbit, drift, and scatter outward dynamically when speaking.
 * Zero per-frame allocations inside `Canvas`.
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

    // Pre-allocated deterministic particle pool (up to 240 particles, zero allocations per frame)
    val particleBaseAngles = remember { FloatArray(MAX_HOLOGRAM_DOTS) { i -> i * 2.3999632f } }
    val particleBaseDistRatio = remember {
        FloatArray(MAX_HOLOGRAM_DOTS) { i ->
            // Golden-ratio radial distribution reaching from inner halo all the way to corners
            0.09f + (((i * 73) % 240) / 240f) * 0.98f
        }
    }
    val particleAngularSpeed = remember {
        FloatArray(MAX_HOLOGRAM_DOTS) { i ->
            val dir = if (i % 2 == 0) 1f else -1f
            dir * (0.07f + ((i * 29) % 60) / 170f)
        }
    }
    val particleSizeDp = remember {
        FloatArray(MAX_HOLOGRAM_DOTS) { i -> 1.0f + ((i * 17) % 24) / 10f }
    }
    val particlePhase = remember {
        FloatArray(MAX_HOLOGRAM_DOTS) { i -> (i * 0.67f) % (2f * PI.toFloat()) }
    }
    val particleScatterWeight = remember {
        FloatArray(MAX_HOLOGRAM_DOTS) { i -> 0.45f + ((i * 11) % 10) / 10f }
    }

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
            .times(0.58f)
            .coerceAtLeast(2f)
        val t = motion.animSeconds.floatValue
        val amp = finiteUnit(motion.smoothAmplitude.floatValue)
        val scatter = finiteUnit(motion.scatterImpulse.floatValue)
        val redMix = finiteUnit(motion.crimsonBlend.value)
        val dotLimit = motion.activeDotCount.intValue.coerceIn(MIN_HOLOGRAM_DOTS, MAX_HOLOGRAM_DOTS)

        val standbyTint = if (isWakeWordStandby && !isListening && !isThinking && !isSpeaking) {
            lerp(CyanPulse, EmeraldOk, 0.34f)
        } else {
            CyanPulse
        }
        val turquoiseMid = Color(0xFF00E5CC)
        val primaryGlow = lerp(lerp(standbyTint, turquoiseMid, 0.25f), RoseAlert, redMix)
        val accentGlow = lerp(SkyAccent, RoseAlert, redMix * 0.85f)

        // Transparent center-to-corner atmospheric gradient aura
        val auraRadius = (diagRadius * (0.86f + amp * 0.14f)).coerceAtLeast(2f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryGlow.copy(alpha = (0.16f + amp * 0.22f + redMix * 0.16f).coerceAtMost(0.46f)),
                    turquoiseMid.copy(alpha = (0.08f + amp * 0.10f).coerceAtMost(0.24f)),
                    CyanDeep.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = center,
                radius = auraRadius
            ),
            radius = auraRadius,
            center = center
        )

        // 24 radiating holographic light beams reaching out to all four corners
        val rayCount = 24
        val raySpin = t * (if (isThinking) 0.34f else 0.07f)
        for (r in 0 until rayCount) {
            val angle = raySpin + r * (2f * PI.toFloat() / rayCount)
            val cosA = cos(angle.toDouble()).toFloat()
            val sinA = sin(angle.toDouble()).toFloat()
            val innerR = size.minDimension * 0.12f
            val beamPulse = 0.84f + amp * 0.24f + 0.07f * sin(t * 1.4f + r * 0.7f)
            val outerR = diagRadius * beamPulse
            val rayAlpha = ((if (r % 2 == 0) 0.11f else 0.055f) + amp * 0.13f + redMix * 0.08f)
                .coerceAtMost(0.32f)
            drawLine(
                color = (if (r % 3 == 0) accentGlow else primaryGlow).copy(alpha = rayAlpha),
                start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                strokeWidth = if (r % 2 == 0) 1.4.dp.toPx() else 0.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Expanding holographic wave pulse from center when voice is active
        if (amp > 0.05f || scatter > 0.05f) {
            val pulseWaveR = (size.minDimension * 0.20f + ((t * 0.55f) % 1f) * diagRadius * 0.78f)
                .coerceAtLeast(2f)
            val waveProgress = ((t * 0.55f) % 1f)
            val waveAlpha = ((1f - waveProgress) * (0.14f + amp * 0.18f)).coerceIn(0.01f, 0.30f)
            drawCircle(
                color = primaryGlow.copy(alpha = waveAlpha),
                radius = pulseWaveR,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        // Five screen-spanning concentric orbital HUD rings & corner-sweeping arcs
        val orbitRadii = floatArrayOf(
            size.minDimension * (0.34f + amp * 0.03f),
            size.minDimension * (0.50f + amp * 0.045f),
            size.minDimension * (0.68f + amp * 0.06f),
            diagRadius * (0.64f + amp * 0.05f),
            diagRadius * (0.86f + amp * 0.07f)
        )
        val orbitSpeeds = floatArrayOf(18f, -13f, 9f, -6f, 4.5f)
        val orbitSegments = intArrayOf(4, 3, 5, 4, 3)
        val orbitSweeps = floatArrayOf(48f, 60f, 38f, 46f, 52f)
        val orbitAlphas = floatArrayOf(0.16f, 0.13f, 0.10f, 0.08f, 0.06f)

        for (ringIdx in orbitRadii.indices) {
            val r = orbitRadii[ringIdx].coerceAtLeast(2f)
            val segCount = orbitSegments[ringIdx]
            val stepDeg = 360f / segCount
            val rotDeg = (t * (if (isThinking) orbitSpeeds[ringIdx] * 2.8f else orbitSpeeds[ringIdx])) % 360f
            val color = if (ringIdx % 2 == 0) primaryGlow else accentGlow
            val alpha = (orbitAlphas[ringIdx] + amp * 0.11f + redMix * 0.08f).coerceAtMost(0.32f)
            for (seg in 0 until segCount) {
                drawArc(
                    color = color.copy(alpha = alpha),
                    startAngle = rotDeg + seg * stepDeg,
                    sweepAngle = orbitSweeps[ringIdx],
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(
                        width = (1.35f - ringIdx * 0.14f).coerceAtLeast(0.75f).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }
        }

        // 84..240 stardust & node dots orbiting, floating, and scattering outward when speaking
        val speedFactor = if (isListening || isSpeaking || isThinking) {
            1.45f + amp * 1.9f
        } else {
            0.55f
        }
        val waveTime = (t * 0.85f) % 1f
        for (i in 0 until dotLimit) {
            val angle = particleBaseAngles[i] + t * particleAngularSpeed[i] * speedFactor
            val drift = 0.032f * sin(t * 1.3f + particlePhase[i])
            val radialScatter = scatter * 0.24f * particleScatterWeight[i] *
                (0.55f + 0.45f * sin(waveTime * 2f * PI.toFloat() + particlePhase[i]))
            val dist = ((particleBaseDistRatio[i] + drift + radialScatter).coerceIn(0.06f, 1.18f)) *
                diagRadius
            val px = cx + cos(angle.toDouble()).toFloat() * dist
            val py = cy + sin(angle.toDouble()).toFloat() * dist
            if (px < -16f || px > size.width + 16f || py < -16f || py > size.height + 16f) continue

            val twinkle = 0.42f + 0.58f * ((sin(t * 2.5f + particlePhase[i]) + 1f) * 0.5f)
            val baseAlpha = (0.16f + amp * 0.36f + scatter * 0.14f + redMix * 0.22f) * twinkle
            val radiusPx = (particleSizeDp[i].dp.toPx() * (1f + amp * 0.50f)).coerceAtLeast(0.8f)
            val dotColor = when (i % 5) {
                0 -> accentGlow
                2 -> turquoiseMid.let { lerp(it, RoseAlert, redMix) }
                else -> primaryGlow
            }

            if (i % 3 == 0) {
                drawCircle(
                    color = dotColor.copy(alpha = (baseAlpha * 0.34f).coerceAtMost(0.24f)),
                    radius = radiusPx * 2.7f,
                    center = Offset(px, py)
                )
            }
            drawCircle(
                color = dotColor.copy(alpha = baseAlpha.coerceIn(0.09f, 0.78f)),
                radius = radiusPx,
                center = Offset(px, py)
            )
        }
    }
}

/**
 * Centerpiece clickable holographic J.A.R.V.I.S. core button blended seamlessly
 * over the full-screen transparent hologram.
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
            .size(176.dp)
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
            val amp = finiteUnit(motion.smoothAmplitude.floatValue)
            val redMix = finiteUnit(motion.crimsonBlend.value)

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

            // 1. Soft atmospheric radial aura seamlessly fading into full-screen hologram
            val haloRadius = (maxR * 0.98f * voicePulse).coerceAtMost(maxR).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = (0.34f + amp * 0.28f + redMix * 0.18f).coerceAtMost(0.72f)),
                        secondaryGlow.copy(alpha = 0.16f),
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
                    color = primaryGlow.copy(alpha = if (isMajor) 0.78f else 0.34f),
                    start = Offset(cx + cosA * inner, cy + sinA * inner),
                    end = Offset(cx + cosA * outer, cy + sinA * outer),
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 3. Geometric rotating orbital arcs (Iron Man HUD rings)
            val orbit1R = (maxR * 0.68f).coerceAtLeast(1f)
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
            val orbit2R = (maxR * (0.56f + amp * 0.04f)).coerceAtLeast(1f)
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
                style = Stroke(width = 2.4.dp.toPx())
            )

            // 5. Glowing Arc-Reactor Core with translucent outer blend
            val coreR = (maxR * (0.37f + amp * 0.04f)).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lerp(Color(0xFFE0FCFF), Color(0xFFFFD6DF), redMix).copy(alpha = 0.94f),
                        primaryGlow.copy(alpha = 0.82f),
                        secondaryGlow.copy(alpha = 0.56f),
                        BgObsidian.copy(alpha = 0.35f)
                    ),
                    center = center,
                    radius = coreR
                ),
                radius = coreR,
                center = center
            )

            // Crisp translucent rim on the core
            drawCircle(
                color = rimAccent.copy(alpha = 0.78f),
                radius = coreR,
                center = center,
                style = Stroke(width = 1.3.dp.toPx())
            )
        }

        // Crisp center glyph inside the luminous orb core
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
