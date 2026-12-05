package com.example.data.local

import java.util.Locale

/**
 * Pure Kotlin detector for voice or text commands that clear ONLY the chat history cache
 * (ChatMessageEntity) while keeping MemoryNoteEntity untouched.
 */
object ChatCacheCommands {

    private val exactCommandsEn = setOf(
        "clear cache",
        "clean cache",
        "clear the cache",
        "clean the cache",
        "clear my cache",
        "clean my cache",
        "clear chat cache",
        "clean chat cache",
        "jarvis clear cache",
        "jarvis clean cache",
        "hey jarvis clear cache",
        "hey jarvis clean cache",
        "please clear cache",
        "please clean cache",
        "please clear the cache",
        "please clean the cache"
    )

    private val exactCommandsBn = setOf(
        "ক্যাশ ক্লিন করো",
        "ক্যাশ ক্লিন কর",
        "ক্যাশ ক্লিন করুন",
        "ক্যাশ ক্লিয়ার করো",
        "ক্যাশ ক্লিয়ার কর",
        "ক্যাশ ক্লিয়ার করুন",
        "জারভিস ক্যাশ ক্লিন করো",
        "জারভিস ক্যাশ ক্লিয়ার করো",
        "চ্যাট ক্যাশ ক্লিন করো",
        "চ্যাট ক্যাশ ক্লিয়ার করো",
        "দয়া করে ক্যাশ ক্লিন করো",
        "ক্যাশ পরিষ্কার করো",
        "ক্যাশ মুছে ফেলো"
    )

    fun isClearCacheCommand(input: String): Boolean {
        val trimmed = input.trim()
            .trimEnd('.', '।', '!', '?', ',', ';', ':')
            .replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return false

        val lowerEn = trimmed.lowercase(Locale.ENGLISH)
        if (lowerEn in exactCommandsEn || trimmed in exactCommandsBn) {
            return true
        }

        // Handle mild STT variations such as "clear cache now" / "ক্যাশ ক্লিন করো তো"
        if (lowerEn.startsWith("clear cache ") || lowerEn.startsWith("clean cache ")) {
            return lowerEn.length <= 28
        }
        if (trimmed.startsWith("ক্যাশ ক্লিন করো") || trimmed.startsWith("ক্যাশ ক্লিয়ার করো")) {
            return trimmed.length <= 32
        }

        return false
    }
}
