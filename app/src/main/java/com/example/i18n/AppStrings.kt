package com.example.i18n

import android.content.Context
import android.content.res.Configuration
import com.example.R
import com.example.model.AppLanguage
import java.util.Locale

interface JarvisStrings {
    val handsFreeShortHint: String
    val customModelDownloadFailed: String
    val customModelDeleteButton: String
    val customModelInstalledListTitle: String
    val customModelInvalidUrl: String
    val customModelHashMismatch: String
    val customModelHashVerified: String
    val customModelSavedStatus: String
    val customModelDownloadingUnknown: String
    val customModelDownloadingStatus: String
    val customModelOpenManagerButton: String
    val customModelDownloadButton: String
    val customModelShaLabel: String
    val customModelUrlLabel: String
    val customModelSectionDesc: String
    val customModelSectionTitle: String
    val updateInstallNowButton: String
    val updateGrantPermissionButton: String
    val updateInstallPermissionDesc: String
    val updateInstallPermissionTitle: String
    val updateDownloadFailedError: String
    val updateNoInternetError: String
    val updateDownloadingUnknownLabel: String
    val updateDownloadingLabel: String
    val reEnrollNowButton: String
    val reEnrollUpdateBannerDesc: String
    val reEnrollUpdateBannerTitle: String
    val voiceMismatchHeader: String
    val voiceMatchedHeader: String
    val voiceScoreBadge: String
    val noiseSuppressionVoiceNote: String
    val noiseSuppressionDesc: String
    val noiseSuppressionTitle: String
    val noiseHandlingSection: String
    val appTitle: String
    val navTalk: String
    val navMemory: String
    val navGuide: String
    val navSettings: String
    val tapToSpeak: String
    val tapToStop: String
    val tapToEndLive: String
    val listening: String
    val connectingLive: String
    val liveSessionActive: String
    val thinking: String
    val speaking: String
    val stopSpeaking: String
    val typeMessageHint: String
    val send: String
    val noKeyTitle: String
    val noKeySubtitle: String
    val openSettings: String
    val viewGuide: String
    val memorySavedToast: String
    val pinToMemory: String
    val starterTitle: String
    val starterPrompt1: String
    val starterPrompt2: String
    val starterPrompt3: String
    val memoryPageTitle: String
    val savedNotesTab: String
    val chatHistoryTab: String
    val searchNotesHint: String
    val addNote: String
    val editNote: String
    val notePlaceholder: String
    val save: String
    val cancel: String
    val delete: String
    val clearHistory: String
    val emptyNotesTitle: String
    val emptyNotesSubtitle: String
    val emptyHistoryTitle: String
    val emptyHistorySubtitle: String
    val contextCarryoverBanner: String
    val guideTitle: String
    val guideSubtitle: String
    val step1Title: String
    val step1Desc: String
    val step2Title: String
    val step2Desc: String
    val step3Title: String
    val step3Desc: String
    val settingsTitle: String
    val languageSection: String
    val providerSection: String
    val apiKeySection: String
    val apiKeySavedBadge: String
    val apiKeyMissingBadge: String
    val pasteKey: String
    val saveKey: String
    val clearKey: String
    val deviceOnlySecurityNote: String
    val modelSection: String
    val modelInputLabel: String
    val getOfficialApiKey: String
    val getOfficialApiKeyHint: String
    val customBaseUrlLabel: String
    val voiceOptionsSection: String
    val geminiLiveLabel: String
    val geminiLiveDesc: String
    val autoSpeakLabel: String
    val autoSpeakDesc: String
    val activeBadge: String
    val keySavedToast: String
    val keyRemovedToast: String
    val micPermissionNeeded: String
    val appUpdatesSection: String
    val currentVersionLabel: String
    val githubRepoInputLabel: String
    val githubRepoHint: String
    val checkForUpdate: String
    val checkingUpdates: String
    val updateAvailableTitle: String
    val downloadUpdateApk: String
    val upToDateTitle: String
    val githubTokenLabel: String
    val githubTokenHint: String
    val githubTokenSavedBadge: String
    val diagnosticsSection: String
    val runDiagnosticsButton: String
    val runningDiagnostics: String
    val noDiagnosticsYet: String
    val voiceStyleLabel: String
    val voiceStyleDesc: String
    val chooseVoiceTitle: String
    val liveCameraLabel: String
    val liveScreenLabel: String
    val liveScreenActiveBanner: String
    val stopSharing: String
    val cameraPermissionNeeded: String
    val quickBookmarkTitle: String
    val quickBookmarkHint: String
    val bookmarkLastReply: String
    val attachPhotoDesc: String
    val photoAttachedBadge: String
    val top50SectionTitle: String
    val browseTop50Button: String
    val top50SearchHint: String
    val websiteLabel: String
    val openKeyPageShort: String
    val selectedBadge: String
    val previewVoiceButton: String
    val liveModeSwitchLabel: String
    val liveModeOnlineBadge: String
    val offlineFallbackBadge: String
    val offlineFallbackActive: String
    val switchOffFallbackBadge: String
    val hiddenChatStageTitle: String
    val hiddenChatStageSubtitle: String
    val cacheAndMemorySection: String
    val chatCacheCountLabel: String
    val memoryCountLabel: String
    val clearCacheButton: String
    val cacheClearedToast: String
    val cacheClearedVoice: String
    val speakerVerificationSection: String
    val onlyMyVoiceLabel: String
    val onlyMyVoiceDesc: String
    val enrollFirstPrompt: String
    val enrollVoiceButton: String
    val manageVoiceprintButton: String
    val voiceprintEnrolledBadge: String
    val voiceprintNotEnrolledBadge: String
    val similarityThresholdLabel: String
    val debugScoreLabel: String
    val debugScoreEmpty: String
    val enrollmentTitle: String
    val enrollmentPrivacyNote: String
    val enrollmentMissingModelTitle: String
    val enrollmentMissingModelDesc: String
    val enrollmentRecordPhrase: String
    val enrollmentStopPhrase: String
    val enrollmentReEnroll: String
    val enrollmentDeleteVoiceprint: String
    val enrollmentSavedBanner: String
    val enrollmentDeletedBanner: String
    val enrollmentProgressLabel: String
    val downloadModelButton: String
    val importModelButton: String
    val downloadingModelLabel: String
    val modelSavedInsideAppBadge: String
    val modelSavedToast: String
    val modelPersistentDesc: String
    val resourcesSectionTitle: String
    val resourcesSectionDesc: String
    val resourcesSummaryLabel: String
    val syncCatalogButton: String
    val syncingCatalogLabel: String
    val resourceInstalledBadge: String
    val resourceAvailableBadge: String
    val downloadPackButton: String
    val importPackButton: String
    val removePackButton: String
    val resourceProtectedNote: String
    val testMyVoiceButton: String
    val testingMyVoiceLabel: String
    val testVoiceResultMatched: String
    val testVoiceResultRejected: String
    val enrollmentTimeoutError: String
    val enrollmentModelErrorPrefix: String
    val enrollmentMicErrorPrefix: String
    val wakeWordLabel: String
    val wakeWordDesc: String
    val wakeStandbyBadge: String
    val wakeStandbyStatus: String
    val wakeTriggeredBanner: String
    val byeTriggeredBanner: String
    val byeGoodbyeVoice: String
    val recognitionStatusTitle: String
    val recognitionMatchedLabel: String
    val recognitionRejectedLabel: String
    val recognitionWaitingLabel: String
    val recognitionGateOffLabel: String
    val recognitionModelMissingLabel: String
    val recognitionSignalLabel: String
    val byeSessionStoppedMicReleased: String
    val voiceStartupTimeoutError: String
    val errorDismissHint: String
    val enrollmentStyleCuePrefix: String
    val enrollmentWaitingSpeech: String
    val enrollmentSpeechTimerLabel: String
    val enrollmentSilenceCountdownLabel: String
    val enrollmentSpeakAgainShort: String
    val enrollmentNoSpeechDetected: String
    val enrollmentStartingMicLabel: String
    val enrollmentSavedCountBanner: String
    val enrollmentReplaceNote: String
    val testVoiceResultDetailedMatched: String
    val testVoiceResultDetailedRejected: String
    val resourceManagerTitle: String
    val openResourceManagerButton: String
    val resourceFreeStorageLabel: String
    val resourceStatusNotDownloaded: String
    val resourceStatusDownloading: String
    val resourceStatusDownloaded: String
    val resourceStatusPartialResume: String
    val resourceResumeButton: String
    val resourcePauseButton: String
    val resourceDeleteButton: String
    val resourceEtaSeconds: String
    val resourceEtaMinutes: String
    val resourceChecksumVerifiedBadge: String
    val resourceChecksumMismatchError: String
    val resourceLowStorageError: String
    val resourceOfflineError: String
    val resourceDataWarningTitle: String
    val resourceDataWarningCellular: String
    val resourceDataWarningEthernet: String
    val resourceDataWarningWifi: String
    val resourceDataWarningContinue: String
    val missingResourceTitle: String
    val missingResourcePromptFormat: String
    val goToResourceManagerButton: String
    val heardPrefix: String
    val strangerRejectedWarning: String
    val voiceLockOnChip: String
    val voiceLockOffChip: String
    val onlyMyVoiceEnabledVoice: String
    val onlyMyVoiceDisabledVoice: String
    val voiceLockVerifyingPrompt: String
    val openOnlyMyVoiceSettingsHint: String
    val adaptationCountLabel: String
    val driftLockedWarning: String
    val resetLearnedVoiceprintButton: String
    val resetLearnedVoiceprintToast: String
    val phoneControlTitle: String
    val phoneControlNavSubtitle: String
    val phoneControlSecurityBanner: String
    val phoneToggleCallsTitle: String
    val phoneToggleCallsDesc: String
    val phoneToggleContactsTitle: String
    val phoneToggleContactsDesc: String
    val phoneToggleAlarmsTitle: String
    val phoneToggleAlarmsDesc: String
    val phoneToggleCalendarTitle: String
    val phoneToggleCalendarDesc: String
    val phoneToggleNavigationTitle: String
    val phoneToggleNavigationDesc: String
    val phoneToggleLockTitle: String
    val phoneToggleLockDesc: String
    val phoneToggleOpenAppsTitle: String
    val phoneToggleOpenAppsDesc: String
    val phoneAccessibilityActiveBadge: String
    val phoneAccessibilityInactiveBadge: String
    val phoneAccessibilitySetupButton: String
    val permRationaleTitle: String
    val permRationaleContinue: String
    val permRationaleCalls: String
    val permRationaleContacts: String
    val permRationaleCalendar: String
    val permRationaleAccessibility: String
    val phoneVoiceprintRequiredWarning: String
    val phoneStrangerBlockedWarning: String
    val phoneFeatureDisabledCalls: String
    val phoneFeatureDisabledAlarms: String
    val phoneFeatureDisabledCalendar: String
    val phoneFeatureDisabledNavigation: String
    val phoneFeatureDisabledLock: String
    val phoneFeatureDisabledOpenApps: String
    val phonePermissionMissingCalls: String
    val phonePermissionMissingAnswerCall: String
    val phonePermissionMissingContacts: String
    val phonePermissionMissingCalendar: String
    val phoneAccessibilityMissingLock: String
    val langSwitchEn: String
    val langSwitchBn: String
    val jarvisLogoDesc: String
    val quickModelsChip: String
    val updateActionShort: String
    val networkLabelPrefix: String
    val changelogTitle: String
    val changelogEnLabel: String
    val changelogBnLabel: String
    val featuresCurrentTitle: String
    val featuresCurrentSubtitle: String
    val featureCurrent1: String
    val featureCurrent2: String
    val featureCurrent3: String
    val featureCurrent4: String
    val featureCurrent5: String
    val featureCurrent6: String
    val featureCurrent7: String
    val featureCurrent8: String
    val featureCurrent9: String
    val featureCurrent10: String
    val featuresPlannedTitle: String
    val featuresPlannedBadge: String
    val featurePlanned1: String
    val featurePlanned2: String
    val featurePlanned3: String
    val featurePlanned4: String
}

