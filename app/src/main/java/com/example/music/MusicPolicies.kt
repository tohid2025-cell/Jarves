package com.example.music

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * Saved user-entered music webpage link (e.g., https://m.youtube.com).
 * Jarvis never embeds or downloads copyrighted media; it only opens links entered by the user.
 */
data class MusicWebLink(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val url: String
)

object MusicUrlPolicy {
    const val DEFAULT_PAUSE_SECONDS = 5
    const val ALT_PAUSE_SECONDS = 10
    const val MAX_SAVED_LINKS = 12

    fun sanitizePauseSeconds(raw: Int): Int =
        if (raw == ALT_PAUSE_SECONDS) ALT_PAUSE_SECONDS else DEFAULT_PAUSE_SECONDS

    /**
     * Validates and normalizes a user-entered HTTP/HTTPS URL.
     * Returns null for empty, malformed, or unsafe schemes (javascript:, file:, content:, data:).
     */
    fun normalizeAndValidate(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (!trimmed.contains("://")) "https://$trimmed" else trimmed
        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "https" && scheme != "http") return null
            val host = uri.host?.trim().orEmpty()
            if (host.isEmpty() || !host.contains('.')) return null
            uri.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun deriveLabelFromUrl(url: String): String = try {
        val host = URI(url).host.orEmpty().removePrefix("www.")
        host.ifBlank { "Music Link" }
    } catch (_: Exception) {
        "Music Link"
    }

    fun encodeLinks(links: List<MusicWebLink>): String {
        val array = JSONArray()
        for (link in links.take(MAX_SAVED_LINKS)) {
            array.put(
                JSONObject().apply {
                    put("id", link.id)
                    put("label", link.label.trim().take(60))
                    put("url", link.url)
                }
            )
        }
        return array.toString()
    }

    fun decodeLinks(rawJson: String): List<MusicWebLink> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val validUrl = normalizeAndValidate(obj.optString("url")) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val label = obj.optString("label").ifBlank { deriveLabelFromUrl(validUrl) }
                    add(MusicWebLink(id = id, label = label, url = validUrl))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

sealed class MusicVoiceCommand {
    data class PlaySong(val query: String) : MusicVoiceCommand()
    data object Pause : MusicVoiceCommand()
    data object Stop : MusicVoiceCommand()
    data object Resume : MusicVoiceCommand()
    data object Next : MusicVoiceCommand()
    data class SearchWeb(val query: String) : MusicVoiceCommand()
}

/**
 * Deterministic EN/BN voice command parser for both Jarvis and Maya.
 * Supports play <song>, pause, resume, stop, next, and search <query> inside the mini webpage.
 */
object MusicVoiceCommandParser {

    private val PAUSE_EXACT = setOf(
        "pause music", "pause song", "pause the music", "pause the song", "pause playback",
        "গান পজ করো", "মিউজিক পজ করো", "গান থামাও একটু", "মিউজিক একটু থামাও", "পজ করো", "পজ"
    )
    private val STOP_EXACT = setOf(
        "stop music", "stop song", "stop the music", "stop the song", "stop playing", "turn off music",
        "close music", "গান বন্ধ করো", "মিউজিক বন্ধ করো", "গান থামাও", "মিউজিক থামাও", "গান বন্ধ"
    )
    private val RESUME_EXACT = setOf(
        "resume music", "resume song", "continue music", "continue playing", "play again",
        "গান আবার চালাও", "মিউজিক চালু করো", "আবার চালাও", "গান চালু করো"
    )
    private val NEXT_EXACT = setOf(
        "next song", "next track", "next music", "play next song", "skip song", "next",
        "পরের গান", "পরবর্তী গান", "নেক্সট গান", "পরের গান চালাও", "আরেকটা গান দাও"
    )

    private val SEARCH_PREFIXES_EN = listOf(
        "search in music webpage for ",
        "search music webpage for ",
        "search in webpage for ",
        "search on webpage for ",
        "search music for ",
        "search song ",
        "search for song ",
        "search in music for "
    )

    private val PLAY_PREFIXES_EN = listOf(
        "play the song ",
        "play song ",
        "play music ",
        "play track ",
        "play "
    )

    fun parse(rawUtterance: String): MusicVoiceCommand? {
        val cleaned = rawUtterance
            .trim()
            .replace(Regex("[।,?!.;:\"'()\\[\\]]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.length > 100) return null

        val lower = cleaned.lowercase(Locale.ROOT)
        // Strip optional leading wake/persona names for direct commands
        val stripped = lower
            .removePrefix("jarvis ")
            .removePrefix("maya ")
            .removePrefix("জার্ভিস ")
            .removePrefix("মায়া ")
            .trim()

        if (stripped in PAUSE_EXACT) return MusicVoiceCommand.Pause
        if (stripped in STOP_EXACT) return MusicVoiceCommand.Stop
        if (stripped in RESUME_EXACT) return MusicVoiceCommand.Resume
        if (stripped in NEXT_EXACT) return MusicVoiceCommand.Next

        for (prefix in SEARCH_PREFIXES_EN) {
            if (stripped.startsWith(prefix)) {
                val query = stripped.removePrefix(prefix).trim()
                if (query.isNotEmpty()) return MusicVoiceCommand.SearchWeb(query)
            }
        }

        // Bangla search inside webpage: "ওয়েবপেজে <query> সার্চ করো" / "মিউজিকে <query> খুঁজো"
        val bnSearchRegex = Regex("^(?:ওয়েবপেজে|মিউজিক ওয়েবপেজে|মিউজিকে|গানে)\\s+(.+?)\\s+(?:সার্চ করো|খুঁজো|খোঁজো|সার্চ দাও)$")
        bnSearchRegex.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return MusicVoiceCommand.SearchWeb(it)
        }
        val bnSearchAltRegex = Regex("^(?:সার্চ করো|খুঁজো)\\s+(.+?)\\s+(?:ওয়েবপেজে|মিউজিকে)$")
        bnSearchAltRegex.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return MusicVoiceCommand.SearchWeb(it)
        }

        for (prefix in PLAY_PREFIXES_EN) {
            if (stripped.startsWith(prefix)) {
                val query = stripped.removePrefix(prefix).trim()
                // Ignore generic non-music phrases like "play a game" or "play maya"
                if (query.isNotEmpty() && query !in setOf("a game", "game", "with me", "maya", "jarvis", "music", "song")) {
                    return MusicVoiceCommand.PlaySong(query)
                }
            }
        }

        // Bangla play song: "<song> গান চালাও" / "<song> বাজাও" / "গান চালাও <song>"
        val bnPlaySuffix = Regex("^(.+?)\\s+(?:গানটি|গানটা|গান|মিউজিক)\\s+(?:চালাও|বাজাও|প্লে করো|দাও)$")
        bnPlaySuffix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty() && it !in setOf("একটা", "কোনো", "আমার", "ভালো", "আবার")
        }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }
        val bnPlayPrefix = Regex("^(?:গান চালাও|গান বাজাও|প্লে করো)\\s+(.+)$")
        bnPlayPrefix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }

        return null
    }
}

