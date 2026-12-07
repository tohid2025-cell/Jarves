package com.example.voice

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Bilingual Bengali + English command dictionary with phonetic skeleton transliteration
 * and Levenshtein fuzzy matching.
 *
 * Loaded dynamically from GitHub-synced `bengali_commands.json` (with built-in offline defaults)
 * so new Bengali pronunciation & spelling variants arrive automatically with repo updates.
 */
object BengaliCommandDictionary {

    enum class CommandKind {
        NONE,
        WAKE_HEY_JARVIS,
        SLEEP_BYE_JARVIS,
        CLEAR_CACHE,
        ENABLE_ONLY_MY_VOICE,
        DISABLE_ONLY_MY_VOICE
    }

    private data class DictionaryData(
        val wakePhrases: List<String>,
        val sleepPhrases: List<String>,
        val enableOnlyMyVoicePhrases: List<String>,
        val disableOnlyMyVoicePhrases: List<String>,
        val clearCachePhrases: List<String>,
        val rememberPrefixes: List<String>,
        val rememberSuffixes: List<String>,
        val commonCorrections: Map<String, String>
    )

    private val PUNCT_REGEX = Regex("[\\p{Punct}।,!?\"'`;:\\-–—\\u200C\\u200D]+")
    private val SPACE_REGEX = Regex("\\s+")

    private val JARVIS_PHONETIC_TARGETS = listOf(
        "jarvis", "jarves", "jarvish", "jorvis", "jarbis", "jarvij", "jarbij", "charvis", "carvis"
    )
    private val SERVICE_LIKE_PHONETIC_TARGETS = listOf(
        "service", "servis", "sarvis", "serbis", "sarbis"
    )
    private val WAKE_PREFIX_TARGETS = listOf(
        "hey", "hei", "he", "hi", "hai", "hello", "helo", "halo", "hjalo", "ok", "okay", "oke", "oi", "ei", "a"
    )
    private val SLEEP_PREFIX_TARGETS = listOf(
        "bye", "by", "buy", "bai", "bay", "vai", "bhai", "biday", "bidai", "goodbye", "stop", "end", "close", "thamo", "bondho"
    )

