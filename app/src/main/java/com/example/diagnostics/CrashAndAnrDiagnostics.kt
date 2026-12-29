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
import com.example.voice.MicDiagnosticKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

enum class DiagnosticEventType(val id: String) {
    CRASH("crash"),
    ANR("anr"),
    INFO("info");

    companion object {
        fun fromId(raw: String?): DiagnosticEventType =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CRASH
    }
}

data class DiagnosticEvent(
    val id: String = UUID.randomUUID().toString(),
    val type: DiagnosticEventType,
    val timestampMillis: Long = System.currentTimeMillis(),
    val lastOccurrenceMillis: Long = timestampMillis,
    val repeatCount: Int = 1,
    val threadName: String,
    val activeFeature: String,
    val topFrame: String = "",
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
    val isError: Boolean,
    val repeatCount: Int = 1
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

    /**
     * Resolves the breadcrumb to restore when exiting Voice Enrollment.
     * Falls back to `"Settings"` if unknown, blank, or already inside Voice Enrollment.
     */
    fun resolveReturnFeature(previous: String?): String {
        val clean = previous?.trim().orEmpty()
        return if (clean.isEmpty() ||
            clean.startsWith("VoiceEnrollment", ignoreCase = true) ||
            clean.equals("Startup", ignoreCase = true)
        ) {
            "Settings"
        } else {
            clean
        }
    }
}

/**
 * Pure JSON codec, ANR deduplicator, and report formatter for Crash/ANR diagnostics.
 */
object DiagnosticsCodec {
    const val MAX_EVENTS = 20
    const val MAX_STACK_TRACE_CHARS = 6_000

    fun capEvents(events: List<DiagnosticEvent>): List<DiagnosticEvent> {
        return events
            .sortedByDescending { maxOf(it.lastOccurrenceMillis, it.timestampMillis) }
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

    fun extractTopFrame(summary: String, stackTrace: String): String {
        val markerIdx = summary.indexOf(" @ ")
        if (markerIdx >= 0 && markerIdx + 3 < summary.length) {
            return summary.substring(markerIdx + 3).trim().take(180)
        }
        val firstAt = stackTrace
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("at ") }
        if (!firstAt.isNullOrBlank()) {
            return firstAt.removePrefix("at ").trim().take(180)
        }
        return summary.trim().take(180)
    }

    /**
     * Deduplicates ANR events sharing the same `(activeFeature, topFrame)`:
     * keeps one entry, increments [DiagnosticEvent.repeatCount], and updates
     * [DiagnosticEvent.lastOccurrenceMillis].
     */
    fun dedupeAndMergeEvent(
        existing: List<DiagnosticEvent>,
        incoming: DiagnosticEvent
    ): List<DiagnosticEvent> {
        val normalizedTop = incoming.topFrame.ifBlank {
            extractTopFrame(incoming.summary, incoming.stackTrace)
        }.trim()
        val normalizedIncoming = incoming.copy(
            topFrame = normalizedTop,
            repeatCount = incoming.repeatCount.coerceAtLeast(1),
            lastOccurrenceMillis = maxOf(incoming.lastOccurrenceMillis, incoming.timestampMillis)
        )

        if (normalizedIncoming.type == DiagnosticEventType.ANR) {
            val matchIndex = existing.indexOfFirst { ev ->
                if (ev.type != DiagnosticEventType.ANR) return@indexOfFirst false
                if (ev.activeFeature != normalizedIncoming.activeFeature) return@indexOfFirst false
                val evTop = ev.topFrame.ifBlank {
                    extractTopFrame(ev.summary, ev.stackTrace)
                }.trim()
                evTop == normalizedTop
            }
            if (matchIndex >= 0) {
                val prev = existing[matchIndex]
                val merged = prev.copy(
                    lastOccurrenceMillis = maxOf(
                        prev.lastOccurrenceMillis,
                        prev.timestampMillis,
                        normalizedIncoming.lastOccurrenceMillis
                    ),
                    repeatCount = prev.repeatCount.coerceAtLeast(1) + normalizedIncoming.repeatCount,
                    summary = normalizedIncoming.summary.ifBlank { prev.summary },
                    stackTrace = normalizedIncoming.stackTrace.ifBlank { prev.stackTrace },
                    topFrame = normalizedTop
                )
                val withoutPrev = existing.filterIndexed { idx, _ -> idx != matchIndex }
                return capEvents(listOf(merged) + withoutPrev)
            }
        }

        return capEvents(listOf(normalizedIncoming) + existing)
    }

