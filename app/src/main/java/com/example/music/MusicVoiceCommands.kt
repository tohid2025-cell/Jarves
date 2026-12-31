package com.example.music

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.diagnostics.TerminalStatus
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin helpers for v2.54 music voice controls:
 * - FIX 4: Strict voice track deletion (unique match or active track only, NO confirmation popup, NO title logged)
 * - FIX 5: Deferred playback queue flushed after Maya/Jarvis `turnComplete`
 * - FIX 6: Bilingual Bengali/English seek parser (zero audio analysis)
 */
object MusicVoiceCommands {
    const val STAGE_TRACK_DELETED = "TRACK_DELETED"
    const val STAGE_TRACK_DELETE_FAILED = "TRACK_DELETE_FAILED"
    const val STAGE_MUSIC_DEFERRED = "MUSIC_DEFERRED"
    const val STAGE_MUSIC_SEEK = "MUSIC_SEEK"
    const val STAGE_MUSIC_AUTOSTART_BLOCKED = "MUSIC_AUTOSTART_BLOCKED"
    const val STAGE_RANDOM_PICK = "RANDOM_PICK"

    private val RANDOM_SONG_PHRASES = listOf(
        "মন মতো গান", "মনমতো গান", "মন মতো", "মনমতো",
        "যেকোনো গান", "যে কোনো গান", "যে কোন গান", "যেকোন গান",
        "কোনো একটা গান", "কোন একটা গান", "একটা গান চালাও", "একটা গান বাজাও", "একটা গান শোনাও",
        "যেকোনো একটা গান", "যে কোনো একটা গান", "তুমি একটা গান",
        "mon moto gan", "monmoto gan", "jekono gan", "je kono gan", "ekta gan chalao",
        "any song", "random song", "play any song", "play a random song",
        "play something random", "surprise me with a song", "pick a song", "pick any song",
        "play whatever", "anything you like", "play random"
    )

    fun isRandomSongRequest(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val norm = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
        return RANDOM_SONG_PHRASES.any { norm.contains(it) }
    }

    /**
     * v2.56 FIX 2: Picks randomly from ALL [tracks] with no exclusion of previously played tracks.
     * Logs `RANDOM_PICK` with count and picked name only.
     */
    fun pickRandomTrack(
        tracks: List<LocalAudioTrack>,
        random: java.util.Random = java.util.Random(),
        log: Boolean = true,
        component: String = "MusicVoiceCommands.pickRandomTrack"
    ): LocalAudioTrack? {
        if (tracks.isEmpty()) return null
        val chosen = tracks[random.nextInt(tracks.size)]
        if (log) {
            logRandomPick(count = tracks.size, pickedTitle = chosen.title, component = component)
        }
        return chosen
    }