/**
 * Coordinates two critical runtime guarantees:
 * 1) Pause music whenever Jarvis or Maya speaks, and resume automatically afterward
 *    (unless the user manually stopped/paused it).
 * 2) Mute the assistant mic during detected webpage ads ONLY when [muteMicDuringAdsEnabled] is ON.
 */
class MusicPlaybackStateMachine {
    private var pausedByAssistantSpeech = false
    private var manuallyStopped = false
    private var adCurrentlyDetected = false
    private var muteMicDuringAdsEnabled = false

    val isMicMutedForAd: Boolean
        get() = muteMicDuringAdsEnabled && adCurrentlyDetected

    fun onAssistantSpeechStarted(isMusicCurrentlyPlaying: Boolean): Boolean {
        if (manuallyStopped || !isMusicCurrentlyPlaying) return false
        pausedByAssistantSpeech = true
        return true // caller should pause music now
    }

    fun onAssistantSpeechFinished(): Boolean {
        val shouldResume = pausedByAssistantSpeech && !manuallyStopped
        pausedByAssistantSpeech = false
        return shouldResume // caller should resume music now
    }

    fun onUserManualPlay() {
        manuallyStopped = false
        pausedByAssistantSpeech = false
    }

    fun onUserManualStopOrPause() {
        manuallyStopped = true
        pausedByAssistantSpeech = false
    }

    fun onMuteMicDuringAdsChanged(enabled: Boolean): Boolean {
        muteMicDuringAdsEnabled = enabled
        return isMicMutedForAd
    }

    fun onAdPlaybackDetected(isAdPlaying: Boolean): Boolean {
        adCurrentlyDetected = isAdPlaying
        return isMicMutedForAd
    }

    fun onWebPageClosed(): Boolean {
        adCurrentlyDetected = false
        pausedByAssistantSpeech = false
        return isMicMutedForAd // always false after closing
    }
}
