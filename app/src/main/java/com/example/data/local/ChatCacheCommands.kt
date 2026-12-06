package com.example.data.local

import com.example.voice.BengaliCommandDictionary

/**
 * Pure Kotlin detector for voice or text commands that clear ONLY the chat history cache
 * (ChatMessageEntity) while keeping MemoryNoteEntity untouched.
 */
object ChatCacheCommands {

    fun isClearCacheCommand(input: String): Boolean {
        return BengaliCommandDictionary.isClearCacheCommand(input)
    }
}
