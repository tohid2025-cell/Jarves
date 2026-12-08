package com.example.i18n

import com.example.model.AppLanguage

interface JarvisStrings {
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
}

private object EnglishJarvisStrings : JarvisStrings {
    override val appTitle = "Jarvis"
    override val navTalk = "Talk"
    override val navMemory = "Memory"
    override val navGuide = "Guide"
    override val navSettings = "Settings"
    override val tapToSpeak = "Tap microphone to speak"
    override val tapToStop = "Listening... tap to stop"
    override val tapToEndLive = "Jarvis Live active — tap to end"
    override val listening = "Listening..."
    override val connectingLive = "Connecting Jarvis Live..."
    override val liveSessionActive = "Jarvis Live connected"
    override val thinking = "Thinking..."
    override val speaking = "Speaking..."
    override val stopSpeaking = "Stop Voice"
    override val typeMessageHint = "Or type a message / \"remember that...\""
    override val send = "Send"
    override val noKeyTitle = "API key needed for this provider"
    override val noKeySubtitle = "Paste your API key on-device in Settings to talk with Jarvis."
    override val openSettings = "Open Settings"
    override val viewGuide = "3-Step Guide"
    override val memorySavedToast = "Saved to device memory"
    override val pinToMemory = "Save to memory"
    override val starterTitle = "Ask Jarvis anything by voice or text"
    override val starterPrompt1 = "Remember that my favorite coffee is iced oat latte"
    override val starterPrompt2 = "What notes do you remember about me?"
    override val starterPrompt3 = "Summarize today's priorities in 3 bullet points"
    override val memoryPageTitle = "Memory & History"
    override val savedNotesTab = "Saved Notes"
    override val chatHistoryTab = "Chat History"
    override val searchNotesHint = "Search saved notes..."
    override val addNote = "Add Note"
    override val editNote = "Edit Note"
    override val notePlaceholder = "Write something Jarvis should always remember..."
    override val save = "Save"
    override val cancel = "Cancel"
    override val delete = "Delete"
    override val clearHistory = "Clear Chat"
    override val emptyNotesTitle = "No memory notes yet"
    override val emptyNotesSubtitle = "Say \"Remember that...\" or tap + to save personal facts on your device."
    override val emptyHistoryTitle = "No conversations yet"
    override val emptyHistorySubtitle = "Tap the big microphone on the Talk screen to begin."
    override val contextCarryoverBanner = "Saved notes & recent chat are sent automatically whenever you switch providers."
    override val guideTitle = "Quick Start Examples"
    override val guideSubtitle = "3 simple steps to set up your API key, talk by voice, and keep shared memory."
    override val step1Title = "1. Pick Provider & Paste API Key"
    override val step1Desc = "Open Settings, tap Gemini, Claude, OpenAI, or Custom, and paste your key. Each provider stores its own encrypted key strictly on your phone."
    override val step2Title = "2. Tap the Big Mic to Talk"
    override val step2Desc = "Press the glowing cyan microphone button and speak in English or Bengali. Gemini uses Live Voice when enabled, or instant speech recognition and voice output."
    override val step3Title = "3. Save Memories Across Providers"
    override val step3Desc = "Say \"Remember that...\" to store notes locally. Jarvis reads every note before replying and passes your context when you switch AI providers."
    override val settingsTitle = "Settings"
    override val languageSection = "Language (ভাষা)"
    override val providerSection = "Active AI Provider"
    override val apiKeySection = "Provider API Key"
    override val apiKeySavedBadge = "Key Saved"
    override val apiKeyMissingBadge = "No Key"
    override val pasteKey = "Paste"
    override val saveKey = "Save Key"
    override val clearKey = "Remove"
    override val deviceOnlySecurityNote = "Encrypted on this device with Android Keystore. Never included in app code or backed up to cloud."
    override val modelSection = "Model Selection"
    override val modelInputLabel = "Model ID"
    override val getOfficialApiKey = "Get %s API Key"
    override val getOfficialApiKeyHint = "Opens the official API key page in your browser (goes straight to keys if signed in)."
    override val customBaseUrlLabel = "Custom Base URL"
    override val voiceOptionsSection = "Voice & Live Audio"
    override val geminiLiveLabel = "Auto Live Voice (LiveVoiceController)"
    override val geminiLiveDesc = "Uses LiveVoiceController (direct AudioRecord & AudioTrack via Gemini Live, no STT/TTS) when internet is available, and falls back to VoiceController offline."
    override val autoSpeakLabel = "Speak replies aloud"
    override val autoSpeakDesc = "Automatically read Jarvis responses using device speech output."
    override val activeBadge = "Active"
    override val keySavedToast = "API key saved securely on device"
    override val keyRemovedToast = "API key removed from device"
    override val micPermissionNeeded = "Microphone permission is required for voice input."
    override val appUpdatesSection = "App Updates"
    override val currentVersionLabel = "Installed: v%s (Build %d)"
    override val githubRepoInputLabel = "GitHub Repo (owner/repo or URL)"
    override val githubRepoHint = "Tap once to check for updates. New APKs open via Android's secure browser download flow."
    override val checkForUpdate = "Check Update"
    override val checkingUpdates = "Checking..."
    override val updateAvailableTitle = "New update ready: v%s"
    override val downloadUpdateApk = "Open APK Download"
    override val upToDateTitle = "You are on the latest version (v%s)"
    override val githubTokenLabel = "GitHub Token"
    override val githubTokenHint = "Token saved"
    override val githubTokenSavedBadge = "Token Saved"
    override val diagnosticsSection = "Connection & Voice Diagnostics"
    override val runDiagnosticsButton = "Test Connection & Voice"
    override val runningDiagnostics = "Testing..."
    override val noDiagnosticsYet = "Tap Test Connection to verify internet, Gemini API, and update access."
    override val voiceStyleLabel = "Jarvis Voice"
    override val voiceStyleDesc = "Changes Gemini Live voice and adjusts device speech tone."
    override val chooseVoiceTitle = "Choose Jarvis Voice"
    override val liveCameraLabel = "Camera"
    override val liveScreenLabel = "Screen"
    override val liveScreenActiveBanner = "Screen sharing live — Jarvis can see & read your screen"
    override val stopSharing = "Stop"
    override val cameraPermissionNeeded = "Camera permission is required for live vision."
    override val quickBookmarkTitle = "Bookmark to Memory"
    override val quickBookmarkHint = "Save a fact, note, or anything you want Jarvis to always remember..."
    override val bookmarkLastReply = "Bookmark last message"
    override val attachPhotoDesc = "Attach screenshot or photo"
    override val photoAttachedBadge = "Image attached"
    override val top50SectionTitle = "Top 50 AI Models & Websites"
    override val browseTop50Button = "Browse Top 50 Models (15 Websites)"
    override val top50SearchHint = "Search 50 models or website (e.g. Groq, DeepSeek, GPT)..."
    override val websiteLabel = "Website"
    override val openKeyPageShort = "Get Key"
    override val selectedBadge = "Selected"
    override val previewVoiceButton = "Test Speaker & Preview Voice"
    override val liveModeSwitchLabel = "Live Voice"
    override val liveModeOnlineBadge = "Online • Live Audio"
    override val offlineFallbackBadge = "Offline • Fallback"
    override val offlineFallbackActive = "No internet — using VoiceController offline fallback"
    override val switchOffFallbackBadge = "Standard Voice"
    override val hiddenChatStageTitle = "Private Voice Mode"
    override val hiddenChatStageSubtitle = "Conversations stay off-screen and are saved only in Chat Cache until cleared."
    override val cacheAndMemorySection = "Chat Cache & Memory"
    override val chatCacheCountLabel = "Chat cache messages: %d"
    override val memoryCountLabel = "Saved memory notes: %d (never deleted by Clear Cache)"
    override val clearCacheButton = "Clear Cache"
    override val cacheClearedToast = "Chat cache cleared. Saved memories kept."
    override val cacheClearedVoice = "Chat cache cleared. Your saved memories are untouched."
    override val speakerVerificationSection = "Only My Voice (On-Device)"
    override val onlyMyVoiceLabel = "Only respond to my voice"
    override val onlyMyVoiceDesc = "Verifies your voiceprint on-device before forwarding speech to the AI. Ignores other voices silently."
    override val enrollFirstPrompt = "Enroll your voiceprint first before enabling Only Respond to My Voice."
    override val enrollVoiceButton = "Enroll My Voice (15–20s)"
    override val manageVoiceprintButton = "Manage / Re-enroll Voiceprint"
    override val voiceprintEnrolledBadge = "Voiceprint enrolled (%d phrases)"
    override val voiceprintNotEnrolledBadge = "No voiceprint enrolled"
    override val similarityThresholdLabel = "Similarity threshold"
    override val debugScoreLabel = "Debug • Last similarity score: %.2f (%s)"
    override val debugScoreEmpty = "Debug • Last similarity score: -- (speak to test)"
    override val enrollmentTitle = "Voice Enrollment"
    override val enrollmentPrivacyNote = "100% on-device. No audio leaves your phone during enrollment or verification."
    override val enrollmentMissingModelTitle = "Download Voice Model Once (~24 MB)"
    override val enrollmentMissingModelDesc = "To keep the app APK small for GitHub, download the on-device ECAPA-TDNN voice model directly inside Jarvis (or import a .onnx file from phone storage). Once downloaded, it stays permanently in app storage and is never deleted by Clear Cache."
    override val enrollmentRecordPhrase = "Hold or Tap to Speak Phrase"
    override val enrollmentStopPhrase = "Stop & Save Phrase"
    override val enrollmentReEnroll = "Re-enroll"
    override val enrollmentDeleteVoiceprint = "Delete Voiceprint"
    override val enrollmentSavedBanner = "Voiceprint saved locally!"
    override val enrollmentDeletedBanner = "Voiceprint deleted."
    override val enrollmentProgressLabel = "Phrase %d of %d"
    override val downloadModelButton = "Download Voice Model Inside App"
    override val importModelButton = "Import .onnx File"
    override val downloadingModelLabel = "Downloading voice model..."
    override val modelSavedInsideAppBadge = "Saved in app (%s • %.1f MB) — never deleted by Clear Cache"
    override val modelSavedToast = "Voice model saved permanently inside app"
    override val modelPersistentDesc = "Stored permanently inside Jarvis internal storage. Safe across Clear Cache and app updates."
    override val resourcesSectionTitle = "App Resources & Expansion Packs"
    override val resourcesSectionDesc = "Base APK stays light (<25 MB) for GitHub. Download extra AI models & feature packs inside Jarvis anytime."
    override val resourcesSummaryLabel = "Installed: %d packs (%.1f MB) • Protected from Clear Cache"
    override val syncCatalogButton = "Sync Catalog from GitHub"
    override val syncingCatalogLabel = "Syncing catalog..."
    override val resourceInstalledBadge = "Installed (%.2f MB)"
    override val resourceAvailableBadge = "Cloud Add-on (~%.1f MB)"
    override val downloadPackButton = "Download"
    override val importPackButton = "Import File"
    override val removePackButton = "Remove"
    override val resourceProtectedNote = "Saved in persistent app storage (filesDir). Never erased by Clear Cache and kept across updates."
    override val testMyVoiceButton = "Test My Voice Now (3s)"
    override val testingMyVoiceLabel = "Listening (3s)..."
    override val testVoiceResultMatched = "Matched! Score %.2f (threshold %.2f)"
    override val testVoiceResultRejected = "Score %.2f — below threshold %.2f (try speaking louder or lower slider)"
    override val enrollmentTimeoutError = "Timed out after 10 seconds while recording or loading the voice model. Please check the model and try again."
    override val enrollmentModelErrorPrefix = "Model load/inference error: %s"
    override val enrollmentMicErrorPrefix = "Recording error: %s"
    override val wakeWordLabel = "Hands-Free Wake (\"Hey Jarvis\")"
    override val wakeWordDesc = "Always keeps mic listening softly: say \"Hey Jarvis\" to start talking, and \"Bye Jarvis\" to end."
    override val wakeStandbyBadge = "Standby • Waiting for \"Hey Jarvis\""
    override val wakeStandbyStatus = "Waiting for \"Hey Jarvis\"..."
    override val wakeTriggeredBanner = "Heard \"Hey Jarvis\" — starting conversation"
    override val byeTriggeredBanner = "Heard \"Bye Jarvis\" — conversation ended"
    override val byeGoodbyeVoice = "Goodbye! Say Hey Jarvis whenever you need me."
    override val recognitionStatusTitle = "Voice Recognition Monitor"
    override val recognitionMatchedLabel = "Recognized your voice (%.2f ≥ %.2f)"
    override val recognitionRejectedLabel = "Not recognized (%.2f < %.2f)"
    override val recognitionWaitingLabel = "Waiting for voice check (threshold %.2f)"
    override val recognitionGateOffLabel = "Voice Gate OFF — accepting all voices"
    override val recognitionModelMissingLabel = "Only My Voice ON — voice model missing"
    override val recognitionSignalLabel = "Mic Signal"
    override val byeSessionStoppedMicReleased = "Session stopped & mic released. Say \"Hey Jarvis\" anytime to start."
    override val voiceStartupTimeoutError = "Timed out after 10s starting microphone/voice session. Check mic access or close conflicting audio apps."
    override val errorDismissHint = "Tap to dismiss"
    override val enrollmentStyleCuePrefix = "Speaking style: %s"
    override val enrollmentWaitingSpeech = "Mic ready — start speaking (countdown starts when you speak)"
    override val enrollmentSpeechTimerLabel = "Clear speech: %.1fs / 3.0s min (max 10s • %ds)"
    override val enrollmentSilenceCountdownLabel = "Auto-stopping after silence..."
    override val enrollmentSpeakAgainShort = "Please say it again — only %.1fs of clear speech detected (need at least 3.0s)."
    override val enrollmentNoSpeechDetected = "No clear voice heard within 15s — tap mic and speak again."
    override val enrollmentStartingMicLabel = "Opening microphone..."
    override val enrollmentSavedCountBanner = "New voiceprint saved (%d phrases) in permanent storage!"
    override val enrollmentReplaceNote = "10 phrases replace your previous voiceprint completely (never deleted by Clear Cache)."
    override val testVoiceResultDetailedMatched = "Matched! Score: %.2f • Threshold: %.2f (+%.2f margin)"
    override val testVoiceResultDetailedRejected = "Not matched — Score: %.2f • Threshold: %.2f (%.2f below limit)"
    override val resourceManagerTitle = "Resource Manager"
    override val openResourceManagerButton = "Open Resource Manager"
    override val resourceFreeStorageLabel = "Free phone storage: %.2f GB (%.0f MB)"
    override val resourceStatusNotDownloaded = "Not downloaded"
    override val resourceStatusDownloading = "Downloading"
    override val resourceStatusDownloaded = "Downloaded"
    override val resourceStatusPartialResume = "Paused / Incomplete (%.1f / %.1f MB)"
    override val resourceResumeButton = "Resume"
    override val resourcePauseButton = "Pause"
    override val resourceDeleteButton = "Delete"
    override val resourceEtaSeconds = "%ds left"
    override val resourceEtaMinutes = "%dm %ds left"
    override val resourceChecksumVerifiedBadge = "SHA-256 verified"
    override val resourceChecksumMismatchError = "Checksum verification failed (file corrupted or altered) — broken file deleted. Please retry."
    override val resourceLowStorageError = "Not enough free storage on phone (need %.1f MB, free %.1f MB). Free some space and try again."
    override val resourceOfflineError = "No internet connection. Turn on Wi-Fi, Mobile Data, or USB Ethernet to download."
    override val resourceDataWarningTitle = "Download Confirmation"
    override val resourceDataWarningCellular = "You are on Mobile Data. Downloading \"%s\" will use ~%.1f MB of cellular data (Free space: %.0f MB)."
    override val resourceDataWarningEthernet = "Connected via USB Ethernet (LAN). Downloading \"%s\" (~%.1f MB) will use network bandwidth (data charges apply if metered). Free space: %.0f MB."
    override val resourceDataWarningWifi = "Ready to download \"%s\" (~%.1f MB) over Wi-Fi (Free space: %.0f MB)."
    override val resourceDataWarningContinue = "Start Download"
    override val missingResourceTitle = "Required Resource Missing"
    override val missingResourcePromptFormat = "This feature requires \"%s\". Please download it first."
    override val goToResourceManagerButton = "Go to Resource Manager"
    override val heardPrefix = "Heard: %s"
    override val strangerRejectedWarning = "Not your voice — no reply will be given"
    override val voiceLockOnChip = "Only My Voice: ON"
    override val voiceLockOffChip = "Only My Voice: OFF"
    override val onlyMyVoiceEnabledVoice = "Okay, from now on I will only respond to your voice."
    override val onlyMyVoiceDisabledVoice = "Okay, I will now respond to everyone's voice."
    override val voiceLockVerifyingPrompt = "Say that once more for voiceprint verification..."
    override val openOnlyMyVoiceSettingsHint = "Tap card for Only My Voice settings"
    override val adaptationCountLabel = "Adaptive voice updates: %d (original baseline protected)"
    override val driftLockedWarning = "Drift protection locked adaptive updates to preserve your original voiceprint."
    override val resetLearnedVoiceprintButton = "Reset Learned Print to Original"
    override val resetLearnedVoiceprintToast = "Learned voice updates cleared — original voiceprint restored."
    override val phoneControlTitle = "Phone Control"
    override val phoneControlNavSubtitle = "Voice-verified Calls, Timers/Alarms, Calendar, Maps, Lock Screen & Apps"
    override val phoneControlSecurityBanner = "All phone commands verify your voiceprint first. Calls & Screen Lock enforce a higher similarity threshold. Unlock always stays system PIN/biometric."
    override val phoneToggleCallsTitle = "Calls & Incoming Call Control"
    override val phoneToggleCallsDesc = "Dial contacts, answer or end calls, and switch speakerphone by voice."
    override val phoneToggleContactsTitle = "Contacts Access"
    override val phoneToggleContactsDesc = "Read your contacts list to match spoken names before placing a call."
    override val phoneToggleAlarmsTitle = "Timers & Alarms"
    override val phoneToggleAlarmsDesc = "Start timers, set alarms, or dismiss ringing alarms via Android Clock."
    override val phoneToggleCalendarTitle = "Calendar Events"
    override val phoneToggleCalendarDesc = "Read today's schedule aloud or save new meetings to your calendar."
    override val phoneToggleNavigationTitle = "Google Maps Navigation"
    override val phoneToggleNavigationDesc = "Start turn-by-turn directions directly in Google Maps."
    override val phoneToggleLockTitle = "Screen Lock (Accessibility)"
    override val phoneToggleLockDesc = "Lock phone screen on command (unlock stays protected by PIN/biometric)."
    override val phoneToggleOpenAppsTitle = "Open Installed Apps"
    override val phoneToggleOpenAppsDesc = "Launch YouTube, WhatsApp, or any installed app while keeping wake standby."
    override val phoneAccessibilityActiveBadge = "Accessibility Lock Active"
    override val phoneAccessibilityInactiveBadge = "Accessibility Off"
    override val phoneAccessibilitySetupButton = "Enable in Accessibility Settings"
    override val permRationaleTitle = "Permission Needed"
    override val permRationaleContinue = "Continue"
    override val permRationaleCalls = "Jarvis needs Phone & Answer-Call permissions only when placing, answering, or ending calls on your spoken command."
    override val permRationaleContacts = "Jarvis needs Contacts permission only to look up the person you ask to call."
    override val permRationaleCalendar = "Jarvis needs Calendar permissions to read today's events aloud and add events you request."
    override val permRationaleAccessibility = "To lock your screen without breaking fingerprint/PIN security, turn on \"Jarvis Screen Lock\" inside Android Accessibility Settings."
    override val phoneVoiceprintRequiredWarning = "Voiceprint required for Phone Control. Please enroll your voiceprint in Settings first."
    override val phoneStrangerBlockedWarning = "Voice did not match your voiceprint — phone command blocked for security."
    override val phoneFeatureDisabledCalls = "Call control is turned off in Phone Control settings."
    override val phoneFeatureDisabledAlarms = "Timers & Alarms are turned off in Phone Control settings."
    override val phoneFeatureDisabledCalendar = "Calendar control is turned off in Phone Control settings."
    override val phoneFeatureDisabledNavigation = "Navigation control is turned off in Phone Control settings."
    override val phoneFeatureDisabledLock = "Screen Lock is turned off in Phone Control settings."
    override val phoneFeatureDisabledOpenApps = "Open Apps is turned off in Phone Control settings."
    override val phonePermissionMissingCalls = "Phone call permission is missing. Turn on Calls in Phone Control settings."
    override val phonePermissionMissingAnswerCall = "Answer-call / phone-state permission is missing."
    override val phonePermissionMissingContacts = "Contacts permission is missing. Turn on Contacts in Phone Control settings."
    override val phonePermissionMissingCalendar = "Calendar permission is missing. Turn on Calendar in Phone Control settings."
    override val phoneAccessibilityMissingLock = "Please enable Jarvis Screen Lock in Android Accessibility Settings first."
}

