package com.example.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import java.util.Locale

data class LocalAudioTrack(
    val uriString: String,
    val displayName: String,
    val title: String
)

data class MusicFolderScanResult(
    val tracks: List<LocalAudioTrack>,
    val errorMessage: String? = null,
    val exceptionClass: String? = null
)

/**
 * Zero-copy local music repository backed by the Android SAF Folder Picker (OpenDocumentTree).
 * Never requests broad READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE permissions and never copies files.
 * Actual playback is delegated to the foreground [MediaPlaybackService] via [MediaPlaybackBus]
 * so audio keeps playing across Activity pauses and Home screen navigation.
 */
class LocalMusicSafRepository(private val context: Context) {

    private var currentTracks: List<LocalAudioTrack> = emptyList()

    fun takePersistableFolderPermission(treeUri: Uri): Result<Unit> {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            JarvisTerminalLog.recordOk(TerminalCategory.PERMISSION, "Persisted SAF read permission for music folder")
            Result.success(Unit)
        } catch (e: SecurityException) {
            val reason = "SAF persistable permission denied: ${e.message ?: "re-pick folder"}"
            JarvisTerminalLog.recordFailure(TerminalCategory.PERMISSION, "Music folder permission failed", e, reason)
            Result.failure(e)
        } catch (e: Exception) {
            val reason = "Could not persist SAF permission: ${e.message ?: e.javaClass.simpleName}"
            JarvisTerminalLog.recordFailure(TerminalCategory.PERMISSION, "Music folder permission failed", e, reason)
            Result.failure(e)
        }
    }

    fun hasPersistedReadPermission(treeUri: Uri): Boolean {
        return try {
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == treeUri && perm.isReadPermission
            }
        } catch (_: Exception) {
            false
        }
    }

    fun scanFolder(treeUriString: String): List<LocalAudioTrack> =
        scanFolderWithResult(treeUriString).tracks

    fun scanFolderWithResult(treeUriString: String): MusicFolderScanResult {
        if (treeUriString.isBlank()) {
            currentTracks = emptyList()
            MediaPlaybackBus.setPlaylist(emptyList())
            return MusicFolderScanResult(emptyList())
        }
        val treeUri = try {
            Uri.parse(treeUriString)
        } catch (e: Exception) {
            val msg = "${e.javaClass.simpleName}: Invalid saved music folder URI"
            JarvisTerminalLog.recordFailure(TerminalCategory.MUSIC, "Music folder scan failed", e, msg)
            return MusicFolderScanResult(emptyList(), errorMessage = msg, exceptionClass = e.javaClass.simpleName)
        }

        if (!hasPersistedReadPermission(treeUri)) {
            JarvisTerminalLog.recordWarn(
                TerminalCategory.PERMISSION,
                "No persisted read grant found for saved music folder URI",
                reason = "Re-pick the Music folder if tracks fail to open"
            )
        }

        val found = mutableListOf<LocalAudioTrack>()
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanDirectory(treeUri, rootDocId, found, depth = 0)
            val sorted = found.sortedBy { it.title.lowercase(Locale.ROOT) }
            currentTracks = sorted
            MediaPlaybackBus.setPlaylist(sorted)
            JarvisTerminalLog.recordOk(TerminalCategory.MUSIC, "Scanned SAF music folder: ${sorted.size} track(s)")
            MusicFolderScanResult(sorted)
        } catch (e: SecurityException) {
            val msg = "SecurityException: Folder read permission revoked. Please pick the Music folder again."
            JarvisTerminalLog.recordFailure(TerminalCategory.MUSIC, "Music folder scan failed", e, msg)
            currentTracks = emptyList()
            MediaPlaybackBus.setPlaylist(emptyList())
            MusicFolderScanResult(emptyList(), errorMessage = msg, exceptionClass = e.javaClass.simpleName)
        } catch (e: Exception) {
            val msg = "${e.javaClass.simpleName}: ${e.message ?: "Unable to read selected folder"}"
            JarvisTerminalLog.recordFailure(TerminalCategory.MUSIC, "Music folder scan failed", e, msg)
            currentTracks = emptyList()
            MediaPlaybackBus.setPlaylist(emptyList())
            MusicFolderScanResult(emptyList(), errorMessage = msg, exceptionClass = e.javaClass.simpleName)
        }
    }

    private fun scanDirectory(
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<LocalAudioTrack>,
        depth: Int
    ) {
        if (depth > 2 || out.size >= 500) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext() && out.size < 500) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    scanDirectory(treeUri, docId, out, depth + 1)
                } else if (isSupportedAudio(name, mime)) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val title = name.substringBeforeLast('.').replace('_', ' ').trim()
                    out.add(
                        LocalAudioTrack(
                            uriString = docUri.toString(),
                            displayName = name,
                            title = title.ifBlank { name }
                        )
                    )
                }
            }
        }
    }

    private fun isSupportedAudio(name: String, mime: String): Boolean {
        if (mime.startsWith("audio/")) return true
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
            lower.endsWith(".aac") || lower.endsWith(".wav") ||
            lower.endsWith(".ogg") || lower.endsWith(".flac")
    }

    fun findBestMatch(query: String, tracks: List<LocalAudioTrack> = currentTracks): LocalAudioTrack? {
        val normQuery = query.trim().lowercase(Locale.ROOT)
        if (normQuery.isEmpty() || tracks.isEmpty()) return null
        tracks.firstOrNull { it.title.lowercase(Locale.ROOT) == normQuery }?.let { return it }
        tracks.firstOrNull { it.title.lowercase(Locale.ROOT).contains(normQuery) }?.let { return it }
        val tokens = normQuery.split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return null
        return tracks.maxByOrNull { track ->
            val lower = track.title.lowercase(Locale.ROOT)
            tokens.count { lower.contains(it) }
        }?.takeIf { track ->
            val lower = track.title.lowercase(Locale.ROOT)
            tokens.any { lower.contains(it) }
        }
    }

    fun playTrack(track: LocalAudioTrack, logTap: Boolean = true): Boolean {
        JarvisTerminalLog.recordDebug(
            component = "LocalMusicSafRepository",
            function = "playTrack",
            stage = MediaPlaybackBus.STAGE_PLAY_TAP,
            message = "enter title=${track.title} cachedTracks=${currentTracks.size}"
        )
        return try {
            try {
                if (currentTracks.isNotEmpty() && MediaPlaybackBus.state.value.playlist.isEmpty()) {
                    MediaPlaybackBus.setPlaylist(currentTracks)
                }
            } catch (t: Throwable) {
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.MUSIC,
                    stage = MediaPlaybackBus.STAGE_PLAY_TAP,
                    component = "LocalMusicSafRepository",
                    message = "PLAY: sync playlist failed",
                    throwable = t
                )
            }
            JarvisTerminalLog.recordDebug(
                component = "LocalMusicSafRepository",
                function = "playTrack",
                stage = MediaPlaybackBus.STAGE_SERVICE_START,
                message = "PLAY: before MediaPlaybackBus.playTrack title=${track.title}"
            )
            MediaPlaybackBus.playTrack(context, track, logTap = logTap)
            true
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.MUSIC,
                stage = MediaPlaybackBus.STAGE_SERVICE_START,
                component = "LocalMusicSafRepository",
                message = "PLAY: LocalMusicSafRepository.playTrack failed",
                throwable = t
            )
            false
        } finally {
            JarvisTerminalLog.recordDebug(
                component = "LocalMusicSafRepository",
                function = "playTrack",
                stage = MediaPlaybackBus.STAGE_SERVICE_START,
                message = "exit title=${track.title}"
            )
        }
    }

    fun pause(): Boolean = MediaPlaybackBus.pause(context)

    fun resume(): Boolean = MediaPlaybackBus.resume(context)

    fun playNext(): LocalAudioTrack? = MediaPlaybackBus.playNext(context)

    fun playPrevious(): LocalAudioTrack? = MediaPlaybackBus.playPrevious(context)

    fun isPlaying(): Boolean = MediaPlaybackBus.state.value.isPlaying

    fun stop() {
        MediaPlaybackBus.stop(context)
    }
}