private class ResourceJarvisStrings(context: Context, languageTag: String) : JarvisStrings {
    private val localizedContext: Context = run {
        val locale = Locale.forLanguageTag(languageTag)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        context.createConfigurationContext(config)
    }

    private fun s(resId: Int): String = localizedContext.getString(resId)

    override val handsFreeShortHint: String get() = s(R.string.str_hands_free_short_hint)
    override val customModelDownloadFailed: String get() = s(R.string.str_custom_model_download_failed)
    override val customModelDeleteButton: String get() = s(R.string.str_custom_model_delete_button)
    override val customModelInstalledListTitle: String get() = s(R.string.str_custom_model_installed_list_title)
    override val customModelInvalidUrl: String get() = s(R.string.str_custom_model_invalid_url)
    override val customModelHashMismatch: String get() = s(R.string.str_custom_model_hash_mismatch)
    override val customModelHashVerified: String get() = s(R.string.str_custom_model_hash_verified)
    override val customModelSavedStatus: String get() = s(R.string.str_custom_model_saved_status)
    override val customModelDownloadingUnknown: String get() = s(R.string.str_custom_model_downloading_unknown)
    override val customModelDownloadingStatus: String get() = s(R.string.str_custom_model_downloading_status)
    override val customModelOpenManagerButton: String get() = s(R.string.str_custom_model_open_manager_button)
    override val customModelDownloadButton: String get() = s(R.string.str_custom_model_download_button)
    override val customModelShaLabel: String get() = s(R.string.str_custom_model_sha_label)
    override val customModelUrlLabel: String get() = s(R.string.str_custom_model_url_label)
    override val customModelSectionDesc: String get() = s(R.string.str_custom_model_section_desc)
    override val customModelSectionTitle: String get() = s(R.string.str_custom_model_section_title)
    override val updateInstallNowButton: String get() = s(R.string.str_update_install_now_button)
    override val updateGrantPermissionButton: String get() = s(R.string.str_update_grant_permission_button)
    override val updateInstallPermissionDesc: String get() = s(R.string.str_update_install_permission_desc)
    override val updateInstallPermissionTitle: String get() = s(R.string.str_update_install_permission_title)
    override val updateDownloadFailedError: String get() = s(R.string.str_update_download_failed_error)
    override val updateNoInternetError: String get() = s(R.string.str_update_no_internet_error)
    override val updateDownloadingUnknownLabel: String get() = s(R.string.str_update_downloading_unknown_label)
    override val updateDownloadingLabel: String get() = s(R.string.str_update_downloading_label)
    override val reEnrollNowButton: String get() = s(R.string.str_re_enroll_now_button)
    override val reEnrollUpdateBannerDesc: String get() = s(R.string.str_re_enroll_update_banner_desc)
    override val reEnrollUpdateBannerTitle: String get() = s(R.string.str_re_enroll_update_banner_title)
    override val voiceMismatchHeader: String get() = s(R.string.str_voice_mismatch_header)
    override val voiceMatchedHeader: String get() = s(R.string.str_voice_matched_header)
    override val voiceScoreBadge: String get() = s(R.string.str_voice_score_badge)
    override val noiseSuppressionVoiceNote: String get() = s(R.string.str_noise_suppression_voice_note)
    override val noiseSuppressionDesc: String get() = s(R.string.str_noise_suppression_desc)
    override val noiseSuppressionTitle: String get() = s(R.string.str_noise_suppression_title)
    override val noiseHandlingSection: String get() = s(R.string.str_noise_handling_section)
    override val appTitle: String get() = s(R.string.str_app_title)
    override val navTalk: String get() = s(R.string.str_nav_talk)
    override val navMemory: String get() = s(R.string.str_nav_memory)
    override val navGuide: String get() = s(R.string.str_nav_guide)
    override val navSettings: String get() = s(R.string.str_nav_settings)
    override val tapToSpeak: String get() = s(R.string.str_tap_to_speak)
    override val tapToStop: String get() = s(R.string.str_tap_to_stop)
    override val tapToEndLive: String get() = s(R.string.str_tap_to_end_live)
    override val listening: String get() = s(R.string.str_listening)
    override val connectingLive: String get() = s(R.string.str_connecting_live)
    override val liveSessionActive: String get() = s(R.string.str_live_session_active)
    override val thinking: String get() = s(R.string.str_thinking)
    override val speaking: String get() = s(R.string.str_speaking)
    override val stopSpeaking: String get() = s(R.string.str_stop_speaking)
    override val typeMessageHint: String get() = s(R.string.str_type_message_hint)
    override val send: String get() = s(R.string.str_send)
    override val noKeyTitle: String get() = s(R.string.str_no_key_title)
    override val noKeySubtitle: String get() = s(R.string.str_no_key_subtitle)
    override val openSettings: String get() = s(R.string.str_open_settings)
    override val viewGuide: String get() = s(R.string.str_view_guide)
    override val memorySavedToast: String get() = s(R.string.str_memory_saved_toast)
    override val pinToMemory: String get() = s(R.string.str_pin_to_memory)
    override val starterTitle: String get() = s(R.string.str_starter_title)
    override val starterPrompt1: String get() = s(R.string.str_starter_prompt_1)
    override val starterPrompt2: String get() = s(R.string.str_starter_prompt_2)
    override val starterPrompt3: String get() = s(R.string.str_starter_prompt_3)
    override val memoryPageTitle: String get() = s(R.string.str_memory_page_title)
    override val savedNotesTab: String get() = s(R.string.str_saved_notes_tab)
    override val chatHistoryTab: String get() = s(R.string.str_chat_history_tab)
    override val searchNotesHint: String get() = s(R.string.str_search_notes_hint)
    override val addNote: String get() = s(R.string.str_add_note)
    override val editNote: String get() = s(R.string.str_edit_note)
    override val notePlaceholder: String get() = s(R.string.str_note_placeholder)
    override val save: String get() = s(R.string.str_save)
    override val cancel: String get() = s(R.string.str_cancel)
    override val delete: String get() = s(R.string.str_delete)
    override val clearHistory: String get() = s(R.string.str_clear_history)
    override val emptyNotesTitle: String get() = s(R.string.str_empty_notes_title)
    override val emptyNotesSubtitle: String get() = s(R.string.str_empty_notes_subtitle)
    override val emptyHistoryTitle: String get() = s(R.string.str_empty_history_title)
    override val emptyHistorySubtitle: String get() = s(R.string.str_empty_history_subtitle)
    override val contextCarryoverBanner: String get() = s(R.string.str_context_carryover_banner)
    override val guideTitle: String get() = s(R.string.str_guide_title)
    override val guideSubtitle: String get() = s(R.string.str_guide_subtitle)
    override val step1Title: String get() = s(R.string.str_step_1_title)
    override val step1Desc: String get() = s(R.string.str_step_1_desc)
    override val step2Title: String get() = s(R.string.str_step_2_title)
    override val step2Desc: String get() = s(R.string.str_step_2_desc)
    override val step3Title: String get() = s(R.string.str_step_3_title)
    override val step3Desc: String get() = s(R.string.str_step_3_desc)
    override val settingsTitle: String get() = s(R.string.str_settings_title)
    override val languageSection: String get() = s(R.string.str_language_section)
    override val providerSection: String get() = s(R.string.str_provider_section)
    override val apiKeySection: String get() = s(R.string.str_api_key_section)
    override val apiKeySavedBadge: String get() = s(R.string.str_api_key_saved_badge)
    override val apiKeyMissingBadge: String get() = s(R.string.str_api_key_missing_badge)
    override val pasteKey: String get() = s(R.string.str_paste_key)
    override val saveKey: String get() = s(R.string.str_save_key)
    override val clearKey: String get() = s(R.string.str_clear_key)
    override val deviceOnlySecurityNote: String get() = s(R.string.str_device_only_security_note)
    override val modelSection: String get() = s(R.string.str_model_section)
    override val modelInputLabel: String get() = s(R.string.str_model_input_label)
    override val getOfficialApiKey: String get() = s(R.string.str_get_official_api_key)
    override val getOfficialApiKeyHint: String get() = s(R.string.str_get_official_api_key_hint)
    override val customBaseUrlLabel: String get() = s(R.string.str_custom_base_url_label)
    override val voiceOptionsSection: String get() = s(R.string.str_voice_options_section)
    override val geminiLiveLabel: String get() = s(R.string.str_gemini_live_label)
    override val geminiLiveDesc: String get() = s(R.string.str_gemini_live_desc)
    override val autoSpeakLabel: String get() = s(R.string.str_auto_speak_label)
    override val autoSpeakDesc: String get() = s(R.string.str_auto_speak_desc)
    override val activeBadge: String get() = s(R.string.str_active_badge)
    override val keySavedToast: String get() = s(R.string.str_key_saved_toast)
    override val keyRemovedToast: String get() = s(R.string.str_key_removed_toast)
    override val micPermissionNeeded: String get() = s(R.string.str_mic_permission_needed)
    override val appUpdatesSection: String get() = s(R.string.str_app_updates_section)
    override val currentVersionLabel: String get() = s(R.string.str_current_version_label)
    override val githubRepoInputLabel: String get() = s(R.string.str_github_repo_input_label)
    override val githubRepoHint: String get() = s(R.string.str_github_repo_hint)
    override val checkForUpdate: String get() = s(R.string.str_check_for_update)
    override val checkingUpdates: String get() = s(R.string.str_checking_updates)
    override val updateAvailableTitle: String get() = s(R.string.str_update_available_title)
    override val downloadUpdateApk: String get() = s(R.string.str_download_update_apk)
    override val upToDateTitle: String get() = s(R.string.str_up_to_date_title)
    override val githubTokenLabel: String get() = s(R.string.str_github_token_label)
    override val githubTokenHint: String get() = s(R.string.str_github_token_hint)
    override val githubTokenSavedBadge: String get() = s(R.string.str_github_token_saved_badge)
    override val diagnosticsSection: String get() = s(R.string.str_diagnostics_section)
    override val runDiagnosticsButton: String get() = s(R.string.str_run_diagnostics_button)
    override val runningDiagnostics: String get() = s(R.string.str_running_diagnostics)
    override val noDiagnosticsYet: String get() = s(R.string.str_no_diagnostics_yet)
    override val voiceStyleLabel: String get() = s(R.string.str_voice_style_label)
    override val voiceStyleDesc: String get() = s(R.string.str_voice_style_desc)
    override val chooseVoiceTitle: String get() = s(R.string.str_choose_voice_title)
    override val liveCameraLabel: String get() = s(R.string.str_live_camera_label)
    override val liveScreenLabel: String get() = s(R.string.str_live_screen_label)
    override val liveScreenActiveBanner: String get() = s(R.string.str_live_screen_active_banner)
    override val stopSharing: String get() = s(R.string.str_stop_sharing)
    override val cameraPermissionNeeded: String get() = s(R.string.str_camera_permission_needed)
    override val quickBookmarkTitle: String get() = s(R.string.str_quick_bookmark_title)
    override val quickBookmarkHint: String get() = s(R.string.str_quick_bookmark_hint)
    override val bookmarkLastReply: String get() = s(R.string.str_bookmark_last_reply)
    override val attachPhotoDesc: String get() = s(R.string.str_attach_photo_desc)
    override val photoAttachedBadge: String get() = s(R.string.str_photo_attached_badge)
    override val top50SectionTitle: String get() = s(R.string.str_top_50_section_title)
    override val browseTop50Button: String get() = s(R.string.str_browse_top_50_button)
    override val top50SearchHint: String get() = s(R.string.str_top_50_search_hint)
    override val websiteLabel: String get() = s(R.string.str_website_label)
    override val openKeyPageShort: String get() = s(R.string.str_open_key_page_short)
    override val selectedBadge: String get() = s(R.string.str_selected_badge)
    override val previewVoiceButton: String get() = s(R.string.str_preview_voice_button)
    override val liveModeSwitchLabel: String get() = s(R.string.str_live_mode_switch_label)
    override val liveModeOnlineBadge: String get() = s(R.string.str_live_mode_online_badge)
    override val offlineFallbackBadge: String get() = s(R.string.str_offline_fallback_badge)
    override val offlineFallbackActive: String get() = s(R.string.str_offline_fallback_active)
    override val switchOffFallbackBadge: String get() = s(R.string.str_switch_off_fallback_badge)
    override val hiddenChatStageTitle: String get() = s(R.string.str_hidden_chat_stage_title)
    override val hiddenChatStageSubtitle: String get() = s(R.string.str_hidden_chat_stage_subtitle)
    override val cacheAndMemorySection: String get() = s(R.string.str_cache_and_memory_section)
    override val chatCacheCountLabel: String get() = s(R.string.str_chat_cache_count_label)
    override val memoryCountLabel: String get() = s(R.string.str_memory_count_label)
    override val clearCacheButton: String get() = s(R.string.str_clear_cache_button)
    override val cacheClearedToast: String get() = s(R.string.str_cache_cleared_toast)
    override val cacheClearedVoice: String get() = s(R.string.str_cache_cleared_voice)
    override val speakerVerificationSection: String get() = s(R.string.str_speaker_verification_section)
    override val onlyMyVoiceLabel: String get() = s(R.string.str_only_my_voice_label)
    override val onlyMyVoiceDesc: String get() = s(R.string.str_only_my_voice_desc)
    override val enrollFirstPrompt: String get() = s(R.string.str_enroll_first_prompt)
    override val enrollVoiceButton: String get() = s(R.string.str_enroll_voice_button)
    override val manageVoiceprintButton: String get() = s(R.string.str_manage_voiceprint_button)
    override val voiceprintEnrolledBadge: String get() = s(R.string.str_voiceprint_enrolled_badge)
    override val voiceprintNotEnrolledBadge: String get() = s(R.string.str_voiceprint_not_enrolled_badge)
    override val similarityThresholdLabel: String get() = s(R.string.str_similarity_threshold_label)
    override val debugScoreLabel: String get() = s(R.string.str_debug_score_label)
    override val debugScoreEmpty: String get() = s(R.string.str_debug_score_empty)
    override val enrollmentTitle: String get() = s(R.string.str_enrollment_title)
    override val enrollmentPrivacyNote: String get() = s(R.string.str_enrollment_privacy_note)
    override val enrollmentMissingModelTitle: String get() = s(R.string.str_enrollment_missing_model_title)
    override val enrollmentMissingModelDesc: String get() = s(R.string.str_enrollment_missing_model_desc)
    override val enrollmentRecordPhrase: String get() = s(R.string.str_enrollment_record_phrase)
    override val enrollmentStopPhrase: String get() = s(R.string.str_enrollment_stop_phrase)
    override val enrollmentReEnroll: String get() = s(R.string.str_enrollment_re_enroll)
    override val enrollmentDeleteVoiceprint: String get() = s(R.string.str_enrollment_delete_voiceprint)
    override val enrollmentSavedBanner: String get() = s(R.string.str_enrollment_saved_banner)
    override val enrollmentDeletedBanner: String get() = s(R.string.str_enrollment_deleted_banner)
    override val enrollmentProgressLabel: String get() = s(R.string.str_enrollment_progress_label)
    override val downloadModelButton: String get() = s(R.string.str_download_model_button)
    override val importModelButton: String get() = s(R.string.str_import_model_button)
    override val downloadingModelLabel: String get() = s(R.string.str_downloading_model_label)
    override val modelSavedInsideAppBadge: String get() = s(R.string.str_model_saved_inside_app_badge)
    override val modelSavedToast: String get() = s(R.string.str_model_saved_toast)
    override val modelPersistentDesc: String get() = s(R.string.str_model_persistent_desc)
    override val resourcesSectionTitle: String get() = s(R.string.str_resources_section_title)
    override val resourcesSectionDesc: String get() = s(R.string.str_resources_section_desc)
    override val resourcesSummaryLabel: String get() = s(R.string.str_resources_summary_label)
    override val syncCatalogButton: String get() = s(R.string.str_sync_catalog_button)
    override val syncingCatalogLabel: String get() = s(R.string.str_syncing_catalog_label)
    override val resourceInstalledBadge: String get() = s(R.string.str_resource_installed_badge)
    override val resourceAvailableBadge: String get() = s(R.string.str_resource_available_badge)
    override val downloadPackButton: String get() = s(R.string.str_download_pack_button)
    override val importPackButton: String get() = s(R.string.str_import_pack_button)
    override val removePackButton: String get() = s(R.string.str_remove_pack_button)
    override val resourceProtectedNote: String get() = s(R.string.str_resource_protected_note)
    override val testMyVoiceButton: String get() = s(R.string.str_test_my_voice_button)
    override val testingMyVoiceLabel: String get() = s(R.string.str_testing_my_voice_label)
    override val testVoiceResultMatched: String get() = s(R.string.str_test_voice_result_matched)
    override val testVoiceResultRejected: String get() = s(R.string.str_test_voice_result_rejected)
    override val enrollmentTimeoutError: String get() = s(R.string.str_enrollment_timeout_error)
    override val enrollmentModelErrorPrefix: String get() = s(R.string.str_enrollment_model_error_prefix)
    override val enrollmentMicErrorPrefix: String get() = s(R.string.str_enrollment_mic_error_prefix)
    override val wakeWordLabel: String get() = s(R.string.str_wake_word_label)
    override val wakeWordDesc: String get() = s(R.string.str_wake_word_desc)
    override val wakeStandbyBadge: String get() = s(R.string.str_wake_standby_badge)
    override val wakeStandbyStatus: String get() = s(R.string.str_wake_standby_status)
    override val wakeTriggeredBanner: String get() = s(R.string.str_wake_triggered_banner)
    override val byeTriggeredBanner: String get() = s(R.string.str_bye_triggered_banner)
    override val byeGoodbyeVoice: String get() = s(R.string.str_bye_goodbye_voice)
    override val recognitionStatusTitle: String get() = s(R.string.str_recognition_status_title)
    override val recognitionMatchedLabel: String get() = s(R.string.str_recognition_matched_label)
    override val recognitionRejectedLabel: String get() = s(R.string.str_recognition_rejected_label)
    override val recognitionWaitingLabel: String get() = s(R.string.str_recognition_waiting_label)
    override val recognitionGateOffLabel: String get() = s(R.string.str_recognition_gate_off_label)
    override val recognitionModelMissingLabel: String get() = s(R.string.str_recognition_model_missing_label)
    override val recognitionSignalLabel: String get() = s(R.string.str_recognition_signal_label)
    override val byeSessionStoppedMicReleased: String get() = s(R.string.str_bye_session_stopped_mic_released)
    override val voiceStartupTimeoutError: String get() = s(R.string.str_voice_startup_timeout_error)
    override val errorDismissHint: String get() = s(R.string.str_error_dismiss_hint)
    override val enrollmentStyleCuePrefix: String get() = s(R.string.str_enrollment_style_cue_prefix)
    override val enrollmentWaitingSpeech: String get() = s(R.string.str_enrollment_waiting_speech)
    override val enrollmentSpeechTimerLabel: String get() = s(R.string.str_enrollment_speech_timer_label)
    override val enrollmentSilenceCountdownLabel: String get() = s(R.string.str_enrollment_silence_countdown_label)
    override val enrollmentSpeakAgainShort: String get() = s(R.string.str_enrollment_speak_again_short)
    override val enrollmentNoSpeechDetected: String get() = s(R.string.str_enrollment_no_speech_detected)
    override val enrollmentStartingMicLabel: String get() = s(R.string.str_enrollment_starting_mic_label)
    override val enrollmentSavedCountBanner: String get() = s(R.string.str_enrollment_saved_count_banner)
    override val enrollmentReplaceNote: String get() = s(R.string.str_enrollment_replace_note)
    override val testVoiceResultDetailedMatched: String get() = s(R.string.str_test_voice_result_detailed_matched)
    override val testVoiceResultDetailedRejected: String get() = s(R.string.str_test_voice_result_detailed_rejected)
    override val resourceManagerTitle: String get() = s(R.string.str_resource_manager_title)
    override val openResourceManagerButton: String get() = s(R.string.str_open_resource_manager_button)
    override val resourceFreeStorageLabel: String get() = s(R.string.str_resource_free_storage_label)
    override val resourceStatusNotDownloaded: String get() = s(R.string.str_resource_status_not_downloaded)
    override val resourceStatusDownloading: String get() = s(R.string.str_resource_status_downloading)
    override val resourceStatusDownloaded: String get() = s(R.string.str_resource_status_downloaded)
    override val resourceStatusPartialResume: String get() = s(R.string.str_resource_status_partial_resume)
    override val resourceResumeButton: String get() = s(R.string.str_resource_resume_button)
    override val resourcePauseButton: String get() = s(R.string.str_resource_pause_button)
    override val resourceDeleteButton: String get() = s(R.string.str_resource_delete_button)
    override val resourceEtaSeconds: String get() = s(R.string.str_resource_eta_seconds)
    override val resourceEtaMinutes: String get() = s(R.string.str_resource_eta_minutes)
    override val resourceChecksumVerifiedBadge: String get() = s(R.string.str_resource_checksum_verified_badge)
    override val resourceChecksumMismatchError: String get() = s(R.string.str_resource_checksum_mismatch_error)
    override val resourceLowStorageError: String get() = s(R.string.str_resource_low_storage_error)
    override val resourceOfflineError: String get() = s(R.string.str_resource_offline_error)
    override val resourceDataWarningTitle: String get() = s(R.string.str_resource_data_warning_title)
    override val resourceDataWarningCellular: String get() = s(R.string.str_resource_data_warning_cellular)
    override val resourceDataWarningEthernet: String get() = s(R.string.str_resource_data_warning_ethernet)
    override val resourceDataWarningWifi: String get() = s(R.string.str_resource_data_warning_wifi)
    override val resourceDataWarningContinue: String get() = s(R.string.str_resource_data_warning_continue)
    override val missingResourceTitle: String get() = s(R.string.str_missing_resource_title)
    override val missingResourcePromptFormat: String get() = s(R.string.str_missing_resource_prompt_format)
    override val goToResourceManagerButton: String get() = s(R.string.str_go_to_resource_manager_button)
    override val heardPrefix: String get() = s(R.string.str_heard_prefix)
    override val strangerRejectedWarning: String get() = s(R.string.str_stranger_rejected_warning)
    override val voiceLockOnChip: String get() = s(R.string.str_voice_lock_on_chip)
    override val voiceLockOffChip: String get() = s(R.string.str_voice_lock_off_chip)
    override val onlyMyVoiceEnabledVoice: String get() = s(R.string.str_only_my_voice_enabled_voice)
    override val onlyMyVoiceDisabledVoice: String get() = s(R.string.str_only_my_voice_disabled_voice)
    override val voiceLockVerifyingPrompt: String get() = s(R.string.str_voice_lock_verifying_prompt)
    override val openOnlyMyVoiceSettingsHint: String get() = s(R.string.str_open_only_my_voice_settings_hint)
    override val adaptationCountLabel: String get() = s(R.string.str_adaptation_count_label)
    override val driftLockedWarning: String get() = s(R.string.str_drift_locked_warning)
    override val resetLearnedVoiceprintButton: String get() = s(R.string.str_reset_learned_voiceprint_button)
    override val resetLearnedVoiceprintToast: String get() = s(R.string.str_reset_learned_voiceprint_toast)
    override val phoneControlTitle: String get() = s(R.string.str_phone_control_title)
    override val phoneControlNavSubtitle: String get() = s(R.string.str_phone_control_nav_subtitle)
    override val phoneControlSecurityBanner: String get() = s(R.string.str_phone_control_security_banner)
    override val phoneToggleCallsTitle: String get() = s(R.string.str_phone_toggle_calls_title)
    override val phoneToggleCallsDesc: String get() = s(R.string.str_phone_toggle_calls_desc)
    override val phoneToggleContactsTitle: String get() = s(R.string.str_phone_toggle_contacts_title)
    override val phoneToggleContactsDesc: String get() = s(R.string.str_phone_toggle_contacts_desc)
    override val phoneToggleAlarmsTitle: String get() = s(R.string.str_phone_toggle_alarms_title)
    override val phoneToggleAlarmsDesc: String get() = s(R.string.str_phone_toggle_alarms_desc)
    override val phoneToggleCalendarTitle: String get() = s(R.string.str_phone_toggle_calendar_title)
    override val phoneToggleCalendarDesc: String get() = s(R.string.str_phone_toggle_calendar_desc)
    override val phoneToggleNavigationTitle: String get() = s(R.string.str_phone_toggle_navigation_title)
    override val phoneToggleNavigationDesc: String get() = s(R.string.str_phone_toggle_navigation_desc)
    override val phoneToggleLockTitle: String get() = s(R.string.str_phone_toggle_lock_title)
    override val phoneToggleLockDesc: String get() = s(R.string.str_phone_toggle_lock_desc)
    override val phoneToggleOpenAppsTitle: String get() = s(R.string.str_phone_toggle_open_apps_title)
    override val phoneToggleOpenAppsDesc: String get() = s(R.string.str_phone_toggle_open_apps_desc)
    override val phoneAccessibilityActiveBadge: String get() = s(R.string.str_phone_accessibility_active_badge)
    override val phoneAccessibilityInactiveBadge: String get() = s(R.string.str_phone_accessibility_inactive_badge)
    override val phoneAccessibilitySetupButton: String get() = s(R.string.str_phone_accessibility_setup_button)
    override val permRationaleTitle: String get() = s(R.string.str_perm_rationale_title)
    override val permRationaleContinue: String get() = s(R.string.str_perm_rationale_continue)
    override val permRationaleCalls: String get() = s(R.string.str_perm_rationale_calls)
    override val permRationaleContacts: String get() = s(R.string.str_perm_rationale_contacts)
    override val permRationaleCalendar: String get() = s(R.string.str_perm_rationale_calendar)
    override val permRationaleAccessibility: String get() = s(R.string.str_perm_rationale_accessibility)
    override val phoneVoiceprintRequiredWarning: String get() = s(R.string.str_phone_voiceprint_required_warning)
    override val phoneStrangerBlockedWarning: String get() = s(R.string.str_phone_stranger_blocked_warning)
    override val phoneFeatureDisabledCalls: String get() = s(R.string.str_phone_feature_disabled_calls)
    override val phoneFeatureDisabledAlarms: String get() = s(R.string.str_phone_feature_disabled_alarms)
    override val phoneFeatureDisabledCalendar: String get() = s(R.string.str_phone_feature_disabled_calendar)
    override val phoneFeatureDisabledNavigation: String get() = s(R.string.str_phone_feature_disabled_navigation)
    override val phoneFeatureDisabledLock: String get() = s(R.string.str_phone_feature_disabled_lock)
    override val phoneFeatureDisabledOpenApps: String get() = s(R.string.str_phone_feature_disabled_open_apps)
    override val phonePermissionMissingCalls: String get() = s(R.string.str_phone_permission_missing_calls)
    override val phonePermissionMissingAnswerCall: String get() = s(R.string.str_phone_permission_missing_answer_call)
    override val phonePermissionMissingContacts: String get() = s(R.string.str_phone_permission_missing_contacts)
    override val phonePermissionMissingCalendar: String get() = s(R.string.str_phone_permission_missing_calendar)
    override val phoneAccessibilityMissingLock: String get() = s(R.string.str_phone_accessibility_missing_lock)
    override val langSwitchEn: String get() = s(R.string.str_lang_switch_en)
    override val langSwitchBn: String get() = s(R.string.str_lang_switch_bn)
    override val jarvisLogoDesc: String get() = s(R.string.str_jarvis_logo_desc)
    override val quickModelsChip: String get() = s(R.string.str_quick_models_chip)
    override val updateActionShort: String get() = s(R.string.str_update_action_short)
    override val networkLabelPrefix: String get() = s(R.string.str_network_label_prefix)
    override val changelogTitle: String get() = s(R.string.str_changelog_title)
    override val changelogEnLabel: String get() = s(R.string.str_changelog_en_label)
    override val changelogBnLabel: String get() = s(R.string.str_changelog_bn_label)
    override val featuresCurrentTitle: String get() = s(R.string.str_features_current_title)
    override val featuresCurrentSubtitle: String get() = s(R.string.str_features_current_subtitle)
    override val featureCurrent1: String get() = s(R.string.str_feature_current_1)
    override val featureCurrent2: String get() = s(R.string.str_feature_current_2)
    override val featureCurrent3: String get() = s(R.string.str_feature_current_3)
    override val featureCurrent4: String get() = s(R.string.str_feature_current_4)
    override val featureCurrent5: String get() = s(R.string.str_feature_current_5)
    override val featureCurrent6: String get() = s(R.string.str_feature_current_6)
    override val featureCurrent7: String get() = s(R.string.str_feature_current_7)
    override val featureCurrent8: String get() = s(R.string.str_feature_current_8)
    override val featureCurrent9: String get() = s(R.string.str_feature_current_9)
    override val featureCurrent10: String get() = s(R.string.str_feature_current_10)
    override val featuresPlannedTitle: String get() = s(R.string.str_features_planned_title)
    override val featuresPlannedBadge: String get() = s(R.string.str_features_planned_badge)
    override val featurePlanned1: String get() = s(R.string.str_feature_planned_1)
    override val featurePlanned2: String get() = s(R.string.str_feature_planned_2)
    override val featurePlanned3: String get() = s(R.string.str_feature_planned_3)
    override val featurePlanned4: String get() = s(R.string.str_feature_planned_4)
}

