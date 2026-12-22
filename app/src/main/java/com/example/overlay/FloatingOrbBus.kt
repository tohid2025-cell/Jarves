package com.example.overlay

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared state and event bus between [com.example.ui.JarvisViewModel],
 * [com.example.MainActivity], and [FloatingOrbOverlayService].
 */
data class FloatingOrbState(
    val enabled: Boolean = false,
    val sizeDp: Float = DEFAULT_SIZE_DP,
    val xFraction: Float = DEFAULT_X_FRACTION,
    val yOffsetDp: Float = DEFAULT_Y_OFFSET_DP,
    val amplitude: Float = 0f,
    val isSpeaking: Boolean = false,
    val isListening: Boolean = false,
    val isThinking: Boolean = false,
    val isVoiceRejected: Boolean = false,
    val contentDescription: String = "Jarvis Floating Orb"
) {
    fun sanitized(): FloatingOrbState = copy(
        sizeDp = sanitizeSizeDp(sizeDp),
        xFraction = sanitizeXFraction(xFraction),
        yOffsetDp = sanitizeYOffsetDp(yOffsetDp),
        amplitude = sanitizeAmplitude(amplitude)
    )

    companion object {
        const val MIN_SIZE_DP = 36f
        const val MAX_SIZE_DP = 112f
        const val DEFAULT_SIZE_DP = 60f
        const val DEFAULT_X_FRACTION = 0.5f
        const val DEFAULT_Y_OFFSET_DP = 48f
        const val MIN_Y_OFFSET_DP = 0f
        const val MAX_Y_OFFSET_DP = 2400f

        fun sanitizeSizeDp(raw: Float): Float =
            if (raw.isFinite()) raw.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP) else DEFAULT_SIZE_DP

        fun sanitizeXFraction(raw: Float): Float =
            if (raw.isFinite()) raw.coerceIn(0f, 1f) else DEFAULT_X_FRACTION

        fun sanitizeYOffsetDp(raw: Float): Float =
            if (raw.isFinite()) raw.coerceIn(MIN_Y_OFFSET_DP, MAX_Y_OFFSET_DP) else DEFAULT_Y_OFFSET_DP

        fun sanitizeAmplitude(raw: Float): Float =
            if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
    }
}

object FloatingOrbBus {
    private val _state = MutableStateFlow(FloatingOrbState())
    val state: StateFlow<FloatingOrbState> = _state.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var onOrbTapped: (() -> Unit)? = null

    @Volatile
    var onOrbPositionChanged: ((xFraction: Float, yOffsetDp: Float) -> Unit)? = null

    fun updateState(transform: (FloatingOrbState) -> FloatingOrbState) {
        _state.update { current -> transform(current).sanitized() }
    }

    fun setState(next: FloatingOrbState) {
        _state.value = next.sanitized()
    }

    fun canDrawOverlays(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                Settings.canDrawOverlays(context)
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
    }

    fun syncService(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val shouldRun = enabled && canDrawOverlays(appContext)
        updateState { it.copy(enabled = shouldRun) }
        val intent = Intent(appContext, FloatingOrbOverlayService::class.java)
        try {
            if (shouldRun) {
                appContext.startService(intent)
            } else {
                appContext.stopService(intent)
            }
        } catch (_: Exception) {
        }
    }
}
