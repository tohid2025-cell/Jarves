package com.example.phone

import com.example.voice.BengaliCommandDictionary
import java.util.Locale

sealed class PhoneAction {
    abstract val isHighSecurity: Boolean

    data class CallContact(val targetQuery: String) : PhoneAction() {
        override val isHighSecurity: Boolean = true
    }

    data object AnswerIncomingCall : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data object EndIncomingCall : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data class ToggleSpeakerCall(val enable: Boolean) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data class SetTimer(val durationSeconds: Int, val label: String?) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data class SetAlarm(val hour24: Int, val minute: Int, val label: String?) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data object DismissAlarm : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data object ReadTodayEvents : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data class AddCalendarEvent(
        val title: String,
        val dayOffset: Int,
        val hour24: Int,
        val minute: Int
    ) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data class NavigateTo(val destination: String) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }

    data object LockPhoneScreen : PhoneAction() {
        override val isHighSecurity: Boolean = true
    }

    data class OpenApp(val appQuery: String) : PhoneAction() {
        override val isHighSecurity: Boolean = false
    }
}

data class ContactEntry(
    val displayName: String,
    val phoneNumber: String
)

data class LaunchableAppEntry(
    val packageName: String,
    val appLabel: String
)

/**
 * Pure Kotlin bilingual (Bengali + English) phone control command parser & fuzzy matcher.
 * Covers phone calls, incoming call control, timers/alarms, calendar, maps navigation,
 * lock screen, and opening any installed app.
 */
object PhoneCommandParser {

    private val BENGALI_WORD_NUMBERS = mapOf(
        "এক" to 1, "দুই" to 2, "তিন" to 3, "চার" to 4, "পাঁচ" to 5,
        "ছয়" to 6, "ছয়" to 6, "সাত" to 7, "আট" to 8, "নয়" to 9, "নয়" to 9,
        "দশ" to 10, "এগারো" to 11, "বারো" to 12, "পনেরো" to 15, "বিশ" to 20,
        "পঁচিশ" to 25, "ত্রিশ" to 30, "চল্লিশ" to 40, "পঞ্চাশ" to 50, "ষাট" to 60,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "eleven" to 11, "twelve" to 12, "fifteen" to 15, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "forty five" to 45, "fifty" to 50, "sixty" to 60
    )