private object BengaliJarvisStrings : JarvisStrings {
    override val appTitle = "জারভিস"
    override val navTalk = "কথা"
    override val navMemory = "মেমোরি"
    override val navGuide = "গাইড"
    override val navSettings = "সেটিংস"
    override val tapToSpeak = "কথা বলতে মাইক্রোফোনে ট্যাপ করুন"
    override val tapToStop = "শুনছি... থামাতে ট্যাপ করুন"
    override val tapToEndLive = "জারভিস লাইভ চালু — শেষ করতে ট্যাপ করুন"
    override val listening = "শুনছি..."
    override val connectingLive = "জারভিস লাইভ সংযুক্ত হচ্ছে..."
    override val liveSessionActive = "জারভিস লাইভ সংযুক্ত"
    override val thinking = "ভাবছি..."
    override val speaking = "বলছি..."
    override val stopSpeaking = "ভয়েস থামান"
    override val typeMessageHint = "অথবা লিখুন / \"মনে রাখো...\""
    override val send = "পাঠান"
    override val noKeyTitle = "এই প্রোভাইডারের API কী প্রয়োজন"
    override val noKeySubtitle = "জারভিসের সাথে কথা বলতে সেটিংসে গিয়ে আপনার API কী পেস্ট করুন।"
    override val openSettings = "সেটিংস খুলুন"
    override val viewGuide = "৩-ধাপের গাইড"
    override val memorySavedToast = "ডিভাইস মেমোরিতে সেভ হয়েছে"
    override val pinToMemory = "মেমোরিতে রাখুন"
    override val starterTitle = "ভয়েস বা টেক্সটে জারভিসকে কিছু জিজ্ঞাসা করুন"
    override val starterPrompt1 = "মনে রাখো আমার মিটিং কাল সকাল ১০টায়"
    override val starterPrompt2 = "আমার সম্পর্কে কী কী নোট সেভ করা আছে?"
    override val starterPrompt3 = "আজকের কাজের ৩টি প্রধান পরিকল্পনা বলো"
    override val memoryPageTitle = "মেমোরি ও চ্যাট ইতিহাস"
    override val savedNotesTab = "সেভ করা নোট"
    override val chatHistoryTab = "চ্যাট ইতিহাস"
    override val searchNotesHint = "নোট খুঁজুন..."
    override val addNote = "নোট যোগ করুন"
    override val editNote = "নোট এডিট করুন"
    override val notePlaceholder = "জারভিস যা মনে রাখবে তা লিখুন..."
    override val save = "সেভ"
    override val cancel = "বাতিল"
    override val delete = "মুছুন"
    override val clearHistory = "ইতিহাস মুছুন"
    override val emptyNotesTitle = "এখনও কোনো মেমোরি নোট নেই"
    override val emptyNotesSubtitle = "\"মনে রাখো...\" বলুন অথবা + চেপে নিজের ডিভাইসে নোট সেভ করুন।"
    override val emptyHistoryTitle = "এখনও কোনো কথোপকথন নেই"
    override val emptyHistorySubtitle = "শুরু করতে কথা স্ক্রিনের বড় মাইক্রোফোন বাটনে ট্যাপ করুন।"
    override val contextCarryoverBanner = "AI প্রোভাইডার পরিবর্তন করলেও আপনার সেভ করা নোট ও সাম্প্রতিক কথা নতুন প্রোভাইডারে পাঠানো হয়।"
    override val guideTitle = "সহজ ব্যবহার গাইড"
    override val guideSubtitle = "API কী সেট করা, ভয়েসে কথা বলা এবং মেমোরি ব্যবহারের ৩টি উদাহরণ।"
    override val step1Title = "১. প্রোভাইডার বেছে API কী পেস্ট করুন"
    override val step1Desc = "সেটিংসে গিয়ে Gemini, Claude, OpenAI বা Custom নির্বাচন করুন এবং আপনার API কী পেস্ট করুন। প্রতিটি কী শুধু আপনার ফোনেই এনক্রিপ্ট করে রাখা হয়।"
    override val step2Title = "২. বড় মাইক্রোফোনে ট্যাপ করে কথা বলুন"
    override val step2Desc = "উজ্জ্বল মাইক্রোফোন বাটনে চাপ দিয়ে বাংলা বা ইংরেজিতে বলুন। জেমিনি থাকলে Live API অথবা স্পিচ রিকগনিশন ও ভয়েস আউটপুট কাজ করবে।"
    override val step3Title = "৩. মেমোরি ও প্রোভাইডার পরিবর্তন"
    override val step3Desc = "\"মনে রাখো...\" বললেই নোট সেভ হবে। প্রতিটি উত্তরের আগে জারভিস নোট দেখে এবং অন্য প্রোভাইডারে গেলেও আগের কথার ধারাবাহিকতা বজায় রাখে।"
    override val settingsTitle = "সেটিংস"
    override val languageSection = "ভাষা (Language)"
    override val providerSection = "সক্রিয় AI প্রোভাইডার"
    override val apiKeySection = "প্রোভাইডার API কী"
    override val apiKeySavedBadge = "কী সেভ আছে"
    override val apiKeyMissingBadge = "কী নেই"
    override val pasteKey = "পেস্ট"
    override val saveKey = "কী সেভ করুন"
    override val clearKey = "মুছুন"
    override val deviceOnlySecurityNote = "Android Keystore দিয়ে শুধু এই ডিভাইসে এনক্রিপ্ট করা থাকে। কোডে বা ক্লাউডে পাঠানো হয় না।"
    override val modelSection = "মডেল নির্বাচন"
    override val modelInputLabel = "মডেল নাম"
    override val getOfficialApiKey = "%s API কী নিন"
    override val getOfficialApiKeyHint = "ব্রাউজারে অফিসিয়াল API কী পেজ খুলবে (লগইন করা থাকলে সরাসরি কী পেজে নিয়ে যাবে)।"
    override val customBaseUrlLabel = "কাস্টম Base URL"
    override val voiceOptionsSection = "ভয়েস ও লাইভ অডিও"
    override val geminiLiveLabel = "অটো লাইভ ভয়েস (LiveVoiceController)"
    override val geminiLiveDesc = "ইন্টারনেট থাকলে সরাসরি LiveVoiceController (AudioRecord ও AudioTrack, কোনো STT/TTS ধাপ ছাড়া) ব্যবহার করবে, আর ইন্টারনেট না থাকলে VoiceController চলবে।"
    override val autoSpeakLabel = "উত্তর মুখে বলুন (TTS)"
    override val autoSpeakDesc = "জারভিসের উত্তর স্বয়ংক্রিয়ভাবে ফোনের ভয়েসে শোনাবে।"
    override val activeBadge = "সক্রিয়"
    override val keySavedToast = "API কী ডিভাইসে নিরাপদে সেভ হয়েছে"
    override val keyRemovedToast = "API কী ডিভাইস থেকে মুছে ফেলা হয়েছে"
    override val micPermissionNeeded = "ভয়েস ইনপুটের জন্য মাইক্রোফোন অনুমতি প্রয়োজন।"
    override val appUpdatesSection = "অ্যাপ আপডেট"
    override val currentVersionLabel = "ইনস্টলড: v%s (Build %d)"
    override val githubRepoInputLabel = "GitHub রিপো"
    override val githubRepoHint = "চেক আপডেটে ট্যাপ করলে নতুন ভার্সন দেখাবে এবং নিরাপদ ব্রাউজার ডাউনলোড লিংক খুলবে (অ্যান্ড্রয়েড নিরাপত্তার কারণে অ্যাপের ভেতর থেকে অটো-ইনস্টল নিষিদ্ধ)।"
    override val checkForUpdate = "চেক আপডেট"
    override val checkingUpdates = "আপডেট চেক হচ্ছে..."
    override val updateAvailableTitle = "নতুন আপডেট পাওয়া গেছে: v%s"
    override val downloadUpdateApk = "আপডেট লিংক খুলুন"
    override val upToDateTitle = "আপনার অ্যাপটি সর্বশেষ ভার্সনে আছে (v%s)"
    override val githubTokenLabel = "GitHub টোকেন"
    override val githubTokenHint = "টোকেন সেভ আছে"
    override val githubTokenSavedBadge = "টোকেন সেভ আছে"
    override val diagnosticsSection = "নেটওয়ার্ক ও ভয়েস ডায়াগনস্টিক"
    override val runDiagnosticsButton = "কানেকশন ও ভয়েস টেস্ট করুন"
    override val runningDiagnostics = "টেস্ট হচ্ছে..."
    override val noDiagnosticsYet = "কেন কাজ করছে না দেখতে টেস্ট বাটনে চাপ দিন — এখানে লাইভ কারণ দেখাবে।"
    override val voiceStyleLabel = "জারভিসের ভয়েস"
    override val voiceStyleDesc = "Gemini Live ভয়েস পরিবর্তন করে এবং ডিভাইস TTS সুর সেট করে।"
    override val chooseVoiceTitle = "জারভিসের ভয়েস বেছে নিন"
    override val liveCameraLabel = "ক্যামেরা"
    override val liveScreenLabel = "স্ক্রিন"
    override val liveScreenActiveBanner = "স্ক্রিন শেয়ার চালু — জারভিস আপনার স্ক্রিন দেখে কথা বলতে পারছে"
    override val stopSharing = "বন্ধ"
    override val cameraPermissionNeeded = "লাইভ ভিডিওর জন্য ক্যামেরার অনুমতি প্রয়োজন।"
    override val quickBookmarkTitle = "মেমোরিতে বুকমার্ক করুন"
    override val quickBookmarkHint = "যা মনে রাখতে চান তা লিখুন বা পেস্ট করুন..."
    override val bookmarkLastReply = "শেষ কথাটি বুকমার্ক করুন"
    override val attachPhotoDesc = "স্ক্রিনশট বা ছবি যুক্ত করুন"
    override val photoAttachedBadge = "ছবি যুক্ত হয়েছে"
    override val top50SectionTitle = "টপ ৫০টি AI মডেল ও ওয়েবসাইট"
    override val browseTop50Button = "টপ ৫০ মডেল ও ওয়েবসাইট দেখুন"
    override val top50SearchHint = "মডেল বা ওয়েবসাইট খুঁজুন (Groq, DeepSeek, Gemini)..."
    override val websiteLabel = "ওয়েবসাইট"
    override val openKeyPageShort = "কী নিন"
    override val selectedBadge = "নির্বাচিত"
    override val previewVoiceButton = "ভয়েস ও স্পিকার টেস্ট করুন"
    override val liveModeSwitchLabel = "লাইভ ভয়েস"
    override val liveModeOnlineBadge = "অনলাইন • লাইভ অডিও"
    override val offlineFallbackBadge = "অফলাইন • ফলব্যাক"
    override val offlineFallbackActive = "ইন্টারনেট নেই — VoiceController অফলাইন মোড চলছে"
    override val switchOffFallbackBadge = "সাধারণ ভয়েস"
    override val hiddenChatStageTitle = "প্রাইভেট ভয়েস মোড"
    override val hiddenChatStageSubtitle = "কথোপকথন স্ক্রিনে দেখানো হয় না; শুধু ব্যাকগ্রাউন্ড চ্যাট ক্যাশে থাকে।"
    override val cacheAndMemorySection = "চ্যাট ক্যাশ ও মেমোরি"
    override val chatCacheCountLabel = "চ্যাট ক্যাশ মেসেজ: %d টি"
    override val memoryCountLabel = "সেভ করা মেমোরি নোট: %d টি (ক্যাশ ক্লিনে নিরাপদ থাকবে)"
    override val clearCacheButton = "ক্যাশ ক্লিন করুন (Clear Cache)"
    override val cacheClearedToast = "চ্যাট ক্যাশ পরিষ্কার হয়েছে। মেমোরি নোট সুরক্ষিত আছে।"
    override val cacheClearedVoice = "চ্যাট ক্যাশ পরিষ্কার করা হয়েছে। আপনার মেমোরি নোট অক্ষত আছে।"
    override val speakerVerificationSection = "শুধুমাত্র আমার ভয়েস (অন-ডিভাইস)"
    override val onlyMyVoiceLabel = "শুধু আমার ভয়েসে সাড়া দাও"
    override val onlyMyVoiceDesc = "কথা AI-তে পাঠানোর আগে ফোনের ভেতরেই আপনার ভয়েস যাচাই করে। অন্যের ভয়েস নীরবে উপেক্ষা করে।"
    override val enrollFirstPrompt = "এটি চালু করার আগে অনুগ্রহ করে আপনার ভয়েস এনরোল করুন।"
    override val enrollVoiceButton = "ভয়েস এনরোল করুন (১৫–২০ সেকেন্ড)"
    override val manageVoiceprintButton = "ভয়েসপ্রিন্ট পরিবর্তন / পুনরায় এনরোল"
    override val voiceprintEnrolledBadge = "ভয়েসপ্রিন্ট সেভ আছে (%d টি বাক্য)"
    override val voiceprintNotEnrolledBadge = "কোনো ভয়েসপ্রিন্ট সেভ নেই"
    override val similarityThresholdLabel = "সাদৃশ্য থ্রেশহোল্ড (Threshold)"
    override val debugScoreLabel = "ডিবাগ • সর্বশেষ স্কোর: %.2f (%s)"
    override val debugScoreEmpty = "ডিবাগ • সর্বশেষ স্কোর: -- (পরীক্ষা করতে কথা বলুন)"
    override val enrollmentTitle = "ভয়েস এনরোলমেন্ট"
    override val enrollmentPrivacyNote = "সম্পূর্ণ ফোনের ভেতরেই হয়। কোনো অডিও বাইরে পাঠানো হয় না।"
    override val enrollmentMissingModelTitle = "অ্যাপের ভেতর থেকে ভয়েস মডেল ডাউনলোড করুন (~২৪ MB)"
    override val enrollmentMissingModelDesc = "GitHub-এর জন্য অ্যাপের সাইজ ছোট রাখতে ভয়েস মডেলটি APK-এর বাইরে রাখা হয়েছে। নিচের বাটনে চাপ দিয়ে এক ক্লিকে অ্যাপের ভেতর থেকে ডাউনলোড করুন (অথবা ফোন থেকে .onnx ফাইল দিন)। একবার ডাউনলোড হলে এটি অ্যাপেই স্থায়ীভাবে থাকবে এবং Clear Cache দিলেও মুছবে না।"
    override val enrollmentRecordPhrase = "বাক্য বলতে ট্যাপ করুন"
    override val enrollmentStopPhrase = "থামান ও সেভ করুন"
    override val enrollmentReEnroll = "পুনরায় এনরোল"
    override val enrollmentDeleteVoiceprint = "ভয়েসপ্রিন্ট মুছুন"
    override val enrollmentSavedBanner = "ভয়েসপ্রিন্ট সফলভাবে সেভ হয়েছে!"
    override val enrollmentDeletedBanner = "ভয়েসপ্রিন্ট মুছে ফেলা হয়েছে।"
    override val enrollmentProgressLabel = "বাক্য %d / %d"
    override val downloadModelButton = "অ্যাপের ভেতর থেকে মডেল ডাউনলোড করুন"
    override val importModelButton = "ফোন থেকে .onnx ফাইল নিন"
    override val downloadingModelLabel = "ভয়েস মডেল ডাউনলোড হচ্ছে..."
    override val modelSavedInsideAppBadge = "অ্যাপে স্থায়ীভাবে সেভ আছে (%s • %.1f MB) — ক্যাশ ক্লিনে মুছবে না"
    override val modelSavedToast = "ভয়েস মডেল অ্যাপের ভেতরে স্থায়ীভাবে সেভ হয়েছে"
    override val modelPersistentDesc = "অ্যাপের ইন্টারনাল স্টোরেজে সুরক্ষিত। ক্যাশ ক্লিন বা আপডেট দিলেও এই ডাউনলোড করা মডেল মুছবে না।"
    override val resourcesSectionTitle = "অ্যাপ রিসোর্স ও এক্সপ্যানশন প্যাক"
    override val resourcesSectionDesc = "GitHub-এর জন্য মূল APK ছোট (<২৫ MB) রাখা হয়েছে। ভবিষ্যতের সব নতুন মডেল ও রিসোর্স অ্যাপের ভেতর থেকে ডাউনলোড করুন।"
    override val resourcesSummaryLabel = "ইনস্টল আছে: %d টি প্যাক (%.1f MB) • ক্যাশ ক্লিনে নিরাপদ"
    override val syncCatalogButton = "GitHub থেকে রিসোর্স তালিকা আপডেট"
    override val syncingCatalogLabel = "তালিকা দেখা হচ্ছে..."
    override val resourceInstalledBadge = "ইনস্টলড (%.2f MB)"
    override val resourceAvailableBadge = "অনলাইন রিসোর্স (~%.1f MB)"
    override val downloadPackButton = "ডাউনলোড"
    override val importPackButton = "ফাইল নিন"
    override val removePackButton = "সরান"
    override val resourceProtectedNote = "সব রিসোর্স অ্যাপের স্থায়ী স্টোরেজে (filesDir) থাকে — Clear Cache বা আপডেটে মুছবে না।"
    override val testMyVoiceButton = "এখনই আমার ভয়েস টেস্ট করুন (৩ সেকেন্ড)"
    override val testingMyVoiceLabel = "শুনছি (৩ সেকেন্ড)..."
    override val testVoiceResultMatched = "মিলেছে! স্কোর %.2f (সীমা %.2f)"
    override val testVoiceResultRejected = "স্কোর %.2f — সীমা %.2f এর নিচে (কাছে থেকে স্পষ্ট বলুন বা থ্রেশহোল্ড কমান)"
    override val enrollmentTimeoutError = "১০ সেকেন্ডের মধ্যে রেকর্ডিং বা ভয়েস মডেল লোড শেষ হয়নি (টাইমআউট)। অনুগ্রহ করে মডেল যাচাই করে আবার চেষ্টা করুন।"
    override val enrollmentModelErrorPrefix = "মডেল লোড এরর: %s"
    override val enrollmentMicErrorPrefix = "রেকর্ডিং এরর: %s"
    override val wakeWordLabel = "হ্যান্ডস-ফ্রি মোড (\"হেই জারভিস\" / \"বাই জারভিস\")"
    override val wakeWordDesc = "মাইক্রোফোন সবসময় চালু রাখবে: \"Hey Jarvis\" / \"হেই জারভিস\" বললে কথা শুরু হবে এবং \"Bye Jarvis\" / \"বাই জারভিস\" বললে কথা শেষ হবে।"
    override val wakeStandbyBadge = "স্ট্যান্ডবাই • হেই জারভিসের জন্য অপেক্ষা করছি"
    override val wakeStandbyStatus = "হেই জারভিসের জন্য অপেক্ষা করছি"
    override val wakeTriggeredBanner = "\"Hey Jarvis\" শোনা গেছে — কথা শুরু হচ্ছে"
    override val byeTriggeredBanner = "\"Bye Jarvis\" শোনা গেছে — কথা শেষ হয়েছে"
    override val byeGoodbyeVoice = "ঠিক আছে, বিদায়! আবার দরকার হলে হেই জারভিস বলুন।"
    override val recognitionStatusTitle = "ভয়েস রেকগনিশন স্ট্যাটাস"
    override val recognitionMatchedLabel = "আপনার ভয়েস চিনতে পেরেছে (স্কোর %.2f ≥ %.2f)"
    override val recognitionRejectedLabel = "ভয়েস চিনতে পারেনি (স্কোর %.2f < %.2f)"
    override val recognitionWaitingLabel = "হেই জারভিসের জন্য অপেক্ষা করছি (সীমা %.2f)"
    override val recognitionGateOffLabel = "ভয়েস লক বন্ধ — সব ভয়েস গ্রহণ করছে"
    override val recognitionModelMissingLabel = "ভয়েস লক চালু কিন্তু মডেল ডাউনলোড নেই"
    override val recognitionSignalLabel = "মাইক সিগন্যাল"
    override val byeSessionStoppedMicReleased = "কথোপকথন বন্ধ ও মাইক্রোফোন রিলিজ করা হয়েছে। শুরু করতে \"হেই জারভিস\" বলুন।"
    override val voiceStartupTimeoutError = "১০ সেকেন্ডের মধ্যে মাইক্রোফোন বা ভয়েস সেশন চালু হয়নি (টাইমআউট) — মাইক্রোফোন ব্যস্ত বা নেটওয়ার্ক সমস্যা।"
    override val errorDismissHint = "বাদ দিতে ট্যাপ করুন"
    override val enrollmentStyleCuePrefix = "বলার ভঙ্গি: %s"
    override val enrollmentWaitingSpeech = "মাইক চালু — এখন বলা শুরু করুন (কথা শুরু হলে সময় গোনা হবে)"
    override val enrollmentSpeechTimerLabel = "পরিষ্কার কথা: %.1f / ৩.০+ সে. (সর্বোচ্চ ১০ সে. • %d সে.)"
    override val enrollmentSilenceCountdownLabel = "১.৫ সেকেন্ড নীরবতায় নিজে থেকে থামবে..."
    override val enrollmentSpeakAgainShort = "আবার বলুন — পরিষ্কার কথা পাওয়া গেছে %.1f সেকেন্ড (কমপক্ষে ৩.০ সেকেন্ড দরকার)।"
    override val enrollmentNoSpeechDetected = "১৫ সেকেন্ডে কোনো কথা শোনা যায়নি — আবার মাইক চেপে বলুন।"
    override val enrollmentStartingMicLabel = "মাইক্রোফোন চালু হচ্ছে..."
    override val enrollmentSavedCountBanner = "নতুন ভয়েসপ্রিন্ট সেভ হয়েছে (%d টি বাক্য)!"
    override val enrollmentReplaceNote = "১০টি বাক্য শেষ হলে আগের ভয়েসপ্রিন্টের জায়গায় নতুনটা স্থায়ীভাবে সেভ হবে (Clear Cache দিলে মুছবে না)।"
    override val testVoiceResultDetailedMatched = "মিলেছে! আপনার স্কোর: %.2f • সীমা: %.2f (পার্থক্য +%.2f)"
    override val testVoiceResultDetailedRejected = "মেলেনি — আপনার স্কোর: %.2f • সীমা: %.2f (সীমার %.2f নিচে — আস্তে বা গোলমালে স্কোর কমে)"
    override val resourceManagerTitle = "রিসোর্স ম্যানেজার"
    override val openResourceManagerButton = "রিসোর্স ম্যানেজার খুলুন"
    override val resourceFreeStorageLabel = "ফোনে খালি জায়গা: %.2f GB (%.0f MB)"
    override val resourceStatusNotDownloaded = "ডাউনলোড হয়নি"
    override val resourceStatusDownloading = "ডাউনলোড হচ্ছে"
    override val resourceStatusDownloaded = "ডাউনলোড হয়েছে"
    override val resourceStatusPartialResume = "অসম্পূর্ণ (%.1f / %.1f MB) — এখান থেকে চালু হবে"
    override val resourceResumeButton = "পুনরায় চালু (Resume)"
    override val resourcePauseButton = "থামান"
    override val resourceDeleteButton = "মুছুন"
    override val resourceEtaSeconds = "বাকি ~%d সেকেন্ড"
    override val resourceEtaMinutes = "বাকি ~%d মি. %d সে."
    override val resourceChecksumVerifiedBadge = "SHA-256 যাচাইকৃত"
    override val resourceChecksumMismatchError = "SHA-256 চেকসাম মেলেনি (ফাইল নষ্ট বা অসম্পূর্ণ) — ফাইলটি মুছে ফেলা হয়েছে। আবার ডাউনলোড করুন।"
    override val resourceLowStorageError = "ফোনে পর্যাপ্ত খালি জায়গা নেই (দরকার: %.1f MB, খালি আছে: %.1f MB)। জায়গা খালি করে আবার চেষ্টা করুন।"
    override val resourceOfflineError = "ইন্টারনেট সংযোগ নেই। ডাউনলোডের জন্য Wi-Fi, মোবাইল ডেটা বা USB ইথারনেট চালু করুন।"
    override val resourceDataWarningTitle = "ডাউনলোড নিশ্চিত করুন"
    override val resourceDataWarningCellular = "এখন মোবাইল ডেটা চলছে। \"%s\" নামাতে প্রায় %.1f MB মোবাইল ডেটা খরচ হবে (খালি জায়গা: %.0f MB)।"
    override val resourceDataWarningEthernet = "এখন USB ইথারনেট (LAN) চলছে। \"%s\" নামাতে প্রায় %.1f MB ডেটা ব্যবহার হবে (মিটার্ড সংযোগে খরচ হতে পারে)। খালি জায়গা: %.0f MB।"
    override val resourceDataWarningWifi = "Wi-Fi দিয়ে \"%s\" (~%.1f MB) ডাউনলোড শুরু করতে চান? (খালি জায়গা: %.0f MB)"
    override val resourceDataWarningContinue = "ডাউনলোড শুরু করুন"
    override val missingResourceTitle = "দরকারি রিসোর্স ডাউনলোড নেই"
    override val missingResourcePromptFormat = "এই কাজের জন্য \"%s\" রিসোর্স লাগবে, অনুগ্রহ করে ডাউনলোড করুন।"
    override val goToResourceManagerButton = "Resource Manager-এ যান"
    override val heardPrefix = "শুনেছি: %s"
    override val strangerRejectedWarning = "ভয়েস আপনার না, উত্তর দেওয়া হবে না"
    override val voiceLockOnChip = "শুধু আমার ভয়েস: চালু"
    override val voiceLockOffChip = "শুধু আমার ভয়েস: বন্ধ"
    override val onlyMyVoiceEnabledVoice = "ঠিক আছে, এখন থেকে শুধু আপনার কথায় উত্তর দেব"
    override val onlyMyVoiceDisabledVoice = "ঠিক আছে, এখন থেকে সবার কথায় উত্তর দেব"
    override val voiceLockVerifyingPrompt = "নিরাপত্তার জন্য আবার বলুন — আপনার ভয়েস যাচাই হচ্ছে..."
    override val openOnlyMyVoiceSettingsHint = "ভয়েস সেটিংসে যেতে কার্ডে ট্যাপ করুন"
    override val adaptationCountLabel = "নতুন শেখা আপডেট: %d বার (আসল ছাপ সুরক্ষিত আছে)"
    override val driftLockedWarning = "ড্রিফট সুরক্ষা চালু — আসল কণ্ঠ নষ্ট না হতে নতুন শেখা আপাতত থামানো হয়েছে।"
    override val resetLearnedVoiceprintButton = "শেখা ছাপ মুছে আসল ছাপে ফিরে যাও"
    override val resetLearnedVoiceprintToast = "শেখা ছাপ মুছে আসল ভয়েসপ্রিন্টে ফিরে এসেছে।"
    override val phoneControlTitle = "ফোন নিয়ন্ত্রণ"
    override val phoneControlNavSubtitle = "ভয়েসপ্রিন্ট যাচাই করে কল, অ্যালার্ম, ক্যালেন্ডার, ম্যাপ ও অ্যাপ চালান"
    override val phoneControlSecurityBanner = "যেকোনো ফোন কন্ট্রোল কমান্ডের আগে আপনার ভয়েসপ্রিন্ট যাচাই করা হবে। কল ও লক স্ক্রিনে আরও কঠোর মিল লাগবে। আনলক সবসময় ফোনের পিন বা বায়োমেট্রিকেই হবে।"
    override val phoneToggleCallsTitle = "কল ও ইনকামিং কল নিয়ন্ত্রণ"
    override val phoneToggleCallsDesc = "ভয়েসে কল দেওয়া, কল ধরা, কল কাটা এবং স্পিকার চালু/বন্ধ করা।"
    override val phoneToggleContactsTitle = "কন্টাক্টস অ্যাক্সেস"
    override val phoneToggleContactsDesc = "বলা নাম থেকে ফোন নম্বর খুঁজে বের করতে কন্টাক্ট তালিকা পড়া।"
    override val phoneToggleAlarmsTitle = "টাইমার ও অ্যালার্ম"
    override val phoneToggleAlarmsDesc = "ভয়েসে টাইমার, অ্যালার্ম সেট বা চলমান অ্যালার্ম বন্ধ করা।"
    override val phoneToggleCalendarTitle = "ক্যালেন্ডার ইভেন্ট"
    override val phoneToggleCalendarDesc = "আজকের ইভেন্ট পড়ে শোনানো বা নতুন মিটিং/ইভেন্ট যোগ করা।"
    override val phoneToggleNavigationTitle = "Google Maps নেভিগেশন"
    override val phoneToggleNavigationDesc = "যেকোনো গন্তব্যে যাওয়ার রাস্তা সরাসরি Google Maps-এ চালু করা।"
    override val phoneToggleLockTitle = "স্ক্রিন লক (Accessibility)"
    override val phoneToggleLockDesc = "\"ফোন লক করো\" বললে স্ক্রিন লক হবে (আনলক ফোনের পিন/ফিঙ্গারপ্রিন্টেই থাকবে)।"
    override val phoneToggleOpenAppsTitle = "অন্য অ্যাপ খোলা"
    override val phoneToggleOpenAppsDesc = "YouTube, WhatsApp সহ যেকোনো অ্যাপ খোলা — \"হেই জারভিস\" স্ট্যান্ডবাই চালু থাকবে।"
    override val phoneAccessibilityActiveBadge = "Accessibility লক চালু"
    override val phoneAccessibilityInactiveBadge = "Accessibility বন্ধ"
    override val phoneAccessibilitySetupButton = "Accessibility সেটিংস চালু করুন"
    override val permRationaleTitle = "অনুমতি প্রয়োজন"
    override val permRationaleContinue = "এগিয়ে যান"
    override val permRationaleCalls = "আপনার বলা কমান্ড অনুযায়ী কল করতে, ধরতে বা কাটতে ফোন ও কল পারমিশন লাগবে।"
    override val permRationaleContacts = "আপনি যাঁকে কল দিতে বলবেন কন্টাক্ট তালিকা থেকে তাঁর নম্বর খুঁজতে এই অনুমতি প্রয়োজন।"
    override val permRationaleCalendar = "আজকের ইভেন্ট শোনাতে এবং নতুন মিটিং যোগ করতে ক্যালেন্ডার পারমিশন প্রয়োজন।"
    override val permRationaleAccessibility = "ফোনের লক/আনলক নিরাপত্তা অটুট রেখে ভয়েসে স্ক্রিন লক করতে Android Accessibility সেটিংস থেকে \"Jarvis Screen Lock\" চালু করুন।"
    override val phoneVoiceprintRequiredWarning = "ফোন কন্ট্রোল ব্যবহার করতে আপনার ভয়েসপ্রিন্ট থাকা জরুরি। আগে সেটিংস থেকে আপনার ভয়েস এনরোল করুন।"
    override val phoneStrangerBlockedWarning = "আপনার ভয়েস মেলেনি — নিরাপত্তার জন্য ফোন কমান্ড চালানো হয়নি।"
    override val phoneFeatureDisabledCalls = "Phone Control সেটিংসে কল নিয়ন্ত্রণ বন্ধ করা আছে।"
    override val phoneFeatureDisabledAlarms = "Phone Control সেটিংসে টাইমার ও অ্যালার্ম বন্ধ করা আছে।"
    override val phoneFeatureDisabledCalendar = "Phone Control সেটিংসে ক্যালেন্ডার নিয়ন্ত্রণ বন্ধ করা আছে।"
    override val phoneFeatureDisabledNavigation = "Phone Control সেটিংসে নেভিগেশন বন্ধ করা আছে।"
    override val phoneFeatureDisabledLock = "Phone Control সেটিংসে স্ক্রিন লক বন্ধ করা আছে।"
    override val phoneFeatureDisabledOpenApps = "Phone Control সেটিংসে অ্যাপ খোলা বন্ধ করা আছে।"
    override val phonePermissionMissingCalls = "কল করার অনুমতি নেই। Phone Control সেটিংস থেকে কল অপশন চালু করুন।"
    override val phonePermissionMissingAnswerCall = "কল ধরা বা কাটার অনুমতি দেওয়া হয়নি।"
    override val phonePermissionMissingContacts = "কন্টাক্টস অনুমতি নেই। Phone Control সেটিংস থেকে ক্যালেন্ডার/কন্টাক্টস চালু করুন।"
    override val phonePermissionMissingCalendar = "ক্যালেন্ডার অনুমতি নেই। Phone Control সেটিংস থেকে ক্যালেন্ডার চালু করুন।"
    override val phoneAccessibilityMissingLock = "স্ক্রিন লক করতে আগে Android Accessibility থেকে Jarvis Screen Lock চালু করুন।"
}

object AppStrings {
    fun forLanguage(language: AppLanguage): JarvisStrings {
        return when (language) {
            AppLanguage.ENGLISH -> EnglishJarvisStrings
            AppLanguage.BENGALI -> BengaliJarvisStrings
        }
    }
}
