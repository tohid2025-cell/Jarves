package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.i18n.AppStrings
import com.example.overlay.FloatingOrbBus
import com.example.ui.JarvisApp
import com.example.ui.theme.JarvisTheme
import com.example.voice.LiveVoiceServiceBus

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        com.example.diagnostics.JarvisTerminalLog.recordDebug(
            component = "MainActivity",
            function = "onCreate",
            stage = "LIFECYCLE",
            message = "enter"
        )
        super.onCreate(savedInstanceState)
        AppStrings.init(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            JarvisTheme {
                JarvisApp()
            }
        }
        handleOAuthRedirectIfPresent(intent)
        com.example.diagnostics.JarvisTerminalLog.recordDebug(
            component = "MainActivity",
            function = "onCreate",
            stage = "LIFECYCLE",
            message = "exit"
        )
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthRedirectIfPresent(intent)
    }

    private fun handleOAuthRedirectIfPresent(intent: android.content.Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "jarvis" && data.host == "oauth" && data.path == "/callback") {
            com.example.jarvis.offline.HuggingFaceOAuthBus.deliverCallbackUri(data)
        }
    }

    override fun onStart() {
        super.onStart()
        if (LiveVoiceServiceBus.isLiveSessionActive.value || LiveVoiceServiceBus.isWakeWordStandby.value) {
            LiveVoiceServiceBus.startIfPermitted(this)
        }
    }

    override fun onResume() {
        super.onResume()
        FloatingOrbBus.setLifecycleState(this, isForeground = true, isClosing = false)
        if (LiveVoiceServiceBus.isLiveSessionActive.value || LiveVoiceServiceBus.isWakeWordStandby.value) {
            LiveVoiceServiceBus.startIfPermitted(this)
        }
    }

    override fun onPause() {
        FloatingOrbBus.setLifecycleState(this, isForeground = false, isClosing = false)
        super.onPause()
    }

    override fun onStop() {
        FloatingOrbBus.setLifecycleState(this, isForeground = false, isClosing = false)
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) {
            FloatingOrbBus.forceHide(this)
        }
        if (isFinishing &&
            !isChangingConfigurations &&
            !LiveVoiceServiceBus.isLiveSessionActive.value &&
            !LiveVoiceServiceBus.isWakeWordStandby.value
        ) {
            LiveVoiceServiceBus.stop(this)
        }
        super.onDestroy()
    }
}
