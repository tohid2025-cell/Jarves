package com.example.voice

import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin policy for v2.62 live silence mode ("চুপ থাকো" / "মায়া, আসো কথা বলো")
 * and farewell mic-off ("আল্লাহ হাফেজ").
 *
 * Guarantees:
 * - Zero transcript text is ever logged — only event stage codes (`SILENCE_ON`, `SILENCE_OFF`, `FAREWELL_MIC_OFF`).
 * - While silenced, the live session and mic stay active, while all assistant audio/text outputs are suppressed.
 * - Only an explicit resume phrase ("মায়া, আসো কথা বলো" or equivalent) exits silence mode.
 * - On farewell, mic ownership is released and automatic wake/restart is blocked until user taps Start/Live explicitly.
 */
object LiveSilenceAndFarewellPolicy {
    const val STAGE_SILENCE_ON = "SILENCE_ON"
    const val STAGE_SILENCE_OFF = "SILENCE_OFF"
    const val STAGE_FAREWELL_MIC_OFF = "FAREWELL_MIC_OFF"
    const val STAGE_WAKE_WORD_HEARD = "WAKE_WORD_HEARD"
    const val STAGE_WAKE_LISTENER_ON = "WAKE_LISTENER_ON"
    const val STAGE_WAKE_LISTENER_OFF = "WAKE_LISTENER_OFF"

    val DEFAULT_WAKE_WORDS: List<String> = listOf(
        "হেই মায়া",
        "মায়া",
        "হেই জারভিস",
        "জারভিস",
        "Hey Maya",
        "Maya",
        "Hey Jarvis",
        "Jarvis"
    )

    data class WakeMatchResult(
        val matchedWord: String,
        val trailingText: String
    )

    enum class ControlCommand {
        SILENCE_ON,
        SILENCE_OFF,
        FAREWELL_MIC_OFF
    }

    /**
     * Pure state machine separating live session lifecycle from speaking/listening/silence states.
     */
    data class LiveSessionControlState(
        val sessionActive: Boolean = false,
        val micActive: Boolean = false,
        val isSilenced: Boolean = false,
        val isSpeaking: Boolean = false,
        val manualRestartRequired: Boolean = false
    ) {
        fun onSessionStarted(): LiveSessionControlState = LiveSessionControlState(
            sessionActive = true,
            micActive = true,
            isSilenced = false,
            isSpeaking = false,
            manualRestartRequired = false
        )

        fun onSilenceOn(): LiveSessionControlState = if (!sessionActive) {
            this
        } else {
            copy(isSilenced = true, isSpeaking = false)
        }

        fun onSilenceOff(): LiveSessionControlState = if (!sessionActive) {
            this
        } else {
            copy(isSilenced = false)
        }

        fun onSpeakingChanged(speaking: Boolean): LiveSessionControlState {
            if (!sessionActive || isSilenced) {
                return copy(isSpeaking = false)
            }
            return copy(isSpeaking = speaking)
        }

        fun onFarewellMicOff(): LiveSessionControlState = LiveSessionControlState(
            sessionActive = false,
            micActive = false,
            isSilenced = false,
            isSpeaking = false,
            manualRestartRequired = true
        )

        fun shouldEmitAssistantOutput(): Boolean = sessionActive && !isSilenced

        fun shouldListenForUserSpeech(): Boolean = sessionActive && micActive && !manualRestartRequired

        fun toLiveStatusKind(): LiveStatusKind = when {
            !sessionActive -> LiveStatusKind.OFF
            isSilenced -> LiveStatusKind.SILENT
            isSpeaking -> LiveStatusKind.SPEAKING
            else -> LiveStatusKind.LISTENING
        }
    }

    private val PUNCT_REGEX = Regex("[।,!?.;:\"'’“”()\\[\\]{}_/\\\\\\-]+")
    private val SPACE_REGEX = Regex("\\s+")

    private val SILENCE_ON_PHRASES = listOf(
        // Bengali
        "চুপ থাকো", "চুপ থাক", "চুপ করো", "চুপ কর", "চুপ হও", "চুপ হয়ে যাও", "চুপ যাও",
        "একদম চুপ", "এখন চুপ", "একটু চুপ থাকো", "একটু চুপ কর", "একটু চুপ করো",
        "কথা বন্ধ করো", "কথা বন্ধ কর", "কথা বলো না", "কথা বলবে না", "কথা বলবেন না",
        "শান্ত থাকো", "নীরব থাকো", "চুপ করে থাকো", "চুপ করে থাক", "থেমে থাকো",
        // English
        "be quiet", "stay quiet", "keep quiet", "quiet please", "be silent",
        "stay silent", "go silent", "silence mode", "shut up", "stop talking",
        "stop speaking", "dont talk", "don t talk", "do not talk", "mute yourself"
    )

