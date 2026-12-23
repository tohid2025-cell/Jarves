package com.example.data.local

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class RecurringRequestItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val scheduleHint: String = "",
    val dateAdded: Long = System.currentTimeMillis(),
    val source: String = "typed",
    val language: String = "bn",
    val ownerPersona: String = com.example.model.MemoryScopeFilter.OWNER_SHARED
)

data class MemoryJsonSnapshot(
    val version: Int = CURRENT_VERSION,
    val updatedAt: Long = System.currentTimeMillis(),
    val notes: List<MemoryNoteEntity> = emptyList(),
    val personalItems: List<PersonalMemoryEntity> = emptyList(),
    val recurringRequests: List<RecurringRequestItem> = emptyList()
) {
    val totalCount: Int
        get() = notes.size + personalItems.size + recurringRequests.size

    companion object {
        const val CURRENT_VERSION = 1
        const val FILE_NAME = "memory.json"
    }
}

enum class PendingMemoryKind {
    PREFERENCE_LIKE,
    PREFERENCE_DISLIKE,
    RECURRING_REQUEST,
    NOTE
}

data class PendingMemoryConfirmRequest(
    val text: String,
    val kind: PendingMemoryKind,
    val scheduleHint: String = "",
    val source: String = "typed",
    val language: String = "bn"
)

object MemoryFileCodec {

