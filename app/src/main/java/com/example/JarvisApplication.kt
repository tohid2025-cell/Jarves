package com.example

import android.app.Application
import com.example.diagnostics.CrashAndAnrMonitor

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashAndAnrMonitor.install(this)
    }
}
