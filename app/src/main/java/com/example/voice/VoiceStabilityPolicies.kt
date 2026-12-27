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

enum class AutoEnrollmentRejectionReason(val code: String) {
    ALREADY_COMPLETE("already_complete"),
    SPEAKING_ALONE_OFF("speaking_alone_off"),
    MODEL_MISSING("model_missing"),
    TOO_SHORT("too_short"),
    TOO_LONG("too_long"),
    TOO_QUIET("too_quiet"),
    NO_CLEAR_SPEECH("no_clear_speech"),
    MULTI_SPEAKER_NOISE("multi_speaker_noise"),
    OTHER_VOICE("other_voice"),
    EMBEDDING_ERROR("embedding_error")
}

data class AutoEnrollmentMetrics(
    val source: String = "",
    val durationMs: Long = 0L,
    val activeSpeechMs: Long = 0L,
    val peakRms: Float = 0f,
    val meanActiveRms: Float = 0f,
    val similarityScore: Float? = null,
    val errorDetail: String? = null
) {
    fun toDiagnosticDetail(reason: AutoEnrollmentRejectionReason, currentCount: Int): String {
        val parts = mutableListOf<String>()
        if (source.isNotBlank()) parts += "src=$source"
        parts += "progress=$currentCount/${EnrollmentStagePolicy.TOTAL_TARGET}"
        parts += "reason=${reason.code}"
        if (durationMs > 0L) parts += "durMs=$durationMs"
        if (activeSpeechMs > 0L) parts += "activeMs=$activeSpeechMs"
        if (peakRms > 0f) parts += String.format(Locale.US, "peak=%.4f", peakRms)
        if (meanActiveRms > 0f) parts += String.format(Locale.US, "mean=%.4f", meanActiveRms)
        if (similarityScore != null) parts += String.format(Locale.US, "sim=%.3f", similarityScore)
        if (!errorDetail.isNullOrBlank()) parts += "err=${errorDetail.take(120)}"
        return parts.joinToString(", ")
    }
}

sealed class AutoEnrollmentEvalOutcome {
    data class Accepted(
        val embedding: FloatArray,
        val metrics: AutoEnrollmentMetrics
    ) : AutoEnrollmentEvalOutcome()

    /**
     * Clear speech was captured, yet similarity fell short of auto-acceptance (e.g., possible
     * other voice or uncertain match). Hold for a single user tick confirmation ("Was this only
     * you speaking?") above the progress bar instead of silently dropping it.
     */
    data class NeedsConfirmation(
        val embedding: FloatArray,
        val reason: AutoEnrollmentRejectionReason,
        val metrics: AutoEnrollmentMetrics
    ) : AutoEnrollmentEvalOutcome()

    data class Rejected(
        val reason: AutoEnrollmentRejectionReason,
        val metrics: AutoEnrollmentMetrics
    ) : AutoEnrollmentEvalOutcome()
}

/**
 * Guarantees the "Was this only you speaking?" prompt appears at most once per unique utterance.
 */
class EnrollmentConfirmDeduper(
    private val maxRememberedIds: Int = 200
) {
    private val promptedIds = LinkedHashSet<String>()

    @Synchronized
    fun tryMarkPrompted(turnId: String): Boolean {
        val clean = turnId.trim()
        if (clean.isEmpty()) return false
        if (clean in promptedIds) return false
        if (promptedIds.size >= maxRememberedIds) {
            val iter = promptedIds.iterator()
            if (iter.hasNext()) {
                iter.next()
                iter.remove()
            }
        }
        promptedIds.add(clean)
        return true
    }

    @Synchronized
    fun wasPrompted(turnId: String): Boolean = turnId.trim() in promptedIds

    @Synchronized
    fun clear() {
        promptedIds.clear()
    }
}

object ConversationalEnrollmentPolicy {
    const val MIN_RAW_DURATION_MS: Long = 800L
    const val MIN_ACTIVE_SPEECH_MS: Long = 450L
    const val MIN_PEAK_RMS: Float = 0.017f
    const val MIN_MEAN_ACTIVE_RMS: Float = 0.0115f

