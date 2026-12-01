package com.example.data.local

import com.example.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisRepository(private val dao: JarvisDao) {

    val allNotesFlow: Flow<List<MemoryNoteEntity>> = dao.observeAllNotes()
    val allMessagesFlow: Flow<List<ChatMessageEntity>> = dao.observeAllMessages()

    suspend fun getAllNotesSnapshot(): List<MemoryNoteEntity> = dao.getAllNotesSnapshot()

    suspend fun getRecentMessages(limit: Int = 20): List<ChatMessageEntity> =
        dao.getRecentMessages(limit)

    suspend fun addNote(content: String, source: String = "manual"): Long {
        val cleaned = content.trim()
        if (cleaned.isEmpty()) return -1L
        val now = System.currentTimeMillis()
        return dao.insertNote(
            MemoryNoteEntity(
                content = cleaned,
                source = source,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateNote(note: MemoryNoteEntity, newContent: String) {
        val cleaned = newContent.trim()
        if (cleaned.isEmpty()) return
        dao.updateNote(
            note.copy(
                content = cleaned,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteNoteById(id: Long) {
        dao.deleteNoteById(id)
    }

    suspend fun addMessage(
        role: String,
        content: String,
        providerId: String,
        modelName: String,
        languageCode: String
    ): Long {
        return dao.insertMessage(
            ChatMessageEntity(
                role = role,
                content = content.trim(),
                providerId = providerId,
                modelName = modelName,
                languageCode = languageCode,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearChatHistory() {
        dao.clearAllMessages()
    }

    /**
     * Extracts memory note content when the user speaks or types phrases like
     * "Remember that ...", "Remember ...", "Don't forget that ...", or Bengali
     * "মনে রাখো ...", "মনে রাখবে ...", "নোট করো ...".
     */
    fun extractMemoryNoteIfPresent(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val englishPrefixes = listOf(
            "jarvis remember that ",
            "hey jarvis remember that ",
            "please remember that ",
            "remember that ",
            "don't forget that ",
            "do not forget that ",
            "save this note:",
            "save note:",
            "note that ",
            "remember "
        )

        val lower = trimmed.lowercase(Locale.ENGLISH)
        for (prefix in englishPrefixes) {
            if (lower.startsWith(prefix)) {
                val extracted = trimmed.substring(prefix.length).trim()
                if (extracted.length >= 2) return extracted
            }
        }

        val bengaliPrefixes = listOf(
            "জারভিস মনে রাখো ",
            "জারভিস মনে রাখবে ",
            "মনে রাখো যে ",
            "মনে রাখবে যে ",
            "মনে রাখো ",
            "মনে রাখবে ",
            "নোট করে রাখো ",
            "নোট করো ",
            "সেভ করে রাখো "
        )
        for (prefix in bengaliPrefixes) {
            if (trimmed.startsWith(prefix)) {
                val extracted = trimmed.removePrefix(prefix).trim()
                if (extracted.length >= 2) return extracted
            }
        }

        return null
    }

    /**
     * Builds the system instruction injected before EVERY request (including after provider switches)
     * so every AI provider sees all saved user notes and responds in the selected language.
     */
    fun buildSystemPrompt(
        language: AppLanguage,
        notes: List<MemoryNoteEntity>,
        recentCrossProviderContext: List<ChatMessageEntity> = emptyList()
    ): String {
        val langInstruction = when (language) {
            AppLanguage.ENGLISH ->
                "Respond in clear, natural English. Keep spoken replies concise and helpful unless asked for detail."
            AppLanguage.BENGALI ->
                "Always respond in natural, conversational Bengali (বাংলা). Keep spoken replies concise and helpful unless asked for detail."
        }

        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val notesBlock = if (notes.isEmpty()) {
            "No saved memory notes yet."
        } else {
            notes.mapIndexed { idx, note ->
                val dateStr = formatter.format(Date(note.updatedAt))
                "${idx + 1}. [$dateStr] ${note.content}"
            }.joinToString("\n")
        }

        val builder = StringBuilder()
        builder.appendLine("You are Jarvis, a personal, attentive voice assistant running on the user's phone.")
        builder.appendLine(langInstruction)
        builder.appendLine()
        builder.appendLine("=== USER'S SAVED MEMORY NOTES (ALWAYS CONSULT BEFORE ANSWERING) ===")
        builder.appendLine(notesBlock)
        builder.appendLine("==================================================================")
        builder.appendLine("If the user just asked you to remember something, briefly confirm you noted it and answer naturally.")

        if (recentCrossProviderContext.isNotEmpty()) {
            builder.appendLine()
            builder.appendLine("=== RECENT CONVERSATION CONTEXT (CONTINUE SEAMLESSLY) ===")
            recentCrossProviderContext.takeLast(12).forEach { msg ->
                val speaker = if (msg.role == "user") "User" else "Jarvis (${msg.providerId})"
                builder.appendLine("$speaker: ${msg.content}")
            }
        }

        return builder.toString().trim()
    }
}
