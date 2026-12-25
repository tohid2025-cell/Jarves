package com.example.voice

import com.example.model.AssistantPersona
import java.util.Locale

/**
 * Pure policies powering Jarvis v2.29 stability, voice clarity, incomplete-speech resume,
 * two-stage (10 + 10 = 20) enrollment bar, and "Speaking Alone" adaptive learning.
 */
sealed class ActiveVoiceMode {
    data object Live : ActiveVoiceMode()
    data class LiveRetrying(
        val attempt: Int,
        val maxAttempts: Int,
        val timeoutSeconds: Int
    ) : ActiveVoiceMode()
    data object VoiceControllerFallback : ActiveVoiceMode()
    data object VoiceControllerManual : ActiveVoiceMode()
}

object LiveRetryPolicy {
    /** Escalating timeout schedule for transient Live connection timeouts: 10s -> 15s -> 20s. */
    val TIMEOUT_SCHEDULE_SEC: List<Int> = listOf(10, 15, 20)
    const val MAX_ATTEMPTS: Int = 3

    fun timeoutForAttemptMs(attemptIndex: Int): Long {
        val sec = TIMEOUT_SCHEDULE_SEC.getOrElse(attemptIndex.coerceAtLeast(0)) {
            TIMEOUT_SCHEDULE_SEC.last()
        }
        return sec * 1000L
    }

    fun isFatalAuthError(message: String): Boolean {
        return message.contains("API key", ignoreCase = true) ||
            message.contains("401", ignoreCase = true) ||
            message.contains("403", ignoreCase = true) ||
            message.contains("UNAUTHENTICATED", ignoreCase = true) ||
            message.contains("PERMISSION_DENIED", ignoreCase = true) ||
            message.contains("invalid key", ignoreCase = true)
    }

    fun isTimeoutOrTransientError(message: String): Boolean {
        return message.contains("SocketTimeoutException", ignoreCase = true) ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("timed out", ignoreCase = true) ||
            message.contains("ConnectException", ignoreCase = true) ||
            message.contains("UnknownHostException", ignoreCase = true) ||
            message.contains("EOFException", ignoreCase = true) ||
            message.contains("reset", ignoreCase = true)
    }

    fun shouldRetry(errorMessage: String, attemptIndex: Int): Boolean {
        if (isFatalAuthError(errorMessage)) return false
        return attemptIndex + 1 < MAX_ATTEMPTS
    }
}

data class IncompleteSpeechEntry(
    val persona: AssistantPersona,
    val fullText: String,
    val remainingText: String,
    val interruptedAtMs: Long
)

/**
 * In-memory per-persona incomplete-speech tracker with a strict 10-minute session TTL.
 * Resumes from the remaining text when the user asks to continue; preserves it when
 * the user raises a new topic until either finished or expired.
 */
class IncompleteSpeechTracker(
    private val ttlMs: Long = DEFAULT_TTL_MS
) {
    private val entries = mutableMapOf<AssistantPersona, IncompleteSpeechEntry>()

    fun recordInterrupted(
        persona: AssistantPersona,
        fullText: String,
        remainingText: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = remainingText.trim()
        if (cleaned.length < 12) return
        entries[persona] = IncompleteSpeechEntry(
            persona = persona,
            fullText = fullText.trim(),
            remainingText = cleaned,
            interruptedAtMs = nowMs
        )
    }

    fun peekValid(
        persona: AssistantPersona,
        nowMs: Long = System.currentTimeMillis()
    ): IncompleteSpeechEntry? {
        val entry = entries[persona] ?: return null
        if (nowMs - entry.interruptedAtMs > ttlMs) {
            entries.remove(persona)
            return null
        }
        return entry
    }

    fun consumeIfValid(
        persona: AssistantPersona,
        nowMs: Long = System.currentTimeMillis()
    ): IncompleteSpeechEntry? {
        val entry = peekValid(persona, nowMs) ?: return null
        entries.remove(persona)
        return entry
    }

    fun clear(persona: AssistantPersona? = null) {
        if (persona == null) entries.clear() else entries.remove(persona)
    }

    companion object {
        const val DEFAULT_TTL_MS: Long = 10L * 60L * 1000L

        private val CONTINUE_MARKERS = listOf(
            "continue",
            "go on",
            "finish",
            "keep going",
            "resume",
            "what were you saying",
            "pick up",
            "আগেরটা",
            "আগের কথা",
            "বাকিটা",
            "শেষ করো",
            "শেষ কর",
            "চালিয়ে যাও",
            "বলো আবার",
            "তারপর বলো"
        )

        fun isContinueIntent(utterance: String): Boolean {
            val norm = utterance.trim().lowercase(Locale.ROOT)
            if (norm.isEmpty() || norm.length > 64) return false
            return CONTINUE_MARKERS.any { marker -> norm.contains(marker) }
        }

        /**
         * Estimates the remaining unread portion after interruption using sentence boundaries
         * when available so resumption sounds natural instead of cutting mid-word.
         */
        fun computeRemainingSlice(fullText: String, elapsedFraction: Float): String {
            val trimmed = fullText.trim()
            if (trimmed.isEmpty()) return ""
            val clamped = elapsedFraction.coerceIn(0f, 0.9f)
            val approxIdx = (trimmed.length * clamped).toInt().coerceIn(0, trimmed.length - 1)
            val prevBoundary = trimmed.lastIndexOfAny(charArrayOf('।', '.', '!', '?', '\n'), startIndex = approxIdx)
            val startIdx = if (prevBoundary in 0 until trimmed.length - 12 && clamped > 0.12f) {
                prevBoundary + 1
            } else if (approxIdx == 0) {
                0
            } else {
                val spaceIdx = trimmed.indexOf(' ', startIndex = approxIdx)
                if (spaceIdx in 0 until trimmed.length - 10) spaceIdx + 1 else approxIdx
            }
            return trimmed.substring(startIdx).trim()
        }
    }
}

object EnrollmentStagePolicy {
    const val STAGE_ONE_TARGET: Int = 10
    const val TOTAL_TARGET: Int = 20

    fun currentStage(verifiedCount: Int): Int =
        if (verifiedCount < STAGE_ONE_TARGET) 1 else 2

    fun milestoneReached(verifiedCount: Int): Int? = when (verifiedCount) {
        STAGE_ONE_TARGET -> STAGE_ONE_TARGET
        TOTAL_TARGET -> TOTAL_TARGET
        else -> null
    }

    fun progressFraction(verifiedCount: Int): Float =
        (verifiedCount.toFloat() / TOTAL_TARGET.toFloat()).coerceIn(0f, 1f)
}

object SpeakingAlonePolicy {
    const val COOLDOWN_MS: Long = 5L * 60L * 1000L // max 1 confirmation prompt per 5 minutes
    const val UNCERTAIN_LOW_SCORE: Float = 0.42f
    const val CLEAN_LEARN_MIN_SCORE: Float = 0.65f

    fun shouldLearnSilently(speakingAloneEnabled: Boolean, score: Float): Boolean {
        return speakingAloneEnabled && score >= CLEAN_LEARN_MIN_SCORE
    }

    fun shouldPromptUncertain(
        speakingAloneEnabled: Boolean,
        score: Float,
        lastPromptAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (!speakingAloneEnabled) return false
        if (score !in UNCERTAIN_LOW_SCORE..<CLEAN_LEARN_MIN_SCORE) return false
        return lastPromptAtMs <= 0L || (nowMs - lastPromptAtMs) >= COOLDOWN_MS
    }
}