    fun encode(snapshot: MemoryJsonSnapshot): String {
        val root = JSONObject()
        root.put("version", snapshot.version)
        root.put("updatedAt", snapshot.updatedAt)

        val notesArr = JSONArray()
        snapshot.notes.forEach { n ->
            notesArr.put(
                JSONObject().apply {
                    put("content", n.content)
                    put("source", n.source)
                    put("createdAt", n.createdAt)
                    put("updatedAt", n.updatedAt)
                    put("ownerPersona", com.example.model.MemoryScopeFilter.normalizeOwner(n.ownerPersona))
                }
            )
        }
        root.put("notes", notesArr)

        val personalArr = JSONArray()
        snapshot.personalItems.forEach { p ->
            personalArr.put(
                JSONObject().apply {
                    put("text", p.text)
                    put("listName", p.listName)
                    put("polarity", p.polarity)
                    put("dateAdded", p.dateAdded)
                    put("source", p.source)
                    put("language", p.language)
                    put("optionalLink", p.optionalLink)
                    put("ownerPersona", com.example.model.MemoryScopeFilter.normalizeOwner(p.ownerPersona))
                }
            )
        }
        root.put("personalItems", personalArr)

        val recurringArr = JSONArray()
        snapshot.recurringRequests.forEach { r ->
            recurringArr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("text", r.text)
                    put("scheduleHint", r.scheduleHint)
                    put("dateAdded", r.dateAdded)
                    put("source", r.source)
                    put("language", r.language)
                    put("ownerPersona", com.example.model.MemoryScopeFilter.normalizeOwner(r.ownerPersona))
                }
            )
        }
        root.put("recurringRequests", recurringArr)
        return root.toString(2)
    }

    fun decode(rawJson: String): MemoryJsonSnapshot? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        return try {
            val root = JSONObject(trimmed)
            val version = root.optInt("version", 1)
            if (version < 1 || version > 99) return null
            val updatedAt = root.optLong("updatedAt", System.currentTimeMillis())

            val notes = mutableListOf<MemoryNoteEntity>()
            val notesArr = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until notesArr.length()) {
                val obj = notesArr.optJSONObject(i) ?: continue
                val content = obj.optString("content").trim()
                if (content.isEmpty()) continue
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                notes.add(
                    MemoryNoteEntity(
                        content = content,
                        source = obj.optString("source", "manual").ifBlank { "manual" },
                        createdAt = createdAt,
                        updatedAt = obj.optLong("updatedAt", createdAt),
                        ownerPersona = com.example.model.MemoryScopeFilter.normalizeOwner(
                            obj.optString("ownerPersona", com.example.model.MemoryScopeFilter.OWNER_SHARED)
                        )
                    )
                )
            }

            val personal = mutableListOf<PersonalMemoryEntity>()
            val personalArr = root.optJSONArray("personalItems") ?: JSONArray()
            for (i in 0 until personalArr.length()) {
                val obj = personalArr.optJSONObject(i) ?: continue
                val text = obj.optString("text").trim()
                if (text.isEmpty()) continue
                val listName = obj.optString("listName", PersonalMemoryListType.KNOWLEDGE.storageKey)
                    .ifBlank { PersonalMemoryListType.KNOWLEDGE.storageKey }
                personal.add(
                    PersonalMemoryEntity(
                        text = text,
                        listName = listName,
                        polarity = obj.optString("polarity", "").trim().lowercase(Locale.ENGLISH),
                        dateAdded = obj.optLong("dateAdded", System.currentTimeMillis()),
                        source = if (obj.optString("source") == "spoken") "spoken" else "typed",
                        language = if (obj.optString("language") == "en") "en" else "bn",
                        optionalLink = obj.optString("optionalLink", "").trim(),
                        ownerPersona = com.example.model.MemoryScopeFilter.normalizeOwner(
                            obj.optString("ownerPersona", com.example.model.MemoryScopeFilter.OWNER_SHARED)
                        )
                    )
                )
            }

            val recurring = mutableListOf<RecurringRequestItem>()
            val recurringArr = root.optJSONArray("recurringRequests") ?: JSONArray()
            for (i in 0 until recurringArr.length()) {
                val obj = recurringArr.optJSONObject(i) ?: continue
                val text = obj.optString("text").trim()
                if (text.isEmpty()) continue
                recurring.add(
                    RecurringRequestItem(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        text = text,
                        scheduleHint = obj.optString("scheduleHint", "").trim(),
                        dateAdded = obj.optLong("dateAdded", System.currentTimeMillis()),
                        source = if (obj.optString("source") == "spoken") "spoken" else "typed",
                        language = if (obj.optString("language") == "en") "en" else "bn",
                        ownerPersona = com.example.model.MemoryScopeFilter.normalizeOwner(
                            obj.optString("ownerPersona", com.example.model.MemoryScopeFilter.OWNER_SHARED)
                        )
                    )
                )
            }

            MemoryJsonSnapshot(
                version = version,
                updatedAt = updatedAt,
                notes = notes,
                personalItems = personal,
                recurringRequests = recurring
            )
        } catch (_: Exception) {
            null
        }
    }

    fun merge(base: MemoryJsonSnapshot, incoming: MemoryJsonSnapshot): MemoryJsonSnapshot {
        val noteKeys = base.notes.mapTo(mutableSetOf()) { it.content.trim().lowercase(Locale.ROOT) }
        val mergedNotes = base.notes.toMutableList()
        incoming.notes.forEach { n ->
            val k = n.content.trim().lowercase(Locale.ROOT)
            if (k.isNotEmpty() && noteKeys.add(k)) {
                mergedNotes.add(n)
            }
        }

        val personalKeys = base.personalItems.mapTo(mutableSetOf()) {
            "${it.listName}|${it.text.trim().lowercase(Locale.ROOT)}"
        }
        val mergedPersonal = base.personalItems.toMutableList()
        incoming.personalItems.forEach { p ->
            val k = "${p.listName}|${p.text.trim().lowercase(Locale.ROOT)}"
            if (p.text.isNotBlank() && personalKeys.add(k)) {
                mergedPersonal.add(p)
            }
        }

        val recurringKeys = base.recurringRequests.mapTo(mutableSetOf()) {
            it.text.trim().lowercase(Locale.ROOT)
        }
        val mergedRecurring = base.recurringRequests.toMutableList()
        incoming.recurringRequests.forEach { r ->
            val k = r.text.trim().lowercase(Locale.ROOT)
            if (k.isNotEmpty() && recurringKeys.add(k)) {
                mergedRecurring.add(r)
            }
        }

        return MemoryJsonSnapshot(
            version = MemoryJsonSnapshot.CURRENT_VERSION,
            updatedAt = System.currentTimeMillis(),
            notes = mergedNotes,
            personalItems = mergedPersonal,
            recurringRequests = mergedRecurring
        )
    }

    /**
     * Detects natural user preferences (likes/dislikes) or recurring requests (e.g., daily weather)
     * that should prompt the user with "এটা কি মনে রাখব?" / "Should I remember this?" before saving.
     */
    fun detectConfirmationCandidate(
        input: String,
        source: String = "typed",
        language: String = "bn"
    ): PendingMemoryConfirmRequest? {
        val cleaned = input.trim()
        if (cleaned.length < 4) return null
        val lower = cleaned.lowercase(Locale.ROOT)

        val recurringPatterns = listOf(
            "প্রতিদিন", "রোজ", "প্রত্যেকদিন", "প্রতি সকালে", "প্রতি রাতে", "প্রতি সপ্তাহে",
            "every day", "everyday", "daily", "every morning", "every night", "every week"
        )
        if (recurringPatterns.any { lower.contains(it) }) {
            val schedule = when {
                lower.contains("সকালে") || lower.contains("morning") -> "daily_morning"
                lower.contains("রাতে") || lower.contains("night") -> "daily_night"
                lower.contains("সপ্তাহে") || lower.contains("week") -> "weekly"
                else -> "daily"
            }
            return PendingMemoryConfirmRequest(
                text = cleaned,
                kind = PendingMemoryKind.RECURRING_REQUEST,
                scheduleHint = schedule,
                source = source,
                language = language
            )
        }

        val dislikePatterns = listOf(
            "আমার অপছন্দ", "আমি অপছন্দ করি", "একদম পছন্দ না", "ভালো লাগে না",
            "i dislike", "i don't like", "i do not like", "i hate"
        )
        if (dislikePatterns.any { lower.contains(it) }) {
            return PendingMemoryConfirmRequest(
                text = cleaned,
                kind = PendingMemoryKind.PREFERENCE_DISLIKE,
                source = source,
                language = language
            )
        }

        val likePatterns = listOf(
            "আমার পছন্দ", "আমার খুব পছন্দ", "আমি পছন্দ করি", "খুব পছন্দ", "পছন্দ করি",
            "আমার প্রিয়", "আমার ভালো লাগে",
            "i really like", "i like ", "i love ", "my favorite", "my favourite", "i prefer "
        )
        if (likePatterns.any { lower.contains(it) }) {
            return PendingMemoryConfirmRequest(
                text = cleaned,
                kind = PendingMemoryKind.PREFERENCE_LIKE,
                source = source,
                language = language
            )
        }

        return null
    }

    /**
     * Detects important facts, user likes/dislikes, or recurring requests for silent auto-save.
     * Strictly returns null if [SensitiveMemoryFilter.isSensitive] matches (health, passwords, bank, ID).
     */
    fun detectAutoSaveCandidate(
        input: String,
        source: String = "typed",
        language: String = "bn"
    ): PendingMemoryConfirmRequest? {
        val cleaned = input.trim()
        if (cleaned.length < 5 || cleaned.length > 500) return null
        // Never auto-save questions
        if (cleaned.endsWith("?") || cleaned.endsWith("？")) return null
        // Absolute privacy blocklist
        if (SensitiveMemoryFilter.isSensitive(cleaned)) return null

        // Check likes, dislikes, recurring first
        detectConfirmationCandidate(cleaned, source, language)?.let { return it }

        val lower = cleaned.lowercase(Locale.ROOT)
        val factPatterns = listOf(
            // Bengali personal facts / important preferences / goals
            "আমার নাম", "আমি থাকি", "আমার বাসা", "আমি কাজ করি", "আমি পড়ি",
            "আমার জন্মদিন", "আমার লক্ষ্য", "আমার পরিকল্পনা", "আমি চাই", "আমার অভ্যাস",
            "আমার বন্ধুর নাম", "আমার ভাইয়ের নাম", "আমার বোনের নাম", "আমার মায়ের নাম", "আমার বাবার নাম",
            "আমি সাধারণত", "গুরুত্বপূর্ণ", "আমার জন্য", "আমার সময়সূচি", "রুটিন",
            "আমার প্রিয়", "ভালোবাসি", "পছন্দ করি", "খাই না", "আমি খাই",
            // English personal facts / important preferences / goals
            "my name is", "call me ", "i live in", "i am from", "i work at", "i work as",
            "i study ", "my birthday", "my goal", "my plan is", "i usually ",
            "my routine", "i always ", "i never eat", "my favorite",
            "my favourite", "i hate ", "i enjoy ", "my hobby", "important:"
        )
        if (factPatterns.any { lower.contains(it) }) {
            return PendingMemoryConfirmRequest(
                text = cleaned,
                kind = PendingMemoryKind.NOTE,
                source = source,
                language = language
            )
        }
        return null
    }
}

