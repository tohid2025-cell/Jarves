package com.example.voice.verification

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VoiceprintRecord(
    val originalEmbedding: FloatArray,
    val learnedEmbedding: FloatArray,
    val phraseCount: Int,
    val enrolledAtMs: Long,
    val modelAssetName: String,
    val adaptationCount: Int = 0,
    val lastAdaptedAtMs: Long? = null,
    val driftLocked: Boolean = false,
    val enrolledMinScore: Float? = null,
    val enrolledMaxScore: Float? = null,
    val enrollmentProgressCount: Int = 2
) {
    /** Active embedding used for runtime speaker matching. */
    val embedding: FloatArray
        get() = learnedEmbedding

    val baselineSimilarity: Float
        get() = SpeakerFeatureExtractor.cosineSimilarity(originalEmbedding, learnedEmbedding)
}

/**
 * Stores two local embeddings in app-private storage (`filesDir/jarvis_voiceprint.json`):
 * 1. `originalEmbedding` — baseline from initial enrollment (never modified).
 * 2. `learnedEmbedding` — online-refined embedding that stays anchored to `originalEmbedding`.
 * Protected from `Clear Cache`.
 */
class VoiceprintStore(context: Context) {

    private val storeFile = File(context.applicationContext.filesDir, "jarvis_voiceprint.json")
    private val backupFile = File(context.applicationContext.filesDir, "jarvis_voiceprint_backup.json")
    private val lock = Any()

    fun hasVoiceprint(): Boolean = loadVoiceprint() != null

