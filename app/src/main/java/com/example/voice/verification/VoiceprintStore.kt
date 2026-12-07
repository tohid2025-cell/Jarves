package com.example.voice.verification

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VoiceprintRecord(
    val embedding: FloatArray,
    val phraseCount: Int,
    val enrolledAtMs: Long,
    val modelAssetName: String
)

/**
 * Stores the user's averaged L2-normalized local voiceprint in app-private storage (no encryption needed).
 * Separate from SecureKeyVault and Room ChatMessageEntity/MemoryNoteEntity.
 */
class VoiceprintStore(context: Context) {

    private val storeFile = File(context.applicationContext.filesDir, "jarvis_voiceprint.json")
    private val lock = Any()

    fun hasVoiceprint(): Boolean = loadVoiceprint() != null

    fun loadVoiceprint(): VoiceprintRecord? {
        synchronized(lock) {
            if (!storeFile.exists()) return null
            return try {
                val json = JSONObject(storeFile.readText())
                val arr = json.optJSONArray("embedding") ?: return null
                if (arr.length() == 0) return null
                val vec = FloatArray(arr.length()) { i -> arr.optDouble(i, 0.0).toFloat() }
                VoiceprintRecord(
                    embedding = SpeakerFeatureExtractor.l2Normalize(vec),
                    phraseCount = json.optInt("phraseCount", 1),
                    enrolledAtMs = json.optLong("enrolledAtMs", storeFile.lastModified()),
                    modelAssetName = json.optString("modelAssetName", OnnxSpeakerVerifier.CANONICAL_MODEL_FILENAME)
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    fun saveVoiceprint(
        embedding: FloatArray,
        phraseCount: Int,
        modelAssetName: String
    ): VoiceprintRecord {
        synchronized(lock) {
            val normalized = SpeakerFeatureExtractor.l2Normalize(embedding)
            val now = System.currentTimeMillis()
            val arr = JSONArray()
            for (v in normalized) {
                arr.put(v.toDouble())
            }
            val obj = JSONObject()
                .put("embedding", arr)
                .put("phraseCount", phraseCount)
                .put("enrolledAtMs", now)
                .put("modelAssetName", modelAssetName)
            val tmpFile = File(storeFile.parentFile, "jarvis_voiceprint.json.tmp")
            tmpFile.writeText(obj.toString())
            if (storeFile.exists()) {
                storeFile.delete()
            }
            if (!tmpFile.renameTo(storeFile)) {
                tmpFile.copyTo(storeFile, overwrite = true)
                tmpFile.delete()
            }
            return VoiceprintRecord(
                embedding = normalized,
                phraseCount = phraseCount,
                enrolledAtMs = now,
                modelAssetName = modelAssetName
            )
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
