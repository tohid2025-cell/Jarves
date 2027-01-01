package com.example.voice

import com.example.model.VoiceSessionState

enum class LiveStatusKind(val label: String) {
    OFF("Off"),
    LISTENING("Listening"),
    SPEAKING("Speaking"),
    SILENT("Silent")
}

data class LiveTranscriptMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val isFinal: Boolean,
    val timestampMs: Long,
    val spokenProgress: Float = 1f
)

/**
 * Pure in-memory session-only reducer for the two-sided live conversation transcript
 * and live status bar state. Transcripts are never persisted to disk.
 */
object LiveTranscriptReducer {
    const val STAGE_LIVE_KEEP_ALIVE = "LIVE_KEEP_ALIVE"
    const val STAGE_TRANSCRIPT_MISSING = "TRANSCRIPT_MISSING"
    const val STAGE_LIVE_STATUS = "LIVE_STATUS"
    const val MAX_SESSION_MESSAGES = 120

    fun resolveStatus(
        voiceState: VoiceSessionState,
        isLiveSpeaking: Boolean,
        isSilenced: Boolean = false
    ): LiveStatusKind {
        val isSessionOpen = voiceState == VoiceSessionState.LIVE_ACTIVE ||
            voiceState == VoiceSessionState.LIVE_CONNECTING ||
            voiceState == VoiceSessionState.LISTENING ||
            voiceState == VoiceSessionState.THINKING ||
            voiceState == VoiceSessionState.SPEAKING ||
            isLiveSpeaking
        return when {
            isSilenced && isSessionOpen -> LiveStatusKind.SILENT
            isLiveSpeaking || voiceState == VoiceSessionState.SPEAKING -> LiveStatusKind.SPEAKING
            isSessionOpen -> LiveStatusKind.LISTENING
            else -> LiveStatusKind.OFF
        }
    }

    fun upsertPartial(
        current: List<LiveTranscriptMessage>,
        isUser: Boolean,
        text: String,
        nowMs: Long,
        nextId: () -> Long,
        initialProgress: Float = if (isUser) 1f else 0f
    ): List<LiveTranscriptMessage> {
        val clean = text.trim()
        if (clean.isEmpty()) return current
        val lastIdx = current.indexOfLast { it.isUser == isUser && !it.isFinal }
        val updated = if (lastIdx >= 0 && lastIdx == current.lastIndex) {
            current.toMutableList().apply {
                this[lastIdx] = this[lastIdx].copy(text = clean, timestampMs = nowMs)
            }
        } else if (lastIdx >= 0 && current.subList(lastIdx + 1, current.size).none { it.isUser == isUser }) {
            current.toMutableList().apply {
                this[lastIdx] = this[lastIdx].copy(text = clean, timestampMs = nowMs)
            }
        } else {
            current + LiveTranscriptMessage(
                id = nextId(),
                isUser = isUser,
                text = clean,
                isFinal = false,
                timestampMs = nowMs,
                spokenProgress = initialProgress.coerceIn(0f, 1f)
            )
        }
        return trimToCap(updated)
    }

    fun finalizeTurn(
        current: List<LiveTranscriptMessage>,
        isUser: Boolean,
        text: String,
        nowMs: Long,
        nextId: () -> Long,
        preserveProgress: Boolean = false
    ): List<LiveTranscriptMessage> {
        val clean = text.trim()
        val lastIdx = current.indexOfLast { it.isUser == isUser && !it.isFinal }
        val updated = if (lastIdx >= 0) {
            current.toMutableList().apply {
                if (clean.isNotEmpty()) {
                    val existing = this[lastIdx]
                    val nextProgress = if (preserveProgress && !isUser) existing.spokenProgress else 1f
                    this[lastIdx] = existing.copy(
                        text = clean,
                        isFinal = true,
                        timestampMs = nowMs,
                        spokenProgress = nextProgress.coerceIn(0f, 1f)
                    )
                } else {
                    removeAt(lastIdx)
                }
            }
        } else if (clean.isNotEmpty()) {
            current + LiveTranscriptMessage(
                id = nextId(),
                isUser = isUser,
                text = clean,
                isFinal = true,
                timestampMs = nowMs,
                spokenProgress = if (preserveProgress && !isUser) 0f else 1f
            )
        } else {
            current
        }
        return trimToCap(updated)
    }

    fun updateAssistantAudioProgress(
        current: List<LiveTranscriptMessage>,
        progress: Float
    ): List<LiveTranscriptMessage> {
        val lastAssistantIdx = current.indexOfLast { !it.isUser }
        if (lastAssistantIdx < 0) return current
        val clamped = progress.coerceIn(0f, 1f)
        val existing = current[lastAssistantIdx]
        val next = maxOf(existing.spokenProgress, clamped)
        if (kotlin.math.abs(next - existing.spokenProgress) < 0.005f && !(clamped >= 1f && existing.spokenProgress < 1f)) {
            return current
        }
        return current.toMutableList().apply {
            this[lastAssistantIdx] = existing.copy(spokenProgress = next)
        }
    }

