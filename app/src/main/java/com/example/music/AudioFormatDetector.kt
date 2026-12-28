package com.example.music

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.util.Locale

data class AudioProbeResult(
    val formatLabel: String,
    val bitrateKbps: Int,
    val durationMs: Long
)

/**
 * Pure Kotlin + Android metadata detector for common local audio formats:
 * MP3, M4A, AAC, WAV, OGG, OPUS, FLAC, 3GP.
 * Detects real container format from magic bytes before falling back to extension/MIME.
 */
object AudioFormatDetector {
    const val STAGE_FORMAT_DETECT = "FORMAT_DETECT"
    const val STAGE_FORMAT_UNSUPPORTED = "FORMAT_UNSUPPORTED"

    private val EXTENSION_TO_FORMAT = mapOf(
        ".mp3" to "MP3",
        ".m4a" to "M4A",
        ".aac" to "AAC",
        ".wav" to "WAV",
        ".ogg" to "OGG",
        ".opus" to "OPUS",
        ".flac" to "FLAC",
        ".3gp" to "3GP"
    )

    fun formatFromExtension(fileName: String): String {
        val lower = fileName.trim().lowercase(Locale.ROOT)
        return EXTENSION_TO_FORMAT.entries.firstOrNull { lower.endsWith(it.key) }?.value.orEmpty()
    }

    /**
     * Pure magic-byte container detection (unit-testable without Android framework).
     */
    fun detectFromMagicBytes(header: ByteArray, length: Int, fileName: String = ""): String {
        val n = length.coerceAtMost(header.size)
        if (n >= 4) {
            // FLAC: "fLaC"
            if (header[0] == 'f'.code.toByte() &&
                header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() &&
                header[3] == 'C'.code.toByte()
            ) {
                return "FLAC"
            }

            // WAV: "RIFF....WAVE"
            if (n >= 12 &&
                header[0] == 'R'.code.toByte() &&
                header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() &&
                header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() &&
                header[9] == 'A'.code.toByte() &&
                header[10] == 'V'.code.toByte() &&
                header[11] == 'E'.code.toByte()
            ) {
                return "WAV"
            }

            // OGG / OPUS: "OggS" (Opus streams carry "OpusHead" in the initial BOS page)
            if (header[0] == 'O'.code.toByte() &&
                header[1] == 'g'.code.toByte() &&
                header[2] == 'g'.code.toByte() &&
                header[3] == 'S'.code.toByte()
            ) {
                return if (containsAscii(header, n, "OpusHead")) "OPUS" else "OGG"
            }

            // MP3 ID3v2 tag
            if (header[0] == 'I'.code.toByte() &&
                header[1] == 'D'.code.toByte() &&
                header[2] == '3'.code.toByte()
            ) {
                return "MP3"
            }

            // ISO Base Media (M4A / 3GP): "ftyp" at offset 4
            if (n >= 12 &&
                header[4] == 'f'.code.toByte() &&
                header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() &&
                header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
                return when {
                    brand.startsWith("3gp") || brand.startsWith("3g2") -> "3GP"
                    brand.startsWith("m4a") || brand.startsWith("m4b") ||
                        brand.startsWith("isom") || brand.startsWith("mp41") ||
                        brand.startsWith("mp42") || brand.startsWith("qt") -> "M4A"
                    else -> formatFromExtension(fileName).ifBlank { "M4A" }
                }
            }

            // MPEG audio frame sync (distinguish ADTS AAC vs MP3 Layer III)
            val b0 = header[0].toInt() and 0xFF
            val b1 = header[1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                val layerBits = (b1 ushr 1) and 0x03
                val extFmt = formatFromExtension(fileName)
                if (layerBits == 0) {
                    // ADTS AAC header has layer == 00
                    return "AAC"
                }
                if (extFmt == "MP3" || extFmt.isEmpty()) {
                    return "MP3"
                }
            }
        }
        return formatFromExtension(fileName)
    }

