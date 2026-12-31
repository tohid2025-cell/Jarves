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
    NETWORK("NETWORK"),
    ANR("ANR"),
    UI("UI"),
    CRASH("CRASH"),
    DEBUG("DEBUG")
}

enum class TerminalStatus(val label: String) {
    OK("OK"),
    WARN("WARN"),
    FAIL("FAIL"),
    DEBUG("DEBUG")
}

enum class TerminalFilter {
    ALL,
    FAILURES,
    UI,
    MUSIC,
    VOICE,
    NETWORK,
    CRASH,
    DEBUG
}

data class TerminalEvent(
    val id: Long,
    val timestampMillis: Long,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val appVersionCode: Int = BuildConfig.VERSION_CODE,
    val category: TerminalCategory,
    val stage: String = "",
    val status: TerminalStatus,
    val component: String = "",
    val screen: String = "",
    val source: String = "",
    val networkType: String = "unknown",
    val networkValidated: Boolean = false,
    val message: String,
    val exceptionClass: String = "",
    val reason: String = "",
    val appFrames: String = "",
    val fullStackTrace: String = "",
    val httpStatusOrCloseCode: Int? = null,
    val retryNumber: Int? = null
) {
    val exceptionMessage: String
        get() = reason
}

/**
 * Pure Kotlin formatting, filtering, and redaction helpers for the in-memory Terminal.
 */
object TerminalLogFormatter {
    const val MAX_EVENTS = 500
    const val MAX_MESSAGE_CHARS = 240
    const val MAX_REASON_CHARS = 240
    const val MAX_STACK_TRACE_LINE_CHARS = 4_000
    const val APP_PACKAGE_PREFIX = "com.example"

    private val apiKeyQueryRegex = Regex("([?&]key=)[^&\\s]+", RegexOption.IGNORE_CASE)
    private val bearerRegex = Regex("(Bearer\\s+)[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE)

    fun capEvents(events: List<TerminalEvent>): List<TerminalEvent> {
        return if (events.size <= MAX_EVENTS) events else events.takeLast(MAX_EVENTS)
    }

    fun filterEvents(events: List<TerminalEvent>, filter: TerminalFilter): List<TerminalEvent> {
        return when (filter) {
            TerminalFilter.ALL -> events
            TerminalFilter.FAILURES -> events.filter {
                it.status == TerminalStatus.FAIL || it.category == TerminalCategory.CRASH
            }
            TerminalFilter.UI -> events.filter { it.category == TerminalCategory.UI }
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
            TerminalFilter.NETWORK -> events.filter { it.category == TerminalCategory.NETWORK }
            TerminalFilter.CRASH -> events.filter { it.category == TerminalCategory.CRASH }
            TerminalFilter.DEBUG -> events.filter {
                it.category == TerminalCategory.DEBUG || it.status == TerminalStatus.DEBUG
            }
        }
    }

    /**
     * Extracts up to [limit] stack frames belonging to the app package (`com.example.*`),
     * skipping Android framework and JVM frames.
     */
    fun extractAppStackFrames(throwable: Throwable?, limit: Int = 3): List<String> {
        if (throwable == null || limit <= 0) return emptyList()
        val frames = mutableListOf<String>()
        var current: Throwable? = throwable
        var depthGuard = 0
        while (current != null && frames.size < limit && depthGuard < 5) {
            for (el in current.stackTrace) {
                if (el.className.startsWith(APP_PACKAGE_PREFIX)) {
                    val simpleClass = el.className.substringAfterLast('.')
                    val fileLoc = if (!el.fileName.isNullOrBlank() && el.lineNumber > 0) {
                        "${el.fileName}:${el.lineNumber}"
                    } else if (el.lineNumber > 0) {
                        "line ${el.lineNumber}"
                    } else {
                        "unknown"
                    }
                    val frame = "$simpleClass.${el.methodName}($fileLoc)"
                    if (frame !in frames) {
                        frames.add(frame)
                    }
                    if (frames.size >= limit) break
                }
            }
            current = current.cause
            depthGuard++
        }
        return frames
    }

    fun formatTime(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return fmt.format(Date(timestampMillis))
    }

    fun formatFullTimestamp(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return fmt.format(Date(timestampMillis))
    }

    fun redactSecrets(raw: String): String {
        return raw
            .replace(apiKeyQueryRegex, "$1<REDACTED>")
            .replace(bearerRegex, "$1<REDACTED>")
    }

    fun sanitizeMessage(raw: String, maxChars: Int = MAX_MESSAGE_CHARS): String {
        return redactSecrets(raw)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxChars)
            .ifBlank { "(empty)" }
    }