    private val APP_NAME_SYNONYMS: Map<String, List<String>> = mapOf(
        "youtube" to listOf("ইউটিউব", "ইয়ুটিউব", "youtube", "you tube"),
        "whatsapp" to listOf("হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "হোয়াটসআপ", "হোয়াটসআপ", "whatsapp", "whats app"),
        "facebook" to listOf("ফেসবুক", "facebook", "fb"),
        "instagram" to listOf("ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "instagram", "insta"),
        "messenger" to listOf("মেসেঞ্জার", "মেসেন্জার", "messenger"),
        "telegram" to listOf("টেলিগ্রাম", "telegram"),
        "chrome" to listOf("ক্রোম", "গুগল ক্রোম", "chrome", "google chrome"),
        "camera" to listOf("ক্যামেরা", "camera"),
        "gallery" to listOf("গ্যালারি", "গ্যালারী", "ফটো", "photos", "gallery"),
        "gmail" to listOf("জিমেইল", "ইমেইল", "gmail", "mail"),
        "maps" to listOf("ম্যাপ", "ম্যাপস", "গুগল ম্যাপস", "maps", "google maps"),
        "settings" to listOf("সেটিংস", "সেটিং", "settings"),
        "calculator" to listOf("ক্যালকুলেটর", "calculator"),
        "calendar" to listOf("ক্যালেন্ডার", "calendar"),
        "clock" to listOf("ঘড়ি", "ক্লক", "অ্যালার্ম", "clock", "alarm"),
        "spotify" to listOf("স্পটিফাই", "spotify"),
        "phone" to listOf("ফোন", "ডায়ালার", "phone", "dialer"),
        "messages" to listOf("মেসেজ", "এসএমএস", "messages", "sms"),
        "play store" to listOf("প্লে স্টোর", "play store", "google play")
    )

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            sb.append(
                when (c) {
                    '০' -> '0'
                    '১' -> '1'
                    '২' -> '2'
                    '৩' -> '3'
                    '৪' -> '4'
                    '৫' -> '5'
                    '৬' -> '6'
                    '৭' -> '7'
                    '৮' -> '8'
                    '৯' -> '9'
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    fun parse(rawTranscript: String): PhoneAction? {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return null
        val norm = normalizeDigits(trimmed).lowercase(Locale.US)
            .replace("।", " ")
            .replace(",", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Strip conversational wake filler prefixes
        val cleaned = norm
            .removePrefix("hey jarvis ")
            .removePrefix("jarvis ")
            .removePrefix("হেই জারভিস ")
            .removePrefix("জারভিস ")
            .trim()
        if (cleaned.isEmpty()) return null

        // 1. Lock phone screen (check before "phone" / "open" ambiguity)
        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "ফোন লক করো", "ফোন লক কর", "ফোন লক করুন", "স্ক্রিন লক করো",
                    "স্ক্রিন লক কর", "লক করো ফোন", "লক ফোন", "ফোনটা লক করো",
                    "lock phone", "lock the phone", "lock screen", "lock my phone", "lock my screen"
                )
            )
        ) {
            return PhoneAction.LockPhoneScreen
        }

        // 2. Incoming call controls & speakerphone
        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "কল ধরো", "কল ধর", "কল রিসিভ করো", "কল রিসিভ কর", "ফোন ধরো", "ফোন রিসিভ করো",
                    "কল পিকআপ করো", "answer call", "answer the call", "pick up call", "accept call"
                )
            )
        ) {
            return PhoneAction.AnswerIncomingCall
        }

        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "কল কেটে দাও", "কল কাটো", "ফোন কেটে দাও", "ফোন কাটো", "কল বন্ধ করো", "কল রাখো",
                    "end call", "end the call", "cut call", "hang up", "reject call", "decline call"
                )
            )
        ) {
            return PhoneAction.EndIncomingCall
        }

        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "স্পিকার চালু করো", "স্পিকার অন করো", "স্পিকারে দাও", "স্পিকার দাও",
                    "speaker on", "turn on speaker", "enable speaker", "speakerphone on"
                )
            )
        ) {
            return PhoneAction.ToggleSpeakerCall(enable = true)
        }

        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "স্পিকার বন্ধ করো", "স্পিকার অফ করো",
                    "speaker off", "turn off speaker", "disable speaker", "speakerphone off"
                )
            )
        ) {
            return PhoneAction.ToggleSpeakerCall(enable = false)
        }

        // 3. Dismiss / stop alarm
        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "অ্যালার্ম বন্ধ করো", "অ্যালার্ম বন্ধ কর", "অ্যালার্ম থামাও", "এলার্ম বন্ধ করো",
                    "stop alarm", "dismiss alarm", "turn off alarm", "cancel alarm"
                )
            )
        ) {
            return PhoneAction.DismissAlarm
        }

        // 4. Set timer
        if (cleaned.contains("টাইমার") || cleaned.contains("timer")) {
            val secs = parseTimerDurationSeconds(cleaned)
            if (secs != null && secs > 0) {
                return PhoneAction.SetTimer(durationSeconds = secs, label = "Jarvis Timer")
            }
        }

        // 5. Set alarm
        if (cleaned.contains("অ্যালার্ম") || cleaned.contains("এলার্ম") || cleaned.contains("alarm")) {
            val time = parseTimeFromText(cleaned)
            if (time != null) {
                return PhoneAction.SetAlarm(hour24 = time.first, minute = time.second, label = "Jarvis Alarm")
            }
        }

        // 6. Calendar: read today's events OR add new event
        if (matchesAnyExactOrContains(
                cleaned,
                listOf(
                    "আজকের ইভেন্ট", "আজকের মিটিং", "আজকের ক্যালেন্ডার", "আজকে কী কী ইভেন্ট",
                    "আজকে কি ইভেন্ট", "আজকের শিডিউল",
                    "what events today", "today's events", "todays events", "events today",
                    "what is on my calendar today", "today schedule", "today's schedule"
                )
            )
        ) {
            return PhoneAction.ReadTodayEvents
        }

        if (cleaned.contains("ইভেন্ট") || cleaned.contains("event") ||
            cleaned.contains("ক্যালেন্ডারে যোগ") || cleaned.contains("মিটিং যোগ") ||
            cleaned.contains("schedule")
        ) {
            val isTomorrow = cleaned.contains("কাল") || cleaned.contains("আগামীকাল") || cleaned.contains("tomorrow")
            val dayOffset = if (isTomorrow) 1 else 0
            val time = parseTimeFromText(cleaned) ?: (10 to 0)
            val title = extractEventTitle(cleaned)
            if (title.isNotEmpty() || cleaned.contains("ইভেন্ট যোগ") || cleaned.contains("add event")) {
                return PhoneAction.AddCalendarEvent(
                    title = title.ifEmpty { "Jarvis Event" },
                    dayOffset = dayOffset,
                    hour24 = time.first,
                    minute = time.second
                )
            }
        }

        // 7. Maps Navigation
        parseNavigationDestination(cleaned)?.let { dest ->
            return PhoneAction.NavigateTo(dest)
        }

        // 8. Place a Call to contact
        parseCallTarget(cleaned)?.let { target ->
            return PhoneAction.CallContact(target)
        }

        // 9. Open Any App
        parseOpenAppTarget(cleaned)?.let { appName ->
            return PhoneAction.OpenApp(appName)
        }

        return null
    }

    fun parseDisambiguationChoice(raw: String, candidates: List<ContactEntry>): ContactEntry? {
        if (candidates.isEmpty()) return null
        val norm = normalizeDigits(raw).lowercase(Locale.US).trim()
        // Check explicit number ("1", "১ নম্বর", "প্রথম", "first", "2", "দ্বিতীয়", "second")
        val index = when {
            Regex("\\b1\\b").containsMatchIn(norm) || norm.contains("প্রথম") || norm.contains("first") ||
                norm.contains("এক নম্বর") -> 0
            Regex("\\b2\\b").containsMatchIn(norm) || norm.contains("দ্বিতীয়") || norm.contains("দ্বিতীয়") ||
                norm.contains("second") || norm.contains("দুই নম্বর") -> 1
            Regex("\\b3\\b").containsMatchIn(norm) || norm.contains("তৃতীয়") || norm.contains("তৃতীয়") ||
                norm.contains("third") || norm.contains("তিন নম্বর") -> 2
            Regex("\\b4\\b").containsMatchIn(norm) || norm.contains("চতুর্থ") || norm.contains("fourth") -> 3
            else -> null
        }
        if (index != null && index in candidates.indices) {
            return candidates[index]
        }
        return findMatchingContacts(norm, candidates).firstOrNull()
    }

    fun findMatchingContacts(query: String, contacts: List<ContactEntry>): List<ContactEntry> {
        val cleanQuery = stripCallSuffixes(normalizeDigits(query)).trim()
        if (cleanQuery.isEmpty() || contacts.isEmpty()) return emptyList()
        val qLower = cleanQuery.lowercase(Locale.US)
        val qPhon = BengaliCommandDictionary.toPhoneticSkeleton(qLower)

        val scored = contacts.mapNotNull { entry ->
            val nameLower = entry.displayName.lowercase(Locale.US).trim()
            val namePhon = BengaliCommandDictionary.toPhoneticSkeleton(nameLower)
            val score = when {
                nameLower == qLower -> 1.0f
                nameLower.startsWith(qLower) -> 0.94f
                qLower.length >= 2 && nameLower.contains(qLower) -> 0.88f
                qPhon.isNotEmpty() && namePhon == qPhon -> 0.92f
                qPhon.length >= 3 && namePhon.startsWith(qPhon) -> 0.86f
                qPhon.length >= 3 && namePhon.contains(qPhon) -> 0.82f
                else -> {
                    val words = nameLower.split(Regex("\\s+")) + namePhon.split(Regex("\\s+"))
                    val bestWordSim = words.filter { it.isNotEmpty() }.maxOfOrNull { w ->
                        maxOf(
                            BengaliCommandDictionary.similarity(qLower, w),
                            BengaliCommandDictionary.similarity(qPhon, w)
                        )
                    } ?: 0f
                    maxOf(
                        bestWordSim,
                        BengaliCommandDictionary.similarity(qLower, nameLower),
                        BengaliCommandDictionary.similarity(qPhon, namePhon)
                    )
                }
            }
            if (score >= 0.72f) entry to score else null
        }
        return scored.sortedByDescending { it.second }.map { it.first }
            .distinctBy { "${it.displayName}|${it.phoneNumber.filter { ch -> ch.isDigit() || ch == '+' }}" }
    }

    fun findBestMatchingApp(query: String, installedApps: List<LaunchableAppEntry>): LaunchableAppEntry? {
        val qLower = normalizeDigits(query).lowercase(Locale.US)
            .removePrefix("app ")
            .removeSuffix(" app")
            .removeSuffix(" অ্যাপ")
            .trim()
        if (qLower.isEmpty() || installedApps.isEmpty()) return null

        // Map Bengali app nickname to canonical English target if known
        val canonicalAliases = buildSet {
            add(qLower)
            APP_NAME_SYNONYMS.forEach { (eng, aliases) ->
                if (aliases.any { it.equals(qLower, ignoreCase = true) || qLower.contains(it, ignoreCase = true) }) {
                    add(eng)
                    addAll(aliases)
                }
            }
        }
        val qPhons = canonicalAliases.map { BengaliCommandDictionary.toPhoneticSkeleton(it) }.filter { it.isNotEmpty() }

        var best: Pair<LaunchableAppEntry, Float>? = null
        for (app in installedApps) {
            val labelLower = app.appLabel.lowercase(Locale.US).trim()
            val labelPhon = BengaliCommandDictionary.toPhoneticSkeleton(labelLower)
            var bestScore = 0f
            for (alias in canonicalAliases) {
                if (labelLower == alias) bestScore = maxOf(bestScore, 1.0f)
                else if (labelLower.startsWith(alias)) bestScore = maxOf(bestScore, 0.92f)
                else if (alias.length >= 3 && labelLower.contains(alias)) bestScore = maxOf(bestScore, 0.85f)
                bestScore = maxOf(bestScore, BengaliCommandDictionary.similarity(alias, labelLower))
            }
            for (qp in qPhons) {
                if (qp == labelPhon) bestScore = maxOf(bestScore, 0.95f)
                else if (qp.length >= 3 && labelPhon.contains(qp)) bestScore = maxOf(bestScore, 0.84f)
                bestScore = maxOf(bestScore, BengaliCommandDictionary.similarity(qp, labelPhon))
            }
            if (best == null || bestScore > best.second) {
                best = app to bestScore
            }
        }
        return if (best != null && best.second >= 0.70f) best.first else null
    }

    private fun parseTimerDurationSeconds(text: String): Int? {
        var working = text
        for ((word, num) in BENGALI_WORD_NUMBERS) {
            working = working.replace(Regex("(?<=\\s|^)$word(?=\\s|$)"), num.toString())
        }
        val match = Regex("(\\d+)\\s*(সেকেন্ড|সেকেন্ডের|মিনিট|মিনিটের|ঘণ্টা|ঘন্টা|ঘণ্টার|ঘন্টার|second|seconds|sec|minute|minutes|min|hour|hours|hr)").find(working)
            ?: return null
        val value = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2]
        return when {
            unit.startsWith("সেকেন্ড") || unit.startsWith("sec") -> value
            unit.startsWith("মিনিট") || unit.startsWith("min") -> value * 60
            unit.startsWith("ঘ") || unit.startsWith("hour") || unit.startsWith("hr") -> value * 3600
            else -> null
        }
    }

    /** Returns (hour24, minute) if a time expression appears in [text]. */
    fun parseTimeFromText(text: String): Pair<Int, Int>? {
        var working = normalizeDigits(text).lowercase(Locale.US)
        for ((word, num) in BENGALI_WORD_NUMBERS) {
            working = working.replace(Regex("(?<=\\s|^)$word(?=\\s|$)"), num.toString())
        }
        val match = Regex("(\\d{1,2})(?::|\\s*টা\\s*|\\s+)(\\d{1,2})?(?:\\s*মিনিট)?").find(working)
            ?: return null
        val rawHour = match.groupValues[1].toIntOrNull() ?: return null
        if (rawHour !in 0..23) return null
        val rawMin = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0

        val isPm = working.contains("pm") || working.contains("p.m") ||
            working.contains("বিকাল") || working.contains("বিকেল") ||
            working.contains("দুপুর") || working.contains("সন্ধ্যা") ||
            working.contains("রাত")
        val isAm = working.contains("am") || working.contains("a.m") ||
            working.contains("সকাল") || working.contains("ভোর")

        val hour24 = when {
            isPm && rawHour in 1..11 -> rawHour + 12
            isAm && rawHour == 12 -> 0
            else -> rawHour
        }
        return hour24 to rawMin
    }

    private fun extractEventTitle(cleaned: String): String {
        var t = cleaned
        listOf(
            "নতুন ইভেন্ট যোগ করো", "নতুন ইভেন্ট সেট করো", "ইভেন্ট যোগ করো", "ক্যালেন্ডারে যোগ করো",
            "add calendar event", "add an event", "add event", "create event", "schedule",
            "আগামীকাল", "কাল", "আজকে", "আজ", "tomorrow", "today",
            "সকাল", "দুপুর", "বিকাল", "বিকেল", "সন্ধ্যা", "রাত", "টায়", "টায়", "টা", "এ"
        ).forEach { token ->
            t = t.replace(token, " ")
        }
        t = t.replace(Regex("\\b\\d{1,2}(:\\d{2})?\\s*(am|pm)?\\b"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun parseNavigationDestination(cleaned: String): String? {
        val bnPatterns = listOf(
            Regex("^(.+?)\\s*(?:যাওয়ার|যাওয়ার|যাবার)\\s*(?:রাস্তা|পথ|দিক)\\s*(?:দেখাও|বলো|খোলো)?$"),
            Regex("^(?:রাস্তা|দিক|ম্যাপে)\\s*(?:দেখাও|নেভিগেট করো)\\s+(.+)$"),
            Regex("^(?:নেভিগেট করো|নেভিগেশন শুরু করো)\\s+(.+)$")
        )
        for (p in bnPatterns) {
            val m = p.find(cleaned)
            if (m != null) {
                val dest = m.groupValues[1].trim()
                if (dest.isNotEmpty()) return dest
            }
        }
        val enPatterns = listOf(
            Regex("^(?:navigate to|directions to|show directions to|take me to|route to|how to go to)\\s+(.+)$")
        )
        for (p in enPatterns) {
            val m = p.find(cleaned)
            if (m != null) {
                val dest = m.groupValues[1].trim()
                if (dest.isNotEmpty()) return dest
            }
        }
        return null
    }

    private fun parseCallTarget(cleaned: String): String? {
        // Guard: don't misread incoming call control as calling a contact
        if (cleaned.contains("কল ধর") || cleaned.contains("কল কাট") || cleaned.contains("কল রিসিভ")) return null

        val bnSuffix = Regex("^(.+?)\\s*(?:কে|রে)?\\s*(?:একটু\\s*)?(?:কল দাও|কল কর|কল করো|কল করুন|ফোন দাও|ফোন কর|ফোন করো|ফোন করুন)$")
        bnSuffix.find(cleaned)?.let { m ->
            val target = stripCallSuffixes(m.groupValues[1]).trim()
            if (target.isNotEmpty()) return target
        }

        val bnPrefix = Regex("^(?:কল দাও|কল করো|ফোন দাও|ফোন করো)\\s+(.+)$")
        bnPrefix.find(cleaned)?.let { m ->
            val target = stripCallSuffixes(m.groupValues[1]).trim()
            if (target.isNotEmpty()) return target
        }

        val enPrefix = Regex("^(?:call|dial|phone call|make a call to)\\s+(.+)$")
        enPrefix.find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return target
        }
        return null
    }

    private fun stripCallSuffixes(s: String): String {
        return s.removeSuffix("কে").removeSuffix(" কে").removeSuffix("রে").trim()
    }

    private fun parseOpenAppTarget(cleaned: String): String? {
        val bnSuffix = Regex("^(.+?)\\s*(?:অ্যাপটি|অ্যাপটা|অ্যাপ)?\\s*(?:খোলো|খোল|খুলো|খুলুন|ওপেন করো|ওপেন কর|চালু করো)$")
        bnSuffix.find(cleaned)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotEmpty() && !app.contains("রাস্তা") && !app.contains("লক")) return app
        }

        val bnPrefix = Regex("^(?:খোলো|ওপেন করো|চালু করো)\\s+(.+)$")
        bnPrefix.find(cleaned)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotEmpty()) return app
        }

        val enPrefix = Regex("^(?:open|launch|start)\\s+(.+)$")
        enPrefix.find(cleaned)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotEmpty()) return app
        }
        return null
    }

    private fun matchesAnyExactOrContains(text: String, patterns: List<String>): Boolean {
        return patterns.any { p -> text == p || (p.length >= 6 && text.contains(p)) }
    }
}