private object EmptyJarvisStrings : JarvisStrings {
    override val handsFreeShortHint: String = ""
    override val customModelDownloadFailed: String = ""
    override val customModelDeleteButton: String = ""
    override val customModelInstalledListTitle: String = ""
    override val customModelInvalidUrl: String = ""
    override val customModelHashMismatch: String = ""
    override val customModelHashVerified: String = ""
    override val customModelSavedStatus: String = ""
    override val customModelDownloadingUnknown: String = ""
    override val customModelDownloadingStatus: String = ""
    override val customModelOpenManagerButton: String = ""
    override val customModelDownloadButton: String = ""
    override val customModelShaLabel: String = ""
    override val customModelUrlLabel: String = ""
    override val customModelSectionDesc: String = ""
    override val customModelSectionTitle: String = ""
    override val updateInstallNowButton: String = ""
    override val updateGrantPermissionButton: String = ""
    override val updateInstallPermissionDesc: String = ""
    override val updateInstallPermissionTitle: String = ""
    override val updateDownloadFailedError: String = ""
    override val updateNoInternetError: String = ""
    override val updateDownloadingUnknownLabel: String = ""
    override val updateDownloadingLabel: String = ""
    override val reEnrollNowButton: String = ""
    override val reEnrollUpdateBannerDesc: String = ""
    override val reEnrollUpdateBannerTitle: String = ""
    override val voiceMismatchHeader: String = ""
    override val voiceMatchedHeader: String = ""
    override val voiceScoreBadge: String = ""
    override val noiseSuppressionVoiceNote: String = ""
    override val noiseSuppressionDesc: String = ""
    override val noiseSuppressionTitle: String = ""
    override val noiseHandlingSection: String = ""
    override val appTitle: String = ""
    override val navTalk: String = ""
    override val navMemory: String = ""
    override val navGuide: String = ""
    override val navSettings: String = ""
    override val tapToSpeak: String = ""
    override val tapToStop: String = ""
    override val tapToEndLive: String = ""
    override val listening: String = ""
    override val connectingLive: String = ""
    override val liveSessionActive: String = ""
    override val thinking: String = ""
    override val speaking: String = ""
    override val stopSpeaking: String = ""
    override val typeMessageHint: String = ""
    override val send: String = ""
    override val noKeyTitle: String = ""
    override val noKeySubtitle: String = ""
    override val openSettings: String = ""
    override val viewGuide: String = ""
    override val memorySavedToast: String = ""
    override val pinToMemory: String = ""
    override val starterTitle: String = ""
    override val starterPrompt1: String = ""
    override val starterPrompt2: String = ""
    override val starterPrompt3: String = ""
    override val memoryPageTitle: String = ""
    override val savedNotesTab: String = ""
    override val chatHistoryTab: String = ""
    override val searchNotesHint: String = ""
    override val addNote: String = ""
    override val editNote: String = ""
    override val notePlaceholder: String = ""
    override val save: String = ""
    override val cancel: String = ""
    override val delete: String = ""
    override val clearHistory: String = ""
    override val emptyNotesTitle: String = ""
    override val emptyNotesSubtitle: String = ""
    override val emptyHistoryTitle: String = ""
    override val emptyHistorySubtitle: String = ""
    override val contextCarryoverBanner: String = ""
    override val guideTitle: String = ""
    override val guideSubtitle: String = ""
    override val step1Title: String = ""
    override val step1Desc: String = ""
    override val step2Title: String = ""
    override val step2Desc: String = ""
    override val step3Title: String = ""
    override val step3Desc: String = ""
    override val settingsTitle: String = ""
    override val languageSection: String = ""
    override val providerSection: String = ""
    override val apiKeySection: String = ""
    override val apiKeySavedBadge: String = ""
    override val apiKeyMissingBadge: String = ""
    override val pasteKey: String = ""
    override val saveKey: String = ""
    override val clearKey: String = ""
    override val deviceOnlySecurityNote: String = ""
    override val modelSection: String = ""
    override val modelInputLabel: String = ""
    override val getOfficialApiKey: String = ""
    override val getOfficialApiKeyHint: String = ""
    override val customBaseUrlLabel: String = ""
    override val voiceOptionsSection: String = ""
    override val geminiLiveLabel: String = ""
    override val geminiLiveDesc: String = ""
    override val autoSpeakLabel: String = ""
    override val autoSpeakDesc: String = ""
    override val activeBadge: String = ""
    override val keySavedToast: String = ""
    override val keyRemovedToast: String = ""
    override val micPermissionNeeded: String = ""
    override val appUpdatesSection: String = ""
    override val currentVersionLabel: String = ""
    override val githubRepoInputLabel: String = ""
    override val githubRepoHint: String = ""
    override val checkForUpdate: String = ""
    override val checkingUpdates: String = ""
    override val updateAvailableTitle: String = ""
    override val downloadUpdateApk: String = ""
    override val upToDateTitle: String = ""
    override val githubTokenLabel: String = ""
    override val githubTokenHint: String = ""
    override val githubTokenSavedBadge: String = ""
    override val diagnosticsSection: String = ""
    override val runDiagnosticsButton: String = ""
    override val runningDiagnostics: String = ""
    override val noDiagnosticsYet: String = ""
    override val voiceStyleLabel: String = ""
    override val voiceStyleDesc: String = ""
    override val chooseVoiceTitle: String = ""
    override val liveCameraLabel: String = ""
    override val liveScreenLabel: String = ""
    override val liveScreenActiveBanner: String = ""
    override val stopSharing: String = ""
    override val cameraPermissionNeeded: String = ""
    override val quickBookmarkTitle: String = ""
    override val quickBookmarkHint: String = ""
    override val bookmarkLastReply: String = ""
    override val attachPhotoDesc: String = ""
    override val photoAttachedBadge: String = ""
    override val top50SectionTitle: String = ""
    override val browseTop50Button: String = ""
    override val top50SearchHint: String = ""
    override val websiteLabel: String = ""
    override val openKeyPageShort: String = ""
    override val selectedBadge: String = ""
    override val previewVoiceButton: String = ""
    override val liveModeSwitchLabel: String = ""
    override val liveModeOnlineBadge: String = ""
    override val offlineFallbackBadge: String = ""
    override val offlineFallbackActive: String = ""
    override val switchOffFallbackBadge: String = ""
    override val hiddenChatStageTitle: String = ""
    override val hiddenChatStageSubtitle: String = ""
    override val cacheAndMemorySection: String = ""
    override val chatCacheCountLabel: String = ""
    override val memoryCountLabel: String = ""
    override val clearCacheButton: String = ""
    override val cacheClearedToast: String = ""
    override val cacheClearedVoice: String = ""
    override val speakerVerificationSection: String = ""
    override val onlyMyVoiceLabel: String = ""
    override val onlyMyVoiceDesc: String = ""
    override val enrollFirstPrompt: String = ""
    override val enrollVoiceButton: String = ""
    override val manageVoiceprintButton: String = ""
    override val voiceprintEnrolledBadge: String = ""
    override val voiceprintNotEnrolledBadge: String = ""
    override val similarityThresholdLabel: String = ""
    override val debugScoreLabel: String = ""
    override val debugScoreEmpty: String = ""
    override val enrollmentTitle: String = ""
    override val enrollmentPrivacyNote: String = ""
    override val enrollmentMissingModelTitle: String = ""
    override val enrollmentMissingModelDesc: String = ""
    override val enrollmentRecordPhrase: String = ""
    override val enrollmentStopPhrase: String = ""
    override val enrollmentReEnroll: String = ""
    override val enrollmentDeleteVoiceprint: String = ""
    override val enrollmentSavedBanner: String = ""
    override val enrollmentDeletedBanner: String = ""
    override val enrollmentProgressLabel: String = ""
    override val downloadModelButton: String = ""
    override val importModelButton: String = ""
    override val downloadingModelLabel: String = ""
    override val modelSavedInsideAppBadge: String = ""
    override val modelSavedToast: String = ""
    override val modelPersistentDesc: String = ""
    override val resourcesSectionTitle: String = ""
    override val resourcesSectionDesc: String = ""
    override val resourcesSummaryLabel: String = ""
    override val syncCatalogButton: String = ""
    override val syncingCatalogLabel: String = ""
    override val resourceInstalledBadge: String = ""
    override val resourceAvailableBadge: String = ""
    override val downloadPackButton: String = ""
    override val importPackButton: String = ""
    override val removePackButton: String = ""
    override val resourceProtectedNote: String = ""
    override val testMyVoiceButton: String = ""
    override val testingMyVoiceLabel: String = ""
    override val testVoiceResultMatched: String = ""
    override val testVoiceResultRejected: String = ""
    override val enrollmentTimeoutError: String = ""
    override val enrollmentModelErrorPrefix: String = ""
    override val enrollmentMicErrorPrefix: String = ""
    override val wakeWordLabel: String = ""
    override val wakeWordDesc: String = ""
    override val wakeStandbyBadge: String = ""
    override val wakeStandbyStatus: String = ""
    override val wakeTriggeredBanner: String = ""
    override val byeTriggeredBanner: String = ""
    override val byeGoodbyeVoice: String = ""
    override val recognitionStatusTitle: String = ""
    override val recognitionMatchedLabel: String = ""
    override val recognitionRejectedLabel: String = ""
    override val recognitionWaitingLabel: String = ""
    override val recognitionGateOffLabel: String = ""
    override val recognitionModelMissingLabel: String = ""
    override val recognitionSignalLabel: String = ""
    override val byeSessionStoppedMicReleased: String = ""
    override val voiceStartupTimeoutError: String = ""
    override val errorDismissHint: String = ""
    override val enrollmentStyleCuePrefix: String = ""
    override val enrollmentWaitingSpeech: String = ""
    override val enrollmentSpeechTimerLabel: String = ""
    override val enrollmentSilenceCountdownLabel: String = ""
    override val enrollmentSpeakAgainShort: String = ""
    override val enrollmentNoSpeechDetected: String = ""
    override val enrollmentStartingMicLabel: String = ""
    override val enrollmentSavedCountBanner: String = ""
    override val enrollmentReplaceNote: String = ""
    override val testVoiceResultDetailedMatched: String = ""
    override val testVoiceResultDetailedRejected: String = ""
    override val resourceManagerTitle: String = ""
    override val openResourceManagerButton: String = ""
    override val resourceFreeStorageLabel: String = ""
    override val resourceStatusNotDownloaded: String = ""
    override val resourceStatusDownloading: String = ""
    override val resourceStatusDownloaded: String = ""
    override val resourceStatusPartialResume: String = ""
    override val resourceResumeButton: String = ""
    override val resourcePauseButton: String = ""
    override val resourceDeleteButton: String = ""
    override val resourceEtaSeconds: String = ""
    override val resourceEtaMinutes: String = ""
    override val resourceChecksumVerifiedBadge: String = ""
    override val resourceChecksumMismatchError: String = ""
    override val resourceLowStorageError: String = ""
    override val resourceOfflineError: String = ""
    override val resourceDataWarningTitle: String = ""
    override val resourceDataWarningCellular: String = ""
    override val resourceDataWarningEthernet: String = ""
    override val resourceDataWarningWifi: String = ""
    override val resourceDataWarningContinue: String = ""
    override val missingResourceTitle: String = ""
    override val missingResourcePromptFormat: String = ""
    override val goToResourceManagerButton: String = ""
    override val heardPrefix: String = ""
    override val strangerRejectedWarning: String = ""
    override val voiceLockOnChip: String = ""
    override val voiceLockOffChip: String = ""
    override val onlyMyVoiceEnabledVoice: String = ""
    override val onlyMyVoiceDisabledVoice: String = ""
    override val voiceLockVerifyingPrompt: String = ""
    override val openOnlyMyVoiceSettingsHint: String = ""
    override val adaptationCountLabel: String = ""
    override val driftLockedWarning: String = ""
    override val resetLearnedVoiceprintButton: String = ""
    override val resetLearnedVoiceprintToast: String = ""
    override val phoneControlTitle: String = ""
    override val phoneControlNavSubtitle: String = ""
    override val phoneControlSecurityBanner: String = ""
    override val phoneToggleCallsTitle: String = ""
    override val phoneToggleCallsDesc: String = ""
    override val phoneToggleContactsTitle: String = ""
    override val phoneToggleContactsDesc: String = ""
    override val phoneToggleAlarmsTitle: String = ""
    override val phoneToggleAlarmsDesc: String = ""
    override val phoneToggleCalendarTitle: String = ""
    override val phoneToggleCalendarDesc: String = ""
    override val phoneToggleNavigationTitle: String = ""
    override val phoneToggleNavigationDesc: String = ""
    override val phoneToggleLockTitle: String = ""
    override val phoneToggleLockDesc: String = ""
    override val phoneToggleOpenAppsTitle: String = ""
    override val phoneToggleOpenAppsDesc: String = ""
    override val phoneAccessibilityActiveBadge: String = ""
    override val phoneAccessibilityInactiveBadge: String = ""
    override val phoneAccessibilitySetupButton: String = ""
    override val permRationaleTitle: String = ""
    override val permRationaleContinue: String = ""
    override val permRationaleCalls: String = ""
    override val permRationaleContacts: String = ""
    override val permRationaleCalendar: String = ""
    override val permRationaleAccessibility: String = ""
    override val phoneVoiceprintRequiredWarning: String = ""
    override val phoneStrangerBlockedWarning: String = ""
    override val phoneFeatureDisabledCalls: String = ""
    override val phoneFeatureDisabledAlarms: String = ""
    override val phoneFeatureDisabledCalendar: String = ""
    override val phoneFeatureDisabledNavigation: String = ""
    override val phoneFeatureDisabledLock: String = ""
    override val phoneFeatureDisabledOpenApps: String = ""
    override val phonePermissionMissingCalls: String = ""
    override val phonePermissionMissingAnswerCall: String = ""
    override val phonePermissionMissingContacts: String = ""
    override val phonePermissionMissingCalendar: String = ""
    override val phoneAccessibilityMissingLock: String = ""
    override val langSwitchEn: String = ""
    override val langSwitchBn: String = ""
    override val jarvisLogoDesc: String = ""
    override val quickModelsChip: String = ""
    override val updateActionShort: String = ""
    override val networkLabelPrefix: String = ""
    override val changelogTitle: String = ""
    override val changelogEnLabel: String = ""
    override val changelogBnLabel: String = ""
    override val featuresCurrentTitle: String = ""
    override val featuresCurrentSubtitle: String = ""
    override val featureCurrent1: String = ""
    override val featureCurrent2: String = ""
    override val featureCurrent3: String = ""
    override val featureCurrent4: String = ""
    override val featureCurrent5: String = ""
    override val featureCurrent6: String = ""
    override val featureCurrent7: String = ""
    override val featureCurrent8: String = ""
    override val featureCurrent9: String = ""
    override val featureCurrent10: String = ""
    override val featuresPlannedTitle: String = ""
    override val featuresPlannedBadge: String = ""
    override val featurePlanned1: String = ""
    override val featurePlanned2: String = ""
    override val featurePlanned3: String = ""
    override val featurePlanned4: String = ""
}

