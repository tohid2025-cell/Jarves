package com.example

import android.app.Application
import com.example.diagnostics.CrashAndAnrMonitor
import com.example.voice.MicOwnershipManager

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashAndAnrMonitor.install(this)
        MicOwnershipManager.diagnosticLogger = { kind, ownerId, detail, stackTrace ->
            CrashAndAnrMonitor.recordMicDiagnosticAsync(kind, ownerId, detail, stackTrace)
        }
        MicOwnershipManager.clearStaleOnStartup()
    }
}
