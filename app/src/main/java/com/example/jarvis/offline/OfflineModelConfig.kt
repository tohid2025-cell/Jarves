package com.example.jarvis.offline

import com.example.R
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

enum class OfflineComponentType(val id: String, val logName: String) {
    ASR("asr", "STT"),
    LLM("llm", "LLM"),
    TTS("tts", "TTS");

    companion object {
        fun fromId(id: String?): OfflineComponentType? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class OfflineModelStatus(val id: String) {
    NOT_INSTALLED("not_installed"),
    DOWNLOADING("downloading"),
    INSTALLED("installed"),
    FAILED("failed")
}

data class OfflineModelSpec(
    val id: String,
    val type: OfflineComponentType,
    val displayNameEn: String,
    val displayNameBn: String,
    val fileName: String,
    val approxSizeBytes: Long,
    val downloadUrl: String,
    val expectedSha256: String,
    val requiresUserSource: Boolean,
    val sourceNoteEn: String,
    val sourceNoteBn: String,
    val officialPageName: String = "",
    val officialPageUrl: String = "",
    val licenseNoteEn: String = "",
    val licenseNoteBn: String = ""
) {
    val sizeLabel: String
        get() = OfflineModelConfig.formatBytes(approxSizeBytes)

    val requiredFreeBytes: Long
        get() = approxSizeBytes + OfflineModelConfig.REQUIRED_FREE_BUFFER_BYTES

    val requiredFreeLabel: String
        get() = OfflineModelConfig.formatBytes(requiredFreeBytes)

    fun effectiveDownloadUrl(customUrl: String = ""): String =
        customUrl.trim().ifBlank { downloadUrl.trim() }

    fun hasVerifiedDownloadUrl(customUrl: String = ""): Boolean {
        val url = effectiveDownloadUrl(customUrl)
        return url.startsWith("https://", ignoreCase = true)
    }
}

data class OfflineModelRuntimeState(
    val type: OfflineComponentType,
    val status: OfflineModelStatus = OfflineModelStatus.NOT_INSTALLED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val localFileSizeBytes: Long = 0L,
    val verifiedSha256: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

data class OfflineSetupChecklistResult(
    val isWifiConnected: Boolean,
    val freeBytes: Long,
    val requiredFreeBytesForMissing: Long,
    val hasEnoughStorage: Boolean,
    val readyCount: Int,
    val totalCount: Int,
    val missingComponents: List<OfflineComponentType>,
    val allReady: Boolean
) {
    val startButtonEnabled: Boolean
        get() = allReady

    val firstMissing: OfflineComponentType?
        get() = missingComponents.firstOrNull()
}

data class StorageCheckResult(
    val ok: Boolean,
    val freeBytes: Long,
    val modelSizeBytes: Long,
    val neededBytes: Long
)

data class ModeSwitchEvent(
    val fromMode: String,
    val toMode: String,
    val shouldRestartSession: Boolean
)

/**
 * Single configuration source for all replaceable offline voice models.
 * Update model names, URLs, sizes, and SHA-256 hashes here without touching controllers or UI.
 *
 * Security & honesty notes:
 * - Gemma 3 1B INT4 has an official Hugging Face page (litert-community/Gemma3-1B-IT) governed
 *   by Google's Gemma Terms of Use, plus a verified SHA-256 direct mirror URL.
 * - Sarvam Edge mobile ASR/TTS binaries are NOT publicly hosted without enterprise access,
 *   so their default download URLs and SHA-256 hashes are intentionally left empty rather
 *   than fabricating fake URLs or checksums. Users can supply an authorized URL + SHA-256
 *   or import a local model file via Android's Storage Access Framework picker.
 */
object OfflineModelConfig {
    const val MODELS_DIR_NAME = "offline_models"
    const val REQUIRED_FREE_BUFFER_BYTES = 500L * 1024L * 1024L // 500 MB safety buffer

    const val DEFAULT_LLM_MODEL_NAME = "gemma3-1b-it-int4.task"
    const val DEFAULT_ASR_MODEL_NAME = "sarvam_edge_asr_bn_en.bin"
    const val DEFAULT_TTS_MODEL_NAME = "sarvam_edge_tts_bn_en.bin"

    // Terminal event stages (all appear in Copy Full Log under 500-event cap)
    const val STAGE_MODE_SWITCH = "MODE_SWITCH"
    const val STAGE_OFFLINE_SETUP_OPEN = "OFFLINE_SETUP_OPEN"
    const val STAGE_OFFLINE_CHECKLIST = "OFFLINE_CHECKLIST"
    const val STAGE_OFFLINE_START_BLOCKED = "OFFLINE_START_BLOCKED"
    const val STAGE_OFFLINE_SESSION_START = "OFFLINE_SESSION_START"
    const val STAGE_OFFLINE_STT_RESULT = "OFFLINE_STT_RESULT"
    const val STAGE_OFFLINE_LLM_RESULT = "OFFLINE_LLM_RESULT"
    const val STAGE_OFFLINE_TTS_RESULT = "OFFLINE_TTS_RESULT"
    const val STAGE_MODEL_DOWNLOAD_START = "MODEL_DOWNLOAD_START"
    const val STAGE_MODEL_PROGRESS = "MODEL_PROGRESS"
    const val STAGE_MODEL_VERIFY = "MODEL_VERIFY"
    const val STAGE_MODEL_READY = "MODEL_READY"
    const val STAGE_MODEL_INSTALLED = "MODEL_INSTALLED"
    const val STAGE_MODEL_FAILED = "MODEL_FAILED"

    val defaultSpecs: List<OfflineModelSpec> = listOf(
        OfflineModelSpec(
            id = "sarvam_edge_asr_bn_en",
            type = OfflineComponentType.ASR,
            displayNameEn = "Sarvam Edge STT (BN + EN)",
            displayNameBn = "সার্ভাম এজ স্পিচ-টু-টেক্সট (বাংলা + ইংরেজি)",
            fileName = DEFAULT_ASR_MODEL_NAME,
            approxSizeBytes = 120L * 1024L * 1024L,
            downloadUrl = "",
            expectedSha256 = "",
            requiresUserSource = true,
            sourceNoteEn = "No verified download link yet. Import an authorized file or add a verified HTTPS URL + SHA-256.",
            sourceNoteBn = "এখনো যাচাইকৃত ডাউনলোড লিংক নেই। অনুমোদিত ফাইল যোগ করুন অথবা HTTPS লিংক + SHA-256 দিন।",
            officialPageName = "Sarvam AI – Sarvam Edge",
            officialPageUrl = "https://www.sarvam.ai",
            licenseNoteEn = "Distributed via Sarvam AI enterprise/developer access; no public direct download exists.",
            licenseNoteBn = "সার্ভাম এআই এন্টারপ্রাইজ/ডেভেলপার অনুমোদনের মাধ্যমে পাওয়া যায়; পাবলিক সরাসরি ডাউনলোড নেই।"
        ),
        OfflineModelSpec(
            id = "gemma3_1b_it_int4",
            type = OfflineComponentType.LLM,
            displayNameEn = "Gemma 3 1B INT4 (Language Model)",
            displayNameBn = "জেমা ৩ ১বি আইএনটি৪ (ভাষা মডেল)",
            fileName = DEFAULT_LLM_MODEL_NAME,
            approxSizeBytes = 581_959_680L, // ~555 MB
            downloadUrl = "https://huggingface.co/naughtyeth/gemma3-1b-it-int4/resolve/main/gemma3-1b-it-int4.task",
            expectedSha256 = "e3d981c01aeaaac69a84ffa0d4be13281b3176731063f1bea1c9fe6887bd9dee",
            requiresUserSource = false,
            sourceNoteEn = "Direct mirror download (SHA-256 verified) saved to app-private storage.",
            sourceNoteBn = "সরাসরি মিরর ডাউনলোড (SHA-256 যাচাইকৃত), অ্যাপের প্রাইভেট স্টোরেজে সংরক্ষিত।",
            officialPageName = "Hugging Face – litert-community/Gemma3-1B-IT",
            officialPageUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT",
            licenseNoteEn = "Official weights require accepting Google's Gemma Terms of Use on Hugging Face before downloading.",
            licenseNoteBn = "অফিসিয়াল মডেল ডাউনলোডের আগে Hugging Face পেজে Google-এর Gemma Terms of Use গ্রহণ করতে হবে।"
        ),
        OfflineModelSpec(
            id = "sarvam_edge_tts_bn_en",
            type = OfflineComponentType.TTS,
            displayNameEn = "Sarvam Edge TTS (BN + EN)",
            displayNameBn = "সার্ভাম এজ ভয়েস (বাংলা + ইংরেজি)",
            fileName = DEFAULT_TTS_MODEL_NAME,
            approxSizeBytes = 80L * 1024L * 1024L,
            downloadUrl = "",
            expectedSha256 = "",
            requiresUserSource = true,
            sourceNoteEn = "No verified download link yet. Import an authorized file or add a verified HTTPS URL + SHA-256.",
            sourceNoteBn = "এখনো যাচাইকৃত ডাউনলোড লিংক নেই। অনুমোদিত ফাইল যোগ করুন অথবা HTTPS লিংক + SHA-256 দিন।",
            officialPageName = "Sarvam AI – Sarvam Edge",
            officialPageUrl = "https://www.sarvam.ai",
            licenseNoteEn = "Distributed via Sarvam AI enterprise/developer access; no public direct download exists.",
            licenseNoteBn = "সার্ভাম এআই এন্টারপ্রাইজ/ডেভেলপার অনুমোদনের মাধ্যমে পাওয়া যায়; পাবলিক সরাসরি ডাউনলোড নেই।"
        )
    )

    fun specFor(type: OfflineComponentType): OfflineModelSpec =
        defaultSpecs.first { it.type == type }

    fun missingStringResFor(type: OfflineComponentType): Int = when (type) {
        OfflineComponentType.ASR -> R.string.offline_missing_stt
        OfflineComponentType.LLM -> R.string.offline_missing_llm
        OfflineComponentType.TTS -> R.string.offline_missing_tts
    }

    /**
     * Pure evaluator for the Offline setup checklist and Start button gating.
     */
    fun evaluateSetupChecklist(
        modelStates: Map<OfflineComponentType, OfflineModelRuntimeState>,
        freeBytes: Long,
        isWifiConnected: Boolean
    ): OfflineSetupChecklistResult {
        val orderedTypes = listOf(
            OfflineComponentType.ASR,
            OfflineComponentType.LLM,
            OfflineComponentType.TTS
        )
        val missing = orderedTypes.filter { type ->
            modelStates[type]?.status != OfflineModelStatus.INSTALLED
        }
        val missingModelBytes = missing.sumOf { specFor(it).approxSizeBytes }
        val requiredFreeForMissing = if (missing.isEmpty()) 0L else missingModelBytes + REQUIRED_FREE_BUFFER_BYTES
        val safeFree = freeBytes.coerceAtLeast(0L)
        val hasEnoughStorage = missing.isEmpty() || safeFree >= requiredFreeForMissing
        val readyCount = orderedTypes.size - missing.size
        return OfflineSetupChecklistResult(
            isWifiConnected = isWifiConnected,
            freeBytes = safeFree,
            requiredFreeBytesForMissing = requiredFreeForMissing,
            hasEnoughStorage = hasEnoughStorage,
            readyCount = readyCount,
            totalCount = orderedTypes.size,
            missingComponents = missing,
            allReady = missing.isEmpty()
        )
    }

    /**
     * Pure free-storage check: requires freeBytes >= modelSizeBytes + 500 MB.
     */
    fun checkFreeStorage(freeBytes: Long, modelSizeBytes: Long): StorageCheckResult {
        val safeModelSize = modelSizeBytes.coerceAtLeast(0L)
        val safeFree = freeBytes.coerceAtLeast(0L)
        val needed = safeModelSize + REQUIRED_FREE_BUFFER_BYTES
        return StorageCheckResult(
            ok = safeFree >= needed,
            freeBytes = safeFree,
            modelSizeBytes = safeModelSize,
            neededBytes = needed
        )
    }

    /**
     * Pure mode-switch planner used by both ViewModel and unit tests.
     */
    fun planModeSwitch(
        wasOffline: Boolean,
        nextOffline: Boolean,
        isSessionActive: Boolean
    ): ModeSwitchEvent? {
        if (wasOffline == nextOffline) return null
        return ModeSwitchEvent(
            fromMode = if (wasOffline) "offline" else "online",
            toMode = if (nextOffline) "offline" else "online",
            shouldRestartSession = isSessionActive
        )
    }

    /**
     * Throttles MODEL_PROGRESS logging to every 10% bucket (0, 10, 20, ..., 100).
     */
    fun progressBucketToLog(lastLoggedBucket: Int, downloadedBytes: Long, totalBytes: Long): Int? {
        if (totalBytes <= 0L) return null
        val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        val bucket = (pct / 10) * 10
        return if (bucket > lastLoggedBucket) bucket else null
    }

    fun isValidSha256Format(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length == 64 && clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun computeSha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.US, it) }
    }

    fun computeSha256(file: File): String {
        file.inputStream().buffered().use { return computeSha256(it) }
    }

    fun verifySha256(actualHex: String, expectedHex: String): Boolean {
        val cleanExpected = expectedHex.trim().lowercase(Locale.US)
        if (!isValidSha256Format(cleanExpected)) return false
        return actualHex.trim().lowercase(Locale.US) == cleanExpected
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val mb = safe / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }
}
