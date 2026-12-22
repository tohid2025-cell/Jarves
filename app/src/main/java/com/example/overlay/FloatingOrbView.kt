package com.example.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Lightweight native Android [View] rendering a movie-Jarvis glowing holographic orb
 * inside a WindowManager overlay.
 *
 * - Default glow: Cyan Blue (#00E5FF / #38BDF8)
 * - Voice not matched: Red (#FF4D6D), smoothly transitioning back to Cyan when matched
 * - Scales/pulses smoothly with live audio amplitude while speaking or listening
 * - Guarantees at least a 48dp interactive touch target even when visual size is 36..44dp
 */
@SuppressLint("ViewConstructor")
class FloatingOrbView(
    context: Context,
    private val onTap: () -> Unit,
    private val onDragBy: (dxPx: Float, dyPx: Float) -> Unit,
    private val onDragFinished: () -> Unit
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var orbState = FloatingOrbState()
    private var visualSizePx = (FloatingOrbState.DEFAULT_SIZE_DP * density).toInt()
    private var touchBoxPx = max(visualSizePx, (48f * density).toInt())

    private var smoothAmplitude = 0f
    private var rejectedBlend = 0f // 0 = Cyan Blue, 1 = Red
    private var rotationOuterDeg = 0f
    private var rotationInnerDeg = 0f
    private var pulsePhase = 0f
    private var lastFrameMs = 0L
    private var animationsPaused = false

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var isDragging = false

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val innerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val arcRect = RectF()

    private val ticker = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            if (animationsPaused) return@addUpdateListener
            val now = System.currentTimeMillis()
            val dtSec = if (lastFrameMs == 0L) 0.016f else ((now - lastFrameMs).coerceIn(1L, 80L) / 1000f)
            lastFrameMs = now

            val speedBoost = when {
                orbState.isSpeaking -> 2.1f
                orbState.isListening -> 1.65f
                orbState.isThinking -> 1.9f
                else -> 1f
            }
            rotationOuterDeg = (rotationOuterDeg + dtSec * 42f * speedBoost) % 360f
            rotationInnerDeg = (rotationInnerDeg - dtSec * 68f * speedBoost) % 360f
            pulsePhase = (pulsePhase + dtSec * 3.4f * speedBoost) % (Math.PI * 2.0).toFloat()

            val targetAmp = if (orbState.isSpeaking || orbState.isListening) {
                orbState.amplitude.coerceIn(0f, 1f)
            } else {
                0f
            }
            val ampRate = if (targetAmp > smoothAmplitude) 14f else 6f
            smoothAmplitude += (targetAmp - smoothAmplitude) * (dtSec * ampRate).coerceIn(0f, 1f)

            val targetReject = if (orbState.isVoiceRejected) 1f else 0f
            rejectedBlend += (targetReject - rejectedBlend) * (dtSec * 8f).coerceIn(0f, 1f)

            invalidate()
        }
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = orbState.contentDescription
        updateDimensions(orbState.sizeDp)
    }

    fun getTouchBoxSizePx(): Int = touchBoxPx

    fun applyState(state: FloatingOrbState) {
        val prevSize = orbState.sizeDp
        orbState = state
        contentDescription = state.contentDescription
        if (abs(prevSize - state.sizeDp) >= 0.5f) {
            updateDimensions(state.sizeDp)
        }
        invalidate()
    }

    private fun updateDimensions(sizeDp: Float) {
        val clampedDp = FloatingOrbState.sanitizeSizeDp(sizeDp)
        visualSizePx = (clampedDp * density).toInt()
        touchBoxPx = max(visualSizePx, (48f * density).toInt())
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(touchBoxPx, touchBoxPx)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = 0L
        if (!animationsPaused && !ticker.isStarted) {
            ticker.start()
        }
    }

    override fun onDetachedFromWindow() {
        ticker.cancel()
        super.onDetachedFromWindow()
    }

    fun setAnimationsPaused(paused: Boolean) {
        animationsPaused = paused
        if (paused) {
            ticker.cancel()
        } else if (isAttachedToWindow && !ticker.isStarted) {
            lastFrameMs = 0L
            ticker.start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                isDragging = false
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxTotal = event.rawX - downRawX
                val dyTotal = event.rawY - downRawY
                if (!isDragging && (dxTotal * dxTotal + dyTotal * dyTotal) > (touchSlop * touchSlop)) {
                    isDragging = true
                }
                if (isDragging) {
                    val dx = event.rawX - lastRawX
                    val dy = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDragBy(dx, dy)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                if (isDragging) {
                    isDragging = false
                    onDragFinished()
                } else {
                    performClick()
                    onTap()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                if (isDragging) {
                    isDragging = false
                    onDragFinished()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = (min(visualSizePx, min(width, height)) / 2f) * 0.92f
        if (baseRadius <= 1f) return

        val breath = (sin(pulsePhase.toDouble()).toFloat() * 0.5f + 0.5f)
        val audioScale = 1f + smoothAmplitude * 0.16f + breath * (if (orbState.isSpeaking || orbState.isListening) 0.06f else 0.03f)
        val r = (baseRadius * audioScale).coerceAtMost(min(width, height) / 2f)

        // Blend Cyan Blue (#00E5FF / #38BDF8) -> Rose Red (#FF4D6D) when voice is not matched
        val primaryColor = blendColor(COLOR_CYAN_CORE, COLOR_RED_REJECT, rejectedBlend)
        val accentColor = blendColor(COLOR_SKY_ACCENT, COLOR_RED_ACCENT, rejectedBlend)

        // 1. Outer ambient radial halo
        glowPaint.shader = RadialGradient(
            cx,
            cy,
            r,
            intArrayOf(
                withAlpha(primaryColor, 175),
                withAlpha(accentColor, 85),
                withAlpha(accentColor, 0)
            ),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, glowPaint)

        // 2. Dark translucent glass body
        val bodyR = r * 0.68f
        corePaint.shader = RadialGradient(
            cx,
            cy - bodyR * 0.18f,
            bodyR * 1.15f,
            intArrayOf(
                withAlpha(primaryColor, 225),
                withAlpha(accentColor, 150),
                withAlpha(COLOR_DEEP_BG, 220)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, bodyR, corePaint)

        // 3. Outer rotating segmented movie-Jarvis arc ring
        val outerRingR = r * 0.78f
        val strokeOuter = max(1.6f * density, baseRadius * 0.08f)
        outerRingPaint.strokeWidth = strokeOuter
        outerRingPaint.color = withAlpha(primaryColor, 230)
        arcRect.set(cx - outerRingR, cy - outerRingR, cx + outerRingR, cy + outerRingR)
        canvas.save()
        canvas.rotate(rotationOuterDeg, cx, cy)
        canvas.drawArc(arcRect, 0f, 76f, false, outerRingPaint)
        canvas.drawArc(arcRect, 120f, 54f, false, outerRingPaint)
        canvas.drawArc(arcRect, 225f, 92f, false, outerRingPaint)
        canvas.restore()

        // 4. Inner counter-rotating arc ring
        val innerRingR = r * 0.52f
        val strokeInner = max(1.2f * density, baseRadius * 0.06f)
        innerRingPaint.strokeWidth = strokeInner
        innerRingPaint.color = withAlpha(Color.WHITE, 215)
        arcRect.set(cx - innerRingR, cy - innerRingR, cx + innerRingR, cy + innerRingR)
        canvas.save()
        canvas.rotate(rotationInnerDeg, cx, cy)
        canvas.drawArc(arcRect, 20f, 95f, false, innerRingPaint)
        canvas.drawArc(arcRect, 175f, 65f, false, innerRingPaint)
        canvas.drawArc(arcRect, 285f, 45f, false, innerRingPaint)
        canvas.restore()

        // 5. Pulsing bright core orb scaled with audio amplitude
        val coreR = (r * (0.24f + smoothAmplitude * 0.14f + breath * 0.04f)).coerceAtMost(innerRingR * 0.88f)
        coreHighlightPaint.shader = RadialGradient(
            cx,
            cy,
            coreR,
            intArrayOf(
                Color.WHITE,
                withAlpha(primaryColor, 240),
                withAlpha(accentColor, 110)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, coreHighlightPaint)

        // 6. Crisp subtle glass rim highlight
        glassBorderPaint.strokeWidth = max(1f * density, baseRadius * 0.03f)
        glassBorderPaint.color = withAlpha(Color.WHITE, 130)
        canvas.drawCircle(cx, cy, bodyR, glassBorderPaint)
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val a = (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * f).toInt()
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f).toInt()
        return Color.argb(a, r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        private val COLOR_CYAN_CORE = Color.parseColor("#00E5FF")
        private val COLOR_SKY_ACCENT = Color.parseColor("#38BDF8")
        private val COLOR_RED_REJECT = Color.parseColor("#FF4D6D")
        private val COLOR_RED_ACCENT = Color.parseColor("#E11D48")
        private val COLOR_DEEP_BG = Color.parseColor("#06131F")
    }
}
