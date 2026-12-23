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
            "আমার পছন্দ", "আমার খুব পছন্দ", "আমি পছন্দ করি", "আমার প্রিয়", "আমার ভালো লাগে",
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

    companion object {
        private const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    }
}
