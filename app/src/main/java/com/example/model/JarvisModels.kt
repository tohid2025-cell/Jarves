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
