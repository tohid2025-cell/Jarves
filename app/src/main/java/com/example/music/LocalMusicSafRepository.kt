package com.example.music

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.DocumentsContract
import java.util.Locale

data class LocalAudioTrack(
    val uriString: String,
    val displayName: String,
    val title: String
)

/**
 * Zero-copy local music player backed by the Android SAF Folder Picker (OpenDocumentTree).
 * Never requests broad READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE permissions and never copies files.
 */
class LocalMusicSafRepository(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var currentTracks: List<LocalAudioTrack> = emptyList()
    private var currentIndex: Int = -1

    fun takePersistableFolderPermission(treeUri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun scanFolder(treeUriString: String): List<LocalAudioTrack> {
        if (treeUriString.isBlank()) {
            currentTracks = emptyList()
            return emptyList()
        }
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return emptyList()
        val found = mutableListOf<LocalAudioTrack>()
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanDirectory(treeUri, rootDocId, found, depth = 0)
        }
        currentTracks = found.sortedBy { it.title.lowercase(Locale.ROOT) }
        return currentTracks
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

    fun playTrack(
        track: LocalAudioTrack,
        onCompletion: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ): Boolean {
        stop()
        val idx = currentTracks.indexOfFirst { it.uriString == track.uriString }
        currentIndex = idx
        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, Uri.parse(track.uriString))
                setOnPreparedListener { it.start() }
                setOnCompletionListener { onCompletion?.invoke() }
                setOnErrorListener { _, what, extra ->
                    onError?.invoke("MediaPlayer error ($what/$extra)")
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            true
        } catch (e: Exception) {
            onError?.invoke(e.message ?: "Playback failed")
            false
        }
    }

    fun pause(): Boolean {
        val mp = mediaPlayer ?: return false
        return try {
            if (mp.isPlaying) {
                mp.pause()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resume(): Boolean {
        val mp = mediaPlayer ?: return false
        return try {
            if (!mp.isPlaying) {
                mp.start()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun playNext(
        onCompletion: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ): LocalAudioTrack? {
        if (currentTracks.isEmpty()) return null
        val nextIndex = if (currentIndex in currentTracks.indices) {
            (currentIndex + 1) % currentTracks.size
        } else {
            0
        }
        val next = currentTracks[nextIndex]
        return if (playTrack(next, onCompletion, onError)) next else null
    }

    fun isPlaying(): Boolean = try {
        mediaPlayer?.isPlaying == true
    } catch (_: Exception) {
        false
    }

    fun stop() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
    }
}
