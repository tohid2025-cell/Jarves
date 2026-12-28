package com.example.voice

import com.example.model.VoiceSessionState

enum class LiveStatusKind(val label: String) {
    OFF("Off"),
    LISTENING("Listening"),
    SPEAKING("Speaking")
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
        isLiveSpeaking: Boolean
    ): LiveStatusKind {
        return when {
            isLiveSpeaking || voiceState == VoiceSessionState.SPEAKING -> LiveStatusKind.SPEAKING
            voiceState == VoiceSessionState.LIVE_ACTIVE ||
                voiceState == VoiceSessionState.LIVE_CONNECTING ||
                voiceState == VoiceSessionState.LISTENING ||
                voiceState == VoiceSessionState.THINKING -> LiveStatusKind.LISTENING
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