    /**
     * Evaluates signal quality metrics before invoking ONNX embedding extraction.
     * Returns null when the utterance is clean enough to proceed, or the exact rejection reason.
     */
    fun checkQualityGate(
        durationMs: Long,
        activeSpeechMs: Long,
        peakRms: Float,
        meanActiveRms: Float,
        hasClearSpeech: Boolean
    ): AutoEnrollmentRejectionReason? {
        return when {
            durationMs < MIN_RAW_DURATION_MS -> AutoEnrollmentRejectionReason.TOO_SHORT
            peakRms < MIN_PEAK_RMS -> AutoEnrollmentRejectionReason.TOO_QUIET
            activeSpeechMs < MIN_ACTIVE_SPEECH_MS -> AutoEnrollmentRejectionReason.TOO_SHORT
            !hasClearSpeech || meanActiveRms < MIN_MEAN_ACTIVE_RMS -> AutoEnrollmentRejectionReason.NO_CLEAR_SPEECH
            else -> null
        }
    }
}

/**
 * Voice Enrollment Sentence Length setting (v2.33):
 * - [LARGE_ONLY] (default): 3s–10s clear speech; auto-accepts matching sentences.
 * - [BOTH]: > 2s (2s–10s); sentences < 3s trigger a mandatory Yes/No confirmation tick.
 * - [SHORT_ONLY]: 1.5s–2.5s; every sentence triggers a mandatory Yes/No confirmation tick.
 * Changing this setting NEVER modifies or resets prior X/20 enrollment progress.
 */
enum class EnrollmentSentenceLengthMode(
    val id: String,
    val minSpeechMs: Long,
    val maxSpeechMs: Long,
    val usesShortSentences: Boolean
) {
    LARGE_ONLY(id = "large_only", minSpeechMs = 3000L, maxSpeechMs = 10000L, usesShortSentences = false),
    BOTH(id = "both", minSpeechMs = 2000L, maxSpeechMs = 10000L, usesShortSentences = true),
    SHORT_ONLY(id = "short_only", minSpeechMs = 1500L, maxSpeechMs = 2500L, usesShortSentences = true);

    val targetBarMs: Float
        get() = when (this) {
            LARGE_ONLY -> 3000f
            BOTH -> 3000f
            SHORT_ONLY -> 2000f
        }

    fun validateDurationMs(activeSpeechMs: Long): AutoEnrollmentRejectionReason? = when {
        this == SHORT_ONLY && activeSpeechMs > maxSpeechMs -> AutoEnrollmentRejectionReason.TOO_LONG
        activeSpeechMs < minSpeechMs -> AutoEnrollmentRejectionReason.TOO_SHORT
        else -> null
    }

    fun requiresConfirmationTick(activeSpeechMs: Long): Boolean = when (this) {
        LARGE_ONLY -> false
        BOTH -> activeSpeechMs < LARGE_ONLY.minSpeechMs
        SHORT_ONLY -> true
    }

    companion object {
        val DEFAULT: EnrollmentSentenceLengthMode = LARGE_ONLY

        fun fromId(raw: String?): EnrollmentSentenceLengthMode =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * Voice enrollment policy (v2.36 — optional 2 sentences):
 * - The two enrollment sentences are optional and skippable.
 * - If skipped, existing voiceprint is kept; if none exists, the app creates it from the
 *   first available speech sample during conversation without blocking Start / Continue.
 */
object MandatoryEnrollmentPolicy {
    const val INITIAL_REQUIRED_SENTENCES: Int = 2
    const val MIN_INITIAL_SENTENCE_MS: Long = 3000L
    const val INITIAL_BAR_START: Int = 2
    const val MIN_INITIAL_PEAK_RMS: Float = ConversationalEnrollmentPolicy.MIN_PEAK_RMS

    fun canStartConversation(
        hasInitialVoiceprint: Boolean,
        sentencesSkipped: Boolean = true
    ): Boolean = hasInitialVoiceprint || sentencesSkipped

    fun initialSentenceRejection(
        activeSpeechMs: Long,
        peakRms: Float,
        hasClearSpeech: Boolean,
        mode: EnrollmentSentenceLengthMode = EnrollmentSentenceLengthMode.DEFAULT
    ): AutoEnrollmentRejectionReason? = when {
        peakRms < MIN_INITIAL_PEAK_RMS -> AutoEnrollmentRejectionReason.TOO_QUIET
        !hasClearSpeech -> AutoEnrollmentRejectionReason.NO_CLEAR_SPEECH
        else -> mode.validateDurationMs(activeSpeechMs)
    }

    fun initialBarCount(hasInitialVoiceprint: Boolean, storedProgress: Int): Int {
        if (!hasInitialVoiceprint) return 0
        return storedProgress.coerceIn(INITIAL_BAR_START, EnrollmentStagePolicy.TOTAL_TARGET)
    }
}
