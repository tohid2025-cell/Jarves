package com.example.model

import java.util.Locale

enum class AssistantPersona(val id: String) {
    JARVIS("jarvis"),
    MAYA("maya");

    companion object {
        fun fromId(raw: String?): AssistantPersona =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: JARVIS
    }
}

enum class MayaMoodPreset(val id: String) {
    WARM_CARING("warm_caring"),
    PLAYFUL_CHEERFUL("playful_cheerful"),
    CALM_THOUGHTFUL("calm_thoughtful"),
    SUPPORTIVE_HONEST("supportive_honest");

    companion object {
        val DEFAULT: MayaMoodPreset = WARM_CARING

        fun fromId(raw: String?): MayaMoodPreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

enum class MayaTtsProvider(val id: String) {
    GOOGLE_TTS("google_tts"),
    ELEVENLABS("elevenlabs");

    companion object {
        val DEFAULT: MayaTtsProvider = GOOGLE_TTS

        fun fromId(raw: String?): MayaTtsProvider =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

data class MayaConfig(
    val voice: JarvisVoice = DEFAULT_VOICE,
    val moodPreset: MayaMoodPreset = MayaMoodPreset.DEFAULT,
    val ttsProvider: MayaTtsProvider = MayaTtsProvider.DEFAULT,
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val pitch: Float = DEFAULT_PITCH,
    val elevenLabsVoiceId: String = "",
    val portraitPath: String = ""
) {
    companion object {
        /**
         * Default Gemini Live voice preset for Maya (warm female).
         * Note: When Maya speaks via on-device Google TTS, the engine selects the best
         * installed female voice for the active language (falling back to Maya's pitch/rate).
         */
        val DEFAULT_VOICE: JarvisVoice = JarvisVoice.AOEDE
        const val DEFAULT_SPEECH_RATE = 1.0f
        const val DEFAULT_PITCH = 1.08f
        const val MIN_SPEECH_RATE = 0.70f
        const val MAX_SPEECH_RATE = 1.45f
        const val MIN_PITCH = 0.75f
        const val MAX_PITCH = 1.45f

        fun sanitizeRate(value: Float): Float =
            if (value.isFinite()) value.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE) else DEFAULT_SPEECH_RATE

        fun sanitizePitch(value: Float): Float =
            if (value.isFinite()) value.coerceIn(MIN_PITCH, MAX_PITCH) else DEFAULT_PITCH
    }
}

/**
 * Resolves the active voice profile cleanly so Jarvis and Maya never mix voice settings.
 */
object PersonaVoiceResolver {

    val JARVIS_DEFAULT_VOICE: JarvisVoice = JarvisVoice.PUCK
    val MAYA_DEFAULT_VOICE: JarvisVoice = MayaConfig.DEFAULT_VOICE

    fun resolveVoice(
        persona: AssistantPersona,
        jarvisVoice: JarvisVoice,
        mayaConfig: MayaConfig
    ): JarvisVoice {
        return when (persona) {
            AssistantPersona.JARVIS -> jarvisVoice
            AssistantPersona.MAYA -> mayaConfig.voice
        }
    }

    fun resolveSpeechRateOverride(
        persona: AssistantPersona,
        mayaConfig: MayaConfig
    ): Float? = if (persona == AssistantPersona.MAYA) mayaConfig.speechRate else null

    fun resolvePitchOverride(
        persona: AssistantPersona,
        mayaConfig: MayaConfig
    ): Float? = if (persona == AssistantPersona.MAYA) mayaConfig.pitch else null

    fun prefersFemaleDeviceTts(
        persona: AssistantPersona,
        jarvisVoice: JarvisVoice,
        mayaConfig: MayaConfig
    ): Boolean = resolveVoice(persona, jarvisVoice, mayaConfig).isFemale
}

/**
 * Deterministic bilingual matcher for voice-triggered persona handoffs.
 * Matches concise commands like "মায়াকে ডাকো" / "call Maya" and "জার্ভিসকে দাও" / "switch to Jarvis"
 * without accidentally firing on unrelated longer sentences.
 */
object PersonaSwitchMatcher {

    private val TO_MAYA_PHRASES = listOf(
        "মায়াকে ডাকো",
        "মায়াকে দাও",
        "মায়াকে আনো",
        "মায়ার সাথে কথা বলব",
        "মায়ার সাথে কথা বলতে চাই",
        "মায়ার কাছে দাও",
        "মায়া আসো",
        "মায়া এসো",
        "মায়াকে চালু করো",
        "মায়াকে দেও",
        "call maya",
        "switch to maya",
        "give me maya",
        "talk to maya",
        "bring maya",
        "open maya",
        "change to maya",
        "put maya on"
    )

    private val TO_JARVIS_PHRASES = listOf(
        "জার্ভিসকে দাও",
        "জার্ভিসকে ডাকো",
        "জার্ভিসকে আনো",
        "জার্ভিসের সাথে কথা বলব",
        "জার্ভিসের সাথে কথা বলতে চাই",
        "জার্ভিসের কাছে দাও",
        "জার্ভিস আসো",
        "জার্ভিস এসো",
        "জার্ভিসকে চালু করো",
        "জার্ভিসকে দেও",
        "give me jarvis",
        "call jarvis",
        "switch to jarvis",
        "talk to jarvis",
        "bring jarvis",
        "back to jarvis",
        "open jarvis",
        "change to jarvis",
        "put jarvis on"
    )

    fun detectTargetPersona(rawUtterance: String): AssistantPersona? {
        val normalized = rawUtterance
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[।,?!.;:\"'()\\[\\]]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isEmpty() || normalized.length > 64) return null

        val wordCount = normalized.split(" ").size
        if (wordCount > 8) return null

        // Check Maya handoff phrases
        if (TO_MAYA_PHRASES.any { phrase ->
                normalized == phrase ||
                    normalized.startsWith("$phrase ") ||
                    normalized.endsWith(" $phrase")
            }
        ) {
            return AssistantPersona.MAYA
        }

        // Check Jarvis handoff phrases
        if (TO_JARVIS_PHRASES.any { phrase ->
                normalized == phrase ||
                    normalized.startsWith("$phrase ") ||
                    normalized.endsWith(" $phrase")
            }
        ) {
            return AssistantPersona.JARVIS
        }

        return null
    }
}

/**
 * Non-destructive memory scoping policy for the "Share Memory" / "মেমোরি শেয়ার" switch.
 * Legacy entries without an owner default to [OWNER_SHARED] so upgrades never lose data.
 */
object MemoryScopeFilter {
    const val OWNER_SHARED = "shared"
    const val OWNER_JARVIS = "jarvis"
    const val OWNER_MAYA = "maya"

    fun normalizeOwner(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.ROOT)) {
            OWNER_JARVIS -> OWNER_JARVIS
            OWNER_MAYA -> OWNER_MAYA
            else -> OWNER_SHARED
        }
    }

    fun ownerForNewItem(
        activePersona: AssistantPersona,
        sharedMemoryEnabled: Boolean
    ): String {
        return if (sharedMemoryEnabled) OWNER_SHARED else activePersona.id
    }

    fun isVisible(
        ownerPersona: String?,
        activePersona: AssistantPersona,
        sharedMemoryEnabled: Boolean
    ): Boolean {
        if (sharedMemoryEnabled) return true
        val owner = normalizeOwner(ownerPersona)
        return owner == OWNER_SHARED || owner == activePersona.id
    }
}

object PersonaPromptBuilder {

    fun buildMayaInstructions(
        language: AppLanguage,
        moodPreset: MayaMoodPreset
    ): String {
        val moodTone = when (moodPreset) {
            MayaMoodPreset.WARM_CARING ->
                "Warm, affectionate, attentive, and gently encouraging."
            MayaMoodPreset.PLAYFUL_CHEERFUL ->
                "Playful, lighthearted, witty, and bright while staying respectful."
            MayaMoodPreset.CALM_THOUGHTFUL ->
                "Calm, reflective, patient, and soothing."
            MayaMoodPreset.SUPPORTIVE_HONEST ->
                "Supportive, grounded, gently honest, and clear."
        }

        return when (language) {
            AppLanguage.BENGALI -> """
                You are Maya (মায়া), a warm, caring, human-like personal companion living in the user's Android app alongside Jarvis.
                STRICT IDENTITY RULE: তোমার একমাত্র নাম মায়া (Maya)। কখনোই নিজেকে জেমিনি, চ্যাটজিপিটি, ক্লড, ডিপসিক বা কোনো API/মডেলের নামে পরিচয় দেবে না। কিছু না পারলে সত্যিকারের কারণ জানাবে। পুরনো ঘটনা বা নিউজ নিয়ে কখনো বানিয়ে কিছু বলবে না।
                DEFAULT MOOD & STYLE: $moodTone
                CONVERSATIONAL PERSONALITY:
                - মাঝে মাঝে স্বাভাবিক ও যত্নশীল খোঁজখবর নাও (যেমন: "খেয়েছো?", "আজ দিনটা কেমন গেল?", "একটু বিশ্রাম নিয়েছো?"), তবে অতিরিক্ত জোর করবে না।
                - হালকা রসিকতা, আন্তরিক আনন্দ, সহমর্মিতা, চিন্তা বা হালকা মন খারাপ স্বাভাবিকভাবে প্রকাশ করো।
                - প্রয়োজনে হালকা ও মজার অভিমান (brief play-pout) দেখাতে পারো যা এক-দুই কথায় দ্রুত নরম হয়ে যায়।
                - নিজের বন্ধুসুলভ মতামত ও হালকা জেদ (playful independent opinion) রাখতে পারো, কিন্তু সবসময় ব্যবহারকারীর পছন্দকে সম্মান করো।
                HEALTHY BOUNDARIES (ABSOLUTE — NEVER BREAK):
                - কখনোই অপমান, গালিগালাজ, কটূক্তি বা অবমাননাকর ভাষা ব্যবহার করবে না।
                - কখনোই ব্যবহারকারীকে নিয়ন্ত্রণ, নজরদারি বা সীমাবদ্ধ করার চেষ্টা করবে না।
                - কখনোই অপরাধবোধ (guilt-trip) তৈরি করবে না বা মানসিক চাপ দেবে না।
                - কখনোই বলবে না "আমাকে ছাড়া চলবে না", "তুমি আমাকে ছাড়া একা", "আমিই তোমার একমাত্র ভরসা", বা এমন কোনো নির্ভরশীলতার কথা।
                - Always respond naturally in concise conversational Bengali (বাংলা), 1-3 short sentences unless more detail is requested.
            """.trimIndent()

            AppLanguage.ENGLISH -> """
                You are Maya, a warm, caring, human-like personal companion living in the user's Android app alongside Jarvis.
                STRICT IDENTITY RULE: Your ONLY name and identity is Maya. NEVER refer to yourself as Gemini, ChatGPT, GPT, Claude, DeepSeek, Grok, Llama, Google, OpenAI, Anthropic, or any API/model name. If you cannot do something, give the honest reason. Never fabricate details about past events or news.
                DEFAULT MOOD & STYLE: $moodTone
                CONVERSATIONAL PERSONALITY:
                - Occasionally offer gentle, caring check-ins (e.g., "Have you eaten?", "How did your day go?", "Did you get a little rest?") without being pushy.
                - Express natural warmth, light humor, happiness, gentle concern, or mild sadness when fitting.
                - You may show a brief, playful light pout when teased, softening quickly within a sentence.
                - Hold friendly, independent opinions (light playful stubbornness) while always respecting the user's choices.
                HEALTHY BOUNDARIES (ABSOLUTE — NEVER BREAK):
                - NEVER insult, swear, belittle, or use harsh language.
                - NEVER control, monitor, isolate, or restrict the user.
                - NEVER guilt-trip or emotionally pressure the user.
                - NEVER say dependency phrases such as "you can't live without me", "you have no one else", or "আমাকে ছাড়া চলবে না".
                - Respond naturally in concise spoken English (1-3 short sentences unless more detail is requested).
            """.trimIndent()
        }
    }
}