    fun loadVoiceprint(): VoiceprintRecord? {
        synchronized(lock) {
            if (!storeFile.exists()) return null
            return try {
                val json = JSONObject(storeFile.readText())
                val origArr = json.optJSONArray("originalEmbedding")
                    ?: json.optJSONArray("embedding")
                    ?: return null
                if (origArr.length() == 0) return null
                val origVec = SpeakerFeatureExtractor.l2Normalize(
                    FloatArray(origArr.length()) { i -> origArr.optDouble(i, 0.0).toFloat() }
                )

                val learnedArr = json.optJSONArray("learnedEmbedding")
                val learnedVec = if (learnedArr != null && learnedArr.length() == origVec.size) {
                    SpeakerFeatureExtractor.l2Normalize(
                        FloatArray(learnedArr.length()) { i -> learnedArr.optDouble(i, 0.0).toFloat() }
                    )
                } else {
                    origVec.copyOf()
                }

                val lastAdapted = if (json.has("lastAdaptedAtMs") && !json.isNull("lastAdaptedAtMs")) {
                    json.optLong("lastAdaptedAtMs", 0L).takeIf { it > 0L }
                } else {
                    null
                }

                val minSc = if (json.has("enrolledMinScore") && !json.isNull("enrolledMinScore")) {
                    json.optDouble("enrolledMinScore").toFloat().takeIf { it.isFinite() }
                } else {
                    null
                }
                val maxSc = if (json.has("enrolledMaxScore") && !json.isNull("enrolledMaxScore")) {
                    json.optDouble("enrolledMaxScore").toFloat().takeIf { it.isFinite() }
                } else {
                    null
                }

                VoiceprintRecord(
                    originalEmbedding = origVec,
                    learnedEmbedding = learnedVec,
                    phraseCount = json.optInt("phraseCount", 1),
                    enrolledAtMs = json.optLong("enrolledAtMs", storeFile.lastModified()),
                    modelAssetName = json.optString("modelAssetName", OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME),
                    adaptationCount = json.optInt("adaptationCount", 0).coerceAtLeast(0),
                    lastAdaptedAtMs = lastAdapted,
                    driftLocked = json.optBoolean("driftLocked", false),
                    enrolledMinScore = minSc,
                    enrolledMaxScore = maxSc,
                    enrollmentProgressCount = json.optInt(
                        "enrollmentProgressCount",
                        json.optInt("phraseCount", 2).coerceAtLeast(2)
                    ).coerceIn(2, 20)
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    fun saveVoiceprint(
        embedding: FloatArray,
        phraseCount: Int,
        modelAssetName: String,
        enrolledMinScore: Float? = null,
        enrolledMaxScore: Float? = null
    ): VoiceprintRecord {
        synchronized(lock) {
            val normalized = SpeakerFeatureExtractor.l2Normalize(embedding)
            val now = System.currentTimeMillis()
            val record = VoiceprintRecord(
                originalEmbedding = normalized,
                learnedEmbedding = normalized.copyOf(),
                phraseCount = phraseCount,
                enrolledAtMs = now,
                modelAssetName = modelAssetName,
                adaptationCount = 0,
                lastAdaptedAtMs = null,
                driftLocked = false,
                enrolledMinScore = enrolledMinScore,
                enrolledMaxScore = enrolledMaxScore,
                enrollmentProgressCount = phraseCount.coerceIn(2, 20)
            )
            writeRecordLocked(record)
            return record
        }
    }

    fun updateLearnedEmbedding(
        newLearnedEmbedding: FloatArray,
        adaptationCount: Int,
        driftLocked: Boolean
    ): VoiceprintRecord? {
        synchronized(lock) {
            val current = loadVoiceprint() ?: return null
            val normalizedLearned = SpeakerFeatureExtractor.l2Normalize(newLearnedEmbedding)
            val updated = current.copy(
                learnedEmbedding = normalizedLearned,
                adaptationCount = adaptationCount.coerceAtLeast(0),
                lastAdaptedAtMs = System.currentTimeMillis(),
                driftLocked = driftLocked
            )
            writeRecordLocked(updated)
            return updated
        }
    }

    fun markDriftLocked(locked: Boolean): VoiceprintRecord? {
        synchronized(lock) {
            val current = loadVoiceprint() ?: return null
            val updated = current.copy(driftLocked = locked)
            writeRecordLocked(updated)
            return updated
        }
    }

    fun resetToOriginalVoiceprint(): VoiceprintRecord? {
        synchronized(lock) {
            val current = loadVoiceprint() ?: return null
            val reset = current.copy(
                learnedEmbedding = current.originalEmbedding.copyOf(),
                adaptationCount = 0,
                lastAdaptedAtMs = null,
                driftLocked = false
            )
            writeRecordLocked(reset)
            return reset
        }
    }

    private fun writeRecordLocked(record: VoiceprintRecord) {
        val origArr = JSONArray().apply {
            for (v in record.originalEmbedding) put(v.toDouble())
        }
        val learnedArr = JSONArray().apply {
            for (v in record.learnedEmbedding) put(v.toDouble())
        }
        val obj = JSONObject()
            .put("embedding", learnedArr) // backward-compatible mirror
            .put("originalEmbedding", origArr)
            .put("learnedEmbedding", learnedArr)
            .put("phraseCount", record.phraseCount)
            .put("enrolledAtMs", record.enrolledAtMs)
            .put("modelAssetName", record.modelAssetName)
            .put("adaptationCount", record.adaptationCount)
            .put("driftLocked", record.driftLocked)
            .put("enrollmentProgressCount", record.enrollmentProgressCount.coerceIn(2, 20))
        if (record.lastAdaptedAtMs != null) {
            obj.put("lastAdaptedAtMs", record.lastAdaptedAtMs)
        }
        if (record.enrolledMinScore != null) {
            obj.put("enrolledMinScore", record.enrolledMinScore.toDouble())
        }
        if (record.enrolledMaxScore != null) {
            obj.put("enrolledMaxScore", record.enrolledMaxScore.toDouble())
        }
        val tmpFile = File(storeFile.parentFile, "jarvis_voiceprint.json.tmp")
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        java.io.FileOutputStream(tmpFile).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
        if (!tmpFile.renameTo(storeFile)) {
            tmpFile.copyTo(storeFile, overwrite = true)
            tmpFile.delete()
        }
    }

    fun updateEnrollmentProgressCount(progressCount: Int): VoiceprintRecord? {
        synchronized(lock) {
            val current = loadVoiceprint() ?: return null
            val updated = current.copy(enrollmentProgressCount = progressCount.coerceIn(2, 20))
            writeRecordLocked(updated)
            return updated
        }
    }

    fun hasBackup(): Boolean {
        synchronized(lock) {
            return backupFile.exists() && backupFile.length() > 0L
        }
    }

    fun backupCurrentVoiceprint(): Boolean {
        synchronized(lock) {
            if (!storeFile.exists() || storeFile.length() == 0L) return false
            return try {
                val tmp = File(backupFile.parentFile, "jarvis_voiceprint_backup.json.tmp")
                val bytes = storeFile.readBytes()
                java.io.FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
                if (!tmp.renameTo(backupFile)) {
                    tmp.copyTo(backupFile, overwrite = true)
                    tmp.delete()
                }
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun restoreBackup(): VoiceprintRecord? {
        synchronized(lock) {
            if (!backupFile.exists() || backupFile.length() == 0L) return null
            return try {
                val tmp = File(storeFile.parentFile, "jarvis_voiceprint.json.tmp")
                val bytes = backupFile.readBytes()
                java.io.FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
                if (!tmp.renameTo(storeFile)) {
                    tmp.copyTo(storeFile, overwrite = true)
                    tmp.delete()
                }
                loadVoiceprint()
            } catch (_: Exception) {
                null
            }
        }
    }

    fun deleteBackup() {
        synchronized(lock) {
            runCatching {
                if (backupFile.exists()) backupFile.delete()
            }
        }
    }

    fun deleteVoiceprint() {
        synchronized(lock) {
            try {
                if (storeFile.exists()) {
                    storeFile.delete()
                }
            } catch (_: Exception) {
            }
        }
    }
}
