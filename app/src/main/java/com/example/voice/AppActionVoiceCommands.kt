package com.example.voice

import com.example.skills.SkillCatalogEntry
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin parser for v2.56 FIX 5 & 6 voice commands:
 * - In-app update check ("আপডেট আছে কিনা দেখো" / "check for update")
 * - In-app update download & show Install button ("ইনস্টল করো" / "install update")
 * - Voice skill download ("এই স্কিলটা ডাউনলোড করো" / "download <skill> skill")
 */
object AppActionVoiceCommands {

    sealed interface Command {
        data object CheckUpdate : Command
        data object InstallUpdate : Command
        data class DownloadSkill(val query: String) : Command
    }

    private val UPDATE_CHECK_PHRASES = listOf(
        "আপডেট আছে কিনা", "আপডেট আছে কি", "আপডেট চেক", "নতুন আপডেট", "আপডেট দেখো",
        "কোনো আপডেট", "কোন আপডেট", "আপডেট হয়েছে কি",
        "check for update", "check update", "any update", "is there an update",
        "new update", "update available", "update check"
    )

    private val UPDATE_INSTALL_PHRASES = listOf(
        "ইনস্টল করো", "ইনস্টল কর", "ইনস্টল দাও", "আপডেট ইনস্টল", "ডাউনলোড করে ইনস্টল",
        "আপডেট আছে, ডাউনলোড করো", "আপডেট আছে ডাউনলোড করো", "ডাউনলোড করো",
        "আপডেট করো", "আপডেট দাও", "আপডেট নামাও", "আপডেট ডাউনলোড",
        "install update", "install it", "install now", "update now",
        "download update", "download and install"
    )

    private val SKILL_DOWNLOAD_HINTS = listOf(
        "স্কিলটা ডাউনলোড", "স্কিলটি ডাউনলোড", "স্কিল ডাউনলোড", "ডাউনলোড করো স্কিল",
        "download skill", "download this skill", "get this skill", "install skill"
    )

    private val SKILL_FILLER_TOKENS = setOf(
        "এই", "স্কিলটা", "স্কিলটি", "স্কিল", "ডাউনলোড", "করো", "কর", "দাও", "নামাও",
        "download", "install", "get", "this", "the", "a", "skill", "please", "ei", "koro"
    )

    fun parse(rawText: String): Command? {
        if (rawText.isBlank()) return null
        val norm = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

        // Check skill download intent first when "skill"/"স্কিল" is explicitly mentioned
        if (norm.contains("স্কিল") || norm.contains("skill")) {
            val hasDownloadVerb = SKILL_DOWNLOAD_HINTS.any { norm.contains(it) } ||
                ((norm.contains("ডাউনলোড") || norm.contains("download") || norm.contains("ইনস্টল") || norm.contains("install")) &&
                    (norm.contains("স্কিল") || norm.contains("skill")))
            if (hasDownloadVerb) {
                val cleanedQuery = norm
                    .replace(Regex("[.,!?।\"'`]+"), " ")
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() && it !in SKILL_FILLER_TOKENS }
                    .joinToString(" ")
                    .trim()
                return Command.DownloadSkill(cleanedQuery)
            }
        }

        if (UPDATE_INSTALL_PHRASES.any { norm.contains(it) }) {
            return Command.InstallUpdate
        }

        if (UPDATE_CHECK_PHRASES.any { norm.contains(it) }) {
            return Command.CheckUpdate
        }

        return null
    }

    /**
     * Matches a verified catalog skill from a voice query (by id, EN/BN name, or keyword).
     * Never returns unavailable non-200 entries.
     */
    fun findCatalogSkillForVoice(
        query: String,
        catalog: List<SkillCatalogEntry>,
        unavailableIds: Set<String>
    ): SkillCatalogEntry? {
        val available = catalog.filter { it.id !in unavailableIds }
        if (available.isEmpty()) return null
        val q = Normalizer.normalize(query.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            // Deictic "এই স্কিলটা ডাউনলোড করো" without a name -> match nothing ambiguous unless only 1 exists
            return available.singleOrNull()
        }
        val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        return available.firstOrNull { entry ->
            entry.id.lowercase(Locale.ROOT) == q ||
                entry.nameEn.lowercase(Locale.ROOT).contains(q) ||
                entry.nameBn.lowercase(Locale.ROOT).contains(q)
        } ?: available.firstOrNull { entry ->
            val hay = buildString {
                append(entry.id).append(' ')
                append(entry.nameEn).append(' ')
                append(entry.nameBn).append(' ')
                append(entry.keywords.joinToString(" "))
            }.lowercase(Locale.ROOT)
            tokens.isNotEmpty() && tokens.any { hay.contains(it) }
        }
    }
}