/**
 * Strict privacy blocklist preventing sensitive personal data from being auto-saved into memory.json.
 * Blocks health/medical, passwords/PINs/OTPs/secrets, bank/card details, and NID/passport/gov IDs.
 */
object SensitiveMemoryFilter {

    private val MEDICAL_HEALTH_KEYWORDS = listOf(
        // English
        "diabetes", "diabetic", "blood pressure", "hypertension", "cancer", "tumor", "asthma",
        "prescription", "medication", "medicine", "tablet", "capsule", "dosage", "insulin",
        "surgery", "hospital", "clinic", "doctor", "diagnosis", "symptom", "disease",
        "illness", "infection", "depression", "anxiety", "therapy", "psychiatr", "allergy",
        "allergic", "hiv", "hepatitis", "pregnant", "pregnancy", "medical", "health report",
        "cholesterol", "thyroid", "kidney", "heart attack", "stroke", "fever", "biopsy",
        // Bengali
        "ডায়াবেটিস", "ডায়াবেটিস", "প্রেসার", "রক্তচাপ", "ক্যান্সার", "টিউমার", "অ্যাজমা", "হাঁপানি",
        "প্রেসক্রিপশন", "ওষুধ", "ঔষধ", "ডাক্তার", "হাসপাতাল", "ক্লিনিক", "অপারেশন", "সার্জারি",
        "রোগ", "অসুখ", "ইনসুলিন", "চিকিৎসা", "টেস্ট রিপোর্ট", "মেডিকেল", "জ্বর", "ব্যথা",
        "হার্ট অ্যাটাক", "স্ট্রোক", "থাইরয়েড", "কিডনি", "অ্যালার্জি", "গর্ভবতী", "হতাশা", "মানসিক রোগ"
    )

