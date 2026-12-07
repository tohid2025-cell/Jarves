package com.example.phone

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Lightweight AccessibilityService used ONLY for locking the screen when
 * triggered by a verified owner voice command ("Lock phone" / "ফোন লক করো").
 * Never inspects screen content or intercepts passwords. Unlocking always remains
 * strictly controlled by the Android system lock screen (PIN/biometrics).
 */
class JarvisLockAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not needed — this service only executes GLOBAL_ACTION_LOCK_SCREEN on voice command.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    fun lockScreenNow(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    companion object {
        @Volatile
        private var activeInstance: JarvisLockAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            if (activeInstance != null) return true
            return try {
                val expected = ComponentName(context, JarvisLockAccessibilityService::class.java)
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ).orEmpty()
                enabled.split(':').any { entry ->
                    ComponentName.unflattenFromString(entry) == expected
                }
            } catch (_: Exception) {
                false
            }
        }

        fun requestLockScreen(): Boolean {
            return activeInstance?.lockScreenNow() == true
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
