package com.example.model

data class CatalogModel(
    val rank: Int,
    val modelId: String,
    val displayName: String,
    val websiteName: String,
    val websiteDomain: String,
    val apiKeyUrl: String,
    val baseUrl: String,
    val provider: AiProvider,
    val platformSlotId: String,
    val categoryTag: String,
    val keyHint: String
)

object TopModelsCatalog {

    val top50: List<CatalogModel> = listOf(
        // 1..6 Google AI Studio (Gemini)
        CatalogModel(
            rank = 1,
            modelId = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),
        CatalogModel(
            rank = 2,
            modelId = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),
        CatalogModel(
            rank = 3,
            modelId = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),
        CatalogModel(
            rank = 4,
            modelId = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),
        CatalogModel(
            rank = 5,
            modelId = "gemini-2.0-flash-lite",
            displayName = "Gemini 2.0 Flash-Lite",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),
        CatalogModel(
            rank = 6,
            modelId = "gemini-2.5-flash-native-audio-preview-12-2025",
            displayName = "Gemini 2.5 Live Native Audio",
            websiteName = "Google AI Studio",
            websiteDomain = "aistudio.google.com",
            apiKeyUrl = "https://aistudio.google.com/app/apikey",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            provider = AiProvider.GEMINI,
            platformSlotId = "gemini",
            categoryTag = "Google",
            keyHint = "AIzaSy..."
        ),

        // 7..13 OpenAI Platform
        CatalogModel(
            rank = 7,
            modelId = "gpt-4o",
            displayName = "GPT-4o",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 8,
            modelId = "gpt-4o-mini",
            displayName = "GPT-4o Mini",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 9,
            modelId = "gpt-4.1",
            displayName = "GPT-4.1",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 10,
            modelId = "gpt-4.1-mini",
            displayName = "GPT-4.1 Mini",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 11,
            modelId = "gpt-4.1-nano",
            displayName = "GPT-4.1 Nano (Fastest)",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 12,
            modelId = "o3-mini",
            displayName = "OpenAI o3-mini",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),
        CatalogModel(
            rank = 13,
            modelId = "o4-mini",
            displayName = "OpenAI o4-mini",
            websiteName = "OpenAI Platform",
            websiteDomain = "platform.openai.com",
            apiKeyUrl = "https://platform.openai.com/api-keys",
            baseUrl = "https://api.openai.com/v1",
            provider = AiProvider.OPENAI,
            platformSlotId = "openai",
            categoryTag = "OpenAI",
            keyHint = "sk-proj-..."
        ),

        // 14..18 Anthropic Claude
        CatalogModel(
            rank = 14,
            modelId = "claude-sonnet-4-20250514",
            displayName = "Claude Sonnet 4",
            websiteName = "Anthropic Console",
            websiteDomain = "console.anthropic.com",
            apiKeyUrl = "https://console.anthropic.com/settings/keys",
            baseUrl = "https://api.anthropic.com/v1",
            provider = AiProvider.CLAUDE,
            platformSlotId = "claude",
            categoryTag = "Claude",
            keyHint = "sk-ant-api03-..."
        ),
        CatalogModel(
            rank = 15,
            modelId = "claude-opus-4-20250514",
            displayName = "Claude Opus 4",
            websiteName = "Anthropic Console",
            websiteDomain = "console.anthropic.com",
            apiKeyUrl = "https://console.anthropic.com/settings/keys",
            baseUrl = "https://api.anthropic.com/v1",
            provider = AiProvider.CLAUDE,
            platformSlotId = "claude",
            categoryTag = "Claude",
            keyHint = "sk-ant-api03-..."
        ),
        CatalogModel(
            rank = 16,
            modelId = "claude-3-7-sonnet-20250219",
            displayName = "Claude 3.7 Sonnet",
            websiteName = "Anthropic Console",
            websiteDomain = "console.anthropic.com",
            apiKeyUrl = "https://console.anthropic.com/settings/keys",
            baseUrl = "https://api.anthropic.com/v1",
            provider = AiProvider.CLAUDE,
            platformSlotId = "claude",
            categoryTag = "Claude",
            keyHint = "sk-ant-api03-..."
        ),
        CatalogModel(
            rank = 17,
            modelId = "claude-3-5-haiku-20241022",
            displayName = "Claude 3.5 Haiku (Fast)",
            websiteName = "Anthropic Console",
            websiteDomain = "console.anthropic.com",
            apiKeyUrl = "https://console.anthropic.com/settings/keys",
            baseUrl = "https://api.anthropic.com/v1",
            provider = AiProvider.CLAUDE,
            platformSlotId = "claude",
            categoryTag = "Claude",
            keyHint = "sk-ant-api03-..."
        ),
        CatalogModel(
            rank = 18,
            modelId = "claude-3-5-sonnet-20241022",
            displayName = "Claude 3.5 Sonnet",
            websiteName = "Anthropic Console",
            websiteDomain = "console.anthropic.com",
            apiKeyUrl = "https://console.anthropic.com/settings/keys",
            baseUrl = "https://api.anthropic.com/v1",
            provider = AiProvider.CLAUDE,
            platformSlotId = "claude",
            categoryTag = "Claude",
            keyHint = "sk-ant-api03-..."
        ),

        // 19..23 Groq Cloud (Ultra-Fast)
        CatalogModel(
            rank = 19,
            modelId = "llama-3.3-70b-versatile",
            displayName = "Llama 3.3 70B Versatile",
            websiteName = "Groq Cloud",
            websiteDomain = "console.groq.com",
            apiKeyUrl = "https://console.groq.com/keys",
            baseUrl = "https://api.groq.com/openai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "groq",
            categoryTag = "Groq",
            keyHint = "gsk_..."
        ),
        CatalogModel(
            rank = 20,
            modelId = "llama-3.1-8b-instant",
            displayName = "Llama 3.1 8B Instant",
            websiteName = "Groq Cloud",
            websiteDomain = "console.groq.com",
            apiKeyUrl = "https://console.groq.com/keys",
            baseUrl = "https://api.groq.com/openai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "groq",
            categoryTag = "Groq",
            keyHint = "gsk_..."
        ),
        CatalogModel(
            rank = 21,
            modelId = "meta-llama/llama-4-scout-17b-16e-instruct",
            displayName = "Llama 4 Scout 17B",
            websiteName = "Groq Cloud",
            websiteDomain = "console.groq.com",
            apiKeyUrl = "https://console.groq.com/keys",
            baseUrl = "https://api.groq.com/openai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "groq",
            categoryTag = "Groq",
            keyHint = "gsk_..."
        ),
        CatalogModel(
            rank = 22,
            modelId = "qwen-qwq-32b",
            displayName = "Qwen QwQ 32B",
            websiteName = "Groq Cloud",
            websiteDomain = "console.groq.com",
            apiKeyUrl = "https://console.groq.com/keys",
            baseUrl = "https://api.groq.com/openai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "groq",
            categoryTag = "Groq",
            keyHint = "gsk_..."
        ),
        CatalogModel(
            rank = 23,
            modelId = "gemma2-9b-it",
            displayName = "Gemma 2 9B",
            websiteName = "Groq Cloud",
            websiteDomain = "console.groq.com",
            apiKeyUrl = "https://console.groq.com/keys",
            baseUrl = "https://api.groq.com/openai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "groq",
            categoryTag = "Groq",
            keyHint = "gsk_..."
        ),

        // 24..25 DeepSeek Platform
        CatalogModel(
            rank = 24,
            modelId = "deepseek-chat",
            displayName = "DeepSeek V3 Chat",
            websiteName = "DeepSeek Platform",
            websiteDomain = "platform.deepseek.com",
            apiKeyUrl = "https://platform.deepseek.com/api_keys",
            baseUrl = "https://api.deepseek.com/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "deepseek",
            categoryTag = "DeepSeek",
            keyHint = "sk-..."
        ),
        CatalogModel(
            rank = 25,
            modelId = "deepseek-reasoner",
            displayName = "DeepSeek R1 Reasoner",
            websiteName = "DeepSeek Platform",
            websiteDomain = "platform.deepseek.com",
            apiKeyUrl = "https://platform.deepseek.com/api_keys",
            baseUrl = "https://api.deepseek.com/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "deepseek",
            categoryTag = "DeepSeek",
            keyHint = "sk-..."
        ),

        // 26..28 xAI Grok
        CatalogModel(
            rank = 26,
            modelId = "grok-3",
            displayName = "Grok 3",
            websiteName = "xAI Console",
            websiteDomain = "console.x.ai",
            apiKeyUrl = "https://console.x.ai/",
            baseUrl = "https://api.x.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "xai",
            categoryTag = "More",
            keyHint = "xai-..."
        ),
        CatalogModel(
            rank = 27,
            modelId = "grok-3-mini",
            displayName = "Grok 3 Mini",
            websiteName = "xAI Console",
            websiteDomain = "console.x.ai",
            apiKeyUrl = "https://console.x.ai/",
            baseUrl = "https://api.x.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "xai",
            categoryTag = "More",
            keyHint = "xai-..."
        ),
        CatalogModel(
            rank = 28,
            modelId = "grok-2-latest",
            displayName = "Grok 2 Latest",
            websiteName = "xAI Console",
            websiteDomain = "console.x.ai",
            apiKeyUrl = "https://console.x.ai/",
            baseUrl = "https://api.x.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "xai",
            categoryTag = "More",
            keyHint = "xai-..."
        ),

        // 29..32 Mistral AI
        CatalogModel(
            rank = 29,
            modelId = "mistral-large-latest",
            displayName = "Mistral Large",
            websiteName = "Mistral AI Console",
            websiteDomain = "console.mistral.ai",
            apiKeyUrl = "https://console.mistral.ai/api-keys",
            baseUrl = "https://api.mistral.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "mistral",
            categoryTag = "More",
            keyHint = "Mistral API key"
        ),
        CatalogModel(
            rank = 30,
            modelId = "mistral-small-latest",
            displayName = "Mistral Small",
            websiteName = "Mistral AI Console",
            websiteDomain = "console.mistral.ai",
            apiKeyUrl = "https://console.mistral.ai/api-keys",
            baseUrl = "https://api.mistral.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "mistral",
            categoryTag = "More",
            keyHint = "Mistral API key"
        ),
        CatalogModel(
            rank = 31,
            modelId = "codestral-latest",
            displayName = "Codestral",
            websiteName = "Mistral AI Console",
            websiteDomain = "console.mistral.ai",
            apiKeyUrl = "https://console.mistral.ai/api-keys",
            baseUrl = "https://api.mistral.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "mistral",
            categoryTag = "More",
            keyHint = "Mistral API key"
        ),
        CatalogModel(
            rank = 32,
            modelId = "pixtral-large-latest",
            displayName = "Pixtral Large Vision",
            websiteName = "Mistral AI Console",
            websiteDomain = "console.mistral.ai",
            apiKeyUrl = "https://console.mistral.ai/api-keys",
            baseUrl = "https://api.mistral.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "mistral",
            categoryTag = "More",
            keyHint = "Mistral API key"
        ),

        // 33..39 OpenRouter (Unified Gateway + Free Models)
        CatalogModel(
            rank = 33,
            modelId = "google/gemini-2.5-pro-exp-03-25:free",
            displayName = "Gemini 2.5 Pro (Free)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 34,
            modelId = "deepseek/deepseek-chat-v3-0324:free",
            displayName = "DeepSeek V3 (Free)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 35,
            modelId = "deepseek/deepseek-r1:free",
            displayName = "DeepSeek R1 (Free)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 36,
            modelId = "meta-llama/llama-3.3-70b-instruct:free",
            displayName = "Llama 3.3 70B (Free)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 37,
            modelId = "qwen/qwen-2.5-72b-instruct:free",
            displayName = "Qwen 2.5 72B (Free)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 38,
            modelId = "anthropic/claude-sonnet-4",
            displayName = "Claude Sonnet 4 (OpenRouter)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),
        CatalogModel(
            rank = 39,
            modelId = "openai/gpt-4o",
            displayName = "GPT-4o (OpenRouter)",
            websiteName = "OpenRouter",
            websiteDomain = "openrouter.ai",
            apiKeyUrl = "https://openrouter.ai/keys",
            baseUrl = "https://openrouter.ai/api/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "openrouter",
            categoryTag = "OpenRouter",
            keyHint = "sk-or-v1-..."
        ),

        // 40..41 Cerebras Cloud (Instant Speed)
        CatalogModel(
            rank = 40,
            modelId = "llama-3.3-70b",
            displayName = "Llama 3.3 70B (Cerebras)",
            websiteName = "Cerebras Cloud",
            websiteDomain = "cloud.cerebras.ai",
            apiKeyUrl = "https://cloud.cerebras.ai/",
            baseUrl = "https://api.cerebras.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "cerebras",
            categoryTag = "More",
            keyHint = "csk-..."
        ),
        CatalogModel(
            rank = 41,
            modelId = "llama3.1-8b",
            displayName = "Llama 3.1 8B (Cerebras)",
            websiteName = "Cerebras Cloud",
            websiteDomain = "cloud.cerebras.ai",
            apiKeyUrl = "https://cloud.cerebras.ai/",
            baseUrl = "https://api.cerebras.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "cerebras",
            categoryTag = "More",
            keyHint = "csk-..."
        ),

        // 42..43 Together AI
        CatalogModel(
            rank = 42,
            modelId = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            displayName = "Llama 3.3 70B Turbo",
            websiteName = "Together AI",
            websiteDomain = "api.together.xyz",
            apiKeyUrl = "https://api.together.xyz/settings/api-keys",
            baseUrl = "https://api.together.xyz/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "together",
            categoryTag = "More",
            keyHint = "Together API key"
        ),
        CatalogModel(
            rank = 43,
            modelId = "Qwen/Qwen2.5-72B-Instruct-Turbo",
            displayName = "Qwen 2.5 72B Turbo",
            websiteName = "Together AI",
            websiteDomain = "api.together.xyz",
            apiKeyUrl = "https://api.together.xyz/settings/api-keys",
            baseUrl = "https://api.together.xyz/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "together",
            categoryTag = "More",
            keyHint = "Together API key"
        ),

        // 44..45 Fireworks AI
        CatalogModel(
            rank = 44,
            modelId = "accounts/fireworks/models/deepseek-v3",
            displayName = "DeepSeek V3 (Fireworks)",
            websiteName = "Fireworks AI",
            websiteDomain = "fireworks.ai",
            apiKeyUrl = "https://fireworks.ai/account/api-keys",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "fireworks",
            categoryTag = "More",
            keyHint = "fw_..."
        ),
        CatalogModel(
            rank = 45,
            modelId = "accounts/fireworks/models/llama-v3p3-70b-instruct",
            displayName = "Llama 3.3 70B (Fireworks)",
            websiteName = "Fireworks AI",
            websiteDomain = "fireworks.ai",
            apiKeyUrl = "https://fireworks.ai/account/api-keys",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "fireworks",
            categoryTag = "More",
            keyHint = "fw_..."
        ),

        // 46..47 Perplexity Sonar (Live Web Search)
        CatalogModel(
            rank = 46,
            modelId = "sonar-pro",
            displayName = "Perplexity Sonar Pro",
            websiteName = "Perplexity AI",
            websiteDomain = "perplexity.ai",
            apiKeyUrl = "https://www.perplexity.ai/settings/api",
            baseUrl = "https://api.perplexity.ai",
            provider = AiProvider.CUSTOM,
            platformSlotId = "perplexity",
            categoryTag = "More",
            keyHint = "pplx-..."
        ),
        CatalogModel(
            rank = 47,
            modelId = "sonar",
            displayName = "Perplexity Sonar",
            websiteName = "Perplexity AI",
            websiteDomain = "perplexity.ai",
            apiKeyUrl = "https://www.perplexity.ai/settings/api",
            baseUrl = "https://api.perplexity.ai",
            provider = AiProvider.CUSTOM,
            platformSlotId = "perplexity",
            categoryTag = "More",
            keyHint = "pplx-..."
        ),

        // 48 SambaNova Cloud
        CatalogModel(
            rank = 48,
            modelId = "Meta-Llama-3.3-70B-Instruct",
            displayName = "Llama 3.3 70B (SambaNova)",
            websiteName = "SambaNova Cloud",
            websiteDomain = "cloud.sambanova.ai",
            apiKeyUrl = "https://cloud.sambanova.ai/apis",
            baseUrl = "https://api.sambanova.ai/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "sambanova",
            categoryTag = "More",
            keyHint = "SambaNova API key"
        ),

        // 49 NVIDIA NIM
        CatalogModel(
            rank = 49,
            modelId = "nvidia/llama-3.1-nemotron-70b-instruct",
            displayName = "Nemotron 70B (NVIDIA)",
            websiteName = "NVIDIA NIM",
            websiteDomain = "build.nvidia.com",
            apiKeyUrl = "https://build.nvidia.com/",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "nvidia",
            categoryTag = "More",
            keyHint = "nvapi-..."
        ),

        // 50 Alibaba Cloud Model Studio (Qwen)
        CatalogModel(
            rank = 50,
            modelId = "qwen-max",
            displayName = "Qwen Max",
            websiteName = "Alibaba Model Studio",
            websiteDomain = "dashscope.console.aliyun.com",
            apiKeyUrl = "https://dashscope.console.aliyun.com/apiKey",
            baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
            provider = AiProvider.CUSTOM,
            platformSlotId = "qwen",
            categoryTag = "More",
            keyHint = "sk-..."
        )
    )

    val allPlatformSlotIds: List<String> by lazy {
        (listOf("gemini", "claude", "openai", "custom") + top50.map { it.platformSlotId }).distinct()
    }

    val categories: List<String> = listOf(
        "All",
        "Google",
        "OpenAI",
        "Claude",
        "Groq",
        "DeepSeek",
        "OpenRouter",
        "More"
    )

    fun activeSlotId(provider: AiProvider, customBaseUrl: String): String {
        return when (provider) {
            AiProvider.GEMINI -> "gemini"
            AiProvider.CLAUDE -> "claude"
            AiProvider.OPENAI -> "openai"
            AiProvider.CUSTOM -> platformSlotForUrl(customBaseUrl)
        }
    }

    fun platformSlotForUrl(url: String): String {
        val lower = url.lowercase()
        return when {
            "groq" in lower -> "groq"
            "deepseek" in lower -> "deepseek"
            "openrouter" in lower -> "openrouter"
            "api.x.ai" in lower || "x.ai" in lower -> "xai"
            "mistral" in lower -> "mistral"
            "cerebras" in lower -> "cerebras"
            "together" in lower -> "together"
            "fireworks" in lower -> "fireworks"
            "perplexity" in lower -> "perplexity"
            "sambanova" in lower -> "sambanova"
            "nvidia" in lower -> "nvidia"
            "dashscope" in lower || "aliyuncs" in lower -> "qwen"
            else -> "custom"
        }
    }

    fun describeActivePlatform(
        provider: AiProvider,
        modelId: String,
        customBaseUrl: String
    ): CatalogModel {
        val cleanModel = modelId.trim()
        val exactMatch = top50.firstOrNull {
            it.provider == provider && it.modelId.equals(cleanModel, ignoreCase = true)
        }
        if (exactMatch != null) return exactMatch

        if (provider == AiProvider.CUSTOM) {
            val slot = platformSlotForUrl(customBaseUrl)
            val bySlot = top50.firstOrNull { it.platformSlotId == slot }
            if (bySlot != null) {
                return bySlot.copy(
                    modelId = cleanModel.ifEmpty { bySlot.modelId },
                    baseUrl = customBaseUrl.trim().ifEmpty { bySlot.baseUrl }
                )
            }
        }

        val byProvider = top50.firstOrNull { it.provider == provider }
        return if (byProvider != null) {
            byProvider.copy(modelId = cleanModel.ifEmpty { byProvider.modelId })
        } else {
            val trimmedUrl = customBaseUrl.trim()
            val domain = extractDomain(trimmedUrl).ifEmpty { "custom-endpoint" }
            CatalogModel(
                rank = 0,
                modelId = cleanModel.ifEmpty { provider.defaultModel },
                displayName = cleanModel.ifEmpty { provider.displayName },
                websiteName = domain,
                websiteDomain = domain,
                apiKeyUrl = provider.officialApiKeyUrl(trimmedUrl),
                baseUrl = trimmedUrl,
                provider = provider,
                platformSlotId = "custom",
                categoryTag = "More",
                keyHint = provider.keyHint
            )
        }
    }

    private fun extractDomain(url: String): String {
        val cleaned = url.removePrefix("https://").removePrefix("http://")
        return cleaned.substringBefore('/').substringBefore(':').trim()
    }
}
