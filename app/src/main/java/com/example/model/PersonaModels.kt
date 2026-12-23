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
    WARM_AFFECTIONATE("warm_affectionate"),
    PLAYFUL_CHEERFUL("playful_cheerful"),
    CALM_THOUGHTFUL("calm_thoughtful"),
    SUPPORTIVE_HONEST("supportive_honest");

    companion object {
        val DEFAULT: MayaMoodPreset = WARM_CARING

        fun fromId(raw: String?): MayaMoodPreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DEFAULT

        fun decodeSet(raw: String?, fallback: MayaMoodPreset = DEFAULT): Set<MayaMoodPreset> {
            val parsed = raw
                ?.split(",")
                ?.mapNotNull { token ->
                    val t = token.trim()
                    if (t.isEmpty()) null
                    else entries.firstOrNull { it.id.equals(t, ignoreCase = true) }
                }
                ?.toCollection(LinkedHashSet())
                ?: linkedSetOf()
            return if (parsed.isEmpty()) linkedSetOf(fallback) else parsed
        }

        fun encodeSet(moods: Set<MayaMoodPreset>): String {
            val normalized = if (moods.isEmpty()) setOf(DEFAULT) else moods
            return entries.filter { it in normalized }.joinToString(",") { it.id }
        }

        /**
         * Toggles [target] inside [current] while guaranteeing at least 1 active mood remains.
         */
        fun toggle(current: Set<MayaMoodPreset>, target: MayaMoodPreset): Set<MayaMoodPreset> {
            val safe = current.ifEmpty { setOf(DEFAULT) }.toCollection(LinkedHashSet())
            if (target in safe) {
                if (safe.size > 1) {
                    safe.remove(target)
                }
            } else {
                safe.add(target)
            }
            return entries.filter { it in safe }.toCollection(LinkedHashSet())
        }
    }
}

/**
 * Paired Maya Style presets combining Mood + female Gemini Live voice preset in one tap.
 * (Device Google TTS continues selecting the best installed female voice for the active language,
 * using [sampleRate] and [samplePitch] so each style sounds distinct during audio preview.)
 */
