package com.example

import android.app.Application
import com.example.data.network.EthernetAwareHttpFactory
import com.example.diagnostics.CrashAndAnrMonitor
import com.example.diagnostics.JarvisTerminalLog
import com.example.voice.MicOwnershipManager

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        JarvisTerminalLog.networkSnapshotProvider = {
            EthernetAwareHttpFactory.getCurrentNetworkSnapshot(this)
        }
        CrashAndAnrMonitor.install(this)
        MicOwnershipManager.diagnosticLogger = { kind, ownerId, detail, stackTrace ->
            CrashAndAnrMonitor.recordMicDiagnosticAsync(kind, ownerId, detail, stackTrace)
        }
        MicOwnershipManager.clearStaleOnStartup()
    }
}
