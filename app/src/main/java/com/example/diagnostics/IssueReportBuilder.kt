package com.example.diagnostics

import android.os.Build

/**
 * Privacy-safe diagnostic report builder for the Settings "Report an issue" flow.
 *
 * Strictly includes ONLY:
 * - App versionName / versionCode
 * - Device manufacturer, model & Android version/SDK
 * - High-level summary of error/warn stages (never raw logs or personal content)
 * - Optional user-typed description (scrubbed of any accidental API key pattern)
 *
 * NEVER includes: API keys, song names, memory notes, or personal chats.
 */
object IssueReportBuilder {

    const val STAGE_REPORT_CONFIRMED = "REPORT_CONFIRMED"

    private val GEMINI_KEY_REGEX = Regex("AIza[0-9A-Za-z_\\-]{10,}")
    private val SK_KEY_REGEX = Regex("sk-[0-9A-Za-z_\\-]{12,}")
    private val BEARER_TOKEN_REGEX = Regex("(?i)bearer\\s+[0-9A-Za-z._\\-]{10,}")
    private val GITHUB_TOKEN_REGEX = Regex("gh[pousr]_[0-9A-Za-z_]{12,}")

    data class SafeReportPreview(
        val appVersion: String,
        val deviceSummary: String,
        val errorSummaryLines: List<String>,
        val userDescription: String
    ) {
        fun toShareText(): String = buildString {
            appendLine("Jarvis Issue Report")
            appendLine("-------------------")
            appendLine("App Version: $appVersion")
            appendLine("Device: $deviceSummary")
            appendLine()
            appendLine("Error Event Summary:")
            if (errorSummaryLines.isEmpty()) {
                appendLine("- No recent error events recorded")
            } else {
                errorSummaryLines.forEach { appendLine("- $it") }
            }
            if (userDescription.isNotBlank()) {
                appendLine()
                appendLine("User Description:")
                appendLine(userDescription)
            }
        }.trim()
    }

    fun scrubSecrets(raw: String): String {
        return raw
            .replace(GEMINI_KEY_REGEX, "[REDACTED_KEY]")
            .replace(SK_KEY_REGEX, "[REDACTED_KEY]")
            .replace(BEARER_TOKEN_REGEX, "Bearer [REDACTED]")
            .replace(GITHUB_TOKEN_REGEX, "[REDACTED_TOKEN]")
    }

    /**
     * Produces a safe summary of error/warning events grouped by (category, stage, code)
     * without ever attaching raw messages, song titles, memory notes, or chat text.
     */
    fun summarizeErrorEvents(events: List<TerminalEvent>, maxLines: Int = 10): List<String> {
        val grouped = events
            .filter { it.status == TerminalStatus.FAIL || it.status == TerminalStatus.WARN }
            .groupBy { event ->
                val codePart = event.httpStatusOrCloseCode?.let { " code=$it" } ?: ""
                "${event.status.name} ${event.category.name}/${event.stage}$codePart"
            }
            .entries
            .sortedByDescending { it.value.size }
            .take(maxLines)

        return grouped.map { (key, list) -> "$key (x${list.size})" }
    }

    fun buildPreview(
        versionName: String,
        versionCode: Int,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
        sdkInt: Int = Build.VERSION.SDK_INT,
        events: List<TerminalEvent> = JarvisTerminalLog.events.value,
        userDescription: String = ""
    ): SafeReportPreview {
        val device = listOfNotNull(
            listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android Device" },
            "Android ${androidRelease.ifBlank { "?" }} (API $sdkInt)"
        ).joinToString(" • ")

        val safeDesc = scrubSecrets(userDescription.trim()).take(1000)
        return SafeReportPreview(
            appVersion = "v$versionName ($versionCode)",
            deviceSummary = device,
            errorSummaryLines = summarizeErrorEvents(events),
            userDescription = safeDesc
        )
    }

    fun logReportConfirmed(
        errorBucketCount: Int,
        hasUserDescription: Boolean,
        source: String = "IssueReportDialog"
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UI,
            stage = STAGE_REPORT_CONFIRMED,
            component = source,
            message = "REPORT_CONFIRMED buckets=$errorBucketCount hasDescription=$hasUserDescription"
        )
    }
}