    private val DEFAULT_DATA = DictionaryData(
        wakePhrases = listOf(
            "hey jarvis", "he jarvis", "hi jarvis", "hello jarvis", "ok jarvis", "okay jarvis",
            "hey jarves", "hey jarvish", "hey service", "a jarvis", "jarvis",
            "হেই জারভিস", "হে জারভিস", "হেই জার্ভিস", "হে জার্ভিস", "হেই জরভিস",
            "হেই জার্বিস", "হেই জারভেস", "হেই জার্ভেস",
            "হেই সার্ভিস", "হে সার্ভিস", "হ্যালো সার্ভিস",
            "হেই জারভিজ", "হেই যারভিস", "হেই জার্ভিজ", "হেই চারভিস", "হেই জারবিস",
            "হ্যালো জারভিস", "হ্যালো জার্ভিস", "হ্যালো জারভেস", "হাই জারভিস", "হাই জার্ভিস",
            "এই জারভিস", "এই জার্ভিস", "ওকে জারভিস", "ওই জারভিস", "জারভিস", "জার্ভিস", "জারভেস"
        ),
        sleepPhrases = listOf(
            "bye jarvis", "by jarvis", "buy jarvis", "goodbye jarvis", "good bye jarvis",
            "ok bye jarvis", "okay bye jarvis", "bye jarves", "bye jarvish", "bye service",
            "stop jarvis", "end jarvis", "close jarvis",
            "বাই জারভিস", "বাই জার্ভিস", "বায় জারভিস", "বায় জারভিস", "ভাই জারভিস",
            "ভাই জার্ভিস", "বাই জারভেস", "বাই জার্ভেস", "বাই জরভিস", "বাই জার্বিস",
            "বাই সার্ভিস", "বায় সার্ভিস", "বায় সার্ভিস", "বাই জারভিজ", "বাই যারভিস", "বাই জারবিস",
            "বিদায় জারভিস", "বিদায় জার্ভিস", "বিদায় জারভেস", "কথা শেষ জারভিস",
            "জারভিস বন্ধ করো", "জারভিস থামো", "বন্ধ করো জারভিস", "কথা শেষ"
        ),
        enableOnlyMyVoicePhrases = listOf(
            "only respond to my voice",
            "respond only to my voice",
            "answer only my voice",
            "enable only my voice",
            "turn on only my voice",
            "শুধু আমার কথায় উত্তর দাও",
            "শুধু আমার কথায় উত্তর দাও",
            "শুধু আমার কথায় উত্তর দে",
            "শুধু আমার ভয়েসে উত্তর দাও",
            "শুধু আমার ভয়েসে কথা বলো",
            "শুধু আমার ভয়েসে সাড়া দাও",
            "শুধুমাত্র আমার কথায় উত্তর দাও",
            "শুধুমাত্র আমার ভয়েসে উত্তর দাও",
            "অনলি মাই ভয়েস চালু করো",
            "ভয়েস লক চালু করো"
        ),
        disableOnlyMyVoicePhrases = listOf(
            "respond to everyone",
            "respond to all voices",
            "answer everyone",
            "allow all voices",
            "disable only my voice",
            "turn off only my voice",
            "সবার কথায় উত্তর দাও",
            "সবার কথায় উত্তর দাও",
            "সবার ভয়েসে উত্তর দাও",
            "সবার ভয়েসে কথা বলো",
            "অনলি মাই ভয়েস বন্ধ করো",
            "ভয়েস লক বন্ধ করো"
        ),
        clearCachePhrases = listOf(
            "clear cache", "clean cache", "clear the cache", "clean the cache",
            "clear my cache", "clean my cache", "clear chat cache", "clean chat cache",
            "jarvis clear cache", "jarvis clean cache", "hey jarvis clear cache",
            "ক্যাশ ক্লিন করো", "ক্যাশ ক্লিয়ার করো", "ক্যাশ ক্লিন কর", "ক্যাশ ক্লিন করুন",
            "ক্যাশ ক্লিয়ার করুন", "ক্যাশ পরিষ্কার করো", "ক্যাশ মুছে ফেলো",
            "চ্যাট ক্যাশ ক্লিন করো", "জারভিস ক্যাশ ক্লিন করো",
            "কেশ ক্লিন করো", "ক্যাশ কিলিন করো"
        ),
        rememberPrefixes = listOf(
            "জারভিস মনে করে রাখো যে ", "জারভিস মনে করে রাখো ",
            "জারভিস মনে রাখো যে ", "জারভিস মনে রাখো ", "জারভিস মনে রেখো ",
            "জারভিস মনে রাখবে ", "জারভিস সেভ করে রাখো ", "দয়া করে মনে রাখো ",
            "মনে করে রাখো যে ", "মনে করে রাখবে যে ", "মনে করে রাখো ", "মনে করে রাখবে ",
            "মনে করে রাখবেন ", "মনে করে রাখিস ", "মনে রাখো যে ", "মনে রেখো যে ",
            "মনে রাখবে যে ", "মনে রাখবেন যে ", "মনে রাখো ", "মনে রেখো ",
            "মনে রাখ ", "মনে রেখ ",
            "মনে রাখবে ", "মনে রাখবেন ", "মনে রাখিস ",
            "এটা মনে রাখো যে ", "এটা মনে করে রাখো ", "এটা মনে রাখো ", "এটা মনে রেখো ",
            "এটা সেভ করে রাখো ", "এটা সেভ করো ", "সেভ করে রাখো যে ", "সেভ করে রাখো ",
            "সেভ করো ", "নোট করে রাখো ", "নোট করো ", "বুকমার্ক করে রাখো ",
            "বুকমার্ক করো ", "মেমোরিতে সেভ করো ", "মেমোরিতে রাখো "
        ),
        rememberSuffixes = listOf(
            "এটা মনে করে রাখো", "এটা মনে রাখো", "এটা মনে রেখো", "এটা মনে রাখবে",
            "এটা সেভ করে রাখো", "এটা সেভ করো", "মনে করে রাখো", "মনে করে রাখবে",
            "মনে করে রাখবেন", "মনে করে রাখিস", "মনে রাখো", "মনে রেখো",
            "মনে রাখ", "মনে রেখ",
            "মনে রাখবে", "মনে রাখবেন", "মনে রাখিস", "সেভ করে রাখো",
            "নোট করে রাখো", "বুকমার্ক করে রাখো", "মেমোরিতে রাখো"
        ),
        commonCorrections = linkedMapOf(
            "জরভিস" to "জারভিস",
            "জার্ভিস" to "জারভিস",
            "জার্বিস" to "জারভিস",
            "জারবিশ" to "জারভিস",
            "জারভেস" to "জারভিস",
            "জার্ভেস" to "জারভিস",
            "জার্ভিশ" to "জারভিস",
            "বায়" to "বাই",
            "বায়" to "বাই",
            "কেশ ক্লিন" to "ক্যাশ ক্লিন",
            "ক্যাশ কিলিন" to "ক্যাশ ক্লিন"
        )
    )

