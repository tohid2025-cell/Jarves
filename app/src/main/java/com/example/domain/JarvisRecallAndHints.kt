package com.example.domain

import com.example.data.local.ExternalApiConfig
import com.example.data.local.PersonalMemoryEntity
import com.example.data.local.PersonalMemoryListType
import com.example.data.resources.PackRecallHit
import com.example.model.AppLanguage
import java.text.SimpleDateFormat
import java.util.Locale

data class EmotionKeywordHint(
    val keyword: String,
    val labelEn: String
)

data class MemoryIntentResult(
    val textToSave: String,
    val suggestedList: PersonalMemoryListType?, // null => ask user with 4 buttons
    val suggestedPolarity: String = "" // "like", "dislike", or ""
)

enum class RecallQueryKind {
    NONE,
    PAST_EVENT,
    PERSON_NEWS
}

enum class ConfidenceLevel {
    HIGH,
    MEDIUM,
    LOW
}

object JarvisRecallAndHints {

    val EMOTION_HINTS: List<EmotionKeywordHint> = listOf(
        EmotionKeywordHint("ভালো লাগছে", "happy"),
        EmotionKeywordHint("খুশি", "happy"),
        EmotionKeywordHint("মন খারাপ", "sad"),
        EmotionKeywordHint("কষ্ট", "sad"),
        EmotionKeywordHint("রাগ", "angry"),
        EmotionKeywordHint("বিরক্ত", "angry"),
        EmotionKeywordHint("চিন্তা", "worried"),
        EmotionKeywordHint("ভয়", "worried"),
        EmotionKeywordHint("উত্তেজিত", "excited"),
        EmotionKeywordHint("দারুণ", "excited"),
        EmotionKeywordHint("happy", "happy"),
        EmotionKeywordHint("sad", "sad"),
        EmotionKeywordHint("angry", "angry"),
        EmotionKeywordHint("worried", "worried"),
        EmotionKeywordHint("excited", "excited")
    )

    /**
     * Detects emotion keyword hints ONLY to ask the user "এটা কি ধরে রাখবেন?".
     * Never auto-classifies or saves without explicit user confirmation.
     */
    fun detectEmotionHint(text: String): EmotionKeywordHint? {
        val normalized = text.trim()
        if (normalized.isEmpty()) return null
        val lower = normalized.lowercase(Locale.ROOT)
        return EMOTION_HINTS.firstOrNull { hint ->
            lower.contains(hint.keyword.lowercase(Locale.ROOT))
        }
    }

    /**
     * Detects explicit requests to save into personal lists.
     * Ambiguous phrases like "এটা পছন্দ" or "এটা শেখো" intentionally return suggestedList = null
     * or only the explicitly named list — never guessed from emotion or tone.
     */
    fun detectMemoryListIntent(text: String): MemoryIntentResult? {
        val cleaned = text.trim()
        if (cleaned.length < 3) return null
        val lower = cleaned.lowercase(Locale.ROOT)

        val triggers = listOf(
            "এটা পছন্দ", "পছন্দ করলাম", "পছন্দের তালিকায়", "পছন্দে রাখো",
            "এটা অপছন্দ", "অপছন্দ করি", "অপছন্দে রাখো",
            "এটা শেখো", "শিখে রাখো", "লার্ন মোডে রাখো", "লার্ন মোডে সেভ",
            "জ্ঞানে রাখো", "জ্ঞান লিস্টে", "লিস্টে রাখো", "তালিকায় রাখো",
            "like this", "dislike this", "learn this", "save to list", "add to learn mode", "add to knowledge"
        )
        if (triggers.none { lower.contains(it) }) return null

        // Only pre-fill list when the user explicitly names it; otherwise return null so the 4-button picker asks.
        val explicitList: PersonalMemoryListType? = when {
            lower.contains("লার্ন মোডে") || lower.contains("learn mode") -> PersonalMemoryListType.LEARN_MODE
            lower.contains("জ্ঞান লিস্টে") || lower.contains("জ্ঞানে রাখো") || lower.contains("add to knowledge") -> PersonalMemoryListType.KNOWLEDGE
            lower.contains("পছন্দের তালিকায়") || lower.contains("পছন্দে রাখো") -> PersonalMemoryListType.LIKES_DISLIKES
            lower.contains("অপছন্দে রাখো") -> PersonalMemoryListType.LIKES_DISLIKES
            else -> null
        }
        val explicitPolarity = when {
            explicitList == PersonalMemoryListType.LIKES_DISLIKES && lower.contains("অপছন্দ") -> "dislike"
            explicitList == PersonalMemoryListType.LIKES_DISLIKES && lower.contains("পছন্দ") -> "like"
            else -> ""
        }
        return MemoryIntentResult(
            textToSave = cleaned,
            suggestedList = explicitList,
            suggestedPolarity = explicitPolarity
        )
    }

    fun classifyRecallQuery(text: String): RecallQueryKind {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.length < 5) return RecallQueryKind.NONE