    fun logRandomPick(
        count: Int,
        pickedTitle: String,
        component: String = "MusicVoiceCommands.pickRandomTrack"
    ) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.MUSIC,
            stage = STAGE_RANDOM_PICK,
            component = component,
            message = "RANDOM_PICK count=$count picked=$pickedTitle"
        )
    }

    fun logMusicAutostartBlocked(
        reason: String,
        component: String = "JarvisViewModel"
    ) {
        val safeReason = reason.trim().replace(Regex("\\s+"), "_").take(64).ifEmpty { "manually_stopped" }
        JarvisTerminalLog.recordWarn(
            category = TerminalCategory.MUSIC,
            stage = STAGE_MUSIC_AUTOSTART_BLOCKED,
            component = component,
            message = "MUSIC_AUTOSTART_BLOCKED reason=$safeReason",
            reason = safeReason
        )
    }

    sealed interface SeekRequest {
        data class Absolute(val positionMs: Long) : SeekRequest
        data class Relative(val deltaMs: Long) : SeekRequest
    }

    data class DeferredMusicRequest(
        val track: LocalAudioTrack,
        val startPositionMs: Long = 0L,
        val requestedAtMs: Long = System.currentTimeMillis()
    )

    sealed interface DeleteResult {
        data class Deleted(val track: LocalAudioTrack, val matchMode: String) : DeleteResult
        data class Failed(val reason: String) : DeleteResult
    }

    private val BENGALI_DIGIT_MAP = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
    )

    private val DEICTIC_THIS_SONG_PHRASES = listOf(
        "এই গানটা", "এই গানটি", "এই গান", "এই ট্র্যাকটা", "এই ট্র্যাক", "এখনকার গানটা",
        "চলমান গানটা", "ei ganta", "ei ganti", "ei gan", "this song", "this track",
        "current song", "current track", "playing song"
    )

    private val DELETE_INTENT_KEYWORDS = listOf(
        "ডিলিট", "মুছে ফেলো", "মুছে দাও", "মুছে ফেলি", "রিমুভ", "বাদ দাও",
        "ভালো না", "ভাল না", "শুনবো না", "শুনব না", "পছন্দ না", "পছন্দ নয়",
        "delete", "remove", "erase", "trash", "don't like this song", "dont like this song",
        "hate this song", "never play this"
    )

    private val DELETE_FILLER_WORDS = listOf(
        "এই", "গানটা", "গানটি", "গান", "ট্র্যাকটা", "ট্র্যাক", "ডিলিট", "করো", "করে", "দাও",
        "মুছে", "ফেলো", "রিমুভ", "বাদ", "ভালো", "ভাল", "না", "শুনবো", "শুনব", "পছন্দ", "নয়",
        "delete", "remove", "erase", "trash", "this", "the", "song", "track", "music", "please",
        "ei", "ganta", "ganti", "gan", "delete", "koro", "dao"
    )

    private val SEEK_FORWARD_HINTS = listOf(
        "আগে যাও", "সামনে যাও", "এগিয়ে দাও", "এগিয়ে যাও", "স্কিপ", "ফরওয়ার্ড",
        "skip", "forward", "ahead", "age jao", "samne jao", "egie dao"
    )

    private val SEEK_BACK_HINTS = listOf(
        "পিছে যাও", "পিছনে যাও", "পেছনে যাও", "পিছিয়ে দাও", "রিওয়াইন্ড",
        "back", "backward", "rewind", "previous", "piche jao", "pichone jao", "pechone jao"
    )

    private val SEEK_ABSOLUTE_HINTS = listOf(
        "টেনে দাও", "টাইনে দাও", "টেনে নাও", "টাইনে নাও", "টানো", "থেকে চালাও", "থেকে শুরু",
        "থেকে বাজাও", "থেকে", "seek to", "jump to", "go to", "start from", "from ", "tene dao", "taine dao"
    )

    private val TIME_COLON_REGEX = Regex("(\\d{1,2}):(\\d{2})")
    private val MIN_SEC_BN_EN_REGEX = Regex(
        "(\\d+)\\s*(?:মিনিট|মিনিটে|minute|minutes|min|m)(?:\\s*(?:আর|ও)?\\s*(\\d+)\\s*(?:সেকেন্ড|সেকেন্ডে|second|seconds|sec|s))?",
        RegexOption.IGNORE_CASE
    )
    private val SEC_ONLY_REGEX = Regex(
        "(\\d+)\\s*(?:সেকেন্ড|সেকেন্ডে|second|seconds|sec|s)",
        RegexOption.IGNORE_CASE
    )

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(BENGALI_DIGIT_MAP[ch] ?: ch)
        }
        return sb.toString()
    }

    /**
     * Parses bilingual seek/start-position commands without any audio analysis.
     * Supports:
     * - "১ মিনিট টেনে দাও" / "১ মিনিট টাইনে দাও" / "seek to 1 minute" -> Absolute(60_000)
     * - "১ মিনিট ৩০ সেকেন্ডে যাও" / "seek to 1:30" -> Absolute(90_000)
     * - "১০ সেকেন্ড আগে যাও" / "skip 10 seconds" -> Relative(+10_000)
     * - "১০ সেকেন্ড পিছে যাও" / "back 10 seconds" -> Relative(-10_000)
     * - "১ মিনিট থেকে" / "from 1 minute" -> Absolute(60_000)
     */
    fun parseSeekRequest(rawText: String, allowStartFromOnly: Boolean = false): SeekRequest? {
        if (rawText.isBlank()) return null
        val nfc = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC)
        val normalized = normalizeDigits(nfc).lowercase(Locale.ROOT)

        val isBack = SEEK_BACK_HINTS.any { normalized.contains(it) }
        val isForward = SEEK_FORWARD_HINTS.any { normalized.contains(it) }
        val isAbsolute = SEEK_ABSOLUTE_HINTS.any { normalized.contains(it) } ||
            normalized.contains("সেকেন্ডে") ||
            normalized.contains("মিনিটে") ||
            normalized.contains("টেনে") ||
            normalized.contains("টাইনে")

        if (!isBack && !isForward && !isAbsolute) {
            if (!allowStartFromOnly) return null
            // When parsing a start offset embedded in a play query, still require time units.
        }

        val colonMatch = TIME_COLON_REGEX.find(normalized)
        if (colonMatch != null) {
            val mins = colonMatch.groupValues[1].toLongOrNull() ?: return null
            val secs = colonMatch.groupValues[2].toLongOrNull() ?: return null
            val totalMs = (mins * 60L + secs) * 1000L
            return when {
                isBack -> SeekRequest.Relative(-totalMs)
                isForward && !isAbsolute -> SeekRequest.Relative(totalMs)
                else -> SeekRequest.Absolute(totalMs)
            }
        }

        val minMatch = MIN_SEC_BN_EN_REGEX.find(normalized)
        if (minMatch != null) {
            val mins = minMatch.groupValues[1].toLongOrNull() ?: 0L
            val secs = minMatch.groupValues.getOrNull(2)?.toLongOrNull() ?: 0L
            val totalMs = (mins * 60L + secs) * 1000L
            if (totalMs <= 0L) return null
            return when {
                isBack -> SeekRequest.Relative(-totalMs)
                isForward && !isAbsolute -> SeekRequest.Relative(totalMs)
                else -> SeekRequest.Absolute(totalMs)
            }
        }

        val secMatch = SEC_ONLY_REGEX.find(normalized)
        if (secMatch != null) {
            val secs = secMatch.groupValues[1].toLongOrNull() ?: return null
            val totalMs = secs * 1000L
            if (totalMs <= 0L) return null
            return when {
                isBack -> SeekRequest.Relative(-totalMs)
                isForward -> SeekRequest.Relative(totalMs)
                isAbsolute || allowStartFromOnly -> SeekRequest.Absolute(totalMs)
                else -> null
            }
        }

        return null
    }

    /**
     * Extracts an optional start position (ms) embedded inside a play request such as
     * "একটা গান ১ মিনিট থেকে চালাও" or "play Believer from 1:30".
     */
    fun extractStartPositionMs(rawQuery: String): Long {
        val req = parseSeekRequest(rawQuery, allowStartFromOnly = true)
        return (req as? SeekRequest.Absolute)?.positionMs?.coerceAtLeast(0L) ?: 0L
    }

    /**
     * Detects voice delete requests for the active or named local track.
     */
    fun isDeleteTrackRequest(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val norm = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
        val hasDeleteVerb = DELETE_INTENT_KEYWORDS.any { norm.contains(it) }
        if (!hasDeleteVerb) return false
        val mentionsSongOrDeictic = norm.contains("গান") ||
            norm.contains("ট্র্যাক") ||
            norm.contains("song") ||
            norm.contains("track") ||
            norm.contains("music") ||
            norm.contains("gaan") ||
            norm.contains("gan")
        return mentionsSongOrDeictic
    }

    /**
     * Resolves target track(s) for deletion WITHOUT ever guessing:
     * - If the user says "এই গানটা" / "this song" and an active track exists -> returns `[activeTrack]`.
     * - Otherwise performs strict normalized matching against local tracks:
     *   - Returns 1 track ONLY on a unique match.
     *   - Returns 0 or >1 tracks when ambiguous/missing -> caller MUST delete NOTHING and ask which song.
     */
    fun findUniqueTracksForDelete(
        rawText: String,
        tracks: List<LocalAudioTrack>,
        activeTrackUri: String?
    ): Pair<List<LocalAudioTrack>, String> {
        val norm = Normalizer.normalize(rawText.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
        val isDeictic = DEICTIC_THIS_SONG_PHRASES.any { norm.contains(it) }

        val activeTrack = activeTrackUri?.takeIf { it.isNotBlank() }?.let { uri ->
            tracks.firstOrNull { it.uriString == uri }
        }
        if (isDeictic) {
            return if (activeTrack != null) {
                listOf(activeTrack) to "active_track"
            } else {
                emptyList<LocalAudioTrack>() to "no_active_track"
            }
        }

        // Extract remaining title query after removing delete filler words
        val cleanedTokens = LocalMusicToolRegistry.normalizeTitle(rawText)
            .split(' ')
            .filter { it.isNotBlank() && it !in DELETE_FILLER_WORDS }
        val query = cleanedTokens.joinToString(" ").trim()
        if (query.isEmpty()) {
            // Bare "গানটা মুছে ফেলো" while a song is active matches that active track.
            return if (activeTrack != null) {
                listOf(activeTrack) to "active_track"
            } else {
                emptyList<LocalAudioTrack>() to "no_query"
            }
        }

        val normalizedTracks = tracks.mapNotNull { t ->
            val nt = LocalMusicToolRegistry.normalizeTitle(t.title)
            if (nt.isEmpty()) null else t to nt
        }
        val exact = normalizedTracks.filter { (_, nt) -> nt == query }.map { it.first }
        if (exact.isNotEmpty()) {
            return exact to if (exact.size == 1) "unique_exact" else "ambiguous_exact"
        }

        val phrase = normalizedTracks.filter { (_, nt) -> nt.contains(query) }.map { it.first }
        if (phrase.isNotEmpty()) {
            return phrase to if (phrase.size == 1) "unique_phrase" else "ambiguous_phrase"
        }

        val tokenMatches = normalizedTracks.filter { (_, nt) ->
            val tt = nt.split(' ').filter { it.isNotBlank() }.toSet()
            cleanedTokens.all { qt -> qt in tt || (qt.length >= 3 && tt.any { it.contains(qt) }) }
        }.map { it.first }

        return tokenMatches to when (tokenMatches.size) {
            0 -> "no_match"
            1 -> "unique_token"
            else -> "ambiguous_token"
        }
    }

    /**
     * Deletes a SAF document immediately with NO confirmation popup.
     * Logs `TRACK_DELETED` (match result ONLY — NEVER the track title!) or `TRACK_DELETE_FAILED`.
     */
    fun deleteTrackFile(
        context: Context,
        track: LocalAudioTrack,
        matchMode: String
    ): DeleteResult {
        return try {
            val uri = Uri.parse(track.uriString)
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
            if (deleted) {
                logTrackDeleted(matchMode)
                DeleteResult.Deleted(track, matchMode)
            } else {
                logTrackDeleteFailed("deleteDocument returned false")
                DeleteResult.Failed("Permission denied or file cannot be deleted")
            }
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message ?: "delete error"}"
            logTrackDeleteFailed(reason)
            DeleteResult.Failed(reason)
        }
    }

    fun logTrackDeleted(matchMode: String, component: String = "MusicVoiceCommands") {
        JarvisTerminalLog.record(
            category = TerminalCategory.MUSIC,
            stage = STAGE_TRACK_DELETED,
            status = TerminalStatus.OK,
            component = component,
            message = "TRACK_DELETED match=$matchMode"
        )
    }

    fun logTrackDeleteFailed(reason: String, component: String = "MusicVoiceCommands") {
        JarvisTerminalLog.record(
            category = TerminalCategory.MUSIC,
            stage = STAGE_TRACK_DELETE_FAILED,
            status = TerminalStatus.FAIL,
            component = component,
            message = "TRACK_DELETE_FAILED reason=$reason",
            reason = reason
        )
    }

    fun logMusicDeferred(startPositionMs: Long, component: String = "JarvisViewModel") {
        JarvisTerminalLog.record(
            category = TerminalCategory.MUSIC,
            stage = STAGE_MUSIC_DEFERRED,
            status = TerminalStatus.OK,
            component = component,
            message = "MUSIC_DEFERRED waiting_for=turnComplete startPositionMs=$startPositionMs"
        )
    }

    fun logMusicSeek(positionMs: Long, deltaMs: Long? = null, source: String = "player") {
        val msg = if (deltaMs != null) {
            "MUSIC_SEEK source=$source deltaMs=$deltaMs positionMs=$positionMs"
        } else {
            "MUSIC_SEEK source=$source positionMs=$positionMs"
        }
        JarvisTerminalLog.record(
            category = TerminalCategory.MUSIC,
            stage = STAGE_MUSIC_SEEK,
            status = TerminalStatus.OK,
            component = source,
            message = msg
        )
    }
}

/**
 * Thread-safe single-slot queue holding a requested song until Maya/Jarvis completes speaking.
 */
class DeferredMusicQueue {
    private val lock = Any()
    private var pending: MusicVoiceCommands.DeferredMusicRequest? = null

    fun enqueue(track: LocalAudioTrack, startPositionMs: Long = 0L, log: Boolean = true): MusicVoiceCommands.DeferredMusicRequest {
        val req = MusicVoiceCommands.DeferredMusicRequest(
            track = track,
            startPositionMs = startPositionMs.coerceAtLeast(0L)
        )
        synchronized(lock) {
            pending = req
        }
        if (log) {
            MusicVoiceCommands.logMusicDeferred(req.startPositionMs)
        }
        return req
    }

    fun peek(): MusicVoiceCommands.DeferredMusicRequest? = synchronized(lock) { pending }

    fun consume(): MusicVoiceCommands.DeferredMusicRequest? = synchronized(lock) {
        val req = pending
        pending = null
        req
    }

    fun clear() {
        synchronized(lock) {
            pending = null
        }
    }
}
