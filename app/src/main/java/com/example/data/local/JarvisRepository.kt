package com.example.data.local

import com.example.model.AppLanguage
import com.example.model.AssistantPersona
import com.example.model.CustomForbiddenItem
import com.example.model.MayaMoodPreset
import com.example.model.MemoryScopeFilter
import com.example.model.PersonaPromptBuilder
import com.example.voice.BengaliCommandDictionary
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisRepository(private val dao: JarvisDao) {

    val allNotesFlow: Flow<List<MemoryNoteEntity>> = dao.observeAllNotes()
    val allMessagesFlow: Flow<List<ChatMessageEntity>> = dao.observeAllMessages()
    val allPersonalMemoryFlow: Flow<List<PersonalMemoryEntity>> = dao.observeAllPersonalMemoryItems()

    suspend fun getAllNotesSnapshot(): List<MemoryNoteEntity> = dao.getAllNotesSnapshot()
    suspend fun getAllPersonalMemorySnapshot(): List<PersonalMemoryEntity> =
        dao.getAllPersonalMemorySnapshot()

    suspend fun addPersonalMemoryItem(
        text: String,
        listType: PersonalMemoryListType,
        polarity: String = "",
        source: String = "typed",
        language: String = "bn",
        optionalLink: String = "",
        ownerPersona: String = MemoryScopeFilter.OWNER_SHARED
    ): Long {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return -1L
        return dao.insertPersonalMemoryItem(
            PersonalMemoryEntity(
                text = cleaned,
                listName = listType.storageKey,
                polarity = polarity.trim().lowercase(Locale.ENGLISH),
                dateAdded = System.currentTimeMillis(),
                source = if (source == "spoken") "spoken" else "typed",
                language = if (language == "en") "en" else "bn",
                optionalLink = optionalLink.trim(),
                ownerPersona = MemoryScopeFilter.normalizeOwner(ownerPersona)
            )
        )
    }

    suspend fun updatePersonalMemoryItem(
        item: PersonalMemoryEntity,
        newText: String,
        newPolarity: String = item.polarity,
        newLink: String = item.optionalLink
    ) {
        val cleaned = newText.trim()
        if (cleaned.isEmpty()) return
        dao.updatePersonalMemoryItem(
            item.copy(
                text = cleaned,
                polarity = newPolarity.trim().lowercase(Locale.ENGLISH),
                optionalLink = newLink.trim()
            )
        )
    }

    suspend fun deletePersonalMemoryItemById(id: Long) {
        dao.deletePersonalMemoryItemById(id)
    }

    suspend fun getRecentMessages(limit: Int = 20): List<ChatMessageEntity> =
        dao.getRecentMessages(limit)

    suspend fun addNote(
        content: String,
        source: String = "manual",
        ownerPersona: String = MemoryScopeFilter.OWNER_SHARED
    ): Long {
        val cleaned = content.trim()
        if (cleaned.isEmpty()) return -1L
        val now = System.currentTimeMillis()
        return dao.insertNote(
            MemoryNoteEntity(
                content = cleaned,
                source = source,
                createdAt = now,
                updatedAt = now,
                ownerPersona = MemoryScopeFilter.normalizeOwner(ownerPersona)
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
     * Extracts memory note content when the user speaks or types memory commands in English or Bengali,
     * supporting prefixes ("Remember that...", "মনে করে রাখো..."), suffixes ("...মনে রাখো", "...সেভ করো"),
     * and natural spoken phrasing.
     */
    fun extractMemoryNoteIfPresent(input: String): String? {
        val normalized = BengaliCommandDictionary.normalizeTranscriptForAssistant(input)
        val trimmed = normalized.ifBlank { input.trim() }
        if (trimmed.isEmpty()) return null

        val englishPrefixes = listOf(
            "jarvis remember that ",
            "hey jarvis remember that ",
            "jarvis remember ",
            "hey jarvis remember ",
            "please remember that ",
            "please remember ",
            "remember that ",
            "remember this:",
            "remember this ",
            "don't forget that ",
            "do not forget that ",
            "don't forget ",
            "save this note:",
            "save this to memory:",
            "save to memory:",
            "save note:",
            "bookmark this:",
            "bookmark ",
            "note that ",
            "keep in mind that ",
            "remember "
        )

        val lower = trimmed.lowercase(Locale.ENGLISH)
        for (prefix in englishPrefixes) {
            if (lower.startsWith(prefix)) {
                val extracted = trimmed.substring(prefix.length).trim(' ', ':', ',', '-', '.', '।')
                if (extracted.length >= 2) return extracted
            }
        }

        val englishSuffixes = listOf(
            ", remember that",
            " remember that",
            ", remember this",
            " remember this",
            ", save this to memory",
            " save to memory",
            ", don't forget",
            " don't forget"
        )
        for (suffix in englishSuffixes) {
            if (lower.endsWith(suffix) && trimmed.length > suffix.length + 2) {
                val extracted = trimmed.substring(0, trimmed.length - suffix.length)
                    .trim(' ', ':', ',', '-', '.', '।')
                if (extracted.length >= 2) return extracted
            }
        }

        val bengaliPrefixes = (BengaliCommandDictionary.getRememberPrefixesBn() + listOf(
            "জারভিস মনে করে রাখো যে ",
            "জারভিস মনে করে রাখো ",
            "জারভিস মনে রাখো যে ",
            "জারভিস মনে রাখো ",
            "জারভিস মনে রাখবে ",
            "জারভিস সেভ করে রাখো ",
            "দয়া করে মনে রাখো ",
            "মনে করে রাখো যে ",
            "মনে করে রাখবে যে ",
            "মনে করে রাখো ",
            "মনে করে রাখবে ",
            "মনে করে রাখবেন ",
            "মনে করে রাখিস ",
            "মনে রাখো যে ",
            "মনে রেখো যে ",
            "মনে রাখবে যে ",
            "মনে রাখবেন যে ",
            "মনে রাখো ",
            "মনে রেখো ",
            "মনে রাখবে ",
            "মনে রাখবেন ",
            "মনে রাখিস ",
            "এটা মনে রাখো যে ",
            "এটা মনে করে রাখো ",
            "এটা মনে রাখো ",
            "এটা মনে রেখো ",
            "এটা সেভ করে রাখো ",
            "এটা সেভ করো ",
            "সেভ করে রাখো যে ",
            "সেভ করে রাখো ",
            "সেভ করো ",
            "নোট করে রাখো ",
            "নোট করো ",
            "বুকমার্ক করে রাখো ",
            "বুকমার্ক করো ",
            "মেমোরিতে সেভ করো ",
            "মেমোরিতে রাখো "
        )).distinct()
        for (prefix in bengaliPrefixes) {
            if (trimmed.startsWith(prefix)) {
                val extracted = trimmed.removePrefix(prefix).trim(' ', ':', ',', '-', '.', '।')
                if (extracted.length >= 2) return extracted
            }
        }

        val bengaliSuffixes = (BengaliCommandDictionary.getRememberSuffixesBn() + listOf(
            "এটা মনে করে রাখো",
            "এটা মনে রাখো",
            "এটা মনে রেখো",
            "এটা মনে রাখবে",
            "এটা সেভ করে রাখো",
            "এটা সেভ করো",
            "মনে করে রাখো",
            "মনে করে রাখবে",
            "মনে করে রাখবেন",
            "মনে করে রাখিস",
            "মনে রাখো",
            "মনে রেখো",
            "মনে রাখবে",
            "মনে রাখবেন",
            "মনে রাখিস",
            "সেভ করে রাখো",
            "নোট করে রাখো",
            "বুকমার্ক করে রাখো",
            "মেমোরিতে রাখো"
        )).distinct()
        val stripped = trimmed.trimEnd(' ', '.', '।', '!', '?')
        for (suffix in bengaliSuffixes) {
            if (stripped.endsWith(suffix) && stripped.length > suffix.length + 2) {
                val extracted = stripped.substring(0, stripped.length - suffix.length)
                    .trim(' ', ':', ',', '-', '.', '।')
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
        recentCrossProviderContext: List<ChatMessageEntity> = emptyList(),
        personalItems: List<PersonalMemoryEntity> = emptyList(),
        persona: AssistantPersona = AssistantPersona.JARVIS,
        mayaMood: MayaMoodPreset = MayaMoodPreset.DEFAULT,
        mayaMoods: Set<MayaMoodPreset> = setOf(mayaMood),
        mayaCustomMoodEnabled: Boolean = false,
        mayaCustomMoodDescription: String = "",
        mayaCustomForbiddenBehaviors: String = "",
        mayaCustomForbiddenItems: List<CustomForbiddenItem> = emptyList(),
        mayaBehaviorInstructions: String = "",
        activeSkillsBlock: String = "",
        recurringRequests: List<RecurringRequestItem> = emptyList(),
        sharedMemoryEnabled: Boolean = true,
        capabilitiesBlock: String = ""
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val scopedNotes = notes.filter {
            MemoryScopeFilter.isVisible(it.ownerPersona, persona, sharedMemoryEnabled)
        }
        val scopedPersonal = personalItems.filter {
            MemoryScopeFilter.isVisible(it.ownerPersona, persona, sharedMemoryEnabled)
        }
        val scopedRecurring = recurringRequests.filter {
            MemoryScopeFilter.isVisible(it.ownerPersona, persona, sharedMemoryEnabled)
        }
        val notesBlock = if (scopedNotes.isEmpty()) {
            "No saved memory notes yet."
        } else {
            scopedNotes.mapIndexed { idx, note ->
                val dateStr = formatter.format(Date(note.updatedAt))
                "${idx + 1}. [$dateStr] ${note.content}"
            }.joinToString("\n")
        }

        val personaLabel = if (persona == AssistantPersona.MAYA) "Maya" else "Jarvis"
        val builder = StringBuilder()
        if (persona == AssistantPersona.MAYA) {
            builder.appendLine(
                PersonaPromptBuilder.buildMayaInstructions(
                    language = language,
                    activeMoods = mayaMoods.ifEmpty { setOf(mayaMood) },
                    customMoodEnabled = mayaCustomMoodEnabled,
                    customMoodDescription = mayaCustomMoodDescription,
                    customForbiddenBehaviors = mayaCustomForbiddenBehaviors,
                    customForbiddenItems = mayaCustomForbiddenItems,
                    behaviorInstructions = mayaBehaviorInstructions
                )
            )
        } else {
            val langInstruction = when (language) {
                AppLanguage.ENGLISH ->
                    "Respond immediately in natural, concise spoken English (1-3 short sentences unless more detail is requested)."
                AppLanguage.BENGALI ->
                    "Always respond immediately in natural, conversational Bengali (বাংলা), keeping spoken replies short and direct (1-3 sentences unless more detail is requested)."
            }
            val identityRule = when (language) {
                AppLanguage.ENGLISH ->
                    "STRICT IDENTITY RULE: Your ONLY name and identity is Jarvis, the user's personal assistant (never a generic API). NEVER refer to yourself as Gemini, ChatGPT, GPT, Claude, DeepSeek, Grok, Llama, Google, OpenAI, Anthropic, or any API/model name. If you cannot do something, say 'Sir, I could not keep/do that because:' and give the honest reason. Never fabricate details about past events or news."
                AppLanguage.BENGALI ->
                    "STRICT IDENTITY RULE: তোমার একমাত্র নাম জারভিস (Jarvis), ব্যবহারকারীর ব্যক্তিগত সহকারী (কোনো সাধারণ API নয়)। কখনোই নিজেকে জেমিনি, চ্যাটজিপিটি, ক্লড, ডিপসিক বা কোনো API/মডেলের নামে পরিচয় দেবে না। কিছু না পারলে বলবে: 'স্যার, আমি এই কারণে রাখতে পারিনি:' এবং সত্যিকারের কারণ জানাবে। পুরনো ঘটনা বা নিউজ নিয়ে কখনো বানিয়ে কিছু বলবে না।"
            }
            builder.appendLine("You are Jarvis, a fast real-time multimodal voice assistant on the user's Android phone.")
            builder.appendLine(identityRule)
            builder.appendLine(langInstruction)
            builder.appendLine(com.example.model.AssistantBehaviorRules.sharedRulesBlock(language))
            builder.appendLine(com.example.model.MayaBehaviorConfig.emergencyRuleBlock(language))
        }
        builder.appendLine("When camera or screen frames are shared, look at them carefully—read visible text accurately and answer directly about what is on the camera or screen.")
        if (activeSkillsBlock.isNotBlank()) {
            builder.appendLine()
            builder.appendLine(activeSkillsBlock)
        }
        if (capabilitiesBlock.isNotBlank()) {
            builder.appendLine()
            builder.appendLine(capabilitiesBlock)
        }
        builder.appendLine()
        val scopeHeader = if (sharedMemoryEnabled) {
            "SHARED ACROSS JARVIS & MAYA"
        } else {
            "SEPARATE SCOPE FOR ${personaLabel.uppercase(Locale.ENGLISH)}"
        }
        builder.appendLine("=== USER'S SAVED MEMORY NOTES ($scopeHeader) ===")
        builder.appendLine(notesBlock)
        if (scopedPersonal.isNotEmpty()) {
            builder.appendLine()
            builder.appendLine("=== USER'S PERSONAL MEMORY LISTS (Likes/Dislikes, Knowledge, Learn Mode) ===")
            scopedPersonal.take(40).forEach { item ->
                val dateStr = formatter.format(Date(item.dateAdded))
                val pol = if (item.polarity.isNotBlank()) " [${item.polarity}]" else ""
                builder.appendLine("- [${item.listName}$pol | $dateStr | ${item.source}] ${item.text}")
            }
        }
        if (scopedRecurring.isNotEmpty()) {
            builder.appendLine()
            builder.appendLine("=== USER'S RECURRING REQUESTS (SAVED IN memory.json) ===")
            scopedRecurring.take(25).forEach { req ->
                val hint = if (req.scheduleHint.isNotBlank()) " (${req.scheduleHint})" else ""
                builder.appendLine("- ${req.text}$hint")
            }
        }
        builder.appendLine("==================================================================")
        builder.appendLine("If the user asks you to remember, save, or bookmark something, briefly confirm you saved it as $personaLabel and answer naturally.")

        if (recentCrossProviderContext.isNotEmpty()) {
            builder.appendLine()
            builder.appendLine("=== RECENT CONVERSATION CONTEXT (CONTINUE SEAMLESSLY AS ${personaLabel.uppercase(Locale.ENGLISH)}) ===")
            recentCrossProviderContext.takeLast(12).forEach { msg ->
                val speaker = if (msg.role == "user") "User" else personaLabel
                builder.appendLine("$speaker: ${msg.content}")
            }
        }

        return builder.toString().trim()
    }
}