    private val CREDENTIAL_SECRET_KEYWORDS = listOf(
        // English
        "password", "passwd", "passcode", "pin code", "pin number", "my pin", "atm pin",
        "otp", "one time password", "2fa", "two factor", "api key", "apikey", "secret key",
        "private key", "access token", "bearer ", "cvv", "cvc", "security code", "wifi key",
        "recovery code", "seed phrase", "mnemonic", "login credential", "sk-", "aiza",
        // Bengali
        "পাসওয়ার্ড", "পাসওয়ার্ড", "পাসকোড", "পিন নম্বর", "পিন কোড", "আমার পিন", "এটিএম পিন",
        "ওটিপি", "গোপন কোড", "গোপন পিন", "সিক্রেট কি", "এপিআই কি", "প্রাইভেট কি", "সিভিভি",
        "রিকভারি কোড", "লগইন তথ্য", "ওয়াইফাই পাসওয়ার্ড", "ওয়াইফাই পাসওয়ার্ড"
    )

    private val FINANCIAL_BANK_KEYWORDS = listOf(
        // English
        "bank account", "account number", "acct no", "acc no", "routing number", "iban",
        "swift code", "ifsc", "credit card", "debit card", "card number", "visa card",
        "mastercard", "amex", "sort code", "bkash pin", "nagad pin", "rocket pin", "upay pin",
        "bkash number", "nagad number", "mobile banking", "bank balance", "card expiry",
        // Bengali
        "ব্যাংক অ্যাকাউন্ট", "ব্যাংক একাউন্ট", "অ্যাকাউন্ট নম্বর", "একাউন্ট নম্বর", "হিসাব নম্বর",
        "রাউটিং নম্বর", "ক্রেডিট কার্ড", "ডেবিট কার্ড", "কার্ড নম্বর", "ভিসা কার্ড", "মাস্টারকার্ড",
        "বিকাশ পিন", "নগদ পিন", "রকেট পিন", "উপায় পিন", "ব্যাংক তথ্য", "ব্যাংকের তথ্য", "ব্যাংক ব্যালেন্স"
    )

