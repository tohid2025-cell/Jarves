package com.example.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import com.example.BuildConfig
import com.example.model.AppLanguage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

enum class DiagnosticEventType(val id: String) {
    CRASH("crash"),
    ANR("anr");

    companion object {
        fun fromId(raw: String?): DiagnosticEventType =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CRASH
    }
}

data class DiagnosticEvent(
    val id: String = UUID.randomUUID().toString(),
    val type: DiagnosticEventType,
    val timestampMillis: Long = System.currentTimeMillis(),
    val threadName: String,
    val activeFeature: String,
    val summary: String,
    val stackTrace: String
)

data class AppExitHistoryItem(
    val id: String,
    val source: String,
    val typeLabelEn: String,
    val typeLabelBn: String,
    val timestampMillis: Long,
    val reasonSummary: String,
    val isError: Boolean
) {
    fun displayType(language: AppLanguage): String =
        if (language == AppLanguage.BENGALI) typeLabelBn else typeLabelEn
}

/**
 * Thread-safe active feature breadcrumb so crash/ANR reports capture what was running.
 */
object ActiveFeatureTracker {
    private val currentFeature = AtomicReference("Startup")

    fun set(feature: String) {
        val clean = feature.trim().take(64)
        if (clean.isNotEmpty()) {
            currentFeature.set(clean)
        }
    }

    fun current(): String = currentFeature.get()
}

/**
 * Pure JSON codec and report formatter for Crash/ANR diagnostics.
 */
object DiagnosticsCodec {
    const val MAX_EVENTS = 20
    const val MAX_STACK_TRACE_CHARS = 6_000

    fun capEvents(events: List<DiagnosticEvent>): List<DiagnosticEvent> {
        return events
            .sortedByDescending { it.timestampMillis }
            .take(MAX_EVENTS)
    }

    fun truncateStackTrace(raw: String): String {
        val clean = raw.trim()
        return if (clean.length <= MAX_STACK_TRACE_CHARS) {
            clean
        } else {
            clean.take(MAX_STACK_TRACE_CHARS) + "\n... [truncated]"
        }
    }

    fun encode(events: List<DiagnosticEvent>): String {
        val capped = capEvents(events)
        val array = JSONArray()
        capped.forEach { event ->
            val obj = JSONObject()
                .put("id", event.id)
                .put("type", event.type.id)
                .put("timestampMillis", event.timestampMillis)
                .put("threadName", event.threadName)
                .put("activeFeature", event.activeFeature)
                .put("summary", event.summary)
                .put("stackTrace", truncateStackTrace(event.stackTrace))
            array.put(obj)
        }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("events", array)
            .toString()
    }

    fun decode(rawJson: String?): List<DiagnosticEvent> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("events") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        DiagnosticEvent(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            type = DiagnosticEventType.fromId(obj.optString("type")),
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            threadName = obj.optString("threadName").ifBlank { "unknown" },
                            activeFeature = obj.optString("activeFeature").ifBlank { "Unknown" },
                            summary = obj.optString("summary"),
                            stackTrace = obj.optString("stackTrace")
                        )
                    )
                }
            }.let(::capEvents)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun formatTimestamp(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return "Unknown time"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return fmt.format(Date(timestampMillis))
    }

    fun formatShareableReport(
        appVersionName: String,
        appVersionCode: Int,
        deviceLabel: String,
        androidRelease: String,
        events: List<DiagnosticEvent>,
        exitHistory: List<AppExitHistoryItem>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("=== Jarvis Diagnostics Report ===")
        sb.appendLine("Version: v$appVersionName ($appVersionCode)")
        sb.appendLine("Device: $deviceLabel")
        sb.appendLine("Android: $androidRelease")
        sb.appendLine("Generated: ${formatTimestamp(System.currentTimeMillis())}")
        sb.appendLine()

        val latest = events.firstOrNull()
        if (latest != null) {
            sb.appendLine("--- Last ${latest.type.name} ---")
            sb.appendLine("Time: ${formatTimestamp(latest.timestampMillis)}")
            sb.appendLine("Thread: ${latest.threadName}")
            sb.appendLine("Active Feature: ${latest.activeFeature}")
            sb.appendLine("Summary: ${latest.summary}")
            sb.appendLine("Stack Trace:")
            sb.appendLine(latest.stackTrace)
            sb.appendLine()
        } else {
            sb.appendLine("--- Last Crash / ANR ---")
            sb.appendLine("No in-app crashes or ANRs recorded.")
            sb.appendLine()
        }

        sb.appendLine("--- App Exit History (${exitHistory.size}) ---")
        if (exitHistory.isEmpty()) {
            sb.appendLine("No exit events recorded.")
        } else {
            exitHistory.forEachIndexed { idx, item ->
                sb.appendLine(
                    "${idx + 1}. [${formatTimestamp(item.timestampMillis)}] ${item.typeLabelEn} (${item.source}) — ${item.reasonSummary}"
                )
            }
        }
        return sb.toString().trim()
    }
}

