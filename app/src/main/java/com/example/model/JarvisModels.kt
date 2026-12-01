package com.example.model

enum class AiProvider(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val presetModels: List<String>,
    val keyHint: String
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        defaultModel = "gemini-2.5-flash",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash",
            "gemini-2.5-flash-native-audio-preview-12-2025"
        ),
        keyHint = "AIzaSy..."
    ),
    CLAUDE(
        id = "claude",
        displayName = "Claude",
        defaultModel = "claude-sonnet-4-20250514",
        presetModels = listOf(
            "claude-sonnet-4-20250514",
            "claude-3-7-sonnet-20250219",
            "claude-3-5-haiku-20241022"
        ),
        keyHint = "sk-ant-api03-..."
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        defaultModel = "gpt-4o",
        presetModels = listOf(
            "gpt-4o",
            "gpt-4o-mini",
            "gpt-4.1",
            "o3-mini"
        ),
        keyHint = "sk-proj-..."
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom",
        defaultModel = "llama-3.3-70b-versatile",
        presetModels = listOf(
            "llama-3.3-70b-versatile",
            "deepseek-chat",
            "mistral-large-latest",
            "qwen-2.5-72b-instruct"
        ),
        keyHint = "API key / Bearer token"
    );

    companion object {
        fun fromId(id: String?): AiProvider {
            return entries.firstOrNull { it.id == id } ?: GEMINI
        }
    }

    fun officialApiKeyUrl(customBaseUrl: String = ""): String {
        return when (this) {
            GEMINI -> "https://aistudio.google.com/app/apikey"
            CLAUDE -> "https://console.anthropic.com/settings/keys"
            OPENAI -> "https://platform.openai.com/api-keys"
            CUSTOM -> {
                val lower = customBaseUrl.lowercase()
                when {
                    "openrouter" in lower -> "https://openrouter.ai/keys"
                    "groq" in lower -> "https://console.groq.com/keys"
                    "deepseek" in lower -> "https://platform.deepseek.com/api_keys"
                    "together" in lower -> "https://api.together.xyz/settings/api-keys"
                    "mistral" in lower -> "https://console.mistral.ai/api-keys"
                    "x.ai" in lower -> "https://console.x.ai/"
                    "cerebras" in lower -> "https://cloud.cerebras.ai/"
                    "fireworks" in lower -> "https://fireworks.ai/account/api-keys"
                    "perplexity" in lower -> "https://www.perplexity.ai/settings/api"
                    "sambanova" in lower -> "https://cloud.sambanova.ai/apis"
                    "nvidia" in lower -> "https://build.nvidia.com/"
                    "dashscope" in lower || "aliyuncs" in lower -> "https://dashscope.console.aliyun.com/apiKey"
                    else -> {
                        val trimmed = customBaseUrl.trim()
                        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                            val schemeEnd = trimmed.indexOf("://") + 3
                            val hostEnd = trimmed.indexOf('/', startIndex = schemeEnd)
                            if (hostEnd > schemeEnd) trimmed.substring(0, hostEnd) else trimmed
                        } else {
                            "https://openrouter.ai/keys"
                        }
                    }
                }
            }
        }
    }
}

enum class AppLanguage(
    val code: String,
    val displayName: String,
    val speechLocaleTag: String
) {
    ENGLISH("en", "English", "en-US"),
    BENGALI("bn", "বাংলা (Bengali)", "bn-BD");

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code == code } ?: ENGLISH
        }
    }
}

enum class VoiceSessionState {
    IDLE,
    LISTENING,
    LIVE_CONNECTING,
    LIVE_ACTIVE,
    THINKING,
    SPEAKING
}

enum class JarvisVoice(
    val apiVoiceName: String,
    val labelEn: String,
    val labelBn: String,
    val isFemale: Boolean,
    val ttsPitch: Float,
    val ttsRate: Float
) {
    PUCK("Puck", "Puck • Upbeat Male", "Puck • প্রাণবন্ত পুরুষ", false, 1.0f, 1.05f),
    CHARON("Charon", "Charon • Deep Male", "Charon • গম্ভীর পুরুষ", false, 0.85f, 0.98f),
    FENRIR("Fenrir", "Fenrir • Bold Male", "Fenrir • জোরালো পুরুষ", false, 0.92f, 1.06f),
    ORUS("Orus", "Orus • Calm Male", "Orus • শান্ত পুরুষ", false, 0.96f, 1.0f),
    AOEDE("Aoede", "Aoede • Warm Female", "Aoede • উষ্ণ নারী কণ্ঠ", true, 1.08f, 1.02f),
    KORE("Kore", "Kore • Clear Female", "Kore • স্পষ্ট নারী কণ্ঠ", true, 1.15f, 1.04f),
    ZEPHYR("Zephyr", "Zephyr • Bright Female", "Zephyr • উজ্জ্বল নারী কণ্ঠ", true, 1.20f, 1.06f),
    LEDA("Leda", "Leda • Soft Female", "Leda • কোমল নারী কণ্ঠ", true, 1.12f, 0.97f);

    fun displayLabel(language: AppLanguage): String {
        return when (language) {
            AppLanguage.ENGLISH -> labelEn
            AppLanguage.BENGALI -> labelBn
        }
    }

    companion object {
        fun fromApiName(name: String?): JarvisVoice {
            return entries.firstOrNull {
                it.apiVoiceName.equals(name, ignoreCase = true)
            } ?: PUCK
        }
    }
}