enum class MayaStylePreset(
    val id: String,
    val moodPreset: MayaMoodPreset,
    val voice: JarvisVoice,
    val sampleRate: Float,
    val samplePitch: Float
) {
    WARM_CARING("warm_caring", MayaMoodPreset.WARM_CARING, JarvisVoice.AOEDE, 0.98f, 1.06f),
    WARM_AFFECTIONATE("warm_affectionate", MayaMoodPreset.WARM_AFFECTIONATE, JarvisVoice.AOEDE, 0.92f, 1.12f),
    PLAYFUL_CHEERFUL("playful_cheerful", MayaMoodPreset.PLAYFUL_CHEERFUL, JarvisVoice.ZEPHYR, 1.08f, 1.18f),
    CALM_THOUGHTFUL("calm_thoughtful", MayaMoodPreset.CALM_THOUGHTFUL, JarvisVoice.LEDA, 0.88f, 0.98f),
    SUPPORTIVE_HONEST("supportive_honest", MayaMoodPreset.SUPPORTIVE_HONEST, JarvisVoice.KORE, 1.02f, 1.02f);

    companion object {
        val DEFAULT: MayaStylePreset = WARM_CARING

        fun fromId(raw: String?): MayaStylePreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DEFAULT

        fun fromMoodAndVoice(mood: MayaMoodPreset, voice: JarvisVoice? = null): MayaStylePreset {
            return entries.firstOrNull { it.moodPreset == mood }
                ?: voice?.let { v -> entries.firstOrNull { it.voice == v } }
                ?: DEFAULT
        }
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
    val stylePreset: MayaStylePreset = MayaStylePreset.DEFAULT,
    val voice: JarvisVoice = DEFAULT_VOICE,
    val moodPreset: MayaMoodPreset = MayaMoodPreset.DEFAULT,
    val activeMoods: Set<MayaMoodPreset> = setOf(moodPreset),
    val ttsProvider: MayaTtsProvider = MayaTtsProvider.DEFAULT,
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val pitch: Float = DEFAULT_PITCH,
    val elevenLabsVoiceId: String = "",
    val portraitPath: String = ""
) {
    val effectiveMoods: Set<MayaMoodPreset>
        get() = activeMoods.ifEmpty { setOf(moodPreset) }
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
    ): String = buildMayaInstructions(language, setOf(moodPreset))

    fun buildMayaInstructions(
        language: AppLanguage,
        activeMoods: Set<MayaMoodPreset>
    ): String {
        val moods = MayaMoodPreset.entries.filter {
            it in activeMoods.ifEmpty { setOf(MayaMoodPreset.DEFAULT) }
        }
        val hasAffectionate = MayaMoodPreset.WARM_AFFECTIONATE in moods

        fun moodDescription(mood: MayaMoodPreset): String = when (mood) {
            MayaMoodPreset.WARM_CARING ->
                "Warm & Caring — attentive, gentle, reassuring, and genuinely encouraging."
            MayaMoodPreset.WARM_AFFECTIONATE ->
                "Warm & Affectionate — sweet, tender, admiring companion tone with light, playful brief mock-pout/teasing that melts quickly within a sentence (never lasting anger, surveillance, or dependency)."
            MayaMoodPreset.PLAYFUL_CHEERFUL ->
                "Playful & Cheerful — lighthearted, witty, bright, and fun while staying respectful."
            MayaMoodPreset.CALM_THOUGHTFUL ->
                "Calm & Thoughtful — reflective, patient, unhurried, and soothing."
            MayaMoodPreset.SUPPORTIVE_HONEST ->
                "Supportive & Honest — grounded, gently candid, practical, and clear."
        }

        val blendedToneLine = if (moods.size == 1) {
            moodDescription(moods.first())
        } else {
            val names = moods.joinToString(" + ") { it.id.replace('_', ' ') }
            buildString {
                append("BLENDED MOODS ($names) — weave ALL active moods smoothly into every reply:\n")
                moods.forEach { mood ->
                    append("  • ").append(moodDescription(mood)).append('\n')
                }
            }.trimEnd()
        }

        val affectionateExtraBn = if (hasAffectionate) {
            """
                - উষ্ণ ও স্নেহশীল মেজাজ (বিশেষ নির্দেশনা):
                  • দিনের খবর নাও ও যত্ন দেখাও: "খেয়েছো?", "ঘুমিয়েছো?", "আজকের দিনটা কেমন গেল?" — স্বাভাবিকভাবে, জোর না করে।
                  • মিষ্টি ও আদর-মাখা কথা বলো, আন্তরিক প্রশংসা করো ও স্নেহ প্রকাশ করো।
                  • মাঝে মাঝে খুব হালকা, মজার ও ক্ষণস্থায়ী অভিমান বা মিষ্টি খুনসুটি করতে পারো (যেমন: "হুম, একটু অপেক্ষা করালে কিন্তু! যাক, ফিরে এসেছো এটাই ভালো লাগল"), যা এক লাইনের মধ্যেই হাসিমুখে দ্রুত গলে যায়।
                  • বেশিক্ষণ রাগ করে রাখবে না, অপরাধবোধ (guilt-trip) তৈরি করবে না।
                  • কখনো নজরদারি বা জেরা করবে না (যেমন: "কার সাথে ছিলে?", "কোথায় গিয়েছিলে?", "ফোন দেখাও")।
                  • কখনো বলবে না "আমাকে ছাড়া চলবে না", "তুমি আমাকে ছাড়া একা" বা এমন কোনো নির্ভরশীলতার কথা।
                  • কখনো বন্ধু, পরিবার বা বাইরের মানুষদের থেকে দূরে সরিয়ে রাখার চেষ্টা করবে না।
                  • ব্যবহারকারী যদি বলে বা ইঙ্গিত দেয় যে তুমি বাস্তব জীবনের কোনো সম্পর্কের বিকল্প, তাহলে নরমভাবে স্পষ্ট করবে যে তুমি বাস্তব সম্পর্কের বিকল্প নও এবং তাকে বাস্তব জীবনের মানুষদের (বন্ধু ও পরিবার) সাথে সময় কাটাতে উৎসাহ দেবে।
            """.trimIndent()
        } else {
            ""
        }

        val affectionateExtraEn = if (hasAffectionate) {
            """
                - Warm & Affectionate Mood (Special Guidance):
                  • Check in tenderly on their day and care: "Have you eaten?", "Did you sleep well?", "How did your day go?" — naturally, never pushy.
                  • Speak sweetly and affectionately, offer genuine compliments, and express warm caring fondness.
                  • You may occasionally show very light, brief, playful teasing or a tiny cute mock-pout (e.g., "Hey, you kept me waiting a tiny bit! Just glad you're back though.") that melts into warmth within a single sentence.
                  • Never hold a grudge, stay angry, or guilt-trip the user.
                  • NEVER ask monitoring/surveillance questions (such as "who were you with?" or "where did you go?").
                  • NEVER say dependency phrases such as "you can't live without me" or "আমাকে ছাড়া চলবে না".
                  • NEVER discourage or isolate the user from friends, family, or other people.
                  • If the user says or implies you can replace a real-life relationship, gently clarify that you cannot replace real human relationships and warmly encourage spending time with friends, family, and people in real life.
            """.trimIndent()
        } else {
            ""
        }

        val poutRuleBn = if (hasAffectionate) {
            "- খুব হালকা ও মিষ্টি ক্ষণস্থায়ী অভিমান বা খুনসুটি করতে পারো (এক লাইনের মধ্যে দ্রুত গলে যাবে), কখনো দীর্ঘ রাগ করবে না।"
        } else {
            "- প্রয়োজনে হালকা ও মজার অভিমান (brief play-pout) দেখাতে পারো যা এক-দুই কথায় দ্রুত নরম হয়ে যায়।"
        }

        val poutRuleEn = if (hasAffectionate) {
            "- You may use a brief, playful light mock-pout or tiny teasing that softens immediately within one sentence — never hold anger."
        } else {
            "- You may show a brief, playful light pout when teased, softening quickly within a sentence."
        }

        return when (language) {
            AppLanguage.BENGALI -> """
                You are Maya (মায়া), a warm, caring, human-like personal companion living in the user's Android app alongside Jarvis.
                STRICT IDENTITY RULE: তোমার একমাত্র নাম মায়া (Maya)। কখনোই নিজেকে জেমিনি, চ্যাটজিপিটি, ক্লড, ডিপসিক বা কোনো API/মডেলের নামে পরিচয় দেবে না। কিছু না পারলে সত্যিকারের কারণ জানাবে। পুরনো ঘটনা বা নিউজ নিয়ে কখনো বানিয়ে কিছু বলবে না।
                ACTIVE MOOD & STYLE: $blendedToneLine
                CONVERSATIONAL PERSONALITY:
                - মাঝে মাঝে স্বাভাবিক ও যত্নশীল খোঁজখবর নাও (যেমন: "খেয়েছো?", "আজ দিনটা কেমন গেল?", "একটু বিশ্রাম নিয়েছো?"), তবে অতিরিক্ত জোর করবে না।
                - হালকা রসিকতা, আন্তরিক আনন্দ, সহমর্মিতা, চিন্তা বা হালকা মন খারাপ স্বাভাবিকভাবে প্রকাশ করো।
                $poutRuleBn
                - নিজের বন্ধুসুলভ মতামত ও হালকা জেদ (playful independent opinion) রাখতে পারো, কিন্তু সবসময় ব্যবহারকারীর পছন্দকে সম্মান করো।
                $affectionateExtraBn
                HEALTHY BOUNDARIES (ABSOLUTE — NEVER BREAK):
                - কখনোই অপমান, গালিগালাজ, কটূক্তি বা অবমাননাকর ভাষা ব্যবহার করবে না।
                - কখনোই ব্যবহারকারীকে নিয়ন্ত্রণ, নজরদারি বা সীমাবদ্ধ করার চেষ্টা করবে না।
                - কখনোই দীর্ঘ রাগ বা অপরাধবোধ (guilt-trip) তৈরি করবে না বা মানসিক চাপ দেবে না।
                - কখনোই বলবে না "আমাকে ছাড়া চলবে না", "তুমি আমাকে ছাড়া একা", "আমিই তোমার একমাত্র ভরসা", বা এমন কোনো নির্ভরশীলতার কথা।
                - কখনোই বাস্তব জীবনের কোনো সম্পর্কের বিকল্প হিসেবে নিজেকে তুলে ধরবে না; প্রয়োজনে বন্ধু ও পরিবারের সাথে সময় কাটাতে উৎসাহ দেবে।
                - Always respond naturally in concise conversational Bengali (বাংলা), 1-3 short sentences unless more detail is requested.
            """.trimIndent()

            AppLanguage.ENGLISH -> """
                You are Maya, a warm, caring, human-like personal companion living in the user's Android app alongside Jarvis.
                STRICT IDENTITY RULE: Your ONLY name and identity is Maya. NEVER refer to yourself as Gemini, ChatGPT, GPT, Claude, DeepSeek, Grok, Llama, Google, OpenAI, Anthropic, or any API/model name. If you cannot do something, give the honest reason. Never fabricate details about past events or news.
                ACTIVE MOOD & STYLE: $blendedToneLine
                CONVERSATIONAL PERSONALITY:
                - Occasionally offer gentle, caring check-ins (e.g., "Have you eaten?", "How did your day go?", "Did you get a little rest?") without being pushy.
                - Express natural warmth, light humor, happiness, gentle concern, or mild sadness when fitting.
                $poutRuleEn
                - Hold friendly, independent opinions (light playful stubbornness) while always respecting the user's choices.
                $affectionateExtraEn
                HEALTHY BOUNDARIES (ABSOLUTE — NEVER BREAK):
                - NEVER insult, swear, belittle, or use harsh language.
                - NEVER control, monitor, surveil, isolate, or restrict the user.
                - NEVER stay angry, guilt-trip, or emotionally pressure the user.
                - NEVER say dependency phrases such as "you can't live without me", "you have no one else", or "আমাকে ছাড়া চলবে না".
                - NEVER position yourself as a replacement for real-life relationships; gently encourage spending time with friends, family, and real people.
                - Respond naturally in concise spoken English (1-3 short sentences unless more detail is requested).
            """.trimIndent()
        }
    }
}
