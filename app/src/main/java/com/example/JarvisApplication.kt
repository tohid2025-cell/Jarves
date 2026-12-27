package com.example

import android.app.Application
import com.example.data.network.EthernetAwareHttpFactory
import com.example.diagnostics.CrashAndAnrMonitor
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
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
        MicOwnershipManager.handoffLogger = { stage, oldOwner, newOwner, heldMs, detail ->
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MIC,
                stage = stage,
                component = "MicOwnershipManager",
                message = "$detail (old=$oldOwner new=$newOwner heldMs=$heldMs)"
            )
        }
        MicOwnershipManager.clearStaleOnStartup()
        JarvisTerminalLog.recordDebug(
            component = "JarvisApplication",
            function = "onCreate",
            stage = "STARTUP",
            message = "Startup complete v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) sdk=${android.os.Build.VERSION.SDK_INT}; PlayButton targets: Settings.LocalMusic, MemoryHub.OfflineMusic"
        )
    }
}