    @Volatile
    private var activeData: DictionaryData = DEFAULT_DATA

    fun updateFromJson(rawJson: String): Boolean {
        if (rawJson.isBlank()) return false
        return try {
            val root = parseJsonObject(rawJson) ?: return false
            fun readList(key: String, fallback: List<String>): List<String> {
                val arr = root[key] as? List<*> ?: return fallback
                val out = arr.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                return (out + fallback).distinct()
            }

            val corrections = linkedMapOf<String, String>()
            corrections.putAll(DEFAULT_DATA.commonCorrections)
            val corrObj = root["common_corrections"] as? Map<*, *>
            corrObj?.forEach { (rawK, rawV) ->
                val k = (rawK as? String)?.trim().orEmpty()
                val v = (rawV as? String)?.trim().orEmpty()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    corrections[k] = v
                }
            }

            activeData = DictionaryData(
                wakePhrases = readList("wake_phrases", DEFAULT_DATA.wakePhrases),
                sleepPhrases = readList("sleep_phrases", DEFAULT_DATA.sleepPhrases),
                enableOnlyMyVoicePhrases = readList(
                    "enable_only_my_voice_phrases",
                    DEFAULT_DATA.enableOnlyMyVoicePhrases
                ),
                disableOnlyMyVoicePhrases = readList(
                    "disable_only_my_voice_phrases",
                    DEFAULT_DATA.disableOnlyMyVoicePhrases
                ),
                clearCachePhrases = readList("clear_cache_phrases", DEFAULT_DATA.clearCachePhrases),
                rememberPrefixes = readList("remember_prefixes", DEFAULT_DATA.rememberPrefixes),
                rememberSuffixes = readList("remember_suffixes", DEFAULT_DATA.rememberSuffixes),
                commonCorrections = corrections
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun parseJsonObject(src: String): Map<String, Any?>? {
        var idx = 0
        val n = src.length
        fun skipWs() {
            while (idx < n && src[idx].isWhitespace()) idx++
        }
        fun parseString(): String? {
            skipWs()
            if (idx >= n || src[idx] != '"') return null
            idx++
            val sb = StringBuilder()
            while (idx < n) {
                val ch = src[idx++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (idx >= n) return null
                        when (val esc = src[idx++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (idx + 4 > n) return null
                                val code = src.substring(idx, idx + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                idx += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }
        fun parseValue(): Any? {
            skipWs()
            if (idx >= n) return null
            return when (src[idx]) {
                '"' -> parseString()
                '[' -> {
                    idx++
                    val list = mutableListOf<Any?>()
                    skipWs()
                    if (idx < n && src[idx] == ']') {
                        idx++
                        return list
                    }
                    while (idx < n) {
                        list.add(parseValue())
                        skipWs()
                        if (idx < n && src[idx] == ',') {
                            idx++
                        } else if (idx < n && src[idx] == ']') {
                            idx++
                            return list
                        } else {
                            return null
                        }
                    }
                    null
                }
                '{' -> {
                    idx++
                    val map = linkedMapOf<String, Any?>()
                    skipWs()
                    if (idx < n && src[idx] == '}') {
                        idx++
                        return map
                    }
                    while (idx < n) {
                        val key = parseString() ?: return null
                        skipWs()
                        if (idx >= n || src[idx] != ':') return null
                        idx++
                        map[key] = parseValue()
                        skipWs()
                        if (idx < n && src[idx] == ',') {
                            idx++
                        } else if (idx < n && src[idx] == '}') {
                            idx++
                            return map
                        } else {
                            return null
                        }
                    }
                    null
                }
                else -> {
                    val start = idx
                    while (idx < n && src[idx] !in charArrayOf(',', ']', '}', ' ', '\t', '\r', '\n')) {
                        idx++
                    }
                    src.substring(start, idx)
                }
            }
        }
        @Suppress("UNCHECKED_CAST")
        return parseValue() as? Map<String, Any?>
    }

    fun getRememberPrefixesBn(): List<String> = activeData.rememberPrefixes
    fun getRememberSuffixesBn(): List<String> = activeData.rememberSuffixes

    fun normalizeRaw(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace("\u09A1\u09BC", "\u09DC")
            .replace("\u09A2\u09BC", "\u09DD")
            .replace("\u09AF\u09BC", "\u09DF")
            .replace(PUNCT_REGEX, " ")
            .replace(SPACE_REGEX, " ")
            .trim()
    }

    /**
     * Fixes common Bengali ASR misspellings/pronunciation variants using the dictionary
     * before running command checks or forwarding transcripts to AI.
     */
    fun normalizeTranscriptForAssistant(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""
        val corrections = activeData.commonCorrections
        for ((bad, good) in corrections) {
            if (text.contains(bad)) {
                text = text.replace(bad, good)
            }
        }
        return text.replace(SPACE_REGEX, " ").trim()
    }

    fun classifyCommand(raw: String): CommandKind {
        if (isDisableOnlyMyVoiceCommand(raw)) return CommandKind.DISABLE_ONLY_MY_VOICE
        if (isEnableOnlyMyVoiceCommand(raw)) return CommandKind.ENABLE_ONLY_MY_VOICE
        if (isSleepPhrase(raw)) return CommandKind.SLEEP_BYE_JARVIS
        if (isClearCacheCommand(raw)) return CommandKind.CLEAR_CACHE
        if (isWakePhrase(raw)) return CommandKind.WAKE_HEY_JARVIS
        return CommandKind.NONE
    }

    fun isEnableOnlyMyVoiceCommand(raw: String): Boolean {
        val norm = normalizeRaw(raw)
        if (norm.isEmpty()) return false
        val normFixed = normalizeRaw(normalizeTranscriptForAssistant(raw))
        val data = activeData

        val targetsNorm = data.enableOnlyMyVoicePhrases.map { normalizeRaw(it) }
        if (targetsNorm.any { it == norm || it == normFixed }) return true
        if (norm.length <= 56 && targetsNorm.any { it.length >= 12 && (it in norm || it in normFixed) }) {
            return true
        }

        val phoneticWords = toPhoneticSkeleton(normFixed).split(' ').filter { it.isNotEmpty() }
        if (phoneticWords.size in 3..8) {
            val matchedWindow = matchesWindowFuzzy(
                normFixed,
                phoneticWords,
                data.enableOnlyMyVoicePhrases,
                minThreshold = 0.82f
            )
            if (matchedWindow && !isDisableOnlyMyVoiceExplicit(normFixed)) return true
        }
        return false
    }

    fun isDisableOnlyMyVoiceCommand(raw: String): Boolean {
        val norm = normalizeRaw(raw)
        if (norm.isEmpty()) return false
        val normFixed = normalizeRaw(normalizeTranscriptForAssistant(raw))
        val data = activeData

        val targetsNorm = data.disableOnlyMyVoicePhrases.map { normalizeRaw(it) }
        if (targetsNorm.any { it == norm || it == normFixed }) return true
        if (norm.length <= 56 && targetsNorm.any { it.length >= 10 && (it in norm || it in normFixed) }) {
            return true
        }

        val phoneticWords = toPhoneticSkeleton(normFixed).split(' ').filter { it.isNotEmpty() }
        if (phoneticWords.size in 2..7) {
            return matchesWindowFuzzy(
                normFixed,
                phoneticWords,
                data.disableOnlyMyVoicePhrases,
                minThreshold = 0.82f
            )
        }
        return false
    }

    private fun isDisableOnlyMyVoiceExplicit(normText: String): Boolean {
        return "everyone" in normText ||
            "all voices" in normText ||
            "সবার" in normText ||
            "বন্ধ" in normText
    }

    fun isSleepPhrase(raw: String): Boolean {
        val norm = normalizeRaw(raw)
        if (norm.isEmpty()) return false
        val normFixed = normalizeRaw(normalizeTranscriptForAssistant(raw))
        val data = activeData

        if (data.sleepPhrases.any {
                val p = normalizeRaw(it)
                p in norm || p in normFixed
            }
        ) {
            return true
        }
        if (norm in setOf("bye", "goodbye", "good bye", "বিদায়", "কথা শেষ")) return true

        val phoneticWords = toPhoneticSkeleton(normFixed).split(' ').filter { it.isNotEmpty() }
        if (phoneticWords.isEmpty()) return false

        // Windowed phonetic match: (sleep prefix) + (Jarvis-like or Service-like word), excluding wake prefixes
        for (i in phoneticWords.indices) {
            val w1 = phoneticWords[i]
            val isExplicitWakeToken = w1 in WAKE_PREFIX_TARGETS
            val isSleepTok = !isExplicitWakeToken &&
                SLEEP_PREFIX_TARGETS.any { target -> similarity(w1, target) >= 0.78f }
            if (isSleepTok && i + 1 < phoneticWords.size) {
                val w2 = phoneticWords[i + 1]
                if (isJarvisLikePhonetic(w2) || isServiceLikePhonetic(w2)) {
                    return true
                }
            }
            // Also check reversed Bengali phrasing: "জারভিস বন্ধ করো" / "জারভিস থামো"
            if (isJarvisLikePhonetic(w1) && i + 1 < phoneticWords.size) {
                val w2 = phoneticWords[i + 1]
                if (w2 !in WAKE_PREFIX_TARGETS &&
                    SLEEP_PREFIX_TARGETS.any { target -> similarity(w2, target) >= 0.78f }
                ) {
                    return true
                }
            }
        }

        // High-precision fuzzy match (excluding wake-prefix phrases like "hey jarvis")
        if (phoneticWords.any { it in WAKE_PREFIX_TARGETS }) return false
        return matchesWindowFuzzy(normFixed, phoneticWords, data.sleepPhrases, minThreshold = 0.86f)
    }

    fun isWakePhrase(raw: String): Boolean {
        val norm = normalizeRaw(raw)
        if (norm.isEmpty()) return false
        if (isSleepPhrase(norm)) return false
        val normFixed = normalizeRaw(normalizeTranscriptForAssistant(raw))
        val data = activeData

        if (data.wakePhrases.any { phrase ->
                val p = normalizeRaw(phrase)
                p.length >= 7 && (p in norm || p in normFixed)
            }
        ) {
            return true
        }

        val words = normFixed.split(' ').filter { it.isNotEmpty() }
        val phoneticWords = toPhoneticSkeleton(normFixed).split(' ').filter { it.isNotEmpty() }
        if (phoneticWords.isEmpty()) return false

        // Standalone 1-3 word call like "Jarvis", "হেই জারভিস", "হে জরভিস"
        if (phoneticWords.size <= 3 && phoneticWords.any { isJarvisLikePhonetic(it) }) {
            return true
        }

        // Windowed phonetic match: (wake prefix) + (Jarvis-like or Service-like word)
        for (i in 0 until phoneticWords.size - 1) {
            val w1 = phoneticWords[i]
            val w2 = phoneticWords[i + 1]
            val hasWakePrefix = WAKE_PREFIX_TARGETS.any { target -> similarity(w1, target) >= 0.75f }
            if (hasWakePrefix && (isJarvisLikePhonetic(w2) || isServiceLikePhonetic(w2))) {
                return true
            }
        }

        return matchesWindowFuzzy(
            normFixed,
            phoneticWords,
            data.wakePhrases.filter { it.contains(' ') },
            minThreshold = 0.84f
        ) && words.size <= 6
    }

    fun isClearCacheCommand(raw: String): Boolean {
        val norm = normalizeRaw(raw)
        if (norm.isEmpty()) return false
        val normFixed = normalizeRaw(normalizeTranscriptForAssistant(raw))
        val data = activeData

        if (data.clearCachePhrases.any {
                val p = normalizeRaw(it)
                p == norm || p == normFixed
            }
        ) {
            return true
        }
        if (norm.length <= 36 && data.clearCachePhrases.any {
                val p = normalizeRaw(it)
                p.length >= 8 && (p in norm || p in normFixed)
            }
        ) {
            return true
        }

        val phoneticWords = toPhoneticSkeleton(normFixed).split(' ').filter { it.isNotEmpty() }
        if (phoneticWords.size in 2..5) {
            return matchesWindowFuzzy(normFixed, phoneticWords, data.clearCachePhrases, minThreshold = 0.80f)
        }
        return false
    }

    private fun isJarvisLikePhonetic(token: String): Boolean {
        if (token.length < 4) return false
        return JARVIS_PHONETIC_TARGETS.any { target -> similarity(token, target) >= 0.70f }
    }

    private fun isServiceLikePhonetic(token: String): Boolean {
        if (token.length < 5) return false
        return SERVICE_LIKE_PHONETIC_TARGETS.any { target -> similarity(token, target) >= 0.78f }
    }

    private fun matchesWindowFuzzy(
        normText: String,
        phoneticWords: List<String>,
        targets: List<String>,
        minThreshold: Float
    ): Boolean {
        val windows = buildList {
            for (size in 2..min(3, phoneticWords.size)) {
                for (start in 0..phoneticWords.size - size) {
                    add(phoneticWords.subList(start, start + size).joinToString(" "))
                }
            }
            if (phoneticWords.size == 1) add(phoneticWords[0])
        }

        for (target in targets) {
            val normTarget = normalizeRaw(target)
            val targetPhon = toPhoneticSkeleton(normTarget)
            if (normText.length <= normTarget.length + 10 && similarity(normText, normTarget) >= minThreshold) {
                return true
            }
            for (win in windows) {
                if (similarity(win, targetPhon) >= minThreshold) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Converts Bengali & English words into a simplified Latin phonetic skeleton so Bengali ASR
     * variations like "বায় জার্ভেস", "বাই জরভিস", "হেই জার্বিস" align directly with "bye jarvis" / "hey jarvis".
     */
    fun toPhoneticSkeleton(input: String): String {
        if (input.isBlank()) return ""
        val sb = StringBuilder(input.length * 2)
        val chars = input.lowercase(Locale.US)
            .replace("\u09A1\u09BC", "\u09DC")
            .replace("\u09A2\u09BC", "\u09DD")
            .replace("\u09AF\u09BC", "\u09DF")
        var i = 0
        while (i < chars.length) {
            val c = chars[i]
            val mapped = when (c) {
                'অ' -> "o"
                'আ', 'া' -> "a"
                'ই', 'ঈ', 'ি', 'ী' -> "i"
                'উ', 'ঊ', 'ু', 'ূ' -> "u"
                'এ', 'ঐ', 'ে', 'ৈ' -> "e"
                'ও', 'ঔ', 'ো', 'ৌ' -> "o"
                'ক', 'খ' -> "k"
                'গ', 'ঘ' -> "g"
                'চ', 'ছ' -> "c"
                'জ', 'ঝ', 'য' -> "j"
                'ট', 'ঠ', 'ত', 'থ', 'ৎ' -> "t"
                'ড', 'ঢ', 'দ', 'ধ' -> "d"
                '\u09DC', '\u09DD', 'র' -> "r"
                'ণ', 'ন', 'ং' -> "n"
                'প', 'ফ' -> "p"
                'ব' -> "b"
                'ভ' -> "v"
                'ম' -> "m"
                '\u09DF' -> "y"
                'ল' -> "l"
                'শ', 'ষ', 'স' -> "s"
                'হ' -> "h"
                'ৃ' -> "ri"
                '্', 'ঁ', 'ঃ', '\u09BC' -> ""
                in 'a'..'z', in '0'..'9', ' ' -> c.toString()
                else -> " "
            }
            sb.append(mapped)
            i++
        }
        // Collapse consecutive duplicate letters and normalize y/i endings for phonetic stability
        val raw = sb.toString().replace(SPACE_REGEX, " ").trim()
        val dedup = StringBuilder(raw.length)
        var prev = '\u0000'
        for (ch in raw) {
            val normalizedCh = when (ch) {
                'w' -> 'v'
                'z' -> 'j'
                else -> ch
            }
            if (normalizedCh != prev || normalizedCh == ' ') {
                dedup.append(normalizedCh)
                prev = normalizedCh
            }
        }
        return dedup.toString().replace(SPACE_REGEX, " ").trim()
    }

    fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val dist = levenshtein(a, b)
        val maxLen = max(a.length, b.length)
        return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
