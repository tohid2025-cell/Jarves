package com.example.voice

import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.diagnostics.TerminalStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure-Kotlin helper for v2.55 FIX 1:
 * - Treats a model response as complete ONLY when Gemini Live emits `turnComplete=true`.
 * - Separately logs `TURN_COMPLETE`, `AUDIO_END`, `TEXT_END`, `RESPONSE_INCOMPLETE` (WARN, length & duration only),
 *   and `RESPONSE_CONTINUE`.
 * - Never logs response text or user speech content.
 */
object LiveTurnCompletionGuard {
    const val STAGE_RESPONSE_INCOMPLETE = "RESPONSE_INCOMPLETE"
    const val STAGE_RESPONSE_CONTINUE = "RESPONSE_CONTINUE"
    const val STAGE_TURN_COMPLETE = "TURN_COMPLETE"
    const val STAGE_AUDIO_END = "AUDIO_END"
    const val STAGE_TEXT_END = "TEXT_END"

    const val CONTINUE_PROMPT_BN = "কথাটা শেষ করো।"
    const val CONTINUE_PROMPT_EN = "Please finish your response."
    const val MAX_CONTINUATION_ATTEMPTS = 2
    const val STALL_WAIT_BEFORE_CONTINUE_MS = 2_800L

    private val TERMINAL_END_CHARS = setOf('.', '!', '?', '।', '…', '”', '"', '\'', ')', ']', '}')
    private val INCOMPLETE_TRAILING_CHARS = setOf(',', ':', ';', '-', '–', '—', '(', '[', '{', '/')
    private val DANGLING_WORDS_EN = setOf(
        "and", "but", "or", "because", "so", "however", "therefore", "then",
        "the", "a", "an", "to", "of", "in", "for", "with", "that", "which"
    )
    private val DANGLING_WORDS_BN = setOf(
        "এবং", "কিন্তু", "তবে", "কারণ", "অথবা", "আর", "যদি", "তাহলে", "যেমন", "যে"
    )

    /**
     * Returns true when a model response must be treated as incomplete.
     * Crucially: if [hadTurnComplete] is false (and not interrupted), the response is NOT finished
     * even if audio or text paused or thinking parts arrived.
     */
    fun looksIncomplete(
        text: String,
        hadTurnComplete: Boolean,
        hadAudio: Boolean,
        interrupted: Boolean = false
    ): Boolean {
        if (interrupted) return false
        val trimmed = text.trim()
        if (!hadTurnComplete) {
            // Audio/text stopping without turnComplete is NEVER completion.
            return trimmed.isNotEmpty() || hadAudio
        }
        if (trimmed.isEmpty()) return false

        val lastChar = trimmed.last()
        if (lastChar in INCOMPLETE_TRAILING_CHARS) return true
        if (trimmed.endsWith("...") && trimmed.length >= 12) return true

        val lastWord = trimmed
            .substringAfterLast(' ')
            .trim()
            .trimEnd('.', ',', ';', ':', '-', '—', '…')
            .lowercase(Locale.ROOT)
        if (trimmed.length >= 20 && (lastWord in DANGLING_WORDS_EN || lastWord in DANGLING_WORDS_BN)) {
            return true
        }

        // For longer replies lacking any terminal punctuation at all, assume abrupt cutoff.
        if (trimmed.length >= 45 && lastChar !in TERMINAL_END_CHARS) {
            return true
        }
        return false
    }

    /**
     * Builds the Gemini Live `clientContent` turn payload asking the model to finish its response.
     */
    fun buildClientContentContinuePayload(promptText: String = CONTINUE_PROMPT_BN): JSONObject {
        val part = JSONObject().put("text", promptText.ifBlank { CONTINUE_PROMPT_BN })
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(part))
        val clientContent = JSONObject()
            .put("turns", JSONArray().put(turn))
            .put("turnComplete", true)
        return JSONObject().put("clientContent", clientContent)
    }

    fun logTurnComplete(
        hadAudio: Boolean,
        textChars: Int,
        hadToolCall: Boolean,
        durationMs: Long,
        filteredThoughts: Int,
        component: String = "LiveVoiceController.handleServerMessage"
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_TURN_COMPLETE,
            component = component,
            message = "TURN_COMPLETE hadAudio=$hadAudio chars=$textChars hadToolCall=$hadToolCall durationMs=$durationMs filteredThoughts=$filteredThoughts"
        )
    }

    fun logAudioEnd(
        turnComplete: Boolean,
        bytesWritten: Long,
        durationMs: Long,
        component: String = "LiveVoiceController.playbackLoop"
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_AUDIO_END,
            component = component,
            message = "AUDIO_END turnComplete=$turnComplete bytes=$bytesWritten durationMs=$durationMs"
        )
    }

    fun logTextEnd(
        turnComplete: Boolean,
        textChars: Int,
        durationMs: Long,
        component: String = "LiveVoiceController.handleServerMessage"
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_TEXT_END,
            component = component,
            message = "TEXT_END turnComplete=$turnComplete chars=$textChars durationMs=$durationMs"
        )
    }

    /**
     * Strictly logs ONLY length and elapsed duration (plus short reason token) — never response text.
     */
    fun logResponseIncomplete(
        lengthChars: Int,
        durationMs: Long,
        reason: String,
        component: String = "LiveVoiceController"
    ) {
        val safeReason = reason.trim().replace(Regex("\\s+"), "_").take(40).ifEmpty { "missing_turn_complete" }
        JarvisTerminalLog.recordWarn(
            category = TerminalCategory.LLM,
            stage = STAGE_RESPONSE_INCOMPLETE,
            component = component,
            message = "RESPONSE_INCOMPLETE len=$lengthChars durationMs=$durationMs reason=$safeReason",
            reason = safeReason
        )
    }

    fun logResponseContinue(
        attempt: Int,
        maxAttempts: Int = MAX_CONTINUATION_ATTEMPTS,
        sent: Boolean,
        reason: String = "incomplete_turn",
        component: String = "LiveVoiceController"
    ) {
        val safeReason = reason.trim().replace(Regex("\\s+"), "_").take(40).ifEmpty { "incomplete_turn" }
        JarvisTerminalLog.record(
            category = TerminalCategory.LLM,
            stage = STAGE_RESPONSE_CONTINUE,
            status = if (sent) TerminalStatus.OK else TerminalStatus.WARN,
            component = component,
            message = "RESPONSE_CONTINUE attempt=$attempt/$maxAttempts sent=$sent reason=$safeReason",
            reason = safeReason
        )
    }
}
