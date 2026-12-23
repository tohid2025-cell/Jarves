package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

enum class PersonalMemoryListType(val storageKey: String) {
    LIKES_DISLIKES("likes_dislikes"),
    KNOWLEDGE("knowledge"),
    LEARN_MODE("learn_mode");

    companion object {
        fun fromKey(key: String?): PersonalMemoryListType {
            return entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) || it.name.equals(key, ignoreCase = true) }
                ?: KNOWLEDGE
        }
    }
}

@Entity(tableName = "personal_memory_items")
data class PersonalMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val text: String,
    val listName: String,
    val polarity: String = "", // "like", "dislike", or ""
    val dateAdded: Long = System.currentTimeMillis(),
    val source: String = "typed", // "typed" or "spoken"
    val language: String = "bn", // "en" or "bn"
    val optionalLink: String = "",
    val ownerPersona: String = com.example.model.MemoryScopeFilter.OWNER_SHARED
)

/**
 * Metadata for an optional external API.
 * API keys are NEVER stored here — they live strictly inside SecureKeyVault (AndroidKeyStore AES-GCM).
 */
data class ExternalApiConfig(
    val id: String,
    val name: String,
    val purpose: String,
    val baseUrl: String,
    val enabled: Boolean = false
) {
    companion object {
        fun encodeList(list: List<ExternalApiConfig>): String {
            val arr = JSONArray()
            list.forEach { api ->
                arr.put(
                    JSONObject().apply {
                        put("id", api.id)
                        put("name", api.name)
                        put("purpose", api.purpose)
                        put("baseUrl", api.baseUrl)
                        put("enabled", api.enabled)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<ExternalApiConfig> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val name = obj.optString("name").trim()
                        if (id.isNotEmpty() && name.isNotEmpty()) {
                            add(
                                ExternalApiConfig(
                                    id = id,
                                    name = name,
                                    purpose = obj.optString("purpose").trim(),
                                    baseUrl = obj.optString("baseUrl").trim(),
                                    enabled = obj.optBoolean("enabled", false)
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
