package com.example.diagnostics

import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class TerminalCategory(val label: String) {
    MIC("MIC"),
    WAKE("WAKE"),
    VOICEPRINT("VOICEPRINT"),
    STT("STT"),
    LLM("LLM"),
    TTS("TTS"),
    MUSIC("MUSIC"),
    MEDIA_SESSION("MEDIA_SESSION"),
    MEMORY("MEMORY"),
    UPDATE("UPDATE"),
    PERMISSION("PERMISSION"),
    SERVICE("SERVICE"),
    ANR("ANR")
}

enum class TerminalStatus(val label: String) {
    OK("OK"),
    WARN("WARN"),
    FAIL("FAIL")
}

enum class TerminalFilter {
    ALL,
    FAILURES,
    MUSIC,
    VOICE
}

data class TerminalEvent(
    val id: Long,
    val timestampMillis: Long,
    val category: TerminalCategory,
    val status: TerminalStatus,
    val message: String,
    val exceptionClass: String = "",
    val reason: String = ""
)

/**
 * Pure Kotlin formatting, filtering, and redaction helpers for the in-memory Terminal.
 */
object TerminalLogFormatter {
    const val MAX_EVENTS = 200
    const val MAX_MESSAGE_CHARS = 180
    const val MAX_REASON_CHARS = 180

    fun capEvents(events: List<TerminalEvent>): List<TerminalEvent> {
        return if (events.size <= MAX_EVENTS) events else events.takeLast(MAX_EVENTS)
    }

    fun filterEvents(events: List<TerminalEvent>, filter: TerminalFilter): List<TerminalEvent> {
        return when (filter) {
            TerminalFilter.ALL -> events
            TerminalFilter.FAILURES -> events.filter { it.status == TerminalStatus.FAIL }
            TerminalFilter.MUSIC -> events.filter {
                it.category == TerminalCategory.MUSIC || it.category == TerminalCategory.MEDIA_SESSION
            }
            TerminalFilter.VOICE -> events.filter {
                it.category == TerminalCategory.MIC ||
                    it.category == TerminalCategory.WAKE ||
                    it.category == TerminalCategory.VOICEPRINT ||
                    it.category == TerminalCategory.STT ||
                    it.category == TerminalCategory.TTS
            }
        }
    }

    fun formatTime(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return fmt.format(Date(timestampMillis))
    }

    fun formatLine(event: TerminalEvent): String {
        val base = "[${formatTime(event.timestampMillis)}] [${event.category.label}] [${event.status.label}] ${event.message}"
        if (event.status != TerminalStatus.FAIL && event.exceptionClass.isBlank() && event.reason.isBlank()) {
            return base
        }
        val exc = event.exceptionClass.trim()
        val reason = event.reason.trim()
        val suffix = buildString {
            if (exc.isNotEmpty()) append(" ($exc)")
            if (reason.isNotEmpty() && !event.message.contains(reason, ignoreCase = true)) {
                append(": $reason")
            }
        }
        return base + suffix
    }

    /**
     * Produces a short, privacy-safe plain-text summary.
     * Never includes user voice data or saved memory contents.
     */
    fun formatSummary(
        events: List<TerminalEvent>,
        appVersionName: String,
        appVersionCode: Int,
        androidRelease: String,
        androidSdk: Int
    ): String {
        val failuresByCategory = linkedMapOf<TerminalCategory, Pair<Int, TerminalEvent>>()
        events.forEach { ev ->
            if (ev.status == TerminalStatus.FAIL) {
                val prev = failuresByCategory[ev.category]
                failuresByCategory[ev.category] = Pair((prev?.first ?: 0) + 1, ev)
            }
        }
        val sb = StringBuilder()
        sb.appendLine("Jarvis Terminal Summary")
        sb.appendLine("App: v$appVersionName ($appVersionCode)")
        sb.appendLine("Android: $androidRelease (SDK $androidSdk)")
        sb.appendLine("Total events: ${events.size}")
        if (failuresByCategory.isEmpty()) {
            sb.appendLine("Failures: 0")
        } else {
            val totalFailures = failuresByCategory.values.sumOf { it.first }
            sb.appendLine("Failures: $totalFailures")
            failuresByCategory.forEach { (category, pair) ->
                val latest = pair.second
                val reasonPart = when {
                    latest.exceptionClass.isNotBlank() && latest.reason.isNotBlank() ->
                        "${latest.exceptionClass}: ${latest.reason}"
                    latest.reason.isNotBlank() -> latest.reason
                    latest.exceptionClass.isNotBlank() -> "${latest.exceptionClass}: ${latest.message}"
                    else -> latest.message
                }.take(MAX_REASON_CHARS)
                sb.appendLine("- ${category.label}: ${pair.first} (latest: $reasonPart)")
            }
        }
        return sb.toString().trim()
    }

    fun formatFullLog(
        events: List<TerminalEvent>,
        appVersionName: String,
        appVersionCode: Int,
        androidRelease: String,
        androidSdk: Int
    ): String {
        val sb = StringBuilder()
        sb.appendLine("=== Jarvis Terminal Log (v$appVersionName/$appVersionCode, Android $androidRelease SDK $androidSdk) ===")
        if (events.isEmpty()) {
            sb.appendLine("No events recorded.")
        } else {
            events.forEach { sb.appendLine(formatLine(it)) }
        }
        return sb.toString().trim()
    }

