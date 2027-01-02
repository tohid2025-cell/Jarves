package com.example.music

import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin registry for Gemini Live local music tool declarations, safe argument formatting,
 * bilingual title normalization/matching, and Terminal logging.
 *
 * Strictly scoped to the phone's local SAF music folder (never web or YouTube).
 */
object LocalMusicToolRegistry {
    const val STAGE_TOOLS_DECLARED = "TOOLS_DECLARED"
    const val STAGE_TOOLS_ACTIVE = "TOOLS_ACTIVE"
    const val STAGE_TOOLS_DISABLED_FOR_SESSION = "TOOLS_DISABLED_FOR_SESSION"
    const val STAGE_TOOL_CALL = "TOOL_CALL"
    const val STAGE_TOOL_RESPONSE = "TOOL_RESPONSE"
    const val STAGE_SETUP_SHAPE = "SETUP_SHAPE"
    const val STAGE_SETUP_RETRY_NO_TOOLS = "SETUP_RETRY_NO_TOOLS"
    const val STAGE_AUDIO_SEND_STOPPED = "AUDIO_SEND_STOPPED"
    const val STAGE_MUSIC_INTENT = "MUSIC_INTENT"

    const val TOOL_PLAY_LOCAL_TRACK = "play_local_track"
    const val TOOL_PAUSE_MUSIC = "pause_music"
    const val TOOL_RESUME_MUSIC = "resume_music"
    const val TOOL_NEXT_TRACK = "next_track"
    const val TOOL_PREVIOUS_TRACK = "previous_track"
    const val TOOL_STOP_MUSIC = "stop_music"

    val ALL_MUSIC_TOOLS: List<String> = listOf(
        TOOL_PLAY_LOCAL_TRACK,
        TOOL_PAUSE_MUSIC,
        TOOL_RESUME_MUSIC,
        TOOL_NEXT_TRACK,
        TOOL_PREVIOUS_TRACK,
        TOOL_STOP_MUSIC
    )

    private val MUSIC_TOOL_SET: Set<String> = ALL_MUSIC_TOOLS.toSet()

    private val AUDIO_EXT_SUFFIX_REGEX = Regex("\\.(mp3\\.vm\\.au|mp3\\.vm|mp3|m4a|aac|wav|ogg|opus|flac|3gp)$", RegexOption.IGNORE_CASE)
    private val SEPARATOR_PUNCT_REGEX = Regex("[_\\-./\\\\()\\[\\]{}|:,;!?\"'`~@#$%^&*+=<>]+")
    private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{M}\\p{N}\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    private val QUERY_FILLER_TOKENS = setOf(
        "play", "song", "track", "music", "please", "the", "a", "an",
        "koro", "dao", "gan", "gaan", "bajao", "chalao", "shunao",
        "গান", "গানটা", "গানটি", "বাজাও", "চালাও", "শোনাও", "প্লে", "করো", "দাও"
    )

    private val PLACEHOLDER_TITLES = setOf(
        "local track", "local song", "local music", "local audio",
        "track", "song", "music", "audio", "a song", "the song", "any song",
        "a track", "the track", "any track", "some music", "any music",
        "some song", "something", "play song", "play music", "play track", "play a song", "play a track",
        "gaan", "gan", "gaanta", "ekta gan", "ekta gaan", "kono gaan", "kono gan",
        "গান", "গানটা", "গানটি", "একটা গান", "একটা গানটা", "কোনো গান", "কোন গান", "যেকোনো গান", "যে কোনো গান", "কোনটা", "মিউজিক", "ট্র্যাক", "প্লে"
    )

    enum class TitleRejectionReason {
        EMPTY,
        PLACEHOLDER
    }

    fun isMusicTool(name: String): Boolean = name in MUSIC_TOOL_SET

    /**
     * Cleans a local track filename/title for display in tool declarations (removes .mp3, .mp3.vm, etc. and extra spaces).
     */
    fun cleanTrackTitle(rawTitle: String): String {
        if (rawTitle.isBlank()) return ""
        val nfc = Normalizer.normalize(rawTitle.trim(), Normalizer.Form.NFC)
        val withoutExt = AUDIO_EXT_SUFFIX_REGEX.replace(nfc, "")
        return MULTI_SPACE_REGEX.replace(withoutExt, " ").trim()
    }