        val newsKeywords = listOf(
            "নিউজ", "খবর", "ভাইরাল", "সংবাদ", "news", "viral", "headline", "article"
        )
        if (newsKeywords.any { lower.contains(it) }) {
            return RecallQueryKind.PERSON_NEWS
        }

        val hasYear = Regex("\\b(19\\d{2}|20\\d{2})\\b").containsMatchIn(lower)
        val pastKeywords = listOf(
            "কী হয়েছিল", "কি হয়েছিল", "সালের", "সালে", "ইতিহাস", "পুরনো ঘটনা",
            "what happened", "history of", "in 20", "in 19"
        )
        if (hasYear || pastKeywords.any { lower.contains(it) }) {
            return RecallQueryKind.PAST_EVENT
        }

        return RecallQueryKind.NONE
    }

    fun matchExternalApiByPurpose(query: String, apis: List<ExternalApiConfig>): ExternalApiConfig? {
        val lower = query.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return null
        val weatherCue = listOf("আবহাওয়া", "বৃষ্টি", "তাপমাত্রা", "weather", "forecast", "temperature")
        if (weatherCue.any { lower.contains(it) }) {
            return apis.firstOrNull {
                it.purpose.contains("weather", true) || it.purpose.contains("আবহাওয়া") || it.name.contains("weather", true)
            } ?: ExternalApiConfig(id = "weather_unconfigured", name = "Weather API", purpose = "weather", baseUrl = "", enabled = false)
        }
        return apis.firstOrNull { api ->
            api.purpose.isNotBlank() && lower.contains(api.purpose.lowercase(Locale.ROOT))
        }
    }

    fun scoreToConfidence(score: Float): ConfidenceLevel = when {
        score >= 0.72f -> ConfidenceLevel.HIGH
        score >= 0.48f -> ConfidenceLevel.MEDIUM
        else -> ConfidenceLevel.LOW
    }

    fun isPackOlderThanDays(isoDate: String, maxDays: Int = 180, nowMs: Long = System.currentTimeMillis()): Boolean {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed = sdf.parse(isoDate.trim()) ?: return false
            val diffDays = (nowMs - parsed.time) / (1000L * 60L * 60L * 24L)
            diffDays > maxDays
        } catch (_: Exception) {
            false
        }
    }

    fun searchKnowledgeList(query: String, items: List<PersonalMemoryEntity>): Pair<PersonalMemoryEntity, Float>? {
        val tokens = query.lowercase(Locale.ROOT)
            .replace(Regex("[?,।!.:;\"'()\\[\\]]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .distinct()
        if (tokens.isEmpty()) return null

        val knowledgeItems = items.filter { it.listName == PersonalMemoryListType.KNOWLEDGE.storageKey }
        var best: Pair<PersonalMemoryEntity, Float>? = null
        knowledgeItems.forEach { entry ->
            val lower = entry.text.lowercase(Locale.ROOT)
            val matched = tokens.count { lower.contains(it) }
            if (matched > 0) {
                val score = (matched.toFloat() / tokens.size.toFloat()).coerceIn(0f, 1f)
                if (score >= 0.4f && (best == null || score > best.second)) {
                    best = entry to score
                }
            }
        }
        return best
    }

    fun formatOfflinePackAnswer(
        hit: PackRecallHit,
        language: AppLanguage
    ): String {
        val conf = when (scoreToConfidence(hit.score)) {
            ConfidenceLevel.HIGH -> if (language == AppLanguage.BENGALI) "উচ্চ" else "High"
            ConfidenceLevel.MEDIUM -> if (language == AppLanguage.BENGALI) "মাঝারি" else "Medium"
            ConfidenceLevel.LOW -> if (language == AppLanguage.BENGALI) "কম" else "Low"
        }
        val sourceLabel = hit.item.sourceName.ifBlank { hit.item.sourceUrl.ifBlank { hit.packFileName } }
        val isOld = isPackOlderThanDays(hit.packDate)
        return buildString {
            appendLine("${hit.item.title}: ${hit.item.shortText}")
            if (language == AppLanguage.BENGALI) {
                append("উৎস: $sourceLabel | তারিখ: ${hit.item.date} | নিশ্চয়তা: $conf")
                if (hit.item.license.isNotBlank()) append(" (${hit.item.license})")
                if (isOld) append("\nনোট: এই প্যাকটি ${hit.packDate} তারিখের (৬ মাসের বেশি পুরনো)।")
            } else {
                append("Source: $sourceLabel | Date: ${hit.item.date} | Confidence: $conf")
                if (hit.item.license.isNotBlank()) append(" (${hit.item.license})")
                if (isOld) append("\nNote: This pack is from ${hit.packDate} (older than 6 months).")
            }
        }
    }

    fun formatCantDoReply(language: AppLanguage, reason: String): String {
        return when (language) {
            AppLanguage.BENGALI -> "স্যার, আমি এই কারণে রাখতে পারিনি: $reason"
            AppLanguage.ENGLISH -> "Sir, I could not keep that because: $reason"
        }
    }
}
