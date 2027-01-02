package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.AssistantPersona
import com.example.model.JarvisVoice
import com.example.model.MayaConfig
import com.example.model.MayaMoodPreset
import com.example.model.MayaStylePreset
import com.example.model.MayaTtsProvider
import com.example.overlay.FloatingOrbState
import com.example.voice.verification.SpeakerVerificationSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_settings"
)

data class PhoneControlPreferences(
    val callsEnabled: Boolean = false,
    val contactsEnabled: Boolean = false,
    val alarmsEnabled: Boolean = false,
    val calendarEnabled: Boolean = false,
    val navigationEnabled: Boolean = false,
    val lockScreenEnabled: Boolean = false,
    val openAppsEnabled: Boolean = false
) {
    fun anyEnabled(): Boolean = callsEnabled || contactsEnabled || alarmsEnabled ||
        calendarEnabled || navigationEnabled || lockScreenEnabled || openAppsEnabled
}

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
    val wakeWordEnabled: Boolean = false,
    val noiseSuppressionEnabled: Boolean = true,
    val bargeInEnabled: Boolean = true,
    val floatingOrbEnabled: Boolean = false,
    val floatingOrbSizeDp: Float = FloatingOrbState.DEFAULT_SIZE_DP,
    val floatingOrbXFraction: Float = FloatingOrbState.DEFAULT_X_FRACTION,
    val floatingOrbYOffsetDp: Float = FloatingOrbState.DEFAULT_Y_OFFSET_DP,
    val lastEnrolledVersionCode: Int = 0,
    val customModelUrl: String = "",
    val customModelSha256: String = "",
    val phoneControl: PhoneControlPreferences = PhoneControlPreferences(),
    val onlineSearchPastEventsEnabled: Boolean = false,
    val onlineSearchPersonNewsEnabled: Boolean = false,
    val onlineSearchGeneralEnabled: Boolean = false,
    val confirmedMemoryCategories: Set<String> = emptySet(),
    val externalApis: List<ExternalApiConfig> = emptyList(),
    val activePersona: AssistantPersona = AssistantPersona.JARVIS,
    val mayaConfig: MayaConfig = MayaConfig(),
    val crowdModeEnabled: Boolean = false,
    val sharedMemoryEnabled: Boolean = true,
    val memoryMigrationV227Done: Boolean = false,
    val weakInternetClearVoiceEnabled: Boolean = false,
    val speakingAloneEnabled: Boolean = false,
    val enrollmentSentenceLengthMode: com.example.voice.EnrollmentSentenceLengthMode =
        com.example.voice.EnrollmentSentenceLengthMode.DEFAULT,
    val musicFolderUri: String = "",
    val musicSavedUrlsJson: String = "",
    val musicPauseSeconds: Int = com.example.music.MusicUrlPolicy.DEFAULT_PAUSE_SECONDS,
    val musicMuteMicDuringAds: Boolean = false,
    val appIconChoice: com.example.model.AppIconChoice = com.example.model.AppIconChoice.CLASSIC,
    val mayaBubbleSizeDp: Float = com.example.model.MayaBubbleDefaults.DEFAULT_SIZE_DP,
    val offlineModeEnabled: Boolean = false,
    val offlineWifiOnly: Boolean = true,
    val offlineAsrUrl: String = "",
    val offlineAsrSha256: String = "",
    val offlineTtsUrl: String = "",
    val offlineTtsSha256: String = "",
    val customWakeWords: List<String> = com.example.voice.LiveSilenceAndFarewellPolicy.DEFAULT_WAKE_WORDS,
    val activeIndicatorEnabled: Boolean = true,
    val activeIndicatorXFraction: Float = com.example.ui.components.ActiveIndicatorBounds.DEFAULT_X_FRACTION,
    val activeIndicatorYFraction: Float = com.example.ui.components.ActiveIndicatorBounds.DEFAULT_Y_FRACTION
) {
    fun anyOnlineSearchEnabled(): Boolean =
        onlineSearchPastEventsEnabled || onlineSearchPersonNewsEnabled || onlineSearchGeneralEnabled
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
    private val noiseSuppressionEnabledKey = booleanPreferencesKey("noise_suppression_enabled")
    private val bargeInEnabledKey = booleanPreferencesKey("barge_in_enabled")
    private val floatingOrbEnabledKey = booleanPreferencesKey("floating_orb_enabled")
    private val floatingOrbSizeDpKey = floatPreferencesKey("floating_orb_size_dp")
    private val floatingOrbXFractionKey = floatPreferencesKey("floating_orb_x_fraction")
    private val floatingOrbYOffsetDpKey = floatPreferencesKey("floating_orb_y_offset_dp")
    private val lastEnrolledVersionCodeKey = intPreferencesKey("last_enrolled_version_code")
    private val customModelUrlKey = stringPreferencesKey("custom_model_url")
    private val customModelSha256Key = stringPreferencesKey("custom_model_sha256")

    private val phoneCallsKey = booleanPreferencesKey("phone_ctrl_calls")
    private val phoneContactsKey = booleanPreferencesKey("phone_ctrl_contacts")
    private val phoneAlarmsKey = booleanPreferencesKey("phone_ctrl_alarms")
    private val phoneCalendarKey = booleanPreferencesKey("phone_ctrl_calendar")
    private val phoneNavigationKey = booleanPreferencesKey("phone_ctrl_navigation")
    private val phoneLockKey = booleanPreferencesKey("phone_ctrl_lock")
    private val phoneOpenAppsKey = booleanPreferencesKey("phone_ctrl_open_apps")

    private val onlinePastEventsKey = booleanPreferencesKey("online_search_past_events")
    private val onlinePersonNewsKey = booleanPreferencesKey("online_search_person_news")
    private val onlineGeneralKey = booleanPreferencesKey("online_search_general")
    private val confirmedCategoriesKey = stringPreferencesKey("confirmed_memory_categories")
    private val externalApisJsonKey = stringPreferencesKey("external_apis_metadata_json")
    private val activePersonaKey = stringPreferencesKey("active_persona")
    private val mayaStylePresetKey = stringPreferencesKey("maya_style_preset")
    private val mayaVoiceKey = stringPreferencesKey("maya_voice")
    private val mayaMoodPresetKey = stringPreferencesKey("maya_mood_preset")
    private val mayaActiveMoodsKey = stringPreferencesKey("maya_active_moods")
    private val mayaTtsProviderKey = stringPreferencesKey("maya_tts_provider")
    private val mayaSpeechRateKey = floatPreferencesKey("maya_speech_rate")
    private val mayaPitchKey = floatPreferencesKey("maya_pitch")
    private val mayaElevenLabsVoiceIdKey = stringPreferencesKey("maya_elevenlabs_voice_id")
    private val mayaPortraitPathKey = stringPreferencesKey("maya_portrait_path")
    private val mayaCustomMoodEnabledKey = booleanPreferencesKey("maya_custom_mood_enabled")
    private val mayaCustomMoodDescriptionKey = stringPreferencesKey("maya_custom_mood_description")
    private val mayaCustomForbiddenBehaviorsKey = stringPreferencesKey("maya_custom_forbidden_behaviors")
    private val mayaCustomForbiddenItemsKey = stringPreferencesKey("maya_custom_forbidden_items_v1")
    private val mayaPreviousMoodsBeforeCustomKey = stringPreferencesKey("maya_previous_moods_before_custom")
    private val mayaBehaviorInstructionsKey = stringPreferencesKey("maya_behavior_instructions")
    private val crowdModeEnabledKey = booleanPreferencesKey("crowd_mode_enabled")
    private val sharedMemoryEnabledKey = booleanPreferencesKey("shared_memory_enabled")
    private val memoryMigrationV227DoneKey = booleanPreferencesKey("memory_migration_v227_done")
    private val weakInternetClearVoiceEnabledKey = booleanPreferencesKey("weak_internet_clear_voice_enabled")
    private val speakingAloneEnabledKey = booleanPreferencesKey("speaking_alone_enabled")
    private val enrollmentSentenceLengthModeKey = stringPreferencesKey("enrollment_sentence_length_mode")
    private val musicFolderUriKey = stringPreferencesKey("music_folder_uri")
    private val musicSavedUrlsJsonKey = stringPreferencesKey("music_saved_urls_json")
    private val musicPauseSecondsKey = intPreferencesKey("music_pause_seconds")
    private val musicMuteMicDuringAdsKey = booleanPreferencesKey("music_mute_mic_during_ads")
    private val appIconChoiceKey = stringPreferencesKey("app_icon_choice")
    private val mayaBubbleSizeDpKey = floatPreferencesKey("maya_bubble_size_dp")
    private val offlineModeEnabledKey = booleanPreferencesKey("offline_mode_enabled")
    private val offlineWifiOnlyKey = booleanPreferencesKey("offline_wifi_only")
    private val offlineAsrUrlKey = stringPreferencesKey("offline_asr_url")
    private val offlineAsrSha256Key = stringPreferencesKey("offline_asr_sha256")
    private val offlineTtsUrlKey = stringPreferencesKey("offline_tts_url")
    private val offlineTtsSha256Key = stringPreferencesKey("offline_tts_sha256")
    private val customWakeWordsKey = stringPreferencesKey("custom_wake_words_v1")
    private val activeIndicatorEnabledKey = booleanPreferencesKey("active_indicator_enabled_v1")
    private val activeIndicatorXFractionKey = floatPreferencesKey("active_indicator_x_frac_v1")
    private val activeIndicatorYFractionKey = floatPreferencesKey("active_indicator_y_frac_v1")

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
                wakeWordEnabled = prefs[wakeWordEnabledKey] ?: false,
                noiseSuppressionEnabled = prefs[noiseSuppressionEnabledKey] ?: true,
                bargeInEnabled = prefs[bargeInEnabledKey] ?: true,
                floatingOrbEnabled = prefs[floatingOrbEnabledKey] ?: false,
                floatingOrbSizeDp = FloatingOrbState.sanitizeSizeDp(
                    prefs[floatingOrbSizeDpKey] ?: FloatingOrbState.DEFAULT_SIZE_DP
                ),
                floatingOrbXFraction = FloatingOrbState.sanitizeXFraction(
                    prefs[floatingOrbXFractionKey] ?: FloatingOrbState.DEFAULT_X_FRACTION
                ),
                floatingOrbYOffsetDp = FloatingOrbState.sanitizeYOffsetDp(
                    prefs[floatingOrbYOffsetDpKey] ?: FloatingOrbState.DEFAULT_Y_OFFSET_DP
                ),
                lastEnrolledVersionCode = prefs[lastEnrolledVersionCodeKey] ?: 0,
                customModelUrl = prefs[customModelUrlKey].orEmpty(),
                customModelSha256 = prefs[customModelSha256Key].orEmpty(),
                phoneControl = PhoneControlPreferences(
                    callsEnabled = prefs[phoneCallsKey] ?: false,
                    contactsEnabled = prefs[phoneContactsKey] ?: false,
                    alarmsEnabled = prefs[phoneAlarmsKey] ?: false,
                    calendarEnabled = prefs[phoneCalendarKey] ?: false,
                    navigationEnabled = prefs[phoneNavigationKey] ?: false,
                    lockScreenEnabled = prefs[phoneLockKey] ?: false,
                    openAppsEnabled = prefs[phoneOpenAppsKey] ?: false
                ),
                onlineSearchPastEventsEnabled = prefs[onlinePastEventsKey] ?: false,
                onlineSearchPersonNewsEnabled = prefs[onlinePersonNewsKey] ?: false,
                onlineSearchGeneralEnabled = prefs[onlineGeneralKey] ?: false,
                confirmedMemoryCategories = prefs[confirmedCategoriesKey]
                    ?.split(",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.toSet()
                    ?: emptySet(),
                externalApis = ExternalApiConfig.decodeList(prefs[externalApisJsonKey]),
                activePersona = AssistantPersona.fromId(prefs[activePersonaKey]),
                mayaConfig = run {
                    val savedMood = MayaMoodPreset.fromId(prefs[mayaMoodPresetKey])
                    val savedVoice = prefs[mayaVoiceKey]?.takeIf { it.isNotBlank() }?.let {
                        JarvisVoice.fromApiName(it)
                    } ?: MayaConfig.DEFAULT_VOICE
                    val savedStyleRaw = prefs[mayaStylePresetKey]
                    val resolvedStyle = if (!savedStyleRaw.isNullOrBlank()) {
                        MayaStylePreset.fromId(savedStyleRaw)
                    } else {
                        MayaStylePreset.fromMoodAndVoice(savedMood, savedVoice)
                    }
                    val customEnabled = prefs[mayaCustomMoodEnabledKey] ?: false
                    val customDesc = prefs[mayaCustomMoodDescriptionKey].orEmpty()
                    val customForbidden = prefs[mayaCustomForbiddenBehaviorsKey].orEmpty()
                    val customForbiddenItems = com.example.model.CustomMoodSafetyGuard.decodeForbiddenItems(
                        encoded = prefs[mayaCustomForbiddenItemsKey].orEmpty(),
                        legacyPlainText = customForbidden
                    )
                    val previousMoods = MayaMoodPreset.decodeStandardSet(
                        prefs[mayaPreviousMoodsBeforeCustomKey],
                        fallback = if (resolvedStyle.moodPreset == MayaMoodPreset.CUSTOM) {
                            MayaMoodPreset.DEFAULT
                        } else {
                            resolvedStyle.moodPreset
                        }
                    )
                    val activeMoods = if (customEnabled) {
                        setOf(MayaMoodPreset.CUSTOM)
                    } else {
                        MayaMoodPreset.decodeStandardSet(
                            prefs[mayaActiveMoodsKey],
                            fallback = if (resolvedStyle.moodPreset == MayaMoodPreset.CUSTOM) {
                                MayaMoodPreset.DEFAULT
                            } else {
                                resolvedStyle.moodPreset
                            }
                        )
                    }
                    MayaConfig(
                        stylePreset = if (customEnabled) MayaStylePreset.CUSTOM else resolvedStyle,
                        voice = resolvedStyle.voice,
                        moodPreset = if (customEnabled) MayaMoodPreset.CUSTOM else resolvedStyle.moodPreset,
                        activeMoods = activeMoods,
                        ttsProvider = MayaTtsProvider.fromId(prefs[mayaTtsProviderKey]),
                        speechRate = MayaConfig.sanitizeRate(
                            prefs[mayaSpeechRateKey] ?: MayaConfig.DEFAULT_SPEECH_RATE
                        ),
                        pitch = MayaConfig.sanitizePitch(
                            prefs[mayaPitchKey] ?: MayaConfig.DEFAULT_PITCH
                        ),
                        elevenLabsVoiceId = prefs[mayaElevenLabsVoiceIdKey].orEmpty(),
                        portraitPath = prefs[mayaPortraitPathKey].orEmpty(),
                        customMoodEnabled = customEnabled,
                        customMoodDescription = customDesc,
                        customForbiddenBehaviors = customForbidden,
                        customForbiddenItems = customForbiddenItems,
                        previousMoodsBeforeCustom = previousMoods,
                        behaviorInstructions = prefs[mayaBehaviorInstructionsKey].orEmpty()
                    )
                },
                crowdModeEnabled = prefs[crowdModeEnabledKey] ?: false,
                sharedMemoryEnabled = prefs[sharedMemoryEnabledKey] ?: true,
                memoryMigrationV227Done = prefs[memoryMigrationV227DoneKey] ?: false,
                weakInternetClearVoiceEnabled = prefs[weakInternetClearVoiceEnabledKey] ?: false,
                speakingAloneEnabled = prefs[speakingAloneEnabledKey] ?: false,
                enrollmentSentenceLengthMode = com.example.voice.EnrollmentSentenceLengthMode.fromId(
                    prefs[enrollmentSentenceLengthModeKey]
                ),
                musicFolderUri = prefs[musicFolderUriKey].orEmpty(),
                musicSavedUrlsJson = prefs[musicSavedUrlsJsonKey].orEmpty(),
                musicPauseSeconds = com.example.music.MusicUrlPolicy.sanitizePauseSeconds(
                    prefs[musicPauseSecondsKey] ?: com.example.music.MusicUrlPolicy.DEFAULT_PAUSE_SECONDS
                ),
                musicMuteMicDuringAds = prefs[musicMuteMicDuringAdsKey] ?: false,
                appIconChoice = com.example.model.AppIconChoice.fromId(prefs[appIconChoiceKey]),
                mayaBubbleSizeDp = com.example.model.MayaBubbleDefaults.sanitizeSizeDp(
                    prefs[mayaBubbleSizeDpKey] ?: com.example.model.MayaBubbleDefaults.DEFAULT_SIZE_DP
                ),
                offlineModeEnabled = prefs[offlineModeEnabledKey] ?: false,
                offlineWifiOnly = prefs[offlineWifiOnlyKey] ?: true,
                offlineAsrUrl = prefs[offlineAsrUrlKey].orEmpty(),
                offlineAsrSha256 = prefs[offlineAsrSha256Key].orEmpty(),
                offlineTtsUrl = prefs[offlineTtsUrlKey].orEmpty(),
                offlineTtsSha256 = prefs[offlineTtsSha256Key].orEmpty(),
                customWakeWords = com.example.voice.LiveSilenceAndFarewellPolicy.decodeWakeWords(
                    prefs[customWakeWordsKey]
                ),
                activeIndicatorEnabled = prefs[activeIndicatorEnabledKey] ?: true,
                activeIndicatorXFraction = com.example.ui.components.ActiveIndicatorBounds.clampFraction(
                    prefs[activeIndicatorXFractionKey]
                        ?: com.example.ui.components.ActiveIndicatorBounds.DEFAULT_X_FRACTION
                ),
                activeIndicatorYFraction = com.example.ui.components.ActiveIndicatorBounds.clampFraction(
                    prefs[activeIndicatorYFractionKey]
                        ?: com.example.ui.components.ActiveIndicatorBounds.DEFAULT_Y_FRACTION
                )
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

    suspend fun setCustomWakeWords(words: List<String>) {
        val encoded = com.example.voice.LiveSilenceAndFarewellPolicy.encodeWakeWords(words)
        context.jarvisPrefsDataStore.edit { it[customWakeWordsKey] = encoded }
    }

    suspend fun setActiveIndicatorEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[activeIndicatorEnabledKey] = enabled }
    }

    suspend fun setActiveIndicatorPosition(xFraction: Float, yFraction: Float) {
        context.jarvisPrefsDataStore.edit {
            it[activeIndicatorXFractionKey] =
                com.example.ui.components.ActiveIndicatorBounds.clampFraction(xFraction)
            it[activeIndicatorYFractionKey] =
                com.example.ui.components.ActiveIndicatorBounds.clampFraction(yFraction)
        }
    }

    suspend fun setNoiseSuppressionEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[noiseSuppressionEnabledKey] = enabled }
    }

    suspend fun setBargeInEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[bargeInEnabledKey] = enabled }
    }

    suspend fun setFloatingOrbEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[floatingOrbEnabledKey] = enabled }
    }

    suspend fun setFloatingOrbSizeDp(sizeDp: Float) {
        context.jarvisPrefsDataStore.edit {
            it[floatingOrbSizeDpKey] = FloatingOrbState.sanitizeSizeDp(sizeDp)
        }
    }

    suspend fun setFloatingOrbPosition(xFraction: Float, yOffsetDp: Float) {
        context.jarvisPrefsDataStore.edit {
            it[floatingOrbXFractionKey] = FloatingOrbState.sanitizeXFraction(xFraction)
            it[floatingOrbYOffsetDpKey] = FloatingOrbState.sanitizeYOffsetDp(yOffsetDp)
        }
    }

    suspend fun setLastEnrolledVersionCode(versionCode: Int) {
        context.jarvisPrefsDataStore.edit { it[lastEnrolledVersionCodeKey] = versionCode }
    }

    suspend fun setCustomModelDownloadInput(url: String, sha256: String) {
        context.jarvisPrefsDataStore.edit {
            it[customModelUrlKey] = url.trim()
            it[customModelSha256Key] = sha256.trim()
        }
    }

    suspend fun setPhoneCallsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneCallsKey] = enabled }
    }

    suspend fun setPhoneContactsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneContactsKey] = enabled }
    }

    suspend fun setPhoneAlarmsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneAlarmsKey] = enabled }
    }

    suspend fun setPhoneCalendarEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneCalendarKey] = enabled }
    }

    suspend fun setPhoneNavigationEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneNavigationKey] = enabled }
    }

    suspend fun setPhoneLockEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneLockKey] = enabled }
    }

    suspend fun setPhoneOpenAppsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[phoneOpenAppsKey] = enabled }
    }

    suspend fun setOnlineSearchPastEventsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[onlinePastEventsKey] = enabled }
    }

    suspend fun setOnlineSearchPersonNewsEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[onlinePersonNewsKey] = enabled }
    }

    suspend fun setOnlineSearchGeneralEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[onlineGeneralKey] = enabled }
    }

    suspend fun markMemoryCategoryConfirmed(categoryKey: String) {
        context.jarvisPrefsDataStore.edit { prefs ->
            val current = prefs[confirmedCategoriesKey]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toMutableSet()
                ?: mutableSetOf()
            current.add(categoryKey.trim().lowercase())
            prefs[confirmedCategoriesKey] = current.joinToString(",")
        }
    }

    suspend fun saveExternalApis(apis: List<ExternalApiConfig>) {
        context.jarvisPrefsDataStore.edit {
            it[externalApisJsonKey] = ExternalApiConfig.encodeList(apis)
        }
    }

    suspend fun setActivePersona(persona: AssistantPersona) {
        context.jarvisPrefsDataStore.edit { it[activePersonaKey] = persona.id }
    }

    suspend fun setMayaStylePreset(style: MayaStylePreset) {
        context.jarvisPrefsDataStore.edit {
            val isCustom = style == MayaStylePreset.CUSTOM
            if (isCustom && !(it[mayaCustomMoodEnabledKey] ?: false)) {
                val existing = MayaMoodPreset.decodeStandardSet(it[mayaActiveMoodsKey])
                it[mayaPreviousMoodsBeforeCustomKey] = MayaMoodPreset.encodeSet(existing)
            }
            it[mayaStylePresetKey] = style.id
            it[mayaMoodPresetKey] = style.moodPreset.id
            it[mayaVoiceKey] = style.voice.apiVoiceName
            it[mayaCustomMoodEnabledKey] = isCustom
            it[mayaActiveMoodsKey] = MayaMoodPreset.encodeSet(setOf(style.moodPreset))
        }
    }

    suspend fun setMayaActiveMoods(moods: Set<MayaMoodPreset>) {
        val hasCustom = MayaMoodPreset.CUSTOM in moods
        val safe = if (hasCustom) {
            setOf(MayaMoodPreset.CUSTOM)
        } else {
            moods.filter { it != MayaMoodPreset.CUSTOM }.toSet().ifEmpty { setOf(MayaMoodPreset.DEFAULT) }
        }
        val primary = MayaMoodPreset.entries.firstOrNull { it in safe } ?: MayaMoodPreset.DEFAULT
        context.jarvisPrefsDataStore.edit {
            it[mayaCustomMoodEnabledKey] = hasCustom
            it[mayaActiveMoodsKey] = MayaMoodPreset.encodeSet(safe)
            it[mayaMoodPresetKey] = primary.id
            if (hasCustom) {
                it[mayaStylePresetKey] = MayaStylePreset.CUSTOM.id
            } else if (it[mayaStylePresetKey] == MayaStylePreset.CUSTOM.id) {
                it[mayaStylePresetKey] = MayaStylePreset.fromMoodAndVoice(primary).id
            }
        }
    }

    suspend fun setMayaCustomMoodState(
        enabled: Boolean,
        previousMoodsToSave: Set<MayaMoodPreset>? = null,
        restoredMoods: Set<MayaMoodPreset>? = null
    ) {
        context.jarvisPrefsDataStore.edit {
            if (enabled) {
                val prev = (previousMoodsToSave ?: MayaMoodPreset.decodeStandardSet(it[mayaActiveMoodsKey]))
                    .filter { m -> m != MayaMoodPreset.CUSTOM }
                    .toSet()
                    .ifEmpty { setOf(MayaMoodPreset.DEFAULT) }
                it[mayaPreviousMoodsBeforeCustomKey] = MayaMoodPreset.encodeSet(prev)
                it[mayaCustomMoodEnabledKey] = true
                it[mayaStylePresetKey] = MayaStylePreset.CUSTOM.id
                it[mayaMoodPresetKey] = MayaMoodPreset.CUSTOM.id
                it[mayaActiveMoodsKey] = MayaMoodPreset.encodeSet(setOf(MayaMoodPreset.CUSTOM))
            } else {
                val restore = (restoredMoods ?: MayaMoodPreset.decodeStandardSet(it[mayaPreviousMoodsBeforeCustomKey]))
                    .filter { m -> m != MayaMoodPreset.CUSTOM }
                    .toSet()
                    .ifEmpty { setOf(MayaMoodPreset.DEFAULT) }
                val primary = MayaMoodPreset.standardEntries.firstOrNull { m -> m in restore }
                    ?: MayaMoodPreset.DEFAULT
                it[mayaCustomMoodEnabledKey] = false
                it[mayaActiveMoodsKey] = MayaMoodPreset.encodeSet(restore)
                it[mayaMoodPresetKey] = primary.id
                it[mayaStylePresetKey] = MayaStylePreset.fromMoodAndVoice(primary).id
            }
        }
    }

    suspend fun setMayaCustomMoodDescription(description: String, forbiddenBehaviors: String? = null) {
        context.jarvisPrefsDataStore.edit { prefs ->
            val effectiveForbidden = forbiddenBehaviors ?: prefs[mayaCustomForbiddenBehaviorsKey].orEmpty()
            val cleanedForbidden = effectiveForbidden.trim()
                .take(com.example.model.CustomMoodSafetyGuard.MAX_FORBIDDEN_BEHAVIORS_CHARS)
            val cleanedDesc = com.example.model.CustomMoodSafetyGuard.sanitizeDescription(
                raw = description,
                manualForbiddenRaw = cleanedForbidden
            )
            prefs[mayaCustomMoodDescriptionKey] = cleanedDesc
            if (forbiddenBehaviors != null) {
                prefs[mayaCustomForbiddenBehaviorsKey] = cleanedForbidden
            }
        }
    }

    suspend fun setMayaBehaviorInstructions(instructions: String) {
        context.jarvisPrefsDataStore.edit { prefs ->
            prefs[mayaBehaviorInstructionsKey] = instructions
        }
    }

    suspend fun resetMayaBehaviorInstructions() {
        context.jarvisPrefsDataStore.edit { prefs ->
            prefs.remove(mayaBehaviorInstructionsKey)
        }
    }

    suspend fun setMayaMoodPreset(preset: MayaMoodPreset) {
        setMayaStylePreset(MayaStylePreset.fromMoodAndVoice(preset))
    }

    suspend fun setMayaTtsProvider(provider: MayaTtsProvider) {
        context.jarvisPrefsDataStore.edit { it[mayaTtsProviderKey] = provider.id }
    }

    suspend fun setMayaSpeechSettings(speechRate: Float, pitch: Float, elevenLabsVoiceId: String) {
        context.jarvisPrefsDataStore.edit {
            it[mayaSpeechRateKey] = MayaConfig.sanitizeRate(speechRate)
            it[mayaPitchKey] = MayaConfig.sanitizePitch(pitch)
            it[mayaElevenLabsVoiceIdKey] = elevenLabsVoiceId.trim()
        }
    }

    suspend fun setMayaPortraitPath(path: String) {
        context.jarvisPrefsDataStore.edit { it[mayaPortraitPathKey] = path.trim() }
    }

    suspend fun setMayaVoice(voice: JarvisVoice) {
        context.jarvisPrefsDataStore.edit { it[mayaVoiceKey] = voice.apiVoiceName }
    }

    suspend fun setCrowdModeEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[crowdModeEnabledKey] = enabled }
    }

    suspend fun setSharedMemoryEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[sharedMemoryEnabledKey] = enabled }
    }

    suspend fun setMemoryMigrationV227Done(done: Boolean) {
        context.jarvisPrefsDataStore.edit { it[memoryMigrationV227DoneKey] = done }
    }

    suspend fun setWeakInternetClearVoiceEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[weakInternetClearVoiceEnabledKey] = enabled }
    }

    suspend fun setSpeakingAloneEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[speakingAloneEnabledKey] = enabled }
    }

    suspend fun setEnrollmentSentenceLengthMode(mode: com.example.voice.EnrollmentSentenceLengthMode) {
        context.jarvisPrefsDataStore.edit { it[enrollmentSentenceLengthModeKey] = mode.id }
    }

    suspend fun setMayaCustomForbiddenItems(items: List<com.example.model.CustomForbiddenItem>) {
        context.jarvisPrefsDataStore.edit { prefs ->
            prefs[mayaCustomForbiddenItemsKey] =
                com.example.model.CustomMoodSafetyGuard.encodeForbiddenItems(items)
            prefs[mayaCustomForbiddenBehaviorsKey] =
                items.filter { it.enabled }.joinToString("\n") { it.text }
        }
    }

    suspend fun setMusicFolderUri(uri: String) {
        context.jarvisPrefsDataStore.edit { it[musicFolderUriKey] = uri.trim() }
    }

    suspend fun setMusicSavedUrlsJson(json: String) {
        context.jarvisPrefsDataStore.edit { it[musicSavedUrlsJsonKey] = json }
    }

    suspend fun setMusicPauseSeconds(seconds: Int) {
        val safe = com.example.music.MusicUrlPolicy.sanitizePauseSeconds(seconds)
        context.jarvisPrefsDataStore.edit { it[musicPauseSecondsKey] = safe }
    }

    suspend fun setMusicMuteMicDuringAds(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[musicMuteMicDuringAdsKey] = enabled }
    }

    suspend fun setAppIconChoice(choice: com.example.model.AppIconChoice) {
        context.jarvisPrefsDataStore.edit { it[appIconChoiceKey] = choice.id }
    }

    suspend fun setMayaBubbleSizeDp(sizeDp: Float) {
        context.jarvisPrefsDataStore.edit {
            it[mayaBubbleSizeDpKey] = com.example.model.MayaBubbleDefaults.sanitizeSizeDp(sizeDp)
        }
    }

    suspend fun setOfflineModeEnabled(enabled: Boolean) {
        context.jarvisPrefsDataStore.edit { it[offlineModeEnabledKey] = enabled }
    }

    suspend fun setOfflineWifiOnly(wifiOnly: Boolean) {
        context.jarvisPrefsDataStore.edit { it[offlineWifiOnlyKey] = wifiOnly }
    }

    suspend fun setOfflineAsrSource(url: String, sha256: String) {
        context.jarvisPrefsDataStore.edit {
            it[offlineAsrUrlKey] = url.trim()
            it[offlineAsrSha256Key] = sha256.trim()
        }
    }

    suspend fun setOfflineTtsSource(url: String, sha256: String) {
        context.jarvisPrefsDataStore.edit {
            it[offlineTtsUrlKey] = url.trim()
            it[offlineTtsSha256Key] = sha256.trim()
        }
    }
}
