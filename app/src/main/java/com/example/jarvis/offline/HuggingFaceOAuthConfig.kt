package com.example.jarvis.offline

/**
 * Single configuration file for Hugging Face OAuth 2.0 (PKCE) settings.
 *
 * Set [HF_OAUTH_CLIENT_ID] to your registered Hugging Face OAuth App client ID
 * with redirect URI `jarvis://oauth/callback` and scopes `openid profile read-repos`.
 *
 * While [HF_OAUTH_CLIENT_ID] is blank, the sign-in button stays disabled and shows
 * "Developer setup needed: Hugging Face client ID" without starting sign-in.
 */
object HuggingFaceOAuthConfig {
    const val HF_OAUTH_CLIENT_ID: String = ""

    const val AUTHORIZE_URL = "https://huggingface.co/oauth/authorize"
    const val TOKEN_URL = "https://huggingface.co/oauth/token"
    const val REDIRECT_URI = "jarvis://oauth/callback"
    const val REDIRECT_SCHEME = "jarvis"
    const val REDIRECT_HOST = "oauth"
    const val REDIRECT_PATH = "/callback"
    const val SCOPE = "openid profile read-repos"

    const val GEMMA_MODEL_REPO_NAME = "litert-community/Gemma3-1B-IT"
    const val GEMMA_MODEL_PAGE_URL = "https://huggingface.co/litert-community/Gemma3-1B-IT"
    const val GEMMA_DIRECT_CHECK_URL =
        "https://huggingface.co/naughtyeth/gemma3-1b-it-int4/resolve/main/gemma3-1b-it-int4.task"

    // Terminal log stages (under LLM)
    const val STAGE_HF_SIGNIN_START = "HF_SIGNIN_START"
    const val STAGE_HF_SIGNIN_RETURN = "HF_SIGNIN_RETURN"
    const val STAGE_HF_LICENSE_CHECK = "HF_LICENSE_CHECK"
    const val STAGE_ENGINE_STT_CHECK = "ENGINE_STT_CHECK"
    const val STAGE_ENGINE_TTS_CHECK = "ENGINE_TTS_CHECK"

    fun isConfigured(clientId: String = HF_OAUTH_CLIENT_ID): Boolean =
        clientId.trim().isNotEmpty()
}