    fun computeSpokenWordCount(totalWords: Int, progress: Float): Int {
        if (totalWords <= 0) return 0
        val p = progress.coerceIn(0f, 1f)
        if (p >= 0.99f) return totalWords
        return kotlin.math.ceil((p * totalWords).toDouble()).toInt().coerceIn(0, totalWords)
    }

    fun clear(): List<LiveTranscriptMessage> = emptyList()

    private fun trimToCap(list: List<LiveTranscriptMessage>): List<LiveTranscriptMessage> {
        return if (list.size > MAX_SESSION_MESSAGES) {
            list.takeLast(MAX_SESSION_MESSAGES)
        } else {
            list
        }
    }
}

/**
 * Pure Kotlin filter that drops model thinking/reasoning blocks and strips Markdown
 * formatting before assistant text is displayed in the live transcript.
 * Never logs thought content — only the filtered count.
 */
object LiveThoughtFilter {
    const val STAGE_THOUGHT_FILTERED = "THOUGHT_FILTERED"

    data class FilterResult(
        val cleanedText: String,
        val filteredCount: Int
    )

    private val BOLD_HEADING_LINE_REGEX = Regex("^\\s*\\*\\*[^*\\n]{2,100}\\*\\*\\s*:?\\s*$")
    private val THOUGHT_PREFIX_REGEX = Regex(
        "^\\s*(?:addressing the\\b|thinking(?: process)?:|reasoning:|internal note:|planning:|my plan:|i need to\\b|i['’]m noting\\b|i am noting\\b|i should\\b|let me (?:check|think|analyze|address|note|consider|first)\\b|the user (?:is asking|asked|wants|said)\\b|to respond\\b|response plan:|step \\d+\\s*:)",
        RegexOption.IGNORE_CASE
    )
    private val BOLD_OR_UNDERLINE_REGEX = Regex("(\\*\\*|__)(.*?)\\1")
    private val ITALIC_STAR_REGEX = Regex("(?<!\\*)\\*(?!\\s)([^*\n]+?)(?<!\\s)\\*(?!\\*)")
    private val HEADING_PREFIX_REGEX = Regex("^\\s*#{1,6}\\s+")
    private val BULLET_PREFIX_REGEX = Regex("^\\s*(?:[-*•]+|\\d+\\.)\\s+")
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
    private val MULTI_SPACE_REGEX = Regex("[ \\t]+")

    fun isThoughtBlock(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        if (BOLD_HEADING_LINE_REGEX.matches(trimmed)) return true
        val stripped = stripMarkdown(trimmed)
        if (THOUGHT_PREFIX_REGEX.containsMatchIn(stripped)) return true
        return false
    }

    fun stripMarkdown(text: String): String {
        if (text.isEmpty()) return ""
        val lines = text.split('\n').map { rawLine ->
            var line = rawLine
            line = HEADING_PREFIX_REGEX.replace(line, "")
            line = BULLET_PREFIX_REGEX.replace(line, "")
            line = BOLD_OR_UNDERLINE_REGEX.replace(line, "$2")
            line = ITALIC_STAR_REGEX.replace(line, "$1")
            line = INLINE_CODE_REGEX.replace(line, "$1")
            line = line.replace("**", "").replace("__", "").replace("##", "").replace("#", "")
            MULTI_SPACE_REGEX.replace(line, " ").trim()
        }
        return lines.filter { it.isNotEmpty() }.joinToString("\n").trim()
    }

    fun filterResponseText(raw: String): FilterResult {
        if (raw.isBlank()) return FilterResult("", 0)
        var filteredCount = 0
        val keptLines = mutableListOf<String>()
        val rawLines = raw.replace("\r\n", "\n").split('\n')
        for (line in rawLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (isThoughtBlock(trimmed)) {
                filteredCount++
                continue
            }
            // Also catch leading "**Heading** rest of sentence" where heading announces planning
            val inlineBoldHeader = Regex("^\\s*\\*\\*([^*\\n]{2,80})\\*\\*\\s*:?\\s*(.*)$").find(trimmed)
            if (inlineBoldHeader != null) {
                val heading = inlineBoldHeader.groupValues[1].trim()
                val remainder = inlineBoldHeader.groupValues[2].trim()
                if (THOUGHT_PREFIX_REGEX.containsMatchIn(heading) ||
                    heading.contains("request", ignoreCase = true) ||
                    heading.contains("approach", ignoreCase = true) ||
                    heading.contains("thinking", ignoreCase = true) ||
                    heading.contains("reasoning", ignoreCase = true) ||
                    heading.contains("strategy", ignoreCase = true)
                ) {
                    filteredCount++
                    if (remainder.isNotEmpty() && !isThoughtBlock(remainder)) {
                        keptLines.add(stripMarkdown(remainder))
                    }
                    continue
                }
            }
            val clean = stripMarkdown(trimmed)
            if (clean.isNotEmpty()) {
                keptLines.add(clean)
            }
        }
        return FilterResult(
            cleanedText = keptLines.joinToString("\n").trim(),
            filteredCount = filteredCount
        )
    }
}