    private val GOV_ID_KEYWORDS = listOf(
        // English
        "national id", "nid", "nid number", "passport", "passport number", "ssn",
        "social security", "voter id", "driving license", "driver license", "drivers license",
        "birth certificate", "tax id", "tin number", "etIN", "citizen id", "smart card id",
        // Bengali
        "জাতীয় পরিচয়পত্র", "জাতীয় পরিচয়পত্র", "এনআইডি", "আইডি নম্বর", "পাসপোর্ট", "পাসপোর্ট নম্বর",
        "ভোটার আইডি", "ড্রাইভিং লাইসেন্স", "জন্ম নিবন্ধন", "টিন নম্বর", "নাগরিকত্ব নম্বর"
    )

    private val LONG_DIGIT_SEQ_REGEX = Regex("(?<!\\d)(?:\\d[ -]?){10,19}\\d(?!\\d)")
    private val PIN_ASSIGN_REGEX = Regex("(?i)\\b(?:pin|otp|cvv|code)\\s*[:=\\-]?\\s*\\d{3,8}\\b")

    fun categoryOf(text: String): String? {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return null
        if (CREDENTIAL_SECRET_KEYWORDS.any { lower.contains(it.lowercase(Locale.ROOT)) } ||
            PIN_ASSIGN_REGEX.containsMatchIn(lower)
        ) {
            return "credentials"
        }
        if (FINANCIAL_BANK_KEYWORDS.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
            return "bank"
        }
        if (GOV_ID_KEYWORDS.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
            return "gov_id"
        }
        if (MEDICAL_HEALTH_KEYWORDS.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
            return "health"
        }
        // Long numeric sequence (10-19 digits, e.g. card / bank account / NID / passport-like numbers)
        val digitsOnly = lower.filter { it.isDigit() }
        if (digitsOnly.length >= 10 && LONG_DIGIT_SEQ_REGEX.containsMatchIn(lower)) {
            return "id_or_number"
        }
        return null
    }

    fun isSensitive(text: String): Boolean = categoryOf(text) != null
}

/**
 * Atomic persistent storage for `filesDir/memory.json`.
 * Never cleared by Clear Cache and survives app updates.
 */