    /**
     * Maps legacy diagnostic text messages into a structured category and status
     * without changing any voice or persona logic.
     */
    fun classifyLegacyMessage(raw: String): Pair<TerminalCategory, TerminalStatus> {
        val lower = raw.lowercase(Locale.ROOT)
        val category = when {
            lower.contains("anr") || lower.contains("watchdog") || lower.contains("unresponsive") -> TerminalCategory.ANR
            lower.contains("mediasession") || lower.contains("media session") -> TerminalCategory.MEDIA_SESSION
            lower.contains("music") || lower.contains("track") || lower.contains("saf folder") || lower.contains("mediaplayer") -> TerminalCategory.MUSIC
            lower.contains("permission") || lower.contains("notification access") -> TerminalCategory.PERMISSION
            lower.contains("service") || lower.contains("foreground") -> TerminalCategory.SERVICE
            lower.contains("voiceprint") || lower.contains("speaker") || lower.contains("enroll") -> TerminalCategory.VOICEPRINT
            lower.contains("wake") || lower.contains("bye jarvis") -> TerminalCategory.WAKE
            lower.contains("tts") || lower.contains("elevenlabs") || lower.contains("voice set to") -> TerminalCategory.TTS
            lower.contains("speech") || lower.contains("stt") || lower.contains("transcrib") -> TerminalCategory.STT
            lower.contains("mic") -> TerminalCategory.MIC
            lower.contains("update") || lower.contains("apk") || lower.contains("github") -> TerminalCategory.UPDATE
            lower.contains("memory") || lower.contains("note") || lower.contains("bookmark") -> TerminalCategory.MEMORY
            else -> TerminalCategory.LLM
        }
        val status = when {
            lower.contains("fail") || lower.contains("error") || lower.contains("exception") ||
                lower.contains("timeout") || lower.contains("denied") || lower.contains("unavailable") ||
                lower.contains("could not") || lower.contains("unable") -> TerminalStatus.FAIL
            lower.contains("warn") || lower.contains("retry") || lower.contains("fallback") ||
                lower.contains("skipped") || lower.contains("busy") || lower.contains("not saved") ||
                lower.contains("not installed") || lower.contains("reset") -> TerminalStatus.WARN
            else -> TerminalStatus.OK
        }
        return category to status
    }

    /**
     * Strips any accidental user memory content or voice transcript text before storing in Terminal.
     */
    fun sanitizeMessage(raw: String): String {
        return raw.replace('\n', ' ')
            .replace('\r', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_MESSAGE_CHARS)
            .ifBlank { "(empty)" }
    }
}

/**
 * In-memory-only live ring buffer (last 200 events) powering the Terminal panel inside Memory.
 * Never persisted to disk and never stores voice audio or user memory contents.
 */
object JarvisTerminalLog {
    private val seq = AtomicLong(1L)

    private val _events = MutableStateFlow<List<TerminalEvent>>(emptyList())
    val events: StateFlow<List<TerminalEvent>> = _events.asStateFlow()

    private val _currentState = MutableStateFlow("Idle")
    val currentState: StateFlow<String> = _currentState.asStateFlow()

    fun setState(stateLabel: String) {
        val clean = stateLabel.trim().take(80).ifBlank { "Idle" }
        if (_currentState.value != clean) {
            _currentState.value = clean
        }
    }

    fun record(
        category: TerminalCategory,
        status: TerminalStatus,
        message: String,
        exceptionClass: String = "",
        reason: String = "",
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        val event = TerminalEvent(
            id = seq.getAndIncrement(),
            timestampMillis = timestampMillis,
            category = category,
            status = status,
            message = TerminalLogFormatter.sanitizeMessage(message),
            exceptionClass = exceptionClass.trim().take(80),
            reason = reason.replace('\n', ' ').trim().take(TerminalLogFormatter.MAX_REASON_CHARS)
        )
        _events.update { prev ->
            TerminalLogFormatter.capEvents(prev + event)
        }
    }

    fun recordOk(category: TerminalCategory, message: String) {
        record(category, TerminalStatus.OK, message)
    }

    fun recordWarn(category: TerminalCategory, message: String, reason: String = "") {
        record(category, TerminalStatus.WARN, message, reason = reason)
    }

    fun recordFailure(
        category: TerminalCategory,
        message: String,
        throwable: Throwable? = null,
        reason: String = ""
    ) {
        val excClass = throwable?.javaClass?.simpleName.orEmpty()
        val resolvedReason = reason.ifBlank {
            throwable?.message?.takeIf { it.isNotBlank() } ?: throwable?.javaClass?.simpleName.orEmpty()
        }
        record(
            category = category,
            status = TerminalStatus.FAIL,
            message = message,
            exceptionClass = excClass,
            reason = resolvedReason
        )
    }

    fun recordClassified(rawMessage: String) {
        val (category, status) = TerminalLogFormatter.classifyLegacyMessage(rawMessage)
        record(category, status, rawMessage)
    }

    fun clear() {
        _events.value = emptyList()
    }

    fun buildSummary(): String {
        val release = Build.VERSION.RELEASE ?: "unknown"
        return TerminalLogFormatter.formatSummary(
            events = _events.value,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = release,
            androidSdk = Build.VERSION.SDK_INT
        )
    }

    fun buildFullLog(): String {
        val release = Build.VERSION.RELEASE ?: "unknown"
        return TerminalLogFormatter.formatFullLog(
            events = _events.value,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = release,
            androidSdk = Build.VERSION.SDK_INT
        )
    }
}