    fun formatFromMimeType(mimeType: String?): String {
        val m = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            m.contains("flac") -> "FLAC"
            m.contains("opus") -> "OPUS"
            m.contains("ogg") || m.contains("vorbis") -> "OGG"
            m.contains("3gpp") || m.contains("amr") -> "3GP"
            m.contains("mp4a") || m.contains("m4a") || m.contains("audio/mp4") -> "M4A"
            m.contains("aac") -> "AAC"
            m.contains("wav") || m.contains("x-wav") -> "WAV"
            m.contains("mpeg") || m.contains("mp3") -> "MP3"
            else -> ""
        }
    }

    fun formatBadge(formatLabel: String, bitrateKbps: Int): String {
        val fmt = formatLabel.trim().uppercase(Locale.ROOT)
        if (fmt.isEmpty()) {
            return if (bitrateKbps > 0) "$bitrateKbps kbps" else ""
        }
        return if (bitrateKbps > 0) "$fmt $bitrateKbps kbps" else fmt
    }

    fun formatDurationMs(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun summarizeFormats(tracks: List<LocalAudioTrack>): String {
        if (tracks.isEmpty()) return "formats: none"
        val counts = LinkedHashMap<String, Int>()
        for (track in tracks) {
            val key = track.formatLabel.trim().uppercase(Locale.ROOT)
                .ifBlank { formatFromExtension(track.displayName) }
                .ifBlank { "UNKNOWN" }
            counts[key] = (counts[key] ?: 0) + 1
        }
        val summary = counts.entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key}=${it.value}" }
        return "formats: $summary"
    }

    fun probeAudioInfo(
        context: Context,
        uri: Uri,
        displayName: String,
        sizeBytes: Long
    ): AudioProbeResult {
        var detectedFormat = ""
        runCatching {
            val header = ByteArray(64)
            context.contentResolver.openInputStream(uri)?.use { input ->
                var totalRead = 0
                while (totalRead < header.size) {
                    val r = input.read(header, totalRead, header.size - totalRead)
                    if (r <= 0) break
                    totalRead += r
                }
                if (totalRead > 0) {
                    detectedFormat = detectFromMagicBytes(header, totalRead, displayName)
                }
            }
        }

        var bitrateKbps = 0
        var durationMs = 0L
        var mimeFormat = ""

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val rawMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            mimeFormat = formatFromMimeType(rawMime)
            val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
            if (rawBitrate > 0L) {
                bitrateKbps = ((rawBitrate + 500L) / 1000L).toInt()
            }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            // Keep magic-byte / extension detection when retriever cannot parse a container.
        } finally {
            runCatching { retriever.release() }
        }

        if (bitrateKbps <= 0 || mimeFormat.isEmpty()) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        if (mimeFormat.isEmpty()) mimeFormat = formatFromMimeType(mime)
                        if (bitrateKbps <= 0 && fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val br = fmt.getInteger(MediaFormat.KEY_BIT_RATE)
                            if (br > 0) bitrateKbps = (br + 500) / 1000
                        }
                        if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            val durUs = fmt.getLong(MediaFormat.KEY_DURATION)
                            if (durUs > 0L) durationMs = durUs / 1000L
                        }
                        break
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { extractor.release() }
            }
        }

        if (bitrateKbps <= 0 && sizeBytes > 0L && durationMs >= 1000L) {
            bitrateKbps = ((sizeBytes * 8L) / durationMs).toInt().coerceIn(8, 5000)
        }

        val finalFormat = detectedFormat
            .ifBlank { mimeFormat }
            .ifBlank { formatFromExtension(displayName) }

        return AudioProbeResult(
            formatLabel = finalFormat,
            bitrateKbps = bitrateKbps,
            durationMs = durationMs
        )
    }

    private fun containsAscii(buffer: ByteArray, length: Int, needle: String): Boolean {
        val target = needle.toByteArray(Charsets.US_ASCII)
        if (target.isEmpty() || length < target.size) return false
        val limit = length - target.size
        for (i in 0..limit) {
            var matched = true
            for (j in target.indices) {
                if (buffer[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }
}
