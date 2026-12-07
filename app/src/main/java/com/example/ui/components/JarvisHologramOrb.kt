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
import kotlin.math.sin

/**
 * Pure Jetpack Compose Canvas holographic J.A.R.V.I.S. orb centerpiece.
 *
 * Battery optimizations:
 * - Pauses rendering loop whenever lifecycle leaves RESUMED or screen turns off.
 * - Throttles idle quiet standby breathing to ~18 fps (55 ms frame interval) and ramps to
 *   60 fps (`withFrameNanos`) only during speech, thinking, speaking, or stranger flash.
 * - Reads animated time/amplitude state only inside `Canvas` DrawScope so the parent
 *   composable hierarchy does not recompose every frame.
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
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

    LaunchedEffect(isResumed, isScreenOn, isHighActivity, audioAmplitude, isListening, isThinking, isSpeaking) {
        if (!isResumed || !isScreenOn) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (isActive) {
            if (isHighActivity || crimsonBlend.value > 0.01f) {
                withFrameNanos { nowNs ->
                    val dt = ((nowNs - lastNs).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                    lastNs = nowNs
                    val speed = when {
                        isThinking -> 2.8f
                        isSpeaking -> 2.1f
                        isListening -> 1.7f
                        else -> 1.15f
                    }
                    animSeconds.floatValue = (animSeconds.floatValue + dt * speed) % 3600f
                    val targetAmp = when {
                        isSpeaking -> (0.35f + 0.25f * sin(animSeconds.floatValue * 6.5f)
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

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(188.dp)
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
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val maxR = size.minDimension * 0.5f
            val t = animSeconds.floatValue
            val amp = smoothAmplitude.floatValue
            val redMix = crimsonBlend.value.coerceIn(0f, 1f)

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
            val haloRadius = (maxR * 0.96f * voicePulse).coerceAtMost(maxR)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = (0.28f + amp * 0.24f + redMix * 0.18f).coerceAtMost(0.65f)),
                        secondaryGlow.copy(alpha = 0.14f),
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
                    color = primaryGlow.copy(alpha = if (isMajor) 0.72f else 0.30f),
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
                    color = primaryGlow.copy(alpha = if (isThinking) 0.90f else 0.65f),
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
                    color = rimAccent.copy(alpha = 0.75f),
                    startAngle = orbit2Start + seg * 90f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(cx - orbit2R, cy - orbit2R),
                    size = Size(orbit2R * 2f, orbit2R * 2f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 4. Inner energy ring modulated when speaking or listening
            val innerRingR = maxR * (0.43f + amp * 0.06f + if (isSpeaking) 0.025f * sin(t * 8f) else 0f)
            drawCircle(
                color = primaryGlow.copy(alpha = 0.85f),
                radius = innerRingR,
                center = center,
                style = Stroke(width = 2.6.dp.toPx())
            )

            // 5. Glowing Arc-Reactor Core
            val coreR = maxR * (0.37f + amp * 0.04f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lerp(Color(0xFFE0FCFF), Color(0xFFFFD6DF), redMix).copy(alpha = 0.95f),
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
