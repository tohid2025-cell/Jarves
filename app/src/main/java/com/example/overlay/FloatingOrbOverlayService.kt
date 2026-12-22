package com.example.overlay

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * WindowManager overlay service hosting [FloatingOrbView].
 *
 * - Floats above other apps (requires SYSTEM_ALERT_WINDOW / "Display over other apps").
 * - Draggable anywhere inside visible display bounds; persists normalized position on release.
 * - Tap opens Jarvis when backgrounded, or toggles mic/listening when foregrounded.
 * - Pauses orb animations when the screen turns off to save battery.
 */
class FloatingOrbOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var orbView: FloatingOrbView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAdded = false
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> orbView?.setAnimationsPaused(true)
                Intent.ACTION_SCREEN_ON -> orbView?.setAnimationsPaused(false)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        registerScreenReceiver()
        serviceScope.launch {
            FloatingOrbBus.state.collectLatest { state ->
                if (!state.enabled || !state.visible || !FloatingOrbBus.canDrawOverlays(this@FloatingOrbOverlayService)) {
                    removeOverlay()
                    stopSelf()
                    return@collectLatest
                }
                ensureOverlayAttached(state)
                updateOverlay(state)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val current = FloatingOrbBus.state.value
        if (!current.enabled || !current.visible || !FloatingOrbBus.canDrawOverlays(this)) {
            removeOverlay()
            stopSelf()
            return START_NOT_STICKY
        }
        ensureOverlayAttached(current)
        updateOverlay(current)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        removeOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
            screenReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        screenReceiverRegistered = false
    }

    private fun ensureOverlayAttached(state: FloatingOrbState) {
        if (isAdded && orbView != null && layoutParams != null) return
        val wm = windowManager ?: return
        if (!FloatingOrbBus.canDrawOverlays(this)) return

        val view = FloatingOrbView(
            context = this,
            onTap = { handleOrbTap() },
            onDragBy = { dx, dy -> handleOrbDrag(dx, dy) },
            onDragFinished = { persistOrbPosition() }
        ).apply {
            applyState(state)
        }

        val boxPx = view.getTouchBoxSizePx()
        val (screenW, screenH) = getScreenSizePx()
        val topSafePx = getStatusBarHeightPx()
        val maxX = max(0, screenW - boxPx)
        val maxY = max(topSafePx, screenH - boxPx)
        val density = resources.displayMetrics.density
        val initialX = (maxX * state.xFraction).roundToInt().coerceIn(0, maxX)
        val initialY = (topSafePx + (state.yOffsetDp * density).roundToInt()).coerceIn(topSafePx, maxY)

        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            boxPx,
            boxPx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(view, lp)
            orbView = view
            layoutParams = lp
            isAdded = true
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun updateOverlay(state: FloatingOrbState) {
        val view = orbView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        if (!isAdded) return

        val prevBoxPx = lp.width
        view.applyState(state)
        val newBoxPx = view.getTouchBoxSizePx()
        if (newBoxPx != prevBoxPx) {
            val (screenW, screenH) = getScreenSizePx()
            val topSafePx = getStatusBarHeightPx()
            val centerX = lp.x + prevBoxPx / 2
            val centerY = lp.y + prevBoxPx / 2
            val maxX = max(0, screenW - newBoxPx)
            val maxY = max(topSafePx, screenH - newBoxPx)
            lp.width = newBoxPx
            lp.height = newBoxPx
            lp.x = (centerX - newBoxPx / 2).coerceIn(0, maxX)
            lp.y = (centerY - newBoxPx / 2).coerceIn(topSafePx, maxY)
            try {
                wm.updateViewLayout(view, lp)
            } catch (_: Exception) {
            }
        }
    }

    private fun handleOrbDrag(dxPx: Float, dyPx: Float) {
        val view = orbView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        if (!isAdded) return

        val (screenW, screenH) = getScreenSizePx()
        val topSafePx = getStatusBarHeightPx()
        val maxX = max(0, screenW - lp.width)
        val maxY = max(topSafePx, screenH - lp.height)
        lp.x = (lp.x + dxPx.roundToInt()).coerceIn(0, maxX)
        lp.y = (lp.y + dyPx.roundToInt()).coerceIn(topSafePx, maxY)
        try {
            wm.updateViewLayout(view, lp)
        } catch (_: Exception) {
        }
    }

    private fun persistOrbPosition() {
        val lp = layoutParams ?: return
        val (screenW, _) = getScreenSizePx()
        val topSafePx = getStatusBarHeightPx()
        val maxX = max(1, screenW - lp.width)
        val xFraction = (lp.x.toFloat() / maxX.toFloat()).coerceIn(0f, 1f)
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val yOffsetDp = ((lp.y - topSafePx).coerceAtLeast(0)) / density

        FloatingOrbBus.updateState {
            it.copy(xFraction = xFraction, yOffsetDp = yOffsetDp)
        }
        FloatingOrbBus.onOrbPositionChanged?.invoke(xFraction, yOffsetDp)
    }

    private fun handleOrbTap() {
        if (FloatingOrbBus.isAppInForeground) {
            FloatingOrbBus.onOrbTapped?.invoke()
        } else {
            try {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    )
                }
                startActivity(launch)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeOverlay() {
        val wm = windowManager
        val view = orbView
        if (isAdded && wm != null && view != null) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
            }
        }
        orbView = null
        layoutParams = null
        isAdded = false
    }

    private fun getScreenSizePx(): Pair<Int, Int> {
        val wm = windowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            return bounds.width() to bounds.height()
        }
        val size = Point()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealSize(size)
        val dm = resources.displayMetrics
        val w = if (size.x > 0) size.x else dm.widthPixels
        val h = if (size.y > 0) size.y else dm.heightPixels
        return w to h
    }

    private fun getStatusBarHeightPx(): Int {
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else (24f * resources.displayMetrics.density).roundToInt()
    }
}