    /**
     * Builds a deduplicated list of cleaned local track titles from the SAF folder.
     */
    fun buildCleanTrackList(tracks: List<LocalAudioTrack>, maxCount: Int = 60): List<String> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        for (track in tracks) {
            val cleaned = cleanTrackTitle(track.title)
            if (cleaned.isEmpty()) continue
            val key = cleaned.lowercase(Locale.ROOT)
            if (seen.add(key)) {
                result.add(cleaned)
                if (result.size >= maxCount) break
            }
        }
        return result
    }

    /**
     * Rejects empty or generic placeholder titles (e.g. "local track", "song", "gaan", "গান").
     * Returns null when the title is specific enough to match against local tracks.
     */
    fun classifyTitleRejection(rawTitle: String): TitleRejectionReason? {
        val norm = normalizeTitle(rawTitle)
        if (norm.isEmpty()) return TitleRejectionReason.EMPTY
        if (norm in PLACEHOLDER_TITLES) return TitleRejectionReason.PLACEHOLDER
        val remaining = norm.split(' ').filter { it.isNotBlank() && it !in QUERY_FILLER_TOKENS }
        if (remaining.isEmpty()) return TitleRejectionReason.PLACEHOLDER
        val remainingJoined = remaining.joinToString(" ")
        if (remainingJoined in PLACEHOLDER_TITLES) return TitleRejectionReason.PLACEHOLDER
        return null
    }

    /**
     * Builds the `tools` JSON array for the Gemini Live `setup` message with guarded music declarations
     * and the current session's cleaned local track titles.
     */
    fun buildToolsJsonArray(availableTrackTitles: List<String> = emptyList()): JSONArray {
        val safeTitles = buildList {
            var totalChars = 0
            for (raw in availableTrackTitles) {
                val cleaned = cleanTrackTitle(raw)
                if (cleaned.isEmpty()) continue
                if (totalChars + cleaned.length + 2 > 1800) break
                add(cleaned)
                totalChars += cleaned.length + 2
            }
        }
        val trackListClause = if (safeTitles.isNotEmpty()) {
            " Available local tracks: ${safeTitles.joinToString(", ")}."
        } else {
            " Available local tracks: (none scanned yet)."
        }
        val playDesc = "Plays a song from the local music folder." +
            trackListClause +
            " When the user names a song, call play_local_track with the exact title from the list, or the closest match if the user said only part of the name. If the user asks for music without naming a song, ask which song. Never call with an empty or guessed title."
        val declarations = JSONArray()
            .put(
                JSONObject()
                    .put("name", TOOL_PLAY_LOCAL_TRACK)
                    .put("description", playDesc)
                    .put(
                        "parameters",
                        JSONObject()
                            .put("type", "OBJECT")
                            .put(
                                "properties",
                                JSONObject().put(
                                    "title",
                                    JSONObject()
                                        .put("type", "STRING")
                                        .put("description", "Exact title from the available local tracks list.")
                                )
                            )
                            .put("required", JSONArray().put("title"))
                    )
            )
            .put(
                JSONObject()
                    .put("name", TOOL_PAUSE_MUSIC)
                    .put("description", "Pauses local music playback.")
            )
            .put(
                JSONObject()
                    .put("name", TOOL_RESUME_MUSIC)
                    .put("description", "Resumes paused local music playback.")
            )
            .put(
                JSONObject()
                    .put("name", TOOL_NEXT_TRACK)
                    .put("description", "Plays the next song in the local music folder.")
            )
            .put(
                JSONObject()
                    .put("name", TOOL_PREVIOUS_TRACK)
                    .put("description", "Plays the previous song in the local music folder.")
            )
            .put(
                JSONObject()
                    .put("name", TOOL_STOP_MUSIC)
                    .put("description", "Stops local music playback.")
            )

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    /**
     * Extracts every declared function name from a Gemini Live `setup` JSON payload.
     */
    fun extractDeclaredToolNames(setupPayload: JSONObject): List<String> {
        val setup = setupPayload.optJSONObject("setup") ?: return emptyList()
        val tools = setup.optJSONArray("tools") ?: return emptyList()
        val names = mutableListOf<String>()
        for (i in 0 until tools.length()) {
            val toolObj = tools.optJSONObject(i) ?: continue
            val decls = toolObj.optJSONArray("functionDeclarations") ?: continue
            for (j in 0 until decls.length()) {
                val fn = decls.optJSONObject(j) ?: continue
                val name = fn.optString("name").trim()
                if (name.isNotEmpty()) {
                    names.add(name)
                }
            }
        }
        return names
    }

    /**
     * Logs every declared tool name at Live setup time under LLM / TOOLS_DECLARED.
     * Logs WARN "no music tool declared" when zero music tools are present.
     */
    fun logDeclaredTools(
        setupPayload: JSONObject,
        component: String = "LiveVoiceController.onOpen",
        retryNumber: Int? = null
    ): List<String> {
        val names = extractDeclaredToolNames(setupPayload)
        val hasMusicTool = names.any { isMusicTool(it) }
        if (!hasMusicTool) {
            val detail = if (names.isEmpty()) {
                "no music tool declared"
            } else {
                "no music tool declared (declared=${names.joinToString(", ")})"
            }
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.LLM,
                stage = STAGE_TOOLS_DECLARED,
                component = component,
                retryNumber = retryNumber,
                message = detail,
                reason = "no music tool declared"
            )
        } else {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = STAGE_TOOLS_DECLARED,
                component = component,
                retryNumber = retryNumber,
                message = "Declared tools (${names.size}): ${names.joinToString(", ")}"
            )
        }
        return names
    }

    /**
     * Logs the Live setup message shape before sending (never includes API key).
     */
    fun logSetupShape(
        setupPayload: JSONObject,
        inputAudioMimeType: String,
        component: String = "LiveVoiceController.onOpen",
        retryNumber: Int? = null
    ) {
        val setup = setupPayload.optJSONObject("setup")
        val model = setup?.optString("model").orEmpty().ifBlank { "unknown" }
        val modalArr = setup?.optJSONObject("generationConfig")?.optJSONArray("responseModalities")
        val modalities = buildList {
            if (modalArr != null) {
                for (i in 0 until modalArr.length()) {
                    val m = modalArr.optString(i).trim()
                    if (m.isNotEmpty()) add(m)
                }
            }
        }
        val toolNames = extractDeclaredToolNames(setupPayload)
        val toolsIncluded = toolNames.isNotEmpty()
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = STAGE_SETUP_SHAPE,
            component = component,
            retryNumber = retryNumber,
            message = "model=$model responseModalities=[${modalities.joinToString(",")}] toolsIncluded=$toolsIncluded toolCount=${toolNames.size} inputAudioMimeType=$inputAudioMimeType"
        )
    }

    /**
     * Logs a music command decision under MUSIC / MUSIC_INTENT with command, matched track or "no match", and source.
     */
    fun logMusicIntent(
        command: String,
        matchedTrack: String?,
        source: String,
        query: String? = null,
        component: String = "JarvisViewModel"
    ) {
        val trackLabel = matchedTrack?.takeIf { it.isNotBlank() } ?: "no match"
        val isNoMatch = trackLabel == "no match"
        val queryPart = if (!query.isNullOrBlank()) " query='${query.trim().take(60)}'" else ""
        val msg = "command=$command track=$trackLabel source=$source$queryPart"
        if (isNoMatch) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.MUSIC,
                stage = STAGE_MUSIC_INTENT,
                component = component,
                message = msg,
                reason = "no match"
            )
        } else {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = STAGE_MUSIC_INTENT,
                component = component,
                message = msg
            )
        }
    }

    /**
     * Formats safe function-call arguments for Terminal logs (title/number only, never voice data).
     */
    fun formatToolCallArgsSummary(args: JSONObject?): String {
        if (args == null || args.length() == 0) return "{}"
        val allowedKeys = listOf("title", "query", "track", "number", "index")
        val parts = mutableListOf<String>()
        for (key in allowedKeys) {
            if (!args.has(key)) continue
            val rawVal = args.opt(key) ?: continue
            val safeVal = when (rawVal) {
                is Number -> rawVal.toString()
                is String -> rawVal.replace(Regex("[\\r\\n]+"), " ").trim().take(80)
                else -> continue
            }
            parts.add("$key='$safeVal'")
        }
        return if (parts.isEmpty()) "{}" else "{${parts.joinToString(", ")}}"
    }

    /**
     * Builds the Gemini Live `toolResponse` payload for a single function call.
     */
    fun buildToolResponsePayload(
        callId: String,
        name: String,
        result: String,
        spokenConfirmation: String? = null
    ): JSONObject {
        val responseObj = JSONObject().put("result", result)
        if (!spokenConfirmation.isNullOrBlank()) {
            responseObj.put("spoken_confirmation", spokenConfirmation)
        }
        val fnResponse = JSONObject()
            .put("name", name)
            .put("response", responseObj)
        if (callId.isNotBlank()) {
            fnResponse.put("id", callId)
        }
        return JSONObject().put(
            "toolResponse",
            JSONObject().put(
                "functionResponses",
                JSONArray().put(fnResponse)
            )
        )
    }

    /**
     * Normalizes English and Bengali song titles/queries:
     * NFC canonicalization, strip audio extension, lowercase, strip punctuation, collapse spaces.
     */
    fun normalizeTitle(text: String): String {
        if (text.isBlank()) return ""
        val nfc = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val withoutExt = AUDIO_EXT_SUFFIX_REGEX.replace(nfc, "")
        val lower = withoutExt.lowercase(Locale.ROOT)
        val spaces = SEPARATOR_PUNCT_REGEX.replace(lower, " ")
        val cleaned = NON_WORD_REGEX.replace(spaces, "")
        return MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
    }

    /**
     * Matches a requested song title against local tracks only.
     * Supports English and Bengali titles. Returns null ("not found") when there is no clear match.
     */
    fun findBestMatchingTrack(query: String, tracks: List<LocalAudioTrack>): LocalAudioTrack? {
        if (tracks.isEmpty()) return null
        if (classifyTitleRejection(query) != null) return null
        val rawNorm = normalizeTitle(query)
        if (rawNorm.isEmpty()) return null

        val cleanedTokens = rawNorm.split(' ').filter { it.isNotBlank() && it !in QUERY_FILLER_TOKENS }
        val strippedQuery = cleanedTokens.joinToString(" ").trim()
        val candidateQueries = buildList {
            add(rawNorm)
            if (strippedQuery.isNotEmpty() && strippedQuery != rawNorm) {
                add(strippedQuery)
            }
        }

        val normalizedTracks = tracks.mapNotNull { track ->
            val norm = normalizeTitle(track.title)
            if (norm.isEmpty()) null else track to norm
        }
        if (normalizedTracks.isEmpty()) return null

        // 1. Exact normalized match
        for (q in candidateQueries) {
            normalizedTracks.firstOrNull { (_, norm) -> norm == q }?.let { return it.first }
        }

        // 2. Full phrase containment match (requires at least 3 chars to avoid stray matches)
        for (q in candidateQueries) {
            if (q.length >= 3) {
                val phraseMatches = normalizedTracks.filter { (_, norm) -> norm.contains(q) }
                if (phraseMatches.isNotEmpty()) {
                    return phraseMatches.minByOrNull { (_, norm) -> norm.length - q.length }?.first
                }
            }
        }

        // 3. Token overlap matching (strict threshold so unrelated queries return null)
        val queryTokens = if (cleanedTokens.isNotEmpty()) {
            cleanedTokens
        } else {
            rawNorm.split(' ').filter { it.length >= 2 }
        }.distinct()
        if (queryTokens.isEmpty()) return null

        data class ScoredTrack(val track: LocalAudioTrack, val matchedCount: Int, val score: Double)

        val scored = normalizedTracks.mapNotNull { (track, norm) ->
            val trackTokens = norm.split(' ').filter { it.isNotBlank() }.toSet()
            var matched = 0
            var score = 0.0
            for (qt in queryTokens) {
                when {
                    qt in trackTokens -> {
                        matched++
                        score += 2.0
                    }
                    qt.length >= 3 && trackTokens.any { it.contains(qt) || (it.length >= 3 && qt.contains(it)) } -> {
                        matched++
                        score += 1.0
                    }
                }
            }
            if (matched == 0) null else ScoredTrack(track, matched, score)
        }
        if (scored.isEmpty()) return null

        val requiredMatches = if (queryTokens.size == 1) {
            1
        } else {
            // Require at least 60% of query tokens to match for multi-word queries
            kotlin.math.ceil(queryTokens.size * 0.6).toInt().coerceAtLeast(2)
        }

        val eligible = scored.filter { it.matchedCount >= requiredMatches }
        if (eligible.isEmpty()) return null

        val bestScore = eligible.maxOf { it.score }
        val topCandidates = eligible.filter { it.score == bestScore }
        // If multiple distinct tracks tie with the exact same weak partial score, pick shortest title only if phrase/full match
        return if (topCandidates.size == 1) {
            topCandidates.first().track
        } else {
            topCandidates.minByOrNull { normalizeTitle(it.track.title).length }
                ?.takeIf { it.matchedCount == queryTokens.size }
                ?.track
        }
    }
}