/**
 * Private-storage atomic store for crash & ANR records plus OS exit reason lookup.
 */
class DiagnosticsStore(private val context: Context) {

    private val lock = Any()
    private val file: File
        get() = File(context.filesDir, FILE_NAME)

    fun loadEvents(): List<DiagnosticEvent> = synchronized(lock) {
        if (!file.exists()) return emptyList()
        return try {
            DiagnosticsCodec.decode(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun appendEventSync(event: DiagnosticEvent): Boolean = synchronized(lock) {
        return try {
            val existing = loadEvents()
            val updated = DiagnosticsCodec.capEvents(listOf(event) + existing)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(DiagnosticsCodec.encode(updated), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearEvents(): Boolean = synchronized(lock) {
        return try {
            if (file.exists()) file.delete() else true
        } catch (_: Exception) {
            false
        }
    }

    fun readCombinedExitHistory(appEvents: List<DiagnosticEvent>): List<AppExitHistoryItem> {
        val items = mutableListOf<AppExitHistoryItem>()
        appEvents.forEach { ev ->
            val isAnr = ev.type == DiagnosticEventType.ANR
            items.add(
                AppExitHistoryItem(
                    id = "app_${ev.id}",
                    source = "App",
                    typeLabelEn = if (isAnr) "ANR (App Freeze)" else "Crash",
                    typeLabelBn = if (isAnr) "ANR (অ্যাপ ফ্রিজ)" else "ক্র্যাশ",
                    timestampMillis = ev.timestampMillis,
                    reasonSummary = "${ev.activeFeature}: ${ev.summary.ifBlank { ev.threadName }}",
                    isError = true
                )
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val exits = am?.getHistoricalProcessExitReasons(context.packageName, 0, 15).orEmpty()
                exits.forEachIndexed { index, info ->
                    val (enLabel, bnLabel, isErr) = mapExitReason(info.reason)
                    val desc = info.description?.takeIf { it.isNotBlank() }
                        ?: "PID ${info.pid}"
                    items.add(
                        AppExitHistoryItem(
                            id = "os_${info.timestamp}_$index",
                            source = "OS",
                            typeLabelEn = enLabel,
                            typeLabelBn = bnLabel,
                            timestampMillis = info.timestamp,
                            reasonSummary = desc,
                            isError = isErr
                        )
                    )
                }
            } catch (_: Exception) {
                // Restricted devices / test sandboxes may deny historical exit lookup.
            }
        }

        return items.sortedByDescending { it.timestampMillis }.take(30)
    }

    companion object {
        const val FILE_NAME = "diagnostics_log.json"

        fun mapExitReason(reason: Int): Triple<String, String, Boolean> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                when (reason) {
                    ApplicationExitInfo.REASON_CRASH -> Triple("Crash", "ক্র্যাশ", true)
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> Triple("Native Crash", "নেটিভ ক্র্যাশ", true)
                    ApplicationExitInfo.REASON_ANR -> Triple("ANR (Not Responding)", "ANR (সাড়া দিচ্ছে না)", true)
                    ApplicationExitInfo.REASON_LOW_MEMORY -> Triple("Low Memory Kill", "কম মেমোরিতে বন্ধ", true)
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> Triple("Battery/Resource Kill", "ব্যাটারি/রিসোর্স সীমায় বন্ধ", true)
                    ApplicationExitInfo.REASON_USER_REQUESTED -> Triple("Closed by User", "ব্যবহারকারী বন্ধ করেছেন", false)
                    ApplicationExitInfo.REASON_USER_STOPPED -> Triple("Force Stopped", "ফোর্স স্টপ", false)
                    ApplicationExitInfo.REASON_EXIT_SELF -> Triple("Normal Exit", "স্বাভাবিক বন্ধ", false)
                    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> Triple("Permission Changed", "পারমিশন পরিবর্তনে বন্ধ", false)
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> Triple("Startup Failure", "চালু হতে ব্যর্থ", true)
                    else -> Triple("System Exit", "সিস্টেম থেকে বন্ধ", false)
                }
            } else {
                Triple("System Exit", "সিস্টেম থেকে বন্ধ", false)
            }
        }
    }
}

/**
 * Installs an app-wide uncaught exception recorder and a lightweight main-thread ANR watchdog.
 */
object CrashAndAnrMonitor {
    private const val ANR_CHECK_INTERVAL_MS = 5_000L
    private const val ANR_TIMEOUT_MS = 5_000L

    private val installed = AtomicBoolean(false)
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private var storeRef: DiagnosticsStore? = null

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val store = DiagnosticsStore(appContext)
        storeRef = store

        // 1. Uncaught crash handler (persists synchronously before delegating to system handler)
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val summary = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty()}".trim()
                val event = DiagnosticEvent(
                    type = DiagnosticEventType.CRASH,
                    timestampMillis = System.currentTimeMillis(),
                    threadName = thread.name,
                    activeFeature = ActiveFeatureTracker.current(),
                    summary = summary.take(240),
                    stackTrace = DiagnosticsCodec.truncateStackTrace(sw.toString())
                )
                store.appendEventSync(event)
            } catch (_: Exception) {
                // Never mask the original crash.
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }

        // 2. Lightweight background daemon ANR watchdog (checks main thread every 5s)
        startAnrWatchdog(store)
    }

    private fun startAnrWatchdog(store: DiagnosticsStore) {
        val mainLooper = Looper.getMainLooper() ?: return
        val mainHandler = Handler(mainLooper)
        val tickCounter = AtomicInteger(0)

        val watchdog = Thread({
            var lastReportedTick = -1
            while (!Thread.currentThread().isInterrupted) {
                val expected = tickCounter.incrementAndGet()
                mainHandler.post { tickCounter.compareAndSet(expected, 0) }
                try {
                    Thread.sleep(ANR_TIMEOUT_MS)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                val stuckTick = tickCounter.get()
                if (stuckTick == expected && stuckTick != lastReportedTick && !Debug.isDebuggerConnected()) {
                    lastReportedTick = stuckTick
                    val mainThread = mainLooper.thread
                    val trace = mainThread.stackTrace.joinToString("\n") { "    at $it" }
                    val topFrame = mainThread.stackTrace.firstOrNull()?.toString() ?: "Main thread blocked"
                    store.appendEventSync(
                        DiagnosticEvent(
                            type = DiagnosticEventType.ANR,
                            timestampMillis = System.currentTimeMillis(),
                            threadName = mainThread.name,
                            activeFeature = ActiveFeatureTracker.current(),
                            summary = "Main thread unresponsive >${ANR_TIMEOUT_MS / 1000}s @ $topFrame".take(240),
                            stackTrace = DiagnosticsCodec.truncateStackTrace(
                                "ANR detected (v${BuildConfig.VERSION_NAME})\n$trace"
                            )
                        )
                    )
                }
                try {
                    Thread.sleep(ANR_CHECK_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
        }, "jarvis-anr-watchdog").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
        watchdog.start()
    }
}