    fun flattenStackTrace(raw: String, maxChars: Int = MAX_STACK_TRACE_LINE_CHARS): String {
        return redactSecrets(raw)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" | ")
            .take(maxChars)
    }

    fun formatLine(event: TerminalEvent): String {
        val ts = formatFullTimestamp(event.timestampMillis)
        val stagePart = if (event.stage.isNotBlank()) " stage=${event.stage}" else ""
        val screenPart = if (event.screen.isNotBlank()) " screen=${event.screen}" else ""
        val compPart = if (event.component.isNotBlank()) " comp=${event.component}" else ""
        val sourcePart = if (event.source.isNotBlank()) " src=\"${sanitizeMessage(event.source, 64)}\"" else ""
        val netPart = " net=${event.networkType}(validated=${event.networkValidated})"
        val verPart = " v${event.appVersionName}(${event.appVersionCode})"
        val retryPart = event.retryNumber?.let { " retry=$it" }.orEmpty()
        val codePart = event.httpStatusOrCloseCode?.let { " code=$it" }.orEmpty()
        val excPart = if ((event.status == TerminalStatus.FAIL || event.category == TerminalCategory.CRASH) &&
            event.exceptionClass.isNotBlank()
        ) {
            " exc=${event.exceptionClass}"
        } else ""
        val reasonPart = if (event.reason.isNotBlank() &&
            !event.message.contains(event.reason, ignoreCase = true)
        ) {
            " reason=${sanitizeMessage(event.reason, MAX_REASON_CHARS)}"
        } else ""
        val framesPart = if (event.appFrames.isNotBlank()) {
            " frames=[${sanitizeMessage(event.appFrames, 1200)}]"
        } else ""
        val stackPart = if (event.fullStackTrace.isNotBlank()) {
            " stack=[${flattenStackTrace(event.fullStackTrace)}]"
        } else ""
        val safeMsg = redactSecrets(event.message)
        return "[$ts]$verPart [${event.category.label}] [${event.status.label}]$stagePart$screenPart$compPart$sourcePart$netPart$retryPart$codePart$excPart msg=$safeMsg$reasonPart$framesPart$stackPart"
    }

    /**
     * Produces a short, privacy-safe plain-text summary.
     * Never includes user voice data, saved memory contents, or API keys.
     */
    fun formatSummary(
        events: List<TerminalEvent>,
        appVersionName: String,
        appVersionCode: Int,
        androidRelease: String,
        androidSdk: Int,
        deviceModel: String = "unknown",
        currentNetwork: String = "unknown"
    ): String {
        val countsByCategory = linkedMapOf<TerminalCategory, Int>()
        val lastFailureByCategory = linkedMapOf<TerminalCategory, TerminalEvent>()
        val sorted = events.sortedBy { it.timestampMillis }
        sorted.forEach { ev ->
            countsByCategory[ev.category] = (countsByCategory[ev.category] ?: 0) + 1
            if (ev.status == TerminalStatus.FAIL || ev.category == TerminalCategory.CRASH) {
                lastFailureByCategory[ev.category] = ev
            }
        }
        val sb = StringBuilder()
        sb.appendLine("Jarvis Terminal Summary")
        sb.appendLine("App: v$appVersionName ($appVersionCode)")
        sb.appendLine("Device: $deviceModel")
        sb.appendLine("Android: $androidRelease (SDK $androidSdk)")
        sb.appendLine("Network: $currentNetwork")
        sb.appendLine("Total events: ${sorted.size}")
        if (countsByCategory.isNotEmpty()) {
            val countsLine = countsByCategory.entries.joinToString(", ") { "${it.key.label}=${it.value}" }
            sb.appendLine("Counts by category: $countsLine")
        }
        val totalFailures = sorted.count { it.status == TerminalStatus.FAIL || it.category == TerminalCategory.CRASH }
        sb.appendLine("Failures: $totalFailures")
        lastFailureByCategory.forEach { (category, latest) ->
            val failCount = sorted.count {
                it.category == category && (it.status == TerminalStatus.FAIL || it.category == TerminalCategory.CRASH)
            }
            val stageStr = if (latest.stage.isNotBlank()) " [stage=${latest.stage}]" else ""
            val codeStr = latest.httpStatusOrCloseCode?.let { " [code=$it]" }.orEmpty()
            val retryStr = latest.retryNumber?.let { " [retry=$it]" }.orEmpty()
            val frameStr = if (latest.appFrames.isNotBlank()) " [frames=${latest.appFrames}]" else ""
            val reasonPart = when {
                latest.exceptionClass.isNotBlank() && latest.reason.isNotBlank() ->
                    "${latest.exceptionClass}: ${latest.reason}"
                latest.reason.isNotBlank() -> latest.reason
                latest.exceptionClass.isNotBlank() -> "${latest.exceptionClass}: ${latest.message}"
                else -> latest.message
            }.let { sanitizeMessage(it, MAX_REASON_CHARS) }
            sb.appendLine("- ${category.label}: $failCount$stageStr$codeStr$retryStr$frameStr (latest: $reasonPart)")
        }
        return sb.toString().trim()
    }

    fun formatFullLog(
        events: List<TerminalEvent>,
        appVersionName: String,
        appVersionCode: Int,
        androidRelease: String,
        androidSdk: Int,
        deviceModel: String = "unknown",
        currentNetwork: String = "unknown"
    ): String {
        val sorted = events.sortedBy { it.timestampMillis }
        val sb = StringBuilder()
        sb.appendLine("=== Jarvis Full Terminal Log ===")
        sb.appendLine("Device: $deviceModel")
        sb.appendLine("Android: $androidRelease (SDK $androidSdk)")
        sb.appendLine("App: v$appVersionName ($appVersionCode)")
        sb.appendLine("Network: $currentNetwork")
        sb.appendLine("Events: ${sorted.size} (cap=$MAX_EVENTS)")
        if (sorted.isEmpty()) {
            sb.appendLine("No events recorded.")
        } else {
            sorted.forEach { sb.appendLine(formatLine(it)) }
        }
        return sb.toString().trim()
    }

    /**
     * v2.56 FIX 4: Produces a compact summary of error/fail/crash events ONLY:
     * time, type (category/stage), and reason.
     */
    fun formatErrorsSummary(events: List<TerminalEvent>): String {
        val errors = events
            .filter { it.status == TerminalStatus.FAIL || it.category == TerminalCategory.CRASH }
            .sortedByDescending { it.timestampMillis }
        if (errors.isEmpty()) {
            return "No errors recorded."
        }
        val sb = StringBuilder()
        sb.appendLine("Jarvis Errors (${errors.size})")
        errors.forEach { ev ->
            val time = formatTime(ev.timestampMillis)
            val type = if (ev.stage.isNotBlank()) "${ev.category.label}/${ev.stage}" else ev.category.label
            val reason = when {
                ev.reason.isNotBlank() -> ev.reason
                ev.exceptionClass.isNotBlank() -> "${ev.exceptionClass}: ${ev.message}"
                else -> ev.message
            }.let { sanitizeMessage(it, MAX_REASON_CHARS) }
            sb.appendLine("[$time] $type — $reason")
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
            lower.contains("dns") || lower.contains("tcp") || lower.contains("tls") ||
                lower.contains("ssl") || lower.contains("socket") || lower.contains("ethernet") ||
                lower.contains("network") || lower.contains("live ws") ||
                lower.contains("opening ws") || lower.contains("websocket") -> TerminalCategory.NETWORK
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
        val isStartAttemptLine = lower.contains("opening ws") ||
            lower.contains("ws attempt") ||
            lower.contains("config check:")
        val hasActualFailure = lower.contains("fail") || lower.contains("error") || lower.contains("exception") ||
            lower.contains("denied") || lower.contains("unavailable") ||
            lower.contains("could not") || lower.contains("unable") ||
            lower.contains("timed out") || lower.contains("sockettimeout") ||
            (!isStartAttemptLine && lower.contains("timeout"))
        val status = when {
            hasActualFailure -> TerminalStatus.FAIL
            lower.contains("warn") || lower.contains("retry") || lower.contains("fallback") ||
                lower.contains("skipped") || lower.contains("busy") || lower.contains("not saved") ||
                lower.contains("not installed") || lower.contains("reset") -> TerminalStatus.WARN
            else -> TerminalStatus.OK
        }
        return category to status
    }
}

