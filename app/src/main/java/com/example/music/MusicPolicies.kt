package com.example.music

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * Saved user-entered music webpage link (e.g., https://m.youtube.com/playlist?list=...).
 * Jarvis never injects scripts, reads DOM playlists, downloads media, or clicks webpage songs.
 */
data class MusicWebLink(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val url: String
) {
    val isYouTubePlaylist: Boolean
        get() = MusicUrlPolicy.isYouTubePlaylistUrl(url)
}

enum class MusicControlResetReason(val code: String) {
    PAGE_CLOSED("PAGE_CLOSED"),
    APP_BACKGROUNDED("APP_BACKGROUNDED"),
    PAGE_RELOADED("PAGE_RELOADED");

    fun toDiagnosticDetail(host: String, title: String): String {
        val safeHost = host.trim().ifBlank { "unknown" }.take(80)
        val safeTitle = title.trim().ifBlank { "untitled" }.take(80)
        return "reason=$code, host=$safeHost, title=$safeTitle"
    }
}

sealed class MusicTransportResult {
    data object HandledLocal : MusicTransportResult()
    data object HandledMediaSession : MusicTransportResult()
    data class UnavailableNoSession(val reasonCode: String) : MusicTransportResult()
}

object MusicUrlPolicy {
    const val DEFAULT_PAUSE_SECONDS = 5
    const val ALT_PAUSE_SECONDS = 10
    const val MAX_SAVED_LINKS = 12

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be"
    )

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

    /**
     * Pure classifier detecting YouTube playlist links on youtube.com, m.youtube.com,
     * music.youtube.com, or youtu.be carrying a `list=` query parameter or `/playlist` path.
     */
    fun isYouTubePlaylistUrl(rawUrl: String): Boolean {
        val normalized = normalizeAndValidate(rawUrl) ?: return false
        return try {
            val uri = URI(normalized)
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            if (host !in YOUTUBE_HOSTS) return false
            val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
            val query = uri.rawQuery.orEmpty()
            val hasListParam = query
                .split('&')
                .any { part ->
                    val kv = part.split('=', limit = 2)
                    kv.size == 2 && kv[0].equals("list", ignoreCase = true) && kv[1].isNotBlank()
                }
            val isPlaylistPath = path == "/playlist" || path.startsWith("/playlist/")
            hasListParam || isPlaylistPath
        } catch (_: Exception) {
            false
        }
    }

    fun extractSafeHost(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "unknown"
        return try {
            URI(rawUrl).host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty().ifBlank { "unknown" }
        } catch (_: Exception) {
            "unknown"
        }
    }

    fun deriveLabelFromUrl(url: String): String = try {
        val host = URI(url).host.orEmpty().removePrefix("www.")
        when {
            isYouTubePlaylistUrl(url) -> "YouTube Playlist"
            host.isNotBlank() -> host
            else -> "Music Link"
        }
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
    data object Previous : MusicVoiceCommand()

    /**
     * Policy-blocked request attempting to search inside the webpage, read a playlist list,
     * or auto-click a song item inside the corner webpage (v2.34 zero-DOM policy).
     */
    data class BlockedWebAction(val query: String) : MusicVoiceCommand()
}

/**
 * Deterministic EN/BN voice command parser for both Jarvis and Maya (v2.34):
 * - "থামাও", "গান থামাও", "মিউজিক থামাও" -> [MusicVoiceCommand.Pause] (keeps page open for resume)
 * - "বন্ধ করো", "গান বন্ধ করো", "stop music" -> [MusicVoiceCommand.Stop] (closes/stops completely)
 * - "আবার চালাও" -> [MusicVoiceCommand.Resume]
 * - "পরেরটা দাও" -> [MusicVoiceCommand.Next]
 * - Any webpage search / playlist reading / auto-click request -> [MusicVoiceCommand.BlockedWebAction]
 */
object MusicVoiceCommandParser {

    private val PAUSE_EXACT = setOf(
        "pause music", "pause song", "pause the music", "pause the song", "pause playback", "pause",
        "থামাও", "গান থামাও", "মিউজিক থামাও", "গান পজ করো", "মিউজিক পজ করো",
        "গান থামাও একটু", "মিউজিক একটু থামাও", "পজ করো", "পজ"
    )
    private val STOP_EXACT = setOf(
        "stop music", "stop song", "stop the music", "stop the song", "stop playing",
        "turn off music", "close music", "stop",
        "বন্ধ করো", "গান বন্ধ করো", "মিউজিক বন্ধ করো", "গান বন্ধ"
    )
    private val RESUME_EXACT = setOf(
        "resume music", "resume song", "continue music", "continue playing", "play again", "resume",
        "গান আবার চালাও", "মিউজিক চালু করো", "আবার চালাও", "গান চালু করো"
    )
    private val NEXT_EXACT = setOf(
        "next song", "next track", "next music", "play next song", "skip song", "next",
        "পরের গান", "পরবর্তী গান", "নেক্সট গান", "পরের গান চালাও", "আরেকটা গান দাও",
        "পরেরটা দাও", "পরেরটা", "পরের গান দাও"
    )
    private val PREVIOUS_EXACT = setOf(
        "previous song", "previous track", "previous music", "play previous song", "previous", "prev",
        "আগের গান", "পূর্ববর্তী গান", "আগের গান চালাও", "আগেরটা দাও", "আগেরটা", "আগের গান দাও"
    )

    private val SEARCH_PREFIXES_EN = listOf(
        "search in music webpage for ",
        "search music webpage for ",
        "search in webpage for ",
        "search on webpage for ",
        "search playlist for ",
        "search youtube for ",
        "search music for ",
        "search song ",
        "search for song ",
        "search in music for ",
        "read playlist",
        "auto click song",
        "click song "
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
        if (stripped in PREVIOUS_EXACT) return MusicVoiceCommand.Previous

        for (prefix in SEARCH_PREFIXES_EN) {
            if (stripped.startsWith(prefix)) {
                val query = stripped.removePrefix(prefix).trim()
                return MusicVoiceCommand.BlockedWebAction(query)
            }
        }

        // Bangla webpage search / list reading / auto-click — always blocked by policy (v2.34)
        val bnSearchRegex = Regex("^(?:ওয়েবপেজে|মিউজিক ওয়েবপেজে|মিউজিকে|গানে|প্লেলিস্টে)\\s+(.+?)\\s+(?:সার্চ করো|খুঁজো|খোঁজো|সার্চ দাও|ক্লিক করো)$")
        bnSearchRegex.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.let {
            return MusicVoiceCommand.BlockedWebAction(it)
        }
        val bnSearchAltRegex = Regex("^(?:সার্চ করো|খুঁজো)\\s+(.+?)\\s+(?:ওয়েবপেজে|মিউজিকে|প্লেলিস্টে)$")
        bnSearchAltRegex.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.let {
            return MusicVoiceCommand.BlockedWebAction(it)
        }
        if (stripped.contains("প্লেলিস্ট পড়") || stripped.contains("তালিকা পড়") || stripped.contains("অটো ক্লিক")) {
            return MusicVoiceCommand.BlockedWebAction(stripped)
        }

        for (prefix in PLAY_PREFIXES_EN) {
            if (stripped.startsWith(prefix)) {
                val query = stripped.removePrefix(prefix).trim()
                if (query.isNotEmpty() && query !in setOf("a game", "game", "with me", "maya", "jarvis")) {
                    return MusicVoiceCommand.PlaySong(query)
                }
            }
        }

        // Bare music requests without naming a song -> PlaySong("") so ViewModel asks "Which song?" / "কোন গান?"
        if (stripped in setOf(
                "গান চালাও", "গান বাজাও", "গানটা চালাও", "গানটি চালাও",
                "একটা গান চালাও", "একটা গান বাজাও", "কোনো গান চালাও", "কোন গান চালাও",
                "মিউজিক চালাও", "মিউজিক বাজাও", "গান দাও", "একটা গান দাও",
                "ekta gan chalao", "ekta gaan chalao", "gan chalao", "gaan chalao", "gan bajao", "gaan bajao",
                "play", "play a song", "play song", "play music", "play a track", "play track", "play some music"
            )
        ) {
            return MusicVoiceCommand.PlaySong("")
        }

        val bnPlaySuffix = Regex("^(.+?)\\s+(?:গানটি|গানটা|গান|মিউজিক)\\s+(?:চালাও|বাজাও|প্লে করো|চালান|দাও)$")
        bnPlaySuffix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty() && it !in setOf("আমার", "ভালো", "আবার")
        }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }
        val bnPlaySimpleSuffix = Regex("^(.+?)\\s+(?:চালাও|বাজাও|প্লে করো|চালান)$")
        bnPlaySimpleSuffix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty() && it !in setOf("আবার", "পরের", "আগের")
        }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }
        val bnPlayPrefix = Regex("^(?:গান চালাও|গান বাজাও|প্লে করো|চালাও|বাজাও)\\s+(.+)$")
        bnPlayPrefix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty()
        }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }
        val banglishPlaySuffix = Regex("^(.+?)\\s+(?:play koro|play dao|play|chalao|bajao)$")
        banglishPlaySuffix.find(stripped)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.isNotEmpty() && it !in setOf("a game", "game")
        }?.let {
            return MusicVoiceCommand.PlaySong(it)
        }

        return null
    }
}