class MemoryFileStore(private val context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()

    val memoryFile: File
        get() = File(appContext.filesDir, MemoryJsonSnapshot.FILE_NAME)

    fun load(): MemoryJsonSnapshot {
        synchronized(lock) {
            val file = memoryFile
            if (!file.exists() || file.length() == 0L) {
                return MemoryJsonSnapshot()
            }
            return try {
                val raw = file.readText(Charsets.UTF_8)
                MemoryFileCodec.decode(raw) ?: MemoryJsonSnapshot()
            } catch (_: Exception) {
                MemoryJsonSnapshot()
            }
        }
    }

    fun saveAtomic(snapshot: MemoryJsonSnapshot): Boolean {
        synchronized(lock) {
            val target = memoryFile
            val parent = target.parentFile ?: appContext.filesDir
            if (!parent.exists()) parent.mkdirs()
            val temp = File(parent, "${MemoryJsonSnapshot.FILE_NAME}.tmp")
            return try {
                val payload = MemoryFileCodec.encode(
                    snapshot.copy(
                        version = MemoryJsonSnapshot.CURRENT_VERSION,
                        updatedAt = System.currentTimeMillis()
                    )
                ).toByteArray(Charsets.UTF_8)
                FileOutputStream(temp).use { fos ->
                    fos.write(payload)
                    fos.fd.sync()
                }
                if (temp.renameTo(target)) {
                    true
                } else {
                    target.writeBytes(payload)
                    temp.delete()
                    true
                }
            } catch (_: Exception) {
                try { temp.delete() } catch (_: Exception) {}
                false
            }
        }
    }

    fun exportToUri(uri: Uri, snapshot: MemoryJsonSnapshot): Result<Int> {
        return try {
            val encoded = MemoryFileCodec.encode(snapshot)
            val stream = appContext.contentResolver.openOutputStream(uri)
                ?: return Result.failure(IllegalStateException("Cannot open export file"))
            stream.use { out ->
                out.write(encoded.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            Result.success(snapshot.totalCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun importFromUri(uri: Uri): Result<MemoryJsonSnapshot> {
        return try {
            val stream = appContext.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Cannot open import file"))
            val raw = stream.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            }
            if (raw.length > MAX_IMPORT_BYTES) {
                return Result.failure(IllegalArgumentException("File too large"))
            }
            val parsed = MemoryFileCodec.decode(raw)
                ?: return Result.failure(IllegalArgumentException("Invalid memory.json format"))
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * One-time migration that folds any legacy separate memory files in `filesDir`
     * into the single consolidated `filesDir/memory.json` atomically.
     * Never deletes legacy files unless the merged atomic write succeeds.
     */
    fun migrateLegacyMemoryFiles(): Int {
        synchronized(lock) {
            val dir = appContext.filesDir
            val legacyNames = listOf(
                "notes.json",
                "jarvis_notes.json",
                "personal_memory.json",
                "jarvis_memory.json",
                "memories.json",
                "recurring_requests.json",
                "maya_memory.json"
            )
            var current = load()
            var migratedCount = 0
            val migratedFiles = mutableListOf<File>()

            for (name in legacyNames) {
                val legacy = File(dir, name)
                if (!legacy.exists() || !legacy.isFile || legacy.length() == 0L) continue
                if (legacy.absolutePath == memoryFile.absolutePath) continue
                try {
                    val raw = legacy.readText(Charsets.UTF_8).trim()
                    val incoming = parseLegacyPayload(raw, name) ?: continue
                    if (incoming.totalCount > 0) {
                        current = MemoryFileCodec.merge(current, incoming)
                        migratedCount += incoming.totalCount
                        migratedFiles.add(legacy)
                    }
                } catch (_: Exception) {
                    // Never lose or corrupt existing data on unreadable legacy files
                }
            }

            if (migratedFiles.isNotEmpty()) {
                val saved = saveAtomic(current)
                if (saved) {
                    migratedFiles.forEach { file ->
                        try { file.delete() } catch (_: Exception) {}
                    }
                }
            }
            return migratedCount
        }
    }

    private fun parseLegacyPayload(raw: String, fileName: String): MemoryJsonSnapshot? {
        if (raw.startsWith("{")) {
            MemoryFileCodec.decode(raw)?.let { decoded ->
                if (decoded.totalCount > 0) return decoded
            }
            return null
        }
        if (raw.startsWith("[")) {
            return try {
                val arr = JSONArray(raw)
                val notes = mutableListOf<MemoryNoteEntity>()
                val personal = mutableListOf<PersonalMemoryEntity>()
                val recurring = mutableListOf<RecurringRequestItem>()
                val owner = if (fileName.contains("maya", ignoreCase = true)) {
                    com.example.model.MemoryScopeFilter.OWNER_MAYA
                } else {
                    com.example.model.MemoryScopeFilter.OWNER_SHARED
                }
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        val content = obj.optString("content").ifBlank { obj.optString("text") }.trim()
                        if (content.isEmpty()) continue
                        when {
                            fileName.contains("recurring", ignoreCase = true) -> {
                                recurring.add(
                                    RecurringRequestItem(
                                        text = content,
                                        scheduleHint = obj.optString("scheduleHint", "").trim(),
                                        ownerPersona = owner
                                    )
                                )
                            }
                            fileName.contains("personal", ignoreCase = true) -> {
                                personal.add(
                                    PersonalMemoryEntity(
                                        text = content,
                                        listName = obj.optString("listName", PersonalMemoryListType.KNOWLEDGE.storageKey),
                                        polarity = obj.optString("polarity", ""),
                                        dateAdded = obj.optLong("dateAdded", System.currentTimeMillis()),
                                        source = if (obj.optString("source") == "spoken") "spoken" else "typed",
                                        language = if (obj.optString("language") == "en") "en" else "bn",
                                        ownerPersona = owner
                                    )
                                )
                            }
                            else -> {
                                notes.add(
                                    MemoryNoteEntity(
                                        content = content,
                                        source = "migrated",
                                        ownerPersona = owner
                                    )
                                )
                            }
                        }
                    } else {
                        val s = arr.optString(i).trim()
                        if (s.isNotEmpty()) {
                            notes.add(MemoryNoteEntity(content = s, source = "migrated", ownerPersona = owner))
                        }
                    }
                }
                MemoryJsonSnapshot(notes = notes, personalItems = personal, recurringRequests = recurring)
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    companion object {
        private const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    }
}