/**
 * In-memory-only live ring buffer (last 500 events) powering the Terminal panel inside Memory.
 * Never persisted to disk and never stores voice audio, user memory contents, or API keys.
 */
object JarvisTerminalLog {
    private val seq = AtomicLong(1L)

    private val _events = MutableStateFlow<List<TerminalEvent>>(emptyList())
    val events: StateFlow<List<TerminalEvent>> = _events.asStateFlow()

    private val _currentState = MutableStateFlow("Idle")
    val currentState: StateFlow<String> = _currentState.asStateFlow()

    private val _lastCrashNoticePending = MutableStateFlow(false)
    val lastCrashNoticePending: StateFlow<Boolean> = _lastCrashNoticePending.asStateFlow()

    @Volatile
    var networkSnapshotProvider: (() -> Pair<String, Boolean>)? = null

    @Volatile
    var onClearCallback: (() -> Unit)? = null

    fun setLastCrashNoticePending(pending: Boolean) {
        _lastCrashNoticePending.value = pending
    }

    fun dismissLastCrashNotice() {
        _lastCrashNoticePending.value = false
    }

    fun setState(stateLabel: String) {
        val clean = stateLabel.trim().take(80).ifBlank { "Idle" }
        if (_currentState.value != clean) {
            _currentState.value = clean
        }
    }

