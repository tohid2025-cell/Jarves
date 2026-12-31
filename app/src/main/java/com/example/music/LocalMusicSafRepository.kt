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
    val title: String,
    val sizeBytes: Long = -1L,
    val formatLabel: String = "",
    val bitrateKbps: Int = 0,
    val durationMs: Long = 0L
) {
    fun formatBadge(): String = AudioFormatDetector.formatBadge(formatLabel, bitrateKbps)
}

data class MusicFolderScanResult(
    val tracks: List<LocalAudioTrack>,
    val errorMessage: String? = null,
    val exceptionClass: String? = null,
    val skippedCount: Int = 0
)

/**
 * Pure filter & once-only skip logger for SAF local music files.
 * Rejects 0-byte files and partial downloads such as `.mp3.vm` or `.mp3.vm.au`
 * even if the document provider labels them with an `audio/` MIME type.
 */
object LocalMusicFileFilter {
    const val REASON_ZERO_BYTES = "skipped: 0 bytes"
    const val REASON_NOT_AUDIO_EXT = "skipped: not audio extension"

    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        ".mp3", ".m4a", ".aac", ".wav", ".ogg", ".opus", ".flac", ".3gp"
    )

    private val loggedSkippedKeys: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    fun hasSupportedAudioExtension(fileName: String): Boolean {
        val lower = fileName.trim().lowercase(Locale.ROOT)
        return SUPPORTED_EXTENSIONS.any { lower.endsWith(it) }
    }

    /**
     * Returns null when the file is eligible, or a skip reason string when it must be ignored.
     * Size is checked first when known (`sizeBytes >= 0L`); negative values mean unknown size
     * from the document provider cursor.
     */
    fun skipReason(fileName: String, sizeBytes: Long): String? {
        if (sizeBytes == 0L) return REASON_ZERO_BYTES
        if (!hasSupportedAudioExtension(fileName)) return REASON_NOT_AUDIO_EXT
        return null
    }

    /**
     * Logs a skipped file once per process under MUSIC / WARN with the exact reason and file name.
     * Returns true if this call logged a new event, false if it was already logged on a prior scan.
     */
    fun logSkippedOnce(fileKey: String, fileName: String, reason: String): Boolean {
        val dedupeKey = "${fileKey.trim().lowercase(Locale.ROOT)}|$reason"
        if (!loggedSkippedKeys.add(dedupeKey)) return false
        JarvisTerminalLog.recordWarn(
            category = TerminalCategory.MUSIC,
            stage = "SCAN_SKIP",
            component = "LocalMusicSafRepository",
            message = "$reason ($fileName)",
            reason = reason
        )
        return true
    }

    fun formatFileSize(sizeBytes: Long): String? {
        if (sizeBytes <= 0L) return null
        return when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> "${sizeBytes / 1024L} KB"
            else -> "$sizeBytes B"
        }
    }

    internal fun clearLoggedSkipsForTests() {
        loggedSkippedKeys.clear()
    }
}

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
        var skippedCount = 0
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            skippedCount = scanDirectory(treeUri, rootDocId, found, depth = 0)
            val sorted = found.sortedBy { it.title.lowercase(Locale.ROOT) }
            currentTracks = sorted
            MediaPlaybackBus.setPlaylist(sorted)
            JarvisTerminalLog.recordOk(
                TerminalCategory.MUSIC,
                "Scanned SAF music folder: ${sorted.size} track(s) (skipped=$skippedCount)"
            )
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.MUSIC,
                stage = AudioFormatDetector.STAGE_FORMAT_DETECT,
                component = "LocalMusicSafRepository",
                message = AudioFormatDetector.summarizeFormats(sorted)
            )
            MusicFolderScanResult(sorted, skippedCount = skippedCount)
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
    ): Int {
        if (depth > 2 || out.size >= 500) return 0
        var skipped = 0
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext() && out.size < 500) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    skipped += scanDirectory(treeUri, docId, out, depth + 1)
                    continue
                }
                var sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    runCatching { cursor.getLong(sizeIdx) }.getOrDefault(-1L)
                } else {
                    -1L
                }
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val initialSkip = LocalMusicFileFilter.skipReason(name, sizeBytes)
                if (initialSkip != null) {
                    LocalMusicFileFilter.logSkippedOnce(docUri.toString(), name, initialSkip)
                    skipped++
                    continue
                }
                // Fallback statSize check for SAF providers that omit COLUMN_SIZE
                if (sizeBytes < 0L) {
                    sizeBytes = runCatching {
                        context.contentResolver.openFileDescriptor(docUri, "r")?.use { it.statSize } ?: -1L
                    }.getOrDefault(-1L)
                    if (sizeBytes == 0L) {
                        LocalMusicFileFilter.logSkippedOnce(
                            docUri.toString(),
                            name,
                            LocalMusicFileFilter.REASON_ZERO_BYTES
                        )
                        skipped++
                        continue
                    }
                }
                val title = name.substringBeforeLast('.').replace('_', ' ').trim()
                val probe = AudioFormatDetector.probeAudioInfo(
                    context = context,
                    uri = docUri,
                    displayName = name,
                    sizeBytes = sizeBytes
                )
                out.add(
                    LocalAudioTrack(
                        uriString = docUri.toString(),
                        displayName = name,
                        title = title.ifBlank { name },
                        sizeBytes = sizeBytes,
                        formatLabel = probe.formatLabel,
                        bitrateKbps = probe.bitrateKbps,
                        durationMs = probe.durationMs
                    )
                )
            }
        }
        return skipped
    }

    fun isSupportedAudio(name: String): Boolean = LocalMusicFileFilter.hasSupportedAudioExtension(name)

    fun findBestMatch(query: String, tracks: List<LocalAudioTrack> = currentTracks): LocalAudioTrack? {
        return LocalMusicToolRegistry.findBestMatchingTrack(query, tracks)
    }

    fun playTrack(track: LocalAudioTrack, logTap: Boolean = true, startPositionMs: Long = 0L): Boolean {
        JarvisTerminalLog.recordDebug(
            component = "LocalMusicSafRepository",
            function = "playTrack",
            stage = MediaPlaybackBus.STAGE_PLAY_TAP,
            message = "enter title=${track.title} cachedTracks=${currentTracks.size} startPositionMs=$startPositionMs"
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
            MediaPlaybackBus.playTrack(context, track, logTap = logTap, startPositionMs = startPositionMs)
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