    private val SILENCE_ON_EXACT = setOf(
        "চুপ", "নীরব", "quiet", "silence", "silent", "shh", "shhh", "mute"
    )

    private val SILENCE_OFF_PHRASES = listOf(
        // Bengali
        "মায়া আসো কথা বলো", "মায়া এসো কথা বলো", "আসো কথা বলো", "এসো কথা বলো",
        "আবার কথা বলো", "আবার কথা বল", "মায়া কথা বলো", "মায়া কথা বল",
        "মায়া আবার কথা বলো", "মায়া আসো", "মায়া এসো", "শুনো মায়া",
        "জারভিস আসো কথা বলো", "জারভিস কথা বলো", "জারভিস আবার কথা বলো",
        "এখন কথা বলো", "চুপ ভেঙে কথা বলো", "কথা শুরু করো", "কথা বলো", "কথা বল",
        // English
        "maya come talk", "come talk", "maya lets talk", "maya let s talk",
        "lets talk", "let s talk", "talk again", "resume talking",
        "start talking", "you can talk", "speak now", "speak again",
        "maya talk", "maya speak", "unmute yourself", "come back maya",
        "jarvis come talk", "jarvis talk"
    )

    private val FAREWELL_PHRASES = listOf(
        // Bengali
        "আল্লাহ হাফেজ", "আল্লাহহাফেজ", "আল্লা হাফেজ", "আল্লাহাফেজ",
        "খোদা হাফেজ", "খোদাহাফেজ", "বিদায়", "বিদায় মায়া", "বিদায় জারভিস",
        "আসি এখন", "যাচ্ছি এখন", "আবার কথা হবে", "পরে কথা হবে",
        "বাই মায়া", "বাই জারভিস", "গুড বাই", "গুডবাই", "ঘুমাও মায়া", "ঘুমাও জারভিস",
        "টাটা মায়া", "টাটা জারভিস",
        // English
        "allah hafiz", "allah hafez", "allahhafiz", "allahhafez",
        "khoda hafiz", "khoda hafez", "goodbye", "good bye", "bye bye",
        "bye maya", "bye jarvis", "see you later", "see you soon",
        "talk later", "farewell", "good night maya", "good night jarvis"
    )

    private val FAREWELL_EXACT = setOf(
        "টাটা", "বাই", "bye", "tata", "cya", "goodbye"
    )

