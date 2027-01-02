package com.example.overlay

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory

/**
 * Pure deterministic visibility policy for the Floating Orb overlay (v2.65).
 *
 * The orb is shown when:
 * 1. The Settings master toggle ("Show floating orb over other apps") is ON,
 * 2. Overlay permission is granted,
 * 3. Either the app is in the foreground OR a live/wake session allows floating over other apps,
 * 4. The assistant is not muted/stopped, and
 * 5. The app is not closing.
 */
object FloatingOrbVisibilityPolicy {
    fun shouldShow(
        masterToggleEnabled: Boolean,
        hasOverlayPermission: Boolean,
        isAppInForeground: Boolean,
        isMutedOrPaused: Boolean,
        isAppClosing: Boolean,
        allowOverOtherAppsWhenLive: Boolean = false
    ): Boolean {
        return masterToggleEnabled &&
            hasOverlayPermission &&
            (isAppInForeground || allowOverOtherAppsWhenLive) &&
            !isMutedOrPaused &&
            !isAppClosing
    }
}

/**
 * Shared state and event bus between [com.example.ui.JarvisViewModel],
 * [com.example.MainActivity], and [FloatingOrbOverlayService].
 */
data class FloatingOrbState(
    val enabled: Boolean = false,
    val visible: Boolean = false,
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
    const val STAGE_FLOATING_ORB_SHOWN = "FLOATING_ORB_SHOWN"
    const val STAGE_FLOATING_ORB_HIDDEN = "FLOATING_ORB_HIDDEN"
    const val STAGE_FLOATING_ORB_OUTSIDE_ON = "FLOATING_ORB_OUTSIDE_ON"
    const val STAGE_FLOATING_ORB_OUTSIDE_OFF = "FLOATING_ORB_OUTSIDE_OFF"

    private val _state = MutableStateFlow(FloatingOrbState())
    val state: StateFlow<FloatingOrbState> = _state.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var isLiveOrWakeTriggered: Boolean = false

    @Volatile
    var isMutedOrPaused: Boolean = false

    @Volatile
    var isAppClosing: Boolean = false

    @Volatile
    var onOrbTapped: (() -> Unit)? = null

    @Volatile
    var onOrbPositionChanged: ((xFraction: Float, yOffsetDp: Float) -> Unit)? = null

    fun logOutsideOrbToggle(enabled: Boolean) {
        val stage = if (enabled) STAGE_FLOATING_ORB_OUTSIDE_ON else STAGE_FLOATING_ORB_OUTSIDE_OFF
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UI,
            stage = stage,
            component = "FloatingOrbBus",
            message = stage
        )
    }

    fun logOrbVisibilityTransition(previousVisible: Boolean, nextVisible: Boolean, reason: String) {
        if (previousVisible == nextVisible) return
        if (nextVisible) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.UI,
                stage = STAGE_FLOATING_ORB_SHOWN,
                component = "FloatingOrbBus",
                message = "FLOATING_ORB_SHOWN reason=$reason"
            )
        } else {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.UI,
                stage = STAGE_FLOATING_ORB_HIDDEN,
                component = "FloatingOrbBus",
                message = "FLOATING_ORB_HIDDEN reason=$reason"
            )
        }
    }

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

    fun setLifecycleState(
        context: Context,
        isForeground: Boolean,
        isClosing: Boolean = false
    ) {
        isAppInForeground = isForeground
        isAppClosing = isClosing
        syncService(context, _state.value.enabled)
    }

    fun setLiveOrWakeState(context: Context, active: Boolean) {
        isLiveOrWakeTriggered = active
        syncService(context, _state.value.enabled)
    }

    fun setMutedState(context: Context, muted: Boolean) {
        isMutedOrPaused = muted
        syncService(context, _state.value.enabled)
    }

    fun syncService(context: Context, masterEnabled: Boolean) {
        val appContext = context.applicationContext
        val hasPerm = canDrawOverlays(appContext)
        val prevVisible = _state.value.visible
        val shouldShow = FloatingOrbVisibilityPolicy.shouldShow(
            masterToggleEnabled = masterEnabled,
            hasOverlayPermission = hasPerm,
            isAppInForeground = isAppInForeground,
            isMutedOrPaused = isMutedOrPaused,
            isAppClosing = isAppClosing,
            allowOverOtherAppsWhenLive = isLiveOrWakeTriggered
        )
        logOrbVisibilityTransition(
            previousVisible = prevVisible,
            nextVisible = shouldShow,
            reason = when {
                !masterEnabled -> "toggle_off"
                !hasPerm -> "no_overlay_perm"
                isAppClosing -> "app_closing"
                isMutedOrPaused -> "muted"
                shouldShow && !isAppInForeground -> "live_or_wake_over_apps"
                shouldShow -> "foreground"
                else -> "background_idle"
            }
        )
        updateState { it.copy(enabled = masterEnabled, visible = shouldShow) }
        val intent = Intent(appContext, FloatingOrbOverlayService::class.java)
        try {
            if (shouldShow) {
                appContext.startService(intent)
            } else {
                appContext.stopService(intent)
            }
        } catch (_: Exception) {
        }
    }

    fun forceHide(context: Context) {
        val prevVisible = _state.value.visible
        isAppInForeground = false
        isLiveOrWakeTriggered = false
        isAppClosing = true
        logOrbVisibilityTransition(prevVisible, false, "force_hide")
        updateState { it.copy(visible = false) }
        try {
            context.applicationContext.stopService(
                Intent(context.applicationContext, FloatingOrbOverlayService::class.java)
            )
        } catch (_: Exception) {
        }
    }
}