object AppStrings {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cachedEnglish: JarvisStrings? = null

    @Volatile
    private var cachedBengali: JarvisStrings? = null

    fun init(context: Context) {
        val applicationContext = context.applicationContext ?: context
        if (appContext !== applicationContext) {
            appContext = applicationContext
            cachedEnglish = ResourceJarvisStrings(applicationContext, "en")
            cachedBengali = ResourceJarvisStrings(applicationContext, "bn")
        }
    }

    fun forLanguage(language: AppLanguage): JarvisStrings {
        val ctx = appContext ?: return EmptyJarvisStrings
        return when (language) {
            AppLanguage.ENGLISH -> cachedEnglish ?: ResourceJarvisStrings(ctx, "en").also { cachedEnglish = it }
            AppLanguage.BENGALI -> cachedBengali ?: ResourceJarvisStrings(ctx, "bn").also { cachedBengali = it }
        }
    }

    fun get(language: AppLanguage, @androidx.annotation.StringRes resId: Int, vararg args: Any): String {
        val ctx = appContext ?: return ""
        val localized = localizedContext(ctx, language.code)
        return try {
            if (args.isEmpty()) localized.getString(resId) else localized.getString(resId, *args)
        } catch (_: Exception) {
            try {
                if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
            } catch (_: Exception) {
                ""
            }
        }
    }

    private fun localizedContext(base: Context, langCode: String): Context {
        val locale = Locale(langCode)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
