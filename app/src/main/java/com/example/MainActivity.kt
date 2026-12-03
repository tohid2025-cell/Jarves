package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.JarvisApp
import com.example.ui.theme.JarvisTheme
import com.example.voice.LiveVoiceServiceBus

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            JarvisTheme {
                JarvisApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        LiveVoiceServiceBus.startIfPermitted(this)
    }

    override fun onResume() {
        super.onResume()
        LiveVoiceServiceBus.startIfPermitted(this)
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations && !LiveVoiceServiceBus.isLiveSessionActive.value) {
            LiveVoiceServiceBus.stop(this)
        }
        super.onDestroy()
    }
}