    private fun currentNetworkSnapshot(): Pair<String, Boolean> {
        return try {
            networkSnapshotProvider?.invoke() ?: ("unknown" to false)
        } catch (_: Throwable) {
            "unknown" to false
        }
    }

    private fun deviceModelLabel(): String {
        val mfg = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            mfg.isNotEmpty() && model.startsWith(mfg, ignoreCase = true) -> model
            mfg.isNotEmpty() && model.isNotEmpty() -> "$mfg $model"
            model.isNotEmpty() -> model
            else -> "unknown"
        }
    }

    fun record(
        category: TerminalCategory,
        status: TerminalStatus,
        message: String,
        exceptionClass: String = "",
        reason: String = "",
        stage: String = "",
        component: String = "",
        screen: String = "",
        source: String = "",
        appFrames: String = "",
        fullStackTrace: String = "",
        httpStatusOrCloseCode: Int? = null,
        retryNumber: Int? = null,
        networkTypeOverride: String? = null,
        networkValidatedOverride: Boolean? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        val (netType, netValidated) = if (networkTypeOverride != null && networkValidatedOverride != null) {
            networkTypeOverride to networkValidatedOverride
        } else {
            currentNetworkSnapshot()
        }
        val event = TerminalEvent(
            id = seq.getAndIncrement(),
            timestampMillis = timestampMillis,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            category = category,
            stage = stage.trim().take(48),
            status = status,
            component = component.trim().take(80),
            screen = screen.trim().take(48),
            source = source.trim().take(80),
            networkType = netType.trim().ifBlank { "unknown" }.take(32),
            networkValidated = netValidated,
            message = TerminalLogFormatter.sanitizeMessage(message),
            exceptionClass = exceptionClass.trim().take(80),
            reason = if (reason.isBlank()) "" else TerminalLogFormatter.sanitizeMessage(reason, TerminalLogFormatter.MAX_REASON_CHARS),
            appFrames = appFrames.trim().take(1200),
            fullStackTrace = if (fullStackTrace.isBlank()) "" else TerminalLogFormatter.flattenStackTrace(fullStackTrace),
            httpStatusOrCloseCode = httpStatusOrCloseCode,
            retryNumber = retryNumber
        )
        _events.update { prev ->
            TerminalLogFormatter.capEvents(prev + event)
        }
    }

    fun recordUiTap(
        action: String,
        screen: String,
        source: String,
        detail: String = ""
    ) {
        val msg = if (detail.isBlank()) {
            "$action screen=$screen src=\"$source\""
        } else {
            "$action screen=$screen src=\"$source\" $detail"
        }
        record(
            category = TerminalCategory.UI,
            status = TerminalStatus.OK,
            stage = action,
            component = screen,
            screen = screen,
            source = source,
            message = msg
        )
    }

    fun recordUiBlocked(
        action: String,
        screen: String,
        source: String,
        condition: String
    ) {
        record(
            category = TerminalCategory.UI,
            status = TerminalStatus.WARN,
            stage = action,
            component = screen,
            screen = screen,
            source = source,
            reason = condition,
            message = "BLOCKED $action: $condition"
        )
    }

    fun recordDebug(
        component: String,
        function: String,
        message: String,
        stage: String = "",
        screen: String = "",
        source: String = ""
    ) {
        record(
            category = TerminalCategory.DEBUG,
            status = TerminalStatus.DEBUG,
            stage = stage,
            component = if (function.isBlank()) component else "$component.$function",
            screen = screen,
            source = source,
            message = message
        )
    }

    fun recordCrash(
        threadName: String,
        throwable: Throwable,
        activeFeature: String,
        fullStackTrace: String,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        val frames = TerminalLogFormatter.extractAppStackFrames(throwable, limit = 3).joinToString(" -> ")
        val excClass = throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name }
        val reason = throwable.message?.takeIf { it.isNotBlank() } ?: excClass
        record(
            category = TerminalCategory.CRASH,
            status = TerminalStatus.FAIL,
            stage = "UNCAUGHT",
            component = activeFeature.ifBlank { "App" },
            screen = activeFeature.ifBlank { "App" },
            message = "CRASH thread=$threadName $excClass: $reason",
            exceptionClass = excClass,
            reason = reason,
            appFrames = frames,
            fullStackTrace = fullStackTrace,
            timestampMillis = timestampMillis
        )
    }

    fun recordOk(
        category: TerminalCategory,
        message: String,
        stage: String = "",
        component: String = "",
        httpStatusOrCloseCode: Int? = null,
        retryNumber: Int? = null
    ) {
        record(
            category = category,
            status = TerminalStatus.OK,
            message = message,
            stage = stage,
            component = component,
            httpStatusOrCloseCode = httpStatusOrCloseCode,
            retryNumber = retryNumber
        )
    }

    fun recordWarn(
        category: TerminalCategory,
        message: String,
        reason: String = "",
        stage: String = "",
        component: String = "",
        httpStatusOrCloseCode: Int? = null,
        retryNumber: Int? = null
    ) {
        record(
            category = category,
            status = TerminalStatus.WARN,
            message = message,
            reason = reason,
            stage = stage,
            component = component,
            httpStatusOrCloseCode = httpStatusOrCloseCode,
            retryNumber = retryNumber
        )
    }

    fun recordFailure(
        category: TerminalCategory,
        message: String,
        throwable: Throwable? = null,
        reason: String = "",
        stage: String = "",
        component: String = "",
        httpStatusOrCloseCode: Int? = null,
        retryNumber: Int? = null
    ) {
        val excClass = throwable?.javaClass?.simpleName.orEmpty()
        val resolvedReason = reason.ifBlank {
            throwable?.message?.takeIf { it.isNotBlank() } ?: throwable?.javaClass?.simpleName.orEmpty()
        }
        val frames = TerminalLogFormatter.extractAppStackFrames(throwable, limit = 3).joinToString(" -> ")
        record(
            category = category,
            status = TerminalStatus.FAIL,
            message = message,
            exceptionClass = excClass,
            reason = resolvedReason,
            appFrames = frames,
            stage = stage,
            component = component,
            httpStatusOrCloseCode = httpStatusOrCloseCode,
            retryNumber = retryNumber
        )
    }

    fun recordClassified(rawMessage: String, component: String = "JarvisViewModel.appendDiagnostic") {
        val (category, status) = TerminalLogFormatter.classifyLegacyMessage(rawMessage)
        record(
            category = category,
            status = status,
            message = rawMessage,
            component = component
        )
    }

    fun clear() {
        _events.value = emptyList()
        _lastCrashNoticePending.value = false
        try {
            onClearCallback?.invoke()
        } catch (_: Throwable) {
        }
    }

    fun buildSummary(): String {
        val release = Build.VERSION.RELEASE ?: "unknown"
        val (netType, netValidated) = currentNetworkSnapshot()
        return TerminalLogFormatter.formatSummary(
            events = _events.value,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = release,
            androidSdk = Build.VERSION.SDK_INT,
            deviceModel = deviceModelLabel(),
            currentNetwork = "$netType (validated=$netValidated)"
        )
    }

    fun buildFullLog(): String {
        val release = Build.VERSION.RELEASE ?: "unknown"
        val (netType, netValidated) = currentNetworkSnapshot()
        return TerminalLogFormatter.formatFullLog(
            events = _events.value,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = release,
            androidSdk = Build.VERSION.SDK_INT,
            deviceModel = deviceModelLabel(),
            currentNetwork = "$netType (validated=$netValidated)"
        )
    }

    fun buildErrorsSummary(): String = TerminalLogFormatter.formatErrorsSummary(_events.value)
}
