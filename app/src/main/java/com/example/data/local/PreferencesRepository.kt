package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.voice.verification.SpeakerVerificationSnapshot
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.JarvisVoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_settings"
)

data class JarvisPreferencesSnapshot(
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val modelsByProvider: Map<AiProvider, String> = AiProvider.entries.associateWith { it.defaultModel },
    val customBaseUrl: String = DEFAULT_CUSTOM_BASE_URL,
    val useGeminiLive: Boolean = true,
    val autoSpeakReplies: Boolean = true,
    val selectedVoice: JarvisVoice = JarvisVoice.PUCK,
    val githubRepo: String = DEFAULT_GITHUB_REPO,
    val speakerVerificationEnabled: Boolean = false,
    val speakerSimilarityThreshold: Float = SpeakerVerificationSnapshot.DEFAULT_SIMILARITY_THRESHOLD,
    val wakeWordEnabled: Boolean = false
) {
    companion object {
        const val DEFAULT_CUSTOM_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_GITHUB_REPO = "tohid2025-cell/Jarves"
    }
}

class PreferencesRepository(private val context: Context) {

    private val activeProviderKey = stringPreferencesKey("active_provider")
    private val languageKey = stringPreferencesKey("language_code")
    private val customBaseUrlKey = stringPreferencesKey("custom_base_url")
    private val useGeminiLiveKey = booleanPreferencesKey("use_gemini_live")
    private val autoSpeakKey = booleanPreferencesKey("auto_speak_replies")
    private val selectedVoiceKey = stringPreferencesKey("selected_voice")
    private val githubRepoKey = stringPreferencesKey("github_repo")
    private val speakerVerificationEnabledKey = booleanPreferencesKey("speaker_verification_enabled")
    private val speakerSimilarityThresholdKey = floatPreferencesKey("speaker_similarity_threshold")
    private val wakeWordEnabledKey = booleanPreferencesKey("wake_word_enabled")

    private fun modelKeyFor(provider: AiProvider) = stringPreferencesKey("model_${provider.id}")

    val preferencesFlow: Flow<JarvisPreferencesSnapshot> =
        context.jarvisPrefsDataStore.data.map { prefs ->
            val models = AiProvider.entries.associateWith { provider ->
                prefs[modelKeyFor(provider)]?.takeIf { it.isNotBlank() } ?: provider.defaultModel
            }
            JarvisPreferencesSnapshot(
                activeProvider = AiProvider.fromId(prefs[activeProviderKey]),
                language = AppLanguage.fromCode(prefs[languageKey]),
                modelsByProvider = models,
                customBaseUrl = prefs[customBaseUrlKey]?.takeIf { it.isNotBlank() }
                    ?: JarvisPreferencesSnapshot.DEFAULT_CUSTOM_BASE_URL,
                useGeminiLive = prefs[useGeminiLiveKey] ?: true,
                autoSpeakReplies = prefs[autoSpeakKey] ?: true,
                selectedVoice = JarvisVoice.fromApiName(prefs[selectedVoiceKey]),
                githubRepo = prefs[githubRepoKey]
                    ?.takeIf { it.isNotBlank() && '/' in it }
                    ?: JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
                speakerVerificationEnabled = prefs[speakerVerificationEnabledKey] ?: false,
                speakerSimilarityThreshold = (prefs[speakerSimilarityThresholdKey]
                    ?: SpeakerVerificationSnapshot.DEFAULT_SIMILARITY_THRESHOLD)
                    .coerceIn(0.30f, 0.90f),
                wakeWordEnabled = prefs[wakeWordEnabledKey] ?: false
            )
        }

    suspend fun setActiveProvider(provider: AiProvider) {
        context.jarvisPrefsDataStore.edit { it[activeProviderKey] = provider.id }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.jarvisPrefsDataStore.edit { it[languageKey] = language.code }
    }

    suspend fun setModelForProvider(provider: AiProvider, modelName: String) {
        context.jarvisPrefsDataStore.edit {
            it[modelKeyFor(provider)] = modelName.trim().ifEmpty { provider.defaultModel }
        }
    }

    suspend fun setCustomBaseUrl(url: String) {
        context.jarvisPrefsDataStore.edit {
            it[customBaseUrlKey] = url.trim().ifEmpty {
                JarvisPreferencesSnapshot.DEFAULT_CUSTOM_BASE_URL
            }
        }
    }

    suspend fun setUseGeminiLive(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[useGeminiLiveKey] = enabled }
    }

    suspend fun setAutoSpeakReplies(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[autoSpeakKey] = enabled }
    }

    suspend fun setSelectedVoice(voice: JarvisVoice) {
        context.jarvisPrefsDataStore.edit { it[selectedVoiceKey] = voice.apiVoiceName }
    }

    suspend fun setGithubRepo(repo: String) {
        context.jarvisPrefsDataStore.edit { it[githubRepoKey] = repo.trim() }
    }

    suspend fun setSpeakerVerificationEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[speakerVerificationEnabledKey] = enabled }
    }

    suspend fun setSpeakerSimilarityThreshold(threshold: Float) {
        context.jarvisPrefsDataStore.edit {
            it[speakerSimilarityThresholdKey] = threshold.coerceIn(0.30f, 0.90f)
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[wakeWordEnabledKey] = enabled }
    }
}