/**
 * Coordinates safe zero-injection playback state (v2.34):
 * - Tracks [controlReady] and [lastResetReason] across open/close/background/reload.
 * - Pauses music while Jarvis or Maya speaks and resumes afterward unless manually paused/stopped.
 * - Keeps ad-mic-mute safely inactive whenever zero-DOM policy disables DOM ad observation.
 */
class MusicPlaybackStateMachine {
    private var pausedByAssistantSpeech = false
    private var manuallyStopped = false
    private var adCurrentlyDetected = false
    private var muteMicDuringAdsEnabled = false

    var controlReady: Boolean = false
        private set

    var lastResetReason: MusicControlResetReason? = null
        private set

    val isMicMutedForAd: Boolean
        get() = muteMicDuringAdsEnabled && adCurrentlyDetected

    fun onPageOpened() {
        controlReady = false
        lastResetReason = null
        pausedByAssistantSpeech = false
        manuallyStopped = false
        adCurrentlyDetected = false
    }

    fun onAssistantSpeechStarted(isMusicCurrentlyPlaying: Boolean): Boolean {
        if (manuallyStopped || !isMusicCurrentlyPlaying) return false
        pausedByAssistantSpeech = true
        return true
    }

    fun onAssistantSpeechFinished(): Boolean {
        val shouldResume = pausedByAssistantSpeech && !manuallyStopped
        pausedByAssistantSpeech = false
        return shouldResume
    }

    fun onUserManualPlay() {
        controlReady = true
        lastResetReason = null
        manuallyStopped = false
        pausedByAssistantSpeech = false
    }

    fun onUserManualStopOrPause() {
        manuallyStopped = true
        pausedByAssistantSpeech = false
    }

    fun isManuallyStopped(): Boolean = manuallyStopped

    fun onMuteMicDuringAdsChanged(enabled: Boolean): Boolean {
        muteMicDuringAdsEnabled = enabled
        return isMicMutedForAd
    }

    fun onAdPlaybackDetected(isAdPlaying: Boolean): Boolean {
        adCurrentlyDetected = isAdPlaying
        return isMicMutedForAd
    }

    fun onControlReset(reason: MusicControlResetReason): Boolean {
        controlReady = false
        lastResetReason = reason
        adCurrentlyDetected = false
        pausedByAssistantSpeech = false
        return isMicMutedForAd
    }

    fun onWebPageClosed(): Boolean = onControlReset(MusicControlResetReason.PAGE_CLOSED)
}