    fun encode(events: List<DiagnosticEvent>): String {
        val capped = capEvents(events)
        val array = JSONArray()
        capped.forEach { event ->
            val obj = JSONObject()
                .put("id", event.id)
                .put("type", event.type.id)
                .put("timestampMillis", event.timestampMillis)
                .put("lastOccurrenceMillis", maxOf(event.lastOccurrenceMillis, event.timestampMillis))
                .put("repeatCount", event.repeatCount.coerceAtLeast(1))
                .put("threadName", event.threadName)
                .put("activeFeature", event.activeFeature)
                .put("topFrame", event.topFrame.ifBlank { extractTopFrame(event.summary, event.stackTrace) })
                .put("summary", event.summary)
                .put("stackTrace", truncateStackTrace(event.stackTrace))
            array.put(obj)
        }
        return JSONObject()
            .put("schemaVersion", 2)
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
                    val ts = obj.optLong("timestampMillis", 0L)
                    val lastTs = obj.optLong("lastOccurrenceMillis", ts).let { if (it <= 0L) ts else it }
                    val summary = obj.optString("summary")
                    val stack = obj.optString("stackTrace")
                    val topFrame = obj.optString("topFrame").ifBlank { extractTopFrame(summary, stack) }
                    add(
                        DiagnosticEvent(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            type = DiagnosticEventType.fromId(obj.optString("type")),
                            timestampMillis = ts,
                            lastOccurrenceMillis = maxOf(ts, lastTs),
                            repeatCount = obj.optInt("repeatCount", 1).coerceAtLeast(1),
                            threadName = obj.optString("threadName").ifBlank { "unknown" },
                            activeFeature = obj.optString("activeFeature").ifBlank { "Unknown" },
                            topFrame = topFrame,
                            summary = summary,
                            stackTrace = stack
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

        val latestError = events.firstOrNull { it.type != DiagnosticEventType.INFO }
        if (latestError != null) {
            sb.appendLine("--- Last ${latestError.type.name} ---")
            sb.appendLine("First Seen: ${formatTimestamp(latestError.timestampMillis)}")
            if (latestError.repeatCount > 1 || latestError.lastOccurrenceMillis > latestError.timestampMillis) {
                sb.appendLine("Last Seen: ${formatTimestamp(latestError.lastOccurrenceMillis)}")
                sb.appendLine("Repeat Count: ${latestError.repeatCount}x")
            }
            sb.appendLine("Thread: ${latestError.threadName}")
            sb.appendLine("Active Feature: ${latestError.activeFeature}")
            if (latestError.topFrame.isNotBlank()) {
                sb.appendLine("Top Frame: ${latestError.topFrame}")
            }
            sb.appendLine("Summary: ${latestError.summary}")
            sb.appendLine("Stack Trace:")
            sb.appendLine(latestError.stackTrace)
            sb.appendLine()
        } else {
            sb.appendLine("--- Last Crash / ANR ---")
            sb.appendLine("No in-app crashes or ANRs recorded.")
            sb.appendLine()
        }

        val infoEvents = events.filter { it.type == DiagnosticEventType.INFO }.take(10)
        if (infoEvents.isNotEmpty()) {
            sb.appendLine("--- Diagnostic Info Events (${infoEvents.size}) ---")
            infoEvents.forEachIndexed { idx, info ->
                sb.appendLine(
                    "${idx + 1}. [${formatTimestamp(info.timestampMillis)}] ${info.activeFeature} — ${info.summary}"
                )
            }
            sb.appendLine()
        }

        sb.appendLine("--- App Exit History (${exitHistory.size}) ---")
        if (exitHistory.isEmpty()) {
            sb.appendLine("No exit events recorded.")
        } else {
            exitHistory.forEachIndexed { idx, item ->
                val repeatSuffix = if (item.repeatCount > 1) " [${item.repeatCount}x]" else ""
                sb.appendLine(
                    "${idx + 1}. [${formatTimestamp(item.timestampMillis)}] ${item.typeLabelEn} (${item.source})$repeatSuffix — ${item.reasonSummary}"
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
            val updated = DiagnosticsCodec.dedupeAndMergeEvent(existing, event)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(DiagnosticsCodec.encode(updated), Charsets.UTF_8)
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
            val displayTs = maxOf(ev.lastOccurrenceMillis, ev.timestampMillis)
            val (labelEn, labelBn, isErr) = when (ev.type) {
                DiagnosticEventType.CRASH -> Triple("Crash", "ক্র্যাশ", true)
                DiagnosticEventType.ANR -> Triple("ANR (App Freeze)", "ANR (অ্যাপ ফ্রিজ)", true)
                DiagnosticEventType.INFO -> Triple("Info", "তথ্য", false)
            }
            items.add(
                AppExitHistoryItem(
                    id = "app_${ev.id}",
                    source = "App",
                    typeLabelEn = labelEn,
                    typeLabelBn = labelBn,
                    timestampMillis = displayTs,
                    reasonSummary = "${ev.activeFeature}: ${ev.summary.ifBlank { ev.threadName }}",
                    isError = isErr,
                    repeatCount = ev.repeatCount.coerceAtLeast(1)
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
    const val LAST_CRASH_FILE_NAME = "last_crash.json"

    private val installed = AtomicBoolean(false)
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private var storeRef: DiagnosticsStore? = null
    private val asyncLogger = Executors.newSingleThreadExecutor { r ->
        Thread(r, "jarvis-diag-writer").apply { isDaemon = true }
    }

    fun saveLastCrashFile(context: Context, threadName: String, activeFeature: String, throwable: Throwable, fullStackTrace: String, timestampMillis: Long = System.currentTimeMillis()) {
        try {
            val frames = TerminalLogFormatter.extractAppStackFrames(throwable, limit = 10).joinToString(" -> ")
            val obj = JSONObject()
                .put("timestampMillis", timestampMillis)
                .put("threadName", threadName)
                .put("activeFeature", activeFeature)
                .put("exceptionClass", throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name })
                .put("reason", throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName)
                .put("appFrames", frames)
                .put("fullStackTrace", DiagnosticsCodec.truncateStackTrace(fullStackTrace))
            val file = File(context.filesDir, LAST_CRASH_FILE_NAME)
            val tmp = File(context.filesDir, "$LAST_CRASH_FILE_NAME.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    fun loadLastCrashIntoTerminalIfPresent(context: Context): Boolean {
        val file = File(context.filesDir, LAST_CRASH_FILE_NAME)
        if (!file.exists()) return false
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val ts = obj.optLong("timestampMillis", System.currentTimeMillis())
            val threadName = obj.optString("threadName", "unknown")
            val activeFeature = obj.optString("activeFeature", "App")
            val excClass = obj.optString("exceptionClass", "Exception")
            val reason = obj.optString("reason", excClass)
            val appFrames = obj.optString("appFrames", "")
            val fullStack = obj.optString("fullStackTrace", "")
            JarvisTerminalLog.record(
                category = TerminalCategory.CRASH,
                status = TerminalStatus.FAIL,
                stage = "LAST_CRASH",
                component = activeFeature,
                screen = activeFeature,
                message = "CRASH thread=$threadName $excClass: $reason",
                exceptionClass = excClass,
                reason = reason,
                appFrames = appFrames,
                fullStackTrace = fullStack,
                timestampMillis = ts
            )
            JarvisTerminalLog.setLastCrashNoticePending(true)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun clearLastCrashFile(context: Context) {
        try {
            val file = File(context.filesDir, LAST_CRASH_FILE_NAME)
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
        }
    }

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val store = DiagnosticsStore(appContext)
        storeRef = store

        JarvisTerminalLog.onClearCallback = { clearLastCrashFile(appContext) }
        loadLastCrashIntoTerminalIfPresent(appContext)

        // 1. Uncaught crash handler (persists synchronously to Terminal + small file before delegating)
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val fullStack = sw.toString()
                val summary = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty()}".trim()
                val now = System.currentTimeMillis()
                val activeFeature = ActiveFeatureTracker.current()
                JarvisTerminalLog.recordCrash(
                    threadName = thread.name,
                    throwable = throwable,
                    activeFeature = activeFeature,
                    fullStackTrace = fullStack,
                    timestampMillis = now
                )
                saveLastCrashFile(
                    context = appContext,
                    threadName = thread.name,
                    activeFeature = activeFeature,
                    throwable = throwable,
                    fullStackTrace = fullStack,
                    timestampMillis = now
                )
                val event = DiagnosticEvent(
                    type = DiagnosticEventType.CRASH,
                    timestampMillis = now,
                    lastOccurrenceMillis = now,
                    repeatCount = 1,
                    threadName = thread.name,
                    activeFeature = activeFeature,
                    topFrame = DiagnosticsCodec.extractTopFrame(summary, fullStack),
                    summary = summary.take(240),
                    stackTrace = DiagnosticsCodec.truncateStackTrace(fullStack)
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

    /**
     * Records mic lock-contention, recording-thread join timeouts, stale force-releases,
     * and main-thread acquire warnings off the caller thread.
     */
    fun recordMicDiagnosticAsync(
        kind: MicDiagnosticKind,
        ownerId: String,
        detail: String,
        stackTrace: String
    ) {
        val store = storeRef ?: return
        val activeFeatureSnapshot = ActiveFeatureTracker.current()
        val callerThread = Thread.currentThread().name
        val now = System.currentTimeMillis()
        asyncLogger.execute {
            try {
                val topFrame = "MicOwnership:$kind:$ownerId"
                JarvisTerminalLog.record(
                    category = TerminalCategory.ANR,
                    status = TerminalStatus.WARN,
                    message = "Mic contention ($kind) owner=$ownerId",
                    reason = detail
                )
                store.appendEventSync(
                    DiagnosticEvent(
                        type = DiagnosticEventType.ANR,
                        timestampMillis = now,
                        lastOccurrenceMillis = now,
                        repeatCount = 1,
                        threadName = callerThread,
                        activeFeature = activeFeatureSnapshot,
                        topFrame = topFrame,
                        summary = detail.take(240),
                        stackTrace = DiagnosticsCodec.truncateStackTrace(
                            "MicOwnershipDiagnostic ($kind, v${BuildConfig.VERSION_NAME})\nOwner: $ownerId\n$detail\n$stackTrace"
                        )
                    )
                )
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Records non-fatal informational diagnostics (such as why a voice enrollment turn
     * did not advance the 0/20 bar) off the caller thread without marking it as a crash or ANR.
     */
    fun recordInfoEventAsync(
        category: String,
        summary: String,
        detail: String = ""
    ) {
        val safeCategory = category.trim().ifBlank { "Info" }.take(64)
        val (termCat, termStatus) = when {
            safeCategory.equals("MusicControl", ignoreCase = true) ||
                safeCategory.equals("MusicWebControl", ignoreCase = true) -> TerminalCategory.MEDIA_SESSION to TerminalStatus.WARN
            safeCategory.equals("Music", ignoreCase = true) -> TerminalCategory.MUSIC to TerminalStatus.OK
            else -> TerminalLogFormatter.classifyLegacyMessage("$safeCategory $summary")
        }
        JarvisTerminalLog.record(
            category = termCat,
            status = termStatus,
            message = "$safeCategory: $summary",
            reason = if (termStatus == TerminalStatus.FAIL) detail else ""
        )
        val store = storeRef ?: return
        val callerThread = Thread.currentThread().name
        val now = System.currentTimeMillis()
        asyncLogger.execute {
            try {
                store.appendEventSync(
                    DiagnosticEvent(
                        type = DiagnosticEventType.INFO,
                        timestampMillis = now,
                        lastOccurrenceMillis = now,
                        repeatCount = 1,
                        threadName = callerThread,
                        activeFeature = safeCategory,
                        topFrame = safeCategory,
                        summary = summary.trim().take(240),
                        stackTrace = DiagnosticsCodec.truncateStackTrace(
                            "InfoEvent ($safeCategory, v${BuildConfig.VERSION_NAME})\n${detail.ifBlank { summary }}"
                        )
                    )
                )
            } catch (_: Throwable) {
            }
        }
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
                    val now = System.currentTimeMillis()
                    store.appendEventSync(
                        DiagnosticEvent(
                            type = DiagnosticEventType.ANR,
                            timestampMillis = now,
                            lastOccurrenceMillis = now,
                            repeatCount = 1,
                            threadName = mainThread.name,
                            activeFeature = ActiveFeatureTracker.current(),
                            topFrame = topFrame.take(180),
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
