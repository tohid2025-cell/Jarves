package com.example.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.model.AppLanguage
import java.util.Locale

/**
 * Guards music playback accuracy (`NO_TOOL_CALL`, `PLAY_FAILED`, duplicate suppression),
 * safe file-picker logging (`FILE_PICK_START`, `FILE_PICK_RESULT`, `FILE_PICK_ERROR`),
 * and missing-permission logging (`PERMISSION_MISSING`) for v2.53.
 */
object MusicPlaybackGuard {
    const val STAGE_PLAY_FAILED = "PLAY_FAILED"
    const val STAGE_NO_TOOL_CALL = "NO_TOOL_CALL"
    const val DEDUP_WINDOW_MS = 3_000L

    private val NEGATION_HINTS = listOf(
        "পারব না", "পারিনি", "পারছি না", "পাওয়া যায়নি", "পাচ্ছি না", "নেই", "বন্ধ", "অনুমতি", "চালু হয়নি",
        "can't", "cannot", "couldn't", "could not", "not found", "not playing", "unable",
        "permission", "failed", "has not started", "hasn't started", "no match"
    )

    private val PLAY_CLAIM_PATTERNS = listOf(
        "গানটি চালাচ্ছি",
        "গান চালাচ্ছি",
        "চালিয়ে দিচ্ছি",
        "গানটি চালু করছি",
        "গান চালু করছি",
        "গানটি বাজাচ্ছি",
        "গান বাজাচ্ছি",
        "গানটি চালু হয়েছে",
        "এখন বাজছে",
        "playing the song",
        "playing your song",
        "playing this song",
        "starting the song",
        "now playing",
        "i'm playing",
        "i am playing"
    )

    /**
     * Returns true when an assistant reply claims a song is being played/started
     * without negating or explaining a failure/missing permission.
     */
    fun isPlayClaimWithoutTool(text: String): Boolean {
        val norm = text.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return false
        if (NEGATION_HINTS.any { norm.contains(it) }) return false
        return PLAY_CLAIM_PATTERNS.any { norm.contains(it) }
    }

    /**
     * Replaces an unverified playback claim when no music tool call occurred in the turn.
     */
    fun sanitizeUnverifiedPlayClaim(text: String, language: AppLanguage): String {
        if (!isPlayClaimWithoutTool(text)) return text
        return when (language) {
            AppLanguage.BENGALI -> "গানটি এখনো চালু হয়নি — অনুগ্রহ করে গানের নামটি স্পষ্ট করে বলুন বা আবার চেষ্টা করুন।"
            AppLanguage.ENGLISH -> "The song has not started playing yet — please say the song name clearly or try again."
        }
    }

    fun detectLanguageFromText(text: String): AppLanguage =
        if (text.any { it in '\u0980'..'\u09FF' }) AppLanguage.BENGALI else AppLanguage.ENGLISH

    /**
     * Logs `NO_TOOL_CALL` (WARN) when the model says it is playing music without calling a tool.
     */
    fun logNoToolCall(component: String = "LiveVoiceController") {
        JarvisTerminalLog.recordWarn(
            category = TerminalCategory.MUSIC,
            stage = STAGE_NO_TOOL_CALL,
            component = component,
            message = "Assistant claimed playback started without invoking a music tool",
            reason = "no tool call"
        )
    }

    /**
     * Logs `PLAY_FAILED` with an honest short reason whenever playback cannot start.
     */
    fun logPlayFailed(
        trackTitle: String?,
        reason: String,
        component: String = "JarvisViewModel",
        throwable: Throwable? = null
    ) {
        val safeTitle = trackTitle?.takeIf { it.isNotBlank() } ?: "unknown"
        JarvisTerminalLog.recordFailure(
            category = TerminalCategory.MUSIC,
            stage = STAGE_PLAY_FAILED,
            component = component,
            message = "PLAY_FAILED title=$safeTitle reason=$reason",
            throwable = throwable,
            reason = reason
        )
    }
}

/**
 * Prevents the same track from being started twice for a single request within [windowMs].
 */
class MusicPlayDeduper(
    private val windowMs: Long = MusicPlaybackGuard.DEDUP_WINDOW_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private var lastKey: String? = null
    private var lastAtMs: Long = 0L

    fun shouldAllowPlay(title: String): Boolean {
        val key = LocalMusicToolRegistry.normalizeTitle(title)
        if (key.isEmpty()) return false
        val now = clockMs()
        synchronized(lock) {
            if (lastKey == key && (now - lastAtMs) in 0L..windowMs) {
                return false
            }
            lastKey = key
            lastAtMs = now
            return true
        }
    }

    fun reset() {
        synchronized(lock) {
            lastKey = null
            lastAtMs = 0L
        }
    }
}

/**
 * Safe logging and persistable-permission helpers for SAF file pickers and runtime permissions.
 * Logs ONLY count, safe extension, exception class, and message — never filenames, paths, or content.
 */
object FilePickAndPermissionLogger {
    const val STAGE_FILE_PICK_START = "FILE_PICK_START"
    const val STAGE_FILE_PICK_RESULT = "FILE_PICK_RESULT"
    const val STAGE_FILE_PICK_ERROR = "FILE_PICK_ERROR"
    const val STAGE_PERMISSION_MISSING = "PERMISSION_MISSING"

    fun logPickStart(source: String, kind: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.PERMISSION,
            stage = STAGE_FILE_PICK_START,
            component = source,
            message = "kind=$kind"
        )
    }

    fun logPickResult(source: String, count: Int, extension: String) {
        val safeExt = extension.trim().lowercase(Locale.ROOT).take(12).ifEmpty { "none" }
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.PERMISSION,
            stage = STAGE_FILE_PICK_RESULT,
            component = source,
            message = "count=$count ext=$safeExt"
        )
    }

    fun logPickError(source: String, throwable: Throwable) {
        val type = throwable.javaClass.simpleName.ifEmpty { "Exception" }
        val msg = throwable.message?.replace(Regex("[\\r\\n]+"), " ")?.take(160).orEmpty()
        JarvisTerminalLog.recordFailure(
            category = TerminalCategory.PERMISSION,
            stage = STAGE_FILE_PICK_ERROR,
            component = source,
            message = "type=$type msg=$msg",
            throwable = throwable,
            reason = type
        )
    }

    fun logPermissionMissing(permissionName: String, source: String) {
        val safeName = permissionName.trim().lowercase(Locale.ROOT).take(24)
        JarvisTerminalLog.recordWarn(
            category = TerminalCategory.PERMISSION,
            stage = STAGE_PERMISSION_MISSING,
            component = source,
            message = "missing=$safeName",
            reason = safeName
        )
    }

    fun extractSafeExtension(context: Context, uri: Uri?, isTree: Boolean = false): String {
        if (uri == null) return "none"
        if (isTree) return "folder"
        return try {
            val fromPath = uri.lastPathSegment
                ?.substringAfterLast('/', "")
                ?.substringAfterLast('.', "")
                ?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotEmpty() && it.length <= 8 && it.all(Char::isLetterOrDigit) }
            if (fromPath != null) return fromPath
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase(Locale.ROOT) ?: "file"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    fun safePersistUriPermission(context: Context, uri: Uri, includeWrite: Boolean = false): Result<Unit> {
        return try {
            val flags = if (includeWrite) {
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            } else {
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.contentResolver.takePersistableUriPermission(uri, flags)
            Result.success(Unit)
        } catch (t: Throwable) {
            logPickError("takePersistableUriPermission", t)
            Result.failure(t)
        }
    }
}