    fun normalize(rawText: String): String {
        if (rawText.isBlank()) return ""
        val nfc = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC)
        return nfc
            .lowercase(Locale.ROOT)
            .replace(PUNCT_REGEX, " ")
            .replace(SPACE_REGEX, " ")
            .trim()
    }

    /**
     * Classifies a user utterance for Silence ON, Silence OFF, or Farewell Mic-Off.
     * Note: Silence ON is checked before Silence OFF so phrases like "কথা বলো না" / "don't talk"
     * never accidentally trigger Silence OFF.
     */
    fun classify(rawText: String): ControlCommand? {
        val norm = normalize(rawText)
        if (norm.isEmpty()) return null

        if (isFarewellPhraseNormalized(norm)) {
            return ControlCommand.FAREWELL_MIC_OFF
        }
        if (isSilenceOnPhraseNormalized(norm)) {
            return ControlCommand.SILENCE_ON
        }
        if (isSilenceOffPhraseNormalized(norm)) {
            return ControlCommand.SILENCE_OFF
        }
        return null
    }

    fun isSilenceOnPhrase(rawText: String): Boolean =
        isSilenceOnPhraseNormalized(normalize(rawText))

    fun isSilenceOffPhrase(rawText: String): Boolean {
        val norm = normalize(rawText)
        if (norm.isEmpty() || isSilenceOnPhraseNormalized(norm)) return false
        return isSilenceOffPhraseNormalized(norm)
    }

    fun isFarewellPhrase(rawText: String): Boolean =
        isFarewellPhraseNormalized(normalize(rawText))

    private fun isSilenceOnPhraseNormalized(norm: String): Boolean {
        if (norm in SILENCE_ON_EXACT) return true
        return SILENCE_ON_PHRASES.any { norm.contains(it) }
    }

    private fun isSilenceOffPhraseNormalized(norm: String): Boolean {
        return SILENCE_OFF_PHRASES.any { norm.contains(it) }
    }

    private fun isFarewellPhraseNormalized(norm: String): Boolean {
        if (norm in FAREWELL_EXACT) return true
        return FAREWELL_PHRASES.any { norm.contains(it) }
    }

    /**
     * Applies a recognized command to a pure [LiveSessionControlState].
     * While silenced, any ordinary question keeps the state silenced with no output.
     */
    fun reduce(
        current: LiveSessionControlState,
        rawUserUtterance: String
    ): LiveSessionControlState {
        return when (classify(rawUserUtterance)) {
            ControlCommand.FAREWELL_MIC_OFF -> current.onFarewellMicOff()
            ControlCommand.SILENCE_ON -> current.onSilenceOn()
            ControlCommand.SILENCE_OFF -> current.onSilenceOff()
            null -> current
        }
    }

    fun encodeWakeWords(words: List<String>): String {
        return words
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { normalize(it) }
            .joinToString("\n")
    }

    fun decodeWakeWords(encoded: String?): List<String> {
        if (encoded.isNullOrBlank()) return DEFAULT_WAKE_WORDS
        val parsed = encoded
            .split('\n', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { normalize(it) }
        return if (parsed.isEmpty()) DEFAULT_WAKE_WORDS else parsed
    }

    /**
     * Matches any wake word from [wakeWords] (longest match first) and extracts
     * any trailing question/command (e.g., "হেই মায়া, কী করো?" -> matchedWord="হেই মায়া", trailingText="কী করো?").
     */
    fun matchWakeWord(
        rawText: String,
        wakeWords: List<String> = DEFAULT_WAKE_WORDS
    ): WakeMatchResult? {
        val cleanedRaw = rawText.trim()
        if (cleanedRaw.isEmpty()) return null
        val normInput = normalize(cleanedRaw)
        if (normInput.isEmpty()) return null
        // Never treat explicit silence-on phrases as wake triggers
        if (isSilenceOnPhraseNormalized(normInput)) return null

        val effectiveWords = wakeWords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { DEFAULT_WAKE_WORDS }
            .sortedByDescending { normalize(it).length }

        for (candidate in effectiveWords) {
            val normCandidate = normalize(candidate)
            if (normCandidate.isEmpty()) continue
            val regex = Regex("(^|\\s)${Regex.escape(normCandidate)}(?=\\s|$)")
            val match = regex.find(normInput)
            if (match != null) {
                val afterIdx = match.range.last + 1
                val trailingNorm = if (afterIdx < normInput.length) {
                    normInput.substring(afterIdx).trim()
                } else {
                    ""
                }
                // Preserve original punctuation/casing in trailing question when possible
                val rawCandidateMatch = Regex(
                    Regex.escape(candidate.trim()).replace("\\ ", "\\s+"),
                    RegexOption.IGNORE_CASE
                ).find(cleanedRaw)
                val trailingRaw = if (rawCandidateMatch != null && rawCandidateMatch.range.last + 1 < cleanedRaw.length) {
                    cleanedRaw.substring(rawCandidateMatch.range.last + 1)
                        .trimStart(' ', ',', '।', '!', ':', ';', '-', '–', '—')
                        .trim()
                } else {
                    trailingNorm
                }
                return WakeMatchResult(
                    matchedWord = candidate,
                    trailingText = trailingRaw
                )
            }
        }
        return null
    }

    fun logSilenceOn(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_SILENCE_ON,
            component = component,
            message = "SILENCE_ON sessionActive=true micActive=true"
        )
    }

    fun logSilenceOff(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_SILENCE_OFF,
            component = component,
            message = "SILENCE_OFF sessionActive=true micActive=true"
        )
    }

    fun logFarewellMicOff(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_FAREWELL_MIC_OFF,
            component = component,
            message = "FAREWELL_MIC_OFF micReleased=true manualRestart=true"
        )
    }

    /**
     * Logs ONLY the matched wake word token — never the rest of the user's sentence.
     */
    fun logWakeWordHeard(matchedWord: String, component: String) {
        val safeWord = matchedWord.trim().take(40).ifEmpty { "unknown" }
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.STT,
            stage = STAGE_WAKE_WORD_HEARD,
            component = component,
            message = "WAKE_WORD_HEARD word=$safeWord"
        )
    }

    fun logWakeListenerOn(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.STT,
            stage = STAGE_WAKE_LISTENER_ON,
            component = component,
            message = "WAKE_LISTENER_ON onDeviceOnly=true"
        )
    }

    fun logWakeListenerOff(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.STT,
            stage = STAGE_WAKE_LISTENER_OFF,
            component = component,
            message = "WAKE_LISTENER_OFF"
        )
    }
}
