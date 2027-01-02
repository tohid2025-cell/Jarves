package com.example.ui

import com.example.diagnostics.ActiveFeatureTracker

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.R
import com.example.data.local.ChatCacheCommands
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ExternalApiConfig
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisPreferencesSnapshot
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryFileCodec
import com.example.data.local.MemoryFileStore
import com.example.data.local.MemoryJsonSnapshot
import com.example.data.local.MemoryNoteEntity
import com.example.data.local.PendingMemoryConfirmRequest
import com.example.data.local.PendingMemoryKind
import com.example.data.local.PersonalMemoryEntity
import com.example.data.local.PersonalMemoryListType
import com.example.data.local.PhoneControlPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.local.RecurringRequestItem
import com.example.data.local.SecureKeyVault
import com.example.data.network.AiProviderClient
import com.example.data.network.ApkUpdateUiState
import com.example.data.network.AppUpdateChecker
import com.example.data.network.EthernetAwareHttpFactory
import com.example.data.network.InAppApkUpdater
import com.example.data.network.UpdateCheckResult
import com.example.data.resources.AppResourceManager
import com.example.data.resources.ChecksumMismatchException
import com.example.data.resources.CustomModelDownloadState
import com.example.data.resources.CustomModelDownloader
import com.example.data.resources.InsufficientStorageException
import com.example.data.resources.OfflineTextPack
import com.example.data.resources.OfflineTextPackManager
import com.example.data.resources.ResourceCenterSnapshot
import com.example.data.resources.ResourcePackUiItem
import com.example.data.resources.SavedCustomModel
import com.example.data.resources.WikiPackBuildState
import com.example.domain.JarvisRecallAndHints
import com.example.domain.RecallQueryKind
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.AssistantPersona
import com.example.model.CatalogModel
import com.example.model.JarvisVoice
import com.example.model.MayaConfig
import com.example.model.MayaMoodPreset
import com.example.model.MayaTtsProvider
import com.example.model.TopModelsCatalog
import com.example.model.VoiceSessionState
import com.example.overlay.FloatingOrbBus
import com.example.overlay.FloatingOrbState
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import com.example.phone.ContactEntry
import com.example.phone.JarvisLockAccessibilityService
import com.example.phone.PhoneAction
import com.example.phone.PhoneActionExecutor
import com.example.phone.PhoneActionOutcome
import com.example.phone.PhoneCommandParser
import com.example.vision.ScreenFrameBus
import com.example.voice.BengaliCommandDictionary
import com.example.voice.ElevenLabsTtsClient
import com.example.voice.LiveVoiceController
import com.example.voice.LiveVoiceServiceBus
import com.example.voice.MicOwnershipManager
import com.example.voice.VoiceController
import com.example.voice.WakePhraseMatcher
import com.example.voice.WakeWordController
import com.example.voice.verification.SpeakerEvalStatus
import com.example.voice.verification.SpeakerVerificationCoordinator
import com.example.voice.verification.SpeakerVerificationSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PendingListSaveRequest(
    val text: String,
    val listType: PersonalMemoryListType?,
    val polarity: String = "",
    val source: String = "typed",
    val language: String = "bn"
)

data class PendingEmotionHintPrompt(
    val text: String,
    val keyword: String,
    val fromVoice: Boolean
)

private data class PersistedBundle(
    val prefs: JarvisPreferencesSnapshot,
    val notes: List<MemoryNoteEntity>,
    val messages: List<ChatMessageEntity>,
    val personalItems: List<PersonalMemoryEntity>
)

data class JarvisUiState(
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val modelsByProvider: Map<AiProvider, String> = AiProvider.entries.associateWith { it.defaultModel },
    val customBaseUrl: String = JarvisPreferencesSnapshot.DEFAULT_CUSTOM_BASE_URL,
    val useGeminiLive: Boolean = true,
    val autoSpeakReplies: Boolean = true,
    val selectedVoice: JarvisVoice = JarvisVoice.PUCK,
    val githubRepo: String = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
    val githubTokenMask: String = "",
    val hasKeyByProvider: Map<AiProvider, Boolean> = emptyMap(),
    val maskedKeysByProvider: Map<AiProvider, String> = emptyMap(),
    val hasKeyBySlot: Map<String, Boolean> = emptyMap(),
    val maskedKeysBySlot: Map<String, String> = emptyMap(),
    val memoryNotes: List<MemoryNoteEntity> = emptyList(),
    val chatMessages: List<ChatMessageEntity> = emptyList(),
    val streamingReply: String = "",
    val voiceState: VoiceSessionState = VoiceSessionState.IDLE,
    val partialTranscript: String = "",
    val audioAmplitude: Float = 0f,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val updateCheckResult: UpdateCheckResult = UpdateCheckResult.Idle,
    val pendingUpdateDownloadUrl: String? = null,
    val liveStatusDetail: String = "",
    val diagnosticLogs: List<String> = emptyList(),
    val isRunningDiagnostics: Boolean = false,
    val networkLabel: String = "",
    val isOnline: Boolean = false,
    val isCameraLiveActive: Boolean = false,
    val useFrontCamera: Boolean = false,
    val isScreenSharing: Boolean = false,
    val toastMessage: String? = null,
    val speakerVerification: SpeakerVerificationSnapshot = SpeakerVerificationSnapshot(),
    val resourceCenter: ResourceCenterSnapshot = ResourceCenterSnapshot(),
    val missingResourcePrompt: ResourcePackUiItem? = null,
    val wakeWordEnabled: Boolean = false,
    val isWakeWordStandby: Boolean = false,
    val isHandsFreeSession: Boolean = false,
    val lastRecognitionEvent: String = "",
    val lastHeardPhrase: String = "",
    val lastHeardMatched: Boolean? = null,
    val lastHeardScore: Float? = null,
    val isStrangerRejected: Boolean = false,
    val strangerRejectedSeq: Int = 0,
    val isLiveSpeaking: Boolean = false,
    val isSilenced: Boolean = false,
    val isVoiceCheckPausedForSpeech: Boolean = false,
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
    val isAccessibilityLockEnabled: Boolean = false,
    val pendingDisambiguationContacts: List<ContactEntry> = emptyList(),
    val personalMemoryItems: List<PersonalMemoryEntity> = emptyList(),
    val onlineSearchPastEventsEnabled: Boolean = false,
    val onlineSearchPersonNewsEnabled: Boolean = false,
    val onlineSearchGeneralEnabled: Boolean = false,
    val confirmedMemoryCategories: Set<String> = emptySet(),
    val externalApis: List<ExternalApiConfig> = emptyList(),
    val externalApiKeyMasks: Map<String, String> = emptyMap(),
    val pendingListPicker: PendingListSaveRequest? = null,
    val pendingFirstTimeConfirm: PendingListSaveRequest? = null,
    val pendingEmotionHint: PendingEmotionHintPrompt? = null,
    val pendingOnlineNewsConfirm: String? = null,
    val activePersona: AssistantPersona = AssistantPersona.JARVIS,
    val mayaConfig: MayaConfig = MayaConfig(),
    val mayaElevenLabsKeyMask: String = "",
    val recurringRequests: List<RecurringRequestItem> = emptyList(),
    val memoryJsonCount: Int = 0,
    val pendingMemoryConfirm: PendingMemoryConfirmRequest? = null,
    val crowdModeEnabled: Boolean = false,
    val sharedMemoryEnabled: Boolean = true,
    val ttsError: com.example.voice.TtsErrorInfo? = null,
    val previewingMayaStyleId: String? = null,
    val startupModelAction: com.example.voice.verification.StartupModelDownloadAction =
        com.example.voice.verification.StartupModelDownloadAction.READY,
    val modelDownloadDeferred: Boolean = false,
    val activeVoiceMode: com.example.voice.ActiveVoiceMode =
        com.example.voice.ActiveVoiceMode.VoiceControllerManual,
    val weakInternetClearVoiceEnabled: Boolean = false,
    val speakingAloneEnabled: Boolean = false,
    val enrollmentSentenceLengthMode: com.example.voice.EnrollmentSentenceLengthMode =
        com.example.voice.EnrollmentSentenceLengthMode.DEFAULT,
    val pendingUncertainVoicePrompt: Boolean = false,
    val enrollmentVerifiedCount: Int = 0,
    val enrollmentTotalTarget: Int = com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET,
    val enrollmentMilestoneMessage: String? = null,
    val enrollmentLastFailureReason: String? = null,
    val enrollmentSkipped: Boolean = false,
    val incompleteSpeechPending: Boolean = false,
    val capabilities: List<com.example.domain.CapabilityItem> = emptyList(),
    val musicFolderUri: String = "",
    val musicSavedUrls: List<com.example.music.MusicWebLink> = emptyList(),
    val musicPauseSeconds: Int = com.example.music.MusicUrlPolicy.DEFAULT_PAUSE_SECONDS,
    val musicMuteMicDuringAds: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val localMusicTracks: List<com.example.music.LocalAudioTrack> = emptyList(),
    val activeTrackTitle: String? = null,
    val isLocalMusicPlaying: Boolean = false,
    val isLocalMusicPaused: Boolean = false,
    val localMusicError: String? = null,
    val activeMiniWebUrl: String? = null,
    val activeMiniWebTitle: String = "",
    val isMiniWebPausedTemp: Boolean = false,
    val miniWebPauseCountdownSec: Int = 0,
    val isAdDetectedInWeb: Boolean = false,
    val isMicMutedForAd: Boolean = false,
    val miniWebControlReady: Boolean = false,
    val miniWebResetReason: com.example.music.MusicControlResetReason? = null,
    val appIconChoice: com.example.model.AppIconChoice = com.example.model.AppIconChoice.CLASSIC,
    val mayaBubbleSizeDp: Float = com.example.model.MayaBubbleDefaults.DEFAULT_SIZE_DP,
    val liveTranscriptMessages: List<com.example.voice.LiveTranscriptMessage> = emptyList(),
    val liveTranscriptMissing: Boolean = false,
    val liveTranscriptOpen: Boolean = true,
    val offlineModeEnabled: Boolean = false,
    val offlineWifiOnly: Boolean = true,
    val offlineAsrUrl: String = "",
    val offlineAsrSha256: String = "",
    val offlineTtsUrl: String = "",
    val offlineTtsSha256: String = "",
    val customWakeWords: List<String> = com.example.voice.LiveSilenceAndFarewellPolicy.DEFAULT_WAKE_WORDS,
    val activeIndicatorEnabled: Boolean = true,
    val activeIndicatorXFraction: Float = com.example.ui.components.ActiveIndicatorBounds.DEFAULT_X_FRACTION,
    val activeIndicatorYFraction: Float = com.example.ui.components.ActiveIndicatorBounds.DEFAULT_Y_FRACTION,
    val todayUsageCount: Int = 0,
    val recentUsageDays: Map<String, Int> = emptyMap(),
    val setupPopupDeferred: Boolean = false,
    val setupForcedOpen: Boolean = false,
    val setupSelectedAi: com.example.ui.setup.FirstRunSetupPolicy.SetupAiChoice? = null,
    val setupIsVerifying: Boolean = false,
    val setupErrorMessage: String? = null,
    val isBatteryUnrestricted: Boolean = false
) {
    val hasSavedGeminiKey: Boolean
        get() = (hasKeyByProvider[AiProvider.GEMINI] == true) || hasActiveKey

    val showFirstRunSetupPopup: Boolean
        get() = com.example.ui.setup.FirstRunSetupPolicy.shouldShowSetupPopup(
            hasSavedKey = hasSavedGeminiKey,
            deferredThisSession = setupPopupDeferred,
            forcedOpen = setupForcedOpen
        )
    val activeVoice: JarvisVoice
        get() = com.example.model.PersonaVoiceResolver.resolveVoice(activePersona, selectedVoice, mayaConfig)

    val activeModel: String
        get() = modelsByProvider[activeProvider] ?: activeProvider.defaultModel

    val activeSlotId: String
        get() = TopModelsCatalog.activeSlotId(activeProvider, customBaseUrl)

    val activePlatform: CatalogModel
        get() = TopModelsCatalog.describeActivePlatform(activeProvider, activeModel, customBaseUrl)

    val activeKeyMask: String
        get() = maskedKeysBySlot[activeSlotId]
            ?.takeIf { it.isNotEmpty() }
            ?: maskedKeysByProvider[activeProvider].orEmpty()

    val hasActiveKey: Boolean
        get() = (hasKeyBySlot[activeSlotId] == true) ||
            (activeSlotId == "custom" && hasKeyByProvider[AiProvider.CUSTOM] == true)

    val willUseLiveVoiceController: Boolean
        get() = !weakInternetClearVoiceEnabled && LiveVoiceController.shouldUseLiveVoice(
            liveSwitchEnabled = useGeminiLive,
            isInternetAvailable = isOnline,
            hasGeminiKey = hasKeyByProvider[AiProvider.GEMINI] == true
        ) && activeProvider == AiProvider.GEMINI
}

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val database = JarvisDatabase.getInstance(application)
    private val repository = JarvisRepository(database.jarvisDao())
    private val prefsRepo = PreferencesRepository(application)
    private val keyVault = SecureKeyVault(application)
    private val skillManager = com.example.skills.SkillManager(application)
    val skillCatalogEntries: StateFlow<List<com.example.skills.SkillCatalogEntry>> = skillManager.catalogEntries
    val installedSkills: StateFlow<List<com.example.skills.InstalledSkillRecord>> = skillManager.installedSkills
    val skillDownloadState: StateFlow<com.example.skills.SkillDownloadState> = skillManager.downloadState
    val unavailableSkillCatalogIds: StateFlow<Set<String>> = skillManager.unavailableCatalogIds
    val isRefreshingSkillCatalog: StateFlow<Boolean> = skillManager.isRefreshingCatalog
    private val aiClient = AiProviderClient(application)
    private val updateChecker = AppUpdateChecker(application)
    private val apkUpdater = InAppApkUpdater(application)
    private val speakerVerifier = SpeakerVerificationCoordinator(application)
    private val bargeInListener by lazy {
        com.example.voice.BargeInListener(
            speakerVerifier = speakerVerifier,
            onVerifiedBargeIn = { score ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (isEnrollmentActive) return@launch
                    val lang = uiState.value.language
                    // Cancel any ongoing AI response/streaming immediately
                    activeSendJob?.cancel()
                    activeSendJob = null
                    val note = if (score != null) {
                        AppStrings.get(lang, com.example.R.string.str_barge_in_triggered_note, score)
                    } else {
                        AppStrings.get(lang, com.example.R.string.str_barge_in_paused_voice_check_note)
                    }
                    appendDiagnostic(note)
                    // Cut TTS immediately and transition straight to listening
                    elevenLabsTtsClient.stop()
                    voiceController.stopSpeaking()
                    runtimeState.update {
                        it.copy(
                            streamingReply = "",
                            isVoiceCheckPausedForSpeech = false,
                            isStrangerRejected = false,
                            lastHeardMatched = if (score != null) true else it.lastHeardMatched,
                            lastHeardScore = score ?: it.lastHeardScore,
                            lastRecognitionEvent = note,
                            voiceState = VoiceSessionState.IDLE,
                            isHandsFreeSession = true
                        )
                    }
                    if (LiveVoiceServiceBus.hasMicrophonePermission(getApplication())) {
                        startVoiceCapture()
                    }
                }
            },
            onStrangerRejected = { score, threshold ->
                viewModelScope.launch(Dispatchers.Main) {
                    // Do NOT stop Jarvis speech and do NOT reply; show red rejected box
                    markStrangerRejected(score, threshold)
                }
            },
            onDiagnosticEvent = { event ->
                viewModelScope.launch(Dispatchers.Main) {
                    appendDiagnostic(event)
                }
            }
        )
    }
    private val resourceManager = AppResourceManager(application, speakerVerifier)
    private val customModelDownloader = CustomModelDownloader(application)
    private val offlinePackManager = OfflineTextPackManager(application)
    private val phoneActionExecutor = PhoneActionExecutor(application)
    private val memoryFileStore = MemoryFileStore(application)
    private val elevenLabsTtsClient by lazy {
        ElevenLabsTtsClient(
            context = getApplication(),
            onSpeakingStateChanged = { speaking ->
                runtimeState.update { cur ->
                    val nextVoice = when {
                        speaking -> VoiceSessionState.SPEAKING
                        cur.voiceState == VoiceSessionState.SPEAKING -> VoiceSessionState.IDLE
                        else -> cur.voiceState
                    }
                    cur.copy(voiceState = nextVoice)
                }
            },
            onStatusEvent = { msg -> appendDiagnostic(msg) }
        )
    }
    @Volatile
    private var memoryFileHydrated = false
    private var wikiBuildJob: Job? = null

    val apkUpdateState: StateFlow<ApkUpdateUiState> = apkUpdater.state
    private val _homeUpdatePanelOpen = MutableStateFlow(false)
    val homeUpdatePanelOpen: StateFlow<Boolean> = _homeUpdatePanelOpen
    val customModelDownloadState: StateFlow<CustomModelDownloadState> = customModelDownloader.downloadState
    val savedCustomModels: StateFlow<List<SavedCustomModel>> = customModelDownloader.savedModels
    val offlinePacks: StateFlow<List<OfflineTextPack>> = offlinePackManager.packs
    val wikiBuildState: StateFlow<WikiPackBuildState> = offlinePackManager.wikiBuildState
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeSendJob: Job? = null
    private var voiceStartupWatchdogJob: Job? = null

    @Volatile
    private var isEnrollmentActive: Boolean = false

    @Volatile
    private var micSignalObservedInTurn: Boolean = false

    @Volatile
    private var latestPrefsSnapshot: JarvisPreferencesSnapshot = JarvisPreferencesSnapshot()

    @Volatile
    private var lastWakeCapturedSamples: FloatArray? = null

    private val incompleteSpeechTracker = com.example.voice.IncompleteSpeechTracker()
    private var activeSpokenPersona: AssistantPersona = AssistantPersona.JARVIS
    private var activeSpokenText: String = ""
    private var activeSpokenStartedAtMs: Long = 0L
    private var pendingUncertainVoiceEmbedding: FloatArray? = null
    private var pendingUncertainVoiceTurnId: String? = null
    private var pendingUncertainVoiceScore: Float? = null
    private var pendingUncertainVoiceSource: String = ""
    private var pendingUncertainVoiceForEnrollment: Boolean = false
    private val uncertainPromptDeduper = com.example.voice.EnrollmentConfirmDeduper()
    private var uncertainTurnSeq: Long = 0L
    private var lastUncertainPromptAtMs: Long = 0L
    private val enrollmentEmbeddingsList = mutableListOf<FloatArray>()

    // v2.31 Music subsystem
    private val localMusicRepo = com.example.music.LocalMusicSafRepository(application)
    private val musicStateMachine = com.example.music.MusicPlaybackStateMachine()
    private val deferredMusicQueue = com.example.music.DeferredMusicQueue()
    @Volatile
    private var userManuallyStoppedMusicAtMs: Long = 0L
    private var miniWebPauseTimerJob: Job? = null
    private var miniWebCmdSeq: Long = 0L
    private var lastAssistantSpeakingState: Boolean = false
    private var lastScannedMusicFolderUri: String = ""

    private data class RuntimeState(
        val hasKeyByProvider: Map<AiProvider, Boolean> = emptyMap(),
        val maskedKeysByProvider: Map<AiProvider, String> = emptyMap(),
        val hasKeyBySlot: Map<String, Boolean> = emptyMap(),
        val maskedKeysBySlot: Map<String, String> = emptyMap(),
        val githubTokenMask: String = "",
        val streamingReply: String = "",
        val voiceState: VoiceSessionState = VoiceSessionState.IDLE,
        val partialTranscript: String = "",
        val audioAmplitude: Float = 0f,
        val statusBanner: String? = null,
        val errorMessage: String? = null,
        val updateCheckResult: UpdateCheckResult = UpdateCheckResult.Idle,
        val pendingUpdateDownloadUrl: String? = null,
        val liveStatusDetail: String = "",
        val diagnosticLogs: List<String> = emptyList(),
        val isRunningDiagnostics: Boolean = false,
        val networkLabel: String = "",
        val isOnline: Boolean = false,
        val isCameraLiveActive: Boolean = false,
        val useFrontCamera: Boolean = false,
        val toastMessage: String? = null,
        val isWakeWordStandby: Boolean = false,
        val isHandsFreeSession: Boolean = false,
        val lastRecognitionEvent: String = "",
        val lastHeardPhrase: String = "",
        val lastHeardMatched: Boolean? = null,
        val lastHeardScore: Float? = null,
        val isStrangerRejected: Boolean = false,
        val strangerRejectedSeq: Int = 0,
        val isLiveSpeaking: Boolean = false,
        val isSilenced: Boolean = false,
        val isVoiceCheckPausedForSpeech: Boolean = false,
        val missingResourcePrompt: ResourcePackUiItem? = null,
        val isAccessibilityLockEnabled: Boolean = false,
        val pendingDisambiguationContacts: List<ContactEntry> = emptyList(),
        val pendingListPicker: PendingListSaveRequest? = null,
        val pendingFirstTimeConfirm: PendingListSaveRequest? = null,
        val pendingEmotionHint: PendingEmotionHintPrompt? = null,
        val pendingOnlineNewsConfirm: String? = null,
        val externalApiKeyMasks: Map<String, String> = emptyMap(),
        val mayaElevenLabsKeyMask: String = "",
        val recurringRequests: List<RecurringRequestItem> = emptyList(),
        val memoryJsonCount: Int = 0,
        val pendingMemoryConfirm: PendingMemoryConfirmRequest? = null,
        val ttsError: com.example.voice.TtsErrorInfo? = null,
        val previewingMayaStyleId: String? = null,
        val modelDownloadDeferred: Boolean = false,
        val activeVoiceMode: com.example.voice.ActiveVoiceMode =
            com.example.voice.ActiveVoiceMode.VoiceControllerManual,
        val pendingUncertainVoicePrompt: Boolean = false,
        val enrollmentVerifiedCount: Int = 0,
        val enrollmentMilestoneMessage: String? = null,
        val enrollmentLastFailureReason: String? = null,
        val enrollmentSkipped: Boolean = false,
        val incompleteSpeechPending: Boolean = false,
        val capabilities: List<com.example.domain.CapabilityItem> = emptyList(),
        val notificationAccessGranted: Boolean = false,
        val localMusicTracks: List<com.example.music.LocalAudioTrack> = emptyList(),
        val activeTrackTitle: String? = null,
        val isLocalMusicPlaying: Boolean = false,
        val isLocalMusicPaused: Boolean = false,
        val localMusicError: String? = null,
        val activeMiniWebUrl: String? = null,
        val activeMiniWebTitle: String = "",
        val isMiniWebPausedTemp: Boolean = false,
        val miniWebPauseCountdownSec: Int = 0,
        val isAdDetectedInWeb: Boolean = false,
        val isMicMutedForAd: Boolean = false,
        val miniWebControlReady: Boolean = false,
        val miniWebResetReason: com.example.music.MusicControlResetReason? = null,
        val liveTranscriptMessages: List<com.example.voice.LiveTranscriptMessage> = emptyList(),
        val liveTranscriptMissing: Boolean = false,
        val liveTranscriptOpen: Boolean = true,
        val todayUsageCount: Int = 0,
        val recentUsageDays: Map<String, Int> = emptyMap(),
        val setupPopupDeferred: Boolean = false,
        val setupForcedOpen: Boolean = false,
        val setupSelectedAi: com.example.ui.setup.FirstRunSetupPolicy.SetupAiChoice? = null,
        val setupIsVerifying: Boolean = false,
        val setupErrorMessage: String? = null,
        val isBatteryUnrestricted: Boolean = false
    )

    @Volatile
    private var setupShownLoggedForCurrentOpen: Boolean = false

    private var liveTranscriptSeq: Long = 0L
    @Volatile
    private var lastStopWasUserEnd: Boolean = false

    private var pendingEnableWakeWordAfterPermission = false
    private var resumeWakeAfterGoodbye = false
    @Volatile
    private var farewellManualRestartRequired = false
    @Volatile
    private var askedGreetingInSession = false
    @Volatile
    private var pendingWakeTrailingQuestion: String? = null

    private val runtimeState = MutableStateFlow(loadInitialKeyMetadata())

    private val persistedDataFlow = combine(
        prefsRepo.preferencesFlow,
        repository.allNotesFlow,
        repository.allMessagesFlow,
        repository.allPersonalMemoryFlow
    ) { prefs, notes, messages, personalItems ->
        speakerVerifier.syncPreferences(
            enabled = prefs.speakerVerificationEnabled,
            threshold = prefs.speakerSimilarityThreshold
        )
        PersistedBundle(prefs, notes, messages, personalItems)
    }

    val uiState: StateFlow<JarvisUiState> = combine(
        persistedDataFlow,
        runtimeState,
        ScreenFrameBus.isSharing,
        speakerVerifier.state,
        resourceManager.state
    ) { persisted, runtime, screenSharing, verification, resources ->
        val prefs = persisted.prefs
        val notes = persisted.notes
        val messages = persisted.messages
        val personalItems = persisted.personalItems
        JarvisUiState(
            activeProvider = prefs.activeProvider,
            language = prefs.language,
            modelsByProvider = prefs.modelsByProvider,
            customBaseUrl = prefs.customBaseUrl,
            useGeminiLive = prefs.useGeminiLive,
            autoSpeakReplies = prefs.autoSpeakReplies,
            selectedVoice = prefs.selectedVoice,
            githubRepo = prefs.githubRepo,
            githubTokenMask = runtime.githubTokenMask,
            hasKeyByProvider = runtime.hasKeyByProvider,
            maskedKeysByProvider = runtime.maskedKeysByProvider,
            hasKeyBySlot = runtime.hasKeyBySlot,
            maskedKeysBySlot = runtime.maskedKeysBySlot,
            memoryNotes = notes,
            chatMessages = messages,
            streamingReply = runtime.streamingReply,
            voiceState = runtime.voiceState,
            partialTranscript = runtime.partialTranscript,
            audioAmplitude = runtime.audioAmplitude,
            statusBanner = runtime.statusBanner,
            errorMessage = runtime.errorMessage,
            updateCheckResult = runtime.updateCheckResult,
            pendingUpdateDownloadUrl = runtime.pendingUpdateDownloadUrl,
            liveStatusDetail = runtime.liveStatusDetail,
            diagnosticLogs = runtime.diagnosticLogs,
            isRunningDiagnostics = runtime.isRunningDiagnostics,
            networkLabel = runtime.networkLabel,
            isOnline = runtime.isOnline,
            isCameraLiveActive = runtime.isCameraLiveActive,
            useFrontCamera = runtime.useFrontCamera,
            isScreenSharing = screenSharing,
            toastMessage = runtime.toastMessage,
            speakerVerification = verification,
            resourceCenter = resources,
            missingResourcePrompt = runtime.missingResourcePrompt,
            wakeWordEnabled = prefs.wakeWordEnabled,
            isWakeWordStandby = runtime.isWakeWordStandby,
            isHandsFreeSession = runtime.isHandsFreeSession,
            lastRecognitionEvent = runtime.lastRecognitionEvent,
            lastHeardPhrase = runtime.lastHeardPhrase,
            lastHeardMatched = runtime.lastHeardMatched,
            lastHeardScore = runtime.lastHeardScore,
            isStrangerRejected = runtime.isStrangerRejected,
            strangerRejectedSeq = runtime.strangerRejectedSeq,
            isLiveSpeaking = runtime.isLiveSpeaking,
            isSilenced = runtime.isSilenced,
            isVoiceCheckPausedForSpeech = runtime.isVoiceCheckPausedForSpeech,
            noiseSuppressionEnabled = prefs.noiseSuppressionEnabled,
            bargeInEnabled = prefs.bargeInEnabled,
            floatingOrbEnabled = prefs.floatingOrbEnabled,
            floatingOrbSizeDp = prefs.floatingOrbSizeDp,
            appIconChoice = prefs.appIconChoice,
            mayaBubbleSizeDp = prefs.mayaBubbleSizeDp,
            offlineModeEnabled = prefs.offlineModeEnabled,
            offlineWifiOnly = prefs.offlineWifiOnly,
            offlineAsrUrl = prefs.offlineAsrUrl,
            offlineAsrSha256 = prefs.offlineAsrSha256,
            offlineTtsUrl = prefs.offlineTtsUrl,
            offlineTtsSha256 = prefs.offlineTtsSha256,
            floatingOrbXFraction = prefs.floatingOrbXFraction,
            floatingOrbYOffsetDp = prefs.floatingOrbYOffsetDp,
            lastEnrolledVersionCode = prefs.lastEnrolledVersionCode,
            customModelUrl = prefs.customModelUrl,
            customModelSha256 = prefs.customModelSha256,
            phoneControl = prefs.phoneControl,
            isAccessibilityLockEnabled = runtime.isAccessibilityLockEnabled,
            pendingDisambiguationContacts = runtime.pendingDisambiguationContacts,
            personalMemoryItems = personalItems,
            onlineSearchPastEventsEnabled = prefs.onlineSearchPastEventsEnabled,
            onlineSearchPersonNewsEnabled = prefs.onlineSearchPersonNewsEnabled,
            onlineSearchGeneralEnabled = prefs.onlineSearchGeneralEnabled,
            confirmedMemoryCategories = prefs.confirmedMemoryCategories,
            externalApis = prefs.externalApis,
            externalApiKeyMasks = prefs.externalApis.associate { it.id to keyVault.getExternalApiKeyMask(it.id) },
            pendingListPicker = runtime.pendingListPicker,
            pendingFirstTimeConfirm = runtime.pendingFirstTimeConfirm,
            pendingEmotionHint = runtime.pendingEmotionHint,
            pendingOnlineNewsConfirm = runtime.pendingOnlineNewsConfirm,
            activePersona = prefs.activePersona,
            mayaConfig = prefs.mayaConfig,
            mayaElevenLabsKeyMask = runtime.mayaElevenLabsKeyMask,
            recurringRequests = runtime.recurringRequests,
            memoryJsonCount = runtime.memoryJsonCount,
            pendingMemoryConfirm = runtime.pendingMemoryConfirm,
            crowdModeEnabled = prefs.crowdModeEnabled,
            sharedMemoryEnabled = prefs.sharedMemoryEnabled,
            ttsError = runtime.ttsError,
            previewingMayaStyleId = runtime.previewingMayaStyleId,
            startupModelAction = com.example.voice.verification.StartupModelDownloadPolicy.evaluate(
                isModelPresent = verification.isModelPresent,
                isOnline = runtime.isOnline,
                isMetered = EthernetAwareHttpFactory.isMeteredConnection(getApplication()),
                isDownloading = verification.isDownloadingModel,
                userDeferredThisSession = runtime.modelDownloadDeferred
            ),
            modelDownloadDeferred = runtime.modelDownloadDeferred,
            activeVoiceMode = runtime.activeVoiceMode,
            weakInternetClearVoiceEnabled = prefs.weakInternetClearVoiceEnabled,
            speakingAloneEnabled = prefs.speakingAloneEnabled,
            enrollmentSentenceLengthMode = prefs.enrollmentSentenceLengthMode,
            pendingUncertainVoicePrompt = runtime.pendingUncertainVoicePrompt,
            enrollmentVerifiedCount = runtime.enrollmentVerifiedCount,
            enrollmentTotalTarget = com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET,
            enrollmentMilestoneMessage = runtime.enrollmentMilestoneMessage,
            enrollmentLastFailureReason = runtime.enrollmentLastFailureReason,
            enrollmentSkipped = runtime.enrollmentSkipped,
            incompleteSpeechPending = runtime.incompleteSpeechPending,
            capabilities = runtime.capabilities,
            musicFolderUri = prefs.musicFolderUri,
            musicSavedUrls = com.example.music.MusicUrlPolicy.decodeLinks(prefs.musicSavedUrlsJson),
            musicPauseSeconds = prefs.musicPauseSeconds,
            musicMuteMicDuringAds = prefs.musicMuteMicDuringAds,
            notificationAccessGranted = runtime.notificationAccessGranted,
            localMusicTracks = runtime.localMusicTracks,
            activeTrackTitle = runtime.activeTrackTitle,
            isLocalMusicPlaying = runtime.isLocalMusicPlaying,
            isLocalMusicPaused = runtime.isLocalMusicPaused,
            localMusicError = runtime.localMusicError,
            activeMiniWebUrl = runtime.activeMiniWebUrl,
            activeMiniWebTitle = runtime.activeMiniWebTitle,
            isMiniWebPausedTemp = runtime.isMiniWebPausedTemp,
            miniWebPauseCountdownSec = runtime.miniWebPauseCountdownSec,
            isAdDetectedInWeb = runtime.isAdDetectedInWeb,
            isMicMutedForAd = runtime.isMicMutedForAd,
            miniWebControlReady = runtime.miniWebControlReady,
            miniWebResetReason = runtime.miniWebResetReason,
            liveTranscriptMessages = runtime.liveTranscriptMessages,
            liveTranscriptMissing = runtime.liveTranscriptMissing,
            liveTranscriptOpen = runtime.liveTranscriptOpen,
            customWakeWords = prefs.customWakeWords,
            activeIndicatorEnabled = prefs.activeIndicatorEnabled,
            activeIndicatorXFraction = prefs.activeIndicatorXFraction,
            activeIndicatorYFraction = prefs.activeIndicatorYFraction,
            todayUsageCount = runtime.todayUsageCount,
            recentUsageDays = runtime.recentUsageDays,
            setupPopupDeferred = runtime.setupPopupDeferred,
            setupForcedOpen = runtime.setupForcedOpen,
            setupSelectedAi = runtime.setupSelectedAi,
            setupIsVerifying = runtime.setupIsVerifying,
            setupErrorMessage = runtime.setupErrorMessage,
            isBatteryUnrestricted = runtime.isBatteryUnrestricted
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = JarvisUiState(
            hasKeyByProvider = runtimeState.value.hasKeyByProvider,
            maskedKeysByProvider = runtimeState.value.maskedKeysByProvider,
            hasKeyBySlot = runtimeState.value.hasKeyBySlot,
            maskedKeysBySlot = runtimeState.value.maskedKeysBySlot,
            githubTokenMask = runtimeState.value.githubTokenMask,
            networkLabel = runtimeState.value.networkLabel,
            isOnline = runtimeState.value.isOnline,
            speakerVerification = speakerVerifier.state.value,
            resourceCenter = resourceManager.state.value
        )
    )

    private val wakeWordController: WakeWordController by lazy {
        WakeWordController(
            context = application,
            speakerVerifier = speakerVerifier,
            isAssistantSpeakingProvider = {
                voiceController.isSpeaking() || runtimeState.value.isLiveSpeaking
            },
            onWakeDetected = { phrase ->
                viewModelScope.launch(Dispatchers.Main) {
                    handleWakePhraseTriggered(phrase)
                }
            },
            onStatusUpdate = { status ->
                viewModelScope.launch(Dispatchers.Main) {
                    runtimeState.update {
                        it.copy(lastRecognitionEvent = status, liveStatusDetail = status)
                    }
                }
            },
            onAmplitudeChanged = { amp ->
                val safeAmp = VoiceController.sanitizeAmplitude(amp)
                runtimeState.update { state ->
                    if (state.isWakeWordStandby && state.voiceState == VoiceSessionState.IDLE) {
                        state.copy(audioAmplitude = safeAmp)
                    } else {
                        state
                    }
                }
            },
            onSpeechHeard = { note ->
                viewModelScope.launch(Dispatchers.Main) {
                    appendDiagnostic(note)
                }
            },
            onHeardTranscript = { transcript, verifiedAccepted, score, capturedSamples ->
                lastWakeCapturedSamples = capturedSamples
                viewModelScope.launch(Dispatchers.Main) {
                    recordHeardPhrase(transcript, verifiedAccepted, score)
                    if (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() ||
                        PhoneCommandParser.parse(transcript) != null
                    ) {
                        if (BengaliCommandDictionary.classifyCommand(transcript) !=
                            BengaliCommandDictionary.CommandKind.WAKE_HEY_JARVIS
                        ) {
                            tryExecuteVerifiedPhoneCommand(
                                transcript = transcript,
                                audioSamples = capturedSamples,
                                alreadyVerifiedScore = score,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = false
                            )
                        }
                    }
                }
            },
            onStrangerRejected = { score, threshold ->
                viewModelScope.launch(Dispatchers.Main) {
                    markStrangerRejected(score, threshold)
                }
            },
            onVoiceLockCommandDetected = { kind, _, alreadyVerifiedAccepted, _ ->
                viewModelScope.launch(Dispatchers.Main) {
                    val enable = kind == BengaliCommandDictionary.CommandKind.ENABLE_ONLY_MY_VOICE
                    handleVoiceLockCommand(
                        enable = enable,
                        alreadyVerified = alreadyVerifiedAccepted == true,
                        fromLiveVoice = false,
                        fromTapSpeechRecognizer = false
                    )
                }
            },
            onTranscribeFallbackWav = { wavBytes, lang ->
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                    null
                } else {
                    val geminiKey = keyVault.getApiKey(AiProvider.GEMINI)
                    if (geminiKey.isNotBlank() && EthernetAwareHttpFactory.isInternetAvailable(getApplication())) {
                        runBlocking(Dispatchers.IO) {
                            withTimeoutOrNull(7500L) {
                                aiClient.transcribeVoiceCommandAudio(geminiKey, wavBytes, lang.code).getOrNull()
                            }
                        }
                    } else {
                        null
                    }
                }
            },
            onError = { err ->
                viewModelScope.launch(Dispatchers.Main) {
                    appendDiagnostic("Wake error: $err")
                    runtimeState.update {
                        it.copy(
                            isWakeWordStandby = false,
                            errorMessage = err,
                            lastRecognitionEvent = err
                        )
                    }
                }
            }
        )
    }

    init {
        AppStrings.init(getApplication())
        ScreenFrameBus.onFrameCaptured = { bytes ->
            liveVoiceController.sendImageFrame(bytes)
        }
        // Preload speaker ONNX model early in background so first verification is instantaneous
        viewModelScope.launch(Dispatchers.Default) {
            try {
                if (speakerVerifier.state.value.isModelPresent) {
                    speakerVerifier.preloadModel()
                }
            } catch (_: Throwable) {
            }
        }
        refreshAccessibilityLockStatus()
        // Hydrate Room and UI from persistent filesDir/memory.json on startup (+ one-time legacy migration)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!latestPrefsSnapshot.memoryMigrationV227Done) {
                    val migrated = memoryFileStore.migrateLegacyMemoryFiles()
                    prefsRepo.setMemoryMigrationV227Done(true)
                    if (migrated > 0) {
                        appendDiagnostic("Migrated $migrated legacy memory entries into filesDir/memory.json")
                    }
                }
                val disk = memoryFileStore.load()
                val existingNotes = repository.getAllNotesSnapshot()
                val existingNoteKeys = existingNotes.mapTo(mutableSetOf()) { it.content.trim().lowercase(Locale.ROOT) }
                disk.notes.forEach { n ->
                    if (existingNoteKeys.add(n.content.trim().lowercase(Locale.ROOT))) {
                        repository.addNote(n.content, source = n.source, ownerPersona = n.ownerPersona)
                    }
                }
                val existingPersonal = repository.getAllPersonalMemorySnapshot()
                val existingPersonalKeys = existingPersonal.mapTo(mutableSetOf()) {
                    "${it.listName}|${it.text.trim().lowercase(Locale.ROOT)}"
                }
                disk.personalItems.forEach { p ->
                    val k = "${p.listName}|${p.text.trim().lowercase(Locale.ROOT)}"
                    if (existingPersonalKeys.add(k)) {
                        repository.addPersonalMemoryItem(
                            text = p.text,
                            listType = PersonalMemoryListType.fromKey(p.listName),
                            polarity = p.polarity,
                            source = p.source,
                            language = p.language,
                            optionalLink = p.optionalLink,
                            ownerPersona = p.ownerPersona
                        )
                    }
                }
                val mergedNotes = repository.getAllNotesSnapshot()
                val mergedPersonal = repository.getAllPersonalMemorySnapshot()
                val mergedSnapshot = MemoryJsonSnapshot(
                    notes = mergedNotes,
                    personalItems = mergedPersonal,
                    recurringRequests = disk.recurringRequests
                )
                memoryFileStore.saveAtomic(mergedSnapshot)
                memoryFileHydrated = true
                runtimeState.update {
                    it.copy(
                        recurringRequests = disk.recurringRequests,
                        memoryJsonCount = mergedSnapshot.totalCount
                    )
                }
            } catch (_: Throwable) {
                memoryFileHydrated = true
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                combine(
                    repository.allNotesFlow,
                    repository.allPersonalMemoryFlow
                ) { notes, personal ->
                    notes to personal
                }.collect { (notes, personal) ->
                    if (!memoryFileHydrated) return@collect
                    val recurring = runtimeState.value.recurringRequests
                    val snapshot = MemoryJsonSnapshot(
                        notes = notes,
                        personalItems = personal,
                        recurringRequests = recurring
                    )
                    memoryFileStore.saveAtomic(snapshot)
                    runtimeState.update { it.copy(memoryJsonCount = snapshot.totalCount) }
                }
            } catch (_: Throwable) {
            }
        }
        LiveVoiceServiceBus.onStopLiveRequested = {
            viewModelScope.launch(Dispatchers.Main) {
                lastStopWasUserEnd = true
                prefsRepo.setWakeWordEnabled(false)
                wakeWordController.stopStandbyAndWait()
                liveVoiceController.stopSession(notifyEnded = true)
                runtimeState.update {
                    it.copy(
                        isWakeWordStandby = false,
                        isHandsFreeSession = false,
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                        liveTranscriptMissing = false
                    )
                }
            }
        }
        FloatingOrbBus.onOrbTapped = {
            viewModelScope.launch(Dispatchers.Main) {
                onMicTapped(
                    hasAudioPermission = LiveVoiceServiceBus.hasMicrophonePermission(getApplication()),
                    onRequestPermission = {}
                )
            }
        }
        FloatingOrbBus.onOrbPositionChanged = { xFraction, yOffsetDp ->
            viewModelScope.launch {
                prefsRepo.setFloatingOrbPosition(xFraction, yOffsetDp)
            }
        }
        viewModelScope.launch {
            try {
                runtimeState.collect { runtime ->
                    val prefs = latestPrefsSnapshot
                    val isSpeakingNow = runtime.voiceState == VoiceSessionState.SPEAKING || runtime.isLiveSpeaking
                    if (isSpeakingNow != lastAssistantSpeakingState) {
                        lastAssistantSpeakingState = isSpeakingNow
                        handleAssistantSpeakingTransitionForMusic(isSpeakingNow)
                    }
                    FloatingOrbBus.updateState { current ->
                        current.copy(
                            amplitude = runtime.audioAmplitude,
                            isSpeaking = isSpeakingNow,
                            isListening = runtime.voiceState == VoiceSessionState.LISTENING || runtime.voiceState == VoiceSessionState.LIVE_ACTIVE,
                            isThinking = runtime.voiceState == VoiceSessionState.THINKING,
                            isVoiceRejected = runtime.isStrangerRejected,
                            contentDescription = AppStrings.get(prefs.language, R.string.str_floating_orb_content_desc)
                        )
                    }
                    val isLiveNow = runtime.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                        runtime.voiceState == VoiceSessionState.LIVE_CONNECTING
                    if (isLiveNow != FloatingOrbBus.isLiveOrWakeTriggered) {
                        FloatingOrbBus.setLiveOrWakeState(getApplication(), isLiveNow)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        viewModelScope.launch {
            var announcedHalf = false
            var announcedReady = false
            apkUpdater.state.collect { updState ->
                val state = uiState.value
                when (updState) {
                    is ApkUpdateUiState.Idle -> {
                        announcedHalf = false
                        announcedReady = false
                    }
                    is ApkUpdateUiState.Downloading -> {
                        val pct = (updState.progress * 100f).toInt()
                        if (!announcedHalf && pct >= 50) {
                            announcedHalf = true
                            val milestoneText = AppStrings.get(state.language, R.string.update_progress_milestone_fmt, 50)
                            runtimeState.update { it.copy(statusBanner = milestoneText) }
                            if (state.autoSpeakReplies) {
                                speakAsActivePersona(milestoneText, state)
                            }
                        }
                    }
                    is ApkUpdateUiState.ReadyToInstall,
                    is ApkUpdateUiState.NeedsInstallPermission -> {
                        if (!announcedReady) {
                            announcedReady = true
                            val check = state.updateCheckResult
                            val changelog = if (check is UpdateCheckResult.UpdateAvailable) {
                                if (state.language == AppLanguage.BENGALI) {
                                    check.changelogBn.ifBlank { check.changelogEn }
                                } else {
                                    check.changelogEn.ifBlank { check.changelogBn }
                                }
                            } else {
                                ""
                            }.trim()
                            val readySpeech = if (changelog.isNotEmpty()) {
                                AppStrings.get(state.language, R.string.update_ready_changelog_fmt, changelog)
                            } else {
                                AppStrings.get(state.language, R.string.update_ready_no_changelog)
                            }
                            runtimeState.update { it.copy(statusBanner = readySpeech, toastMessage = readySpeech) }
                            if (state.autoSpeakReplies) {
                                speakAsActivePersona(readySpeech, state)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            try {
                var initialPositionApplied = false
                prefsRepo.preferencesFlow.collect { prefs ->
                    latestPrefsSnapshot = prefs
                    wakeWordController.noiseSuppressionEnabled = prefs.noiseSuppressionEnabled
                    wakeWordController.customWakeWords = prefs.customWakeWords
                    wakeWordController.onDeviceOnlyWakeMode = true
                    liveVoiceController.noiseSuppressionEnabled = prefs.noiseSuppressionEnabled
                    liveVoiceController.bargeInEnabled = prefs.bargeInEnabled
                    liveVoiceController.crowdModeEnabled = prefs.crowdModeEnabled
                    speakerVerifier.speakingAloneLearningEnabled = prefs.speakingAloneEnabled
                    val storedProgress = speakerVerifier.state.value.enrollmentProgressCount
                    val resolvedCount = maxOf(enrollmentEmbeddingsList.size, storedProgress)
                    if (speakerVerifier.state.value.hasVoiceprint && runtimeState.value.enrollmentVerifiedCount < resolvedCount) {
                        runtimeState.update { it.copy(enrollmentVerifiedCount = resolvedCount) }
                    }
                    speakerVerifier.autoEnrollmentIncomplete =
                        resolvedCount < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
                    musicStateMachine.onMuteMicDuringAdsChanged(prefs.musicMuteMicDuringAds)
                    if (prefs.musicFolderUri != lastScannedMusicFolderUri) {
                        lastScannedMusicFolderUri = prefs.musicFolderUri
                        if (prefs.musicFolderUri.isNotBlank()) {
                            viewModelScope.launch(Dispatchers.IO) {
                                val scan = localMusicRepo.scanFolderWithResult(prefs.musicFolderUri)
                                runtimeState.update {
                                    it.copy(
                                        localMusicTracks = scan.tracks,
                                        localMusicError = scan.errorMessage
                                    )
                                }
                            }
                        } else {
                            runtimeState.update {
                                it.copy(localMusicTracks = emptyList(), localMusicError = null)
                            }
                        }
                    }
                    refreshCapabilities()
                    speakerVerifier.onUncertainVoiceSample = { embedding, score ->
                        viewModelScope.launch(Dispatchers.Main) {
                            val now = System.currentTimeMillis()
                            if (com.example.voice.SpeakingAlonePolicy.shouldPromptUncertain(
                                    speakingAloneEnabled = latestPrefsSnapshot.speakingAloneEnabled,
                                    score = score,
                                    lastPromptAtMs = lastUncertainPromptAtMs,
                                    nowMs = now
                                )
                            ) {
                                val turnKey = "adaptive_${now}_${++uncertainTurnSeq}"
                                if (uncertainPromptDeduper.tryMarkPrompted(turnKey)) {
                                    lastUncertainPromptAtMs = now
                                    pendingUncertainVoiceEmbedding = embedding
                                    pendingUncertainVoiceTurnId = turnKey
                                    pendingUncertainVoiceScore = score
                                    pendingUncertainVoiceSource = "AdaptiveCheck"
                                    pendingUncertainVoiceForEnrollment =
                                        uiState.value.enrollmentVerifiedCount < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
                                    runtimeState.update { it.copy(pendingUncertainVoicePrompt = true) }
                                }
                            }
                        }
                    }
                    FloatingOrbBus.updateState { current ->
                        current.copy(
                            sizeDp = prefs.floatingOrbSizeDp,
                            xFraction = if (!initialPositionApplied) prefs.floatingOrbXFraction else current.xFraction,
                            yOffsetDp = if (!initialPositionApplied) prefs.floatingOrbYOffsetDp else current.yOffsetDp,
                            contentDescription = AppStrings.get(prefs.language, R.string.str_floating_orb_content_desc)
                        )
                    }
                    initialPositionApplied = true
                    FloatingOrbBus.syncService(getApplication(), prefs.floatingOrbEnabled)
                    if (prefs.wakeWordEnabled) {
                        val runtime = runtimeState.value
                        if (!isEnrollmentActive &&
                            LiveVoiceServiceBus.hasMicrophonePermission(getApplication()) &&
                            runtime.voiceState == VoiceSessionState.IDLE &&
                            !runtime.isHandsFreeSession &&
                            !resumeWakeAfterGoodbye &&
                            activeSendJob?.isActive != true &&
                            !voiceController.isSpeaking() &&
                            !wakeWordController.isRunning()
                        ) {
                            startWakeWordStandbyIfAllowed(
                                language = prefs.language,
                                wakeEnabledOverride = true
                            )
                        }
                    } else if (wakeWordController.isRunning() || runtimeState.value.isWakeWordStandby) {
                        wakeWordController.stopStandbyAndWait()
                        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
                        runtimeState.update {
                            it.copy(isWakeWordStandby = false, isHandsFreeSession = false)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        registerNetworkMonitor()
        viewModelScope.launch {
            com.example.music.MediaPlaybackBus.state.collect { media ->
                runtimeState.update { cur ->
                    cur.copy(
                        isLocalMusicPlaying = media.isPlaying,
                        isLocalMusicPaused = media.isPaused,
                        activeTrackTitle = media.currentTrackTitle,
                        localMusicError = media.lastError ?: cur.localMusicError.takeIf { media.isPreparing || media.currentTrackUri == null }
                    )
                }
                val voiceState = runtimeState.value.voiceState
                val statusLabel = when {
                    media.isPlaying && !media.currentTrackTitle.isNullOrBlank() -> "Playing: ${media.currentTrackTitle}"
                    voiceState == VoiceSessionState.LISTENING -> "Listening"
                    voiceState == VoiceSessionState.LIVE_CONNECTING -> "Connecting"
                    voiceState == VoiceSessionState.LIVE_ACTIVE -> "Listening"
                    voiceState == VoiceSessionState.THINKING -> "Thinking"
                    voiceState == VoiceSessionState.SPEAKING -> "Speaking"
                    media.isPaused && !media.currentTrackTitle.isNullOrBlank() -> "Paused: ${media.currentTrackTitle}"
                    else -> "Idle"
                }
                com.example.diagnostics.JarvisTerminalLog.setState(statusLabel)
            }
        }
        try {
            appendDiagnostic("App v${BuildConfig.VERSION_NAME} (${EthernetAwareHttpFactory.describeActiveNetwork(application)})")
        } catch (_: Throwable) {
        }
        try {
            checkForUpdates(autoDownloadIfAvailable = false)
        } catch (_: Throwable) {
        }
        viewModelScope.launch {
            try {
                if (EthernetAwareHttpFactory.isInternetAvailable(getApplication())) {
                    resourceManager.syncCatalogFromGithub(uiState.value.githubRepo)
                    resourceManager.syncBengaliDictionaryFromGithub(uiState.value.githubRepo)
                }
            } catch (_: Throwable) {
            }
        }
        evaluateFirstLaunchModelDownload()
    }

    private fun refreshConnectivitySnapshot() {
        val app = getApplication<Application>()
        val online = EthernetAwareHttpFactory.isInternetAvailable(app)
        val label = EthernetAwareHttpFactory.describeActiveNetwork(app)
        runtimeState.update { it.copy(isOnline = online, networkLabel = label) }
    }

    private fun registerNetworkMonitor() {
        try {
            val cm = getApplication<Application>()
                .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    viewModelScope.launch(Dispatchers.Main) { refreshConnectivitySnapshot() }
                }

                override fun onLost(network: Network) {
                    viewModelScope.launch(Dispatchers.Main) { refreshConnectivitySnapshot() }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: android.net.NetworkCapabilities
                ) {
                    viewModelScope.launch(Dispatchers.Main) { refreshConnectivitySnapshot() }
                }
            }
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (_: Exception) {
        }
    }

    private fun appendDiagnostic(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$time] $message"
        val app = getApplication<Application>()
        com.example.diagnostics.JarvisTerminalLog.recordClassified(message)
        runtimeState.update { state ->
            val updated = (state.diagnosticLogs + entry).takeLast(14)
            val media = com.example.music.MediaPlaybackBus.state.value
            val statusLabel = when {
                media.isPlaying && !media.currentTrackTitle.isNullOrBlank() -> "Playing: ${media.currentTrackTitle}"
                state.voiceState == VoiceSessionState.LISTENING -> "Listening"
                state.voiceState == VoiceSessionState.LIVE_CONNECTING -> "Connecting"
                state.voiceState == VoiceSessionState.LIVE_ACTIVE -> "Listening"
                state.voiceState == VoiceSessionState.THINKING -> "Thinking"
                state.voiceState == VoiceSessionState.SPEAKING -> "Speaking"
                media.isPaused && !media.currentTrackTitle.isNullOrBlank() -> "Paused: ${media.currentTrackTitle}"
                else -> "Idle"
            }
            com.example.diagnostics.JarvisTerminalLog.setState(statusLabel)
            state.copy(
                diagnosticLogs = updated,
                liveStatusDetail = message,
                lastRecognitionEvent = message,
                isOnline = EthernetAwareHttpFactory.isInternetAvailable(app),
                networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(app)
            )
        }
    }

    private val voiceController: VoiceController by lazy {
        VoiceController(
            context = application,
            speakerVerifier = speakerVerifier,
            onPartialResult = { partial ->
                viewModelScope.launch(Dispatchers.Main) {
                    micSignalObservedInTurn = true
                    voiceStartupWatchdogJob?.cancel()
                    val normalized = BengaliCommandDictionary.normalizeTranscriptForAssistant(partial)
                    val ctrlCmd = com.example.voice.LiveSilenceAndFarewellPolicy.classify(normalized)
                    when {
                        ctrlCmd == com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF -> {
                            handleFarewellMicOff(speakGoodbye = true)
                        }
                        ctrlCmd == com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON &&
                            !runtimeState.value.isSilenced -> {
                            enterSilenceMode()
                        }
                        WakePhraseMatcher.isSleepPhrase(normalized) -> {
                            handleFarewellMicOff(speakGoodbye = true)
                        }
                        !runtimeState.value.isSilenced -> {
                            runtimeState.update { it.copy(partialTranscript = normalized) }
                        }
                    }
                }
            },
            onFinalResult = { transcript ->
                viewModelScope.launch(Dispatchers.Main) {
                    micSignalObservedInTurn = true
                    voiceStartupWatchdogJob?.cancel()
                    val normalized = BengaliCommandDictionary.normalizeTranscriptForAssistant(transcript)
                    when (com.example.voice.LiveSilenceAndFarewellPolicy.classify(normalized)) {
                        com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF -> {
                            handleFarewellMicOff(speakGoodbye = true)
                            return@launch
                        }
                        com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON -> {
                            enterSilenceMode()
                            return@launch
                        }
                        com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_OFF -> {
                            if (runtimeState.value.isSilenced) {
                                exitSilenceMode()
                            }
                            return@launch
                        }
                        null -> {
                            if (runtimeState.value.isSilenced) {
                                val wakeMatch = com.example.voice.LiveSilenceAndFarewellPolicy.matchWakeWord(
                                    normalized,
                                    uiState.value.customWakeWords
                                )
                                if (wakeMatch != null) {
                                    com.example.voice.LiveSilenceAndFarewellPolicy.logWakeWordHeard(
                                        wakeMatch.matchedWord,
                                        "VoiceController.onFinalResult"
                                    )
                                    exitSilenceMode(trailingQuestion = wakeMatch.trailingText)
                                }
                                // Stay silent while keeping mic open until wake word or resume phrase
                                return@launch
                            }
                        }
                    }
                    val capturedSamples = voiceController.getLastCapturedSamples()
                    val verifiedInTurn = if (speakerVerifier.shouldGateSpeech()) true else null
                    recordHeardPhrase(normalized, verifiedInTurn)
                    if (uiState.value.speakingAloneEnabled &&
                        !isEnrollmentActive &&
                        uiState.value.enrollmentVerifiedCount < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
                    ) {
                        tryAutoEnrollFromConversation("VoiceController", capturedSamples)
                    }

                    // v2.31: Intercept music voice commands for BOTH Jarvis & Maya
                    val musicCmd = com.example.music.MusicVoiceCommandParser.parse(normalized)
                    if (musicCmd != null) {
                        handleMusicVoiceCommand(musicCmd, speakReply = true, fromLiveVoice = false)
                        return@launch
                    }

                    when (BengaliCommandDictionary.classifyCommand(normalized)) {
                        BengaliCommandDictionary.CommandKind.SLEEP_BYE_JARVIS -> {
                            handleFarewellMicOff(speakGoodbye = true)
                            return@launch
                        }
                        BengaliCommandDictionary.CommandKind.ENABLE_ONLY_MY_VOICE -> {
                            runtimeState.update {
                                it.copy(
                                    partialTranscript = "",
                                    audioAmplitude = 0f,
                                    voiceState = VoiceSessionState.IDLE
                                )
                            }
                            handleVoiceLockCommand(
                                enable = true,
                                alreadyVerified = verifiedInTurn == true,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = verifiedInTurn != true
                            )
                            return@launch
                        }
                        BengaliCommandDictionary.CommandKind.DISABLE_ONLY_MY_VOICE -> {
                            runtimeState.update {
                                it.copy(
                                    partialTranscript = "",
                                    audioAmplitude = 0f,
                                    voiceState = VoiceSessionState.IDLE
                                )
                            }
                            handleVoiceLockCommand(
                                enable = false,
                                alreadyVerified = verifiedInTurn == true,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = verifiedInTurn != true
                            )
                            return@launch
                        }
                        else -> Unit
                    }

                    if (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() ||
                        PhoneCommandParser.parse(normalized) != null
                    ) {
                        runtimeState.update {
                            it.copy(
                                partialTranscript = "",
                                audioAmplitude = 0f,
                                voiceState = VoiceSessionState.IDLE
                            )
                        }
                        tryExecuteVerifiedPhoneCommand(
                            transcript = normalized,
                            audioSamples = capturedSamples,
                            alreadyVerifiedScore = if (verifiedInTurn == true) {
                                speakerVerifier.state.value.lastSimilarityScore
                            } else {
                                null
                            },
                            fromLiveVoice = false,
                            fromTapSpeechRecognizer = verifiedInTurn != true
                        )
                        return@launch
                    }

                    runtimeState.update {
                        it.copy(
                            partialTranscript = "",
                            audioAmplitude = 0f,
                            voiceState = VoiceSessionState.IDLE
                        )
                    }
                    sendMessage(normalized, fromVoice = true, voiceVerifiedInTurn = verifiedInTurn == true)
                }
            },
            onVerifiedAudioCaptured = { wavBytes, pcmBytes ->
                viewModelScope.launch(Dispatchers.Main) {
                    micSignalObservedInTurn = true
                    voiceStartupWatchdogJob?.cancel()
                    handleVerifiedVoiceAudio(wavBytes, pcmBytes)
                }
            },
            onVerificationRejected = {
                viewModelScope.launch(Dispatchers.Main) {
                    micSignalObservedInTurn = true
                    voiceStartupWatchdogJob?.cancel()
                    val shouldResumeStandby = uiState.value.wakeWordEnabled && !isEnrollmentActive
                    runtimeState.update {
                        it.copy(
                            partialTranscript = "",
                            audioAmplitude = 0f,
                            voiceState = VoiceSessionState.IDLE,
                            isHandsFreeSession = false
                        )
                    }
                    if (shouldResumeStandby) {
                        delay(350)
                        startWakeWordStandbyIfAllowed()
                    }
                }
            },
            onStrangerRejected = { score, threshold ->
                viewModelScope.launch(Dispatchers.Main) {
                    markStrangerRejected(score, threshold)
                }
            },
            onRmsChanged = { amp ->
                val safeAmp = VoiceController.sanitizeAmplitude(amp)
                if (safeAmp > 0.005f) {
                    micSignalObservedInTurn = true
                }
                runtimeState.update { it.copy(audioAmplitude = safeAmp) }
            },
            onRecognitionError = { message ->
                viewModelScope.launch(Dispatchers.Main) {
                    voiceStartupWatchdogJob?.cancel()
                    appendDiagnostic("Speech error: $message")
                    val wasHandsFree = runtimeState.value.isHandsFreeSession
                    val isBenignSilence = message.contains("No speech detected", ignoreCase = true) ||
                        message.contains("Listening timed out", ignoreCase = true)
                    val shownError = if (wasHandsFree && isBenignSilence) null else message
                    runtimeState.update {
                        it.copy(
                            voiceState = VoiceSessionState.IDLE,
                            partialTranscript = "",
                            audioAmplitude = 0f,
                            isHandsFreeSession = false,
                            errorMessage = shownError,
                            lastRecognitionEvent = message
                        )
                    }
                    if (uiState.value.wakeWordEnabled && !isEnrollmentActive && isBenignSilence) {
                        delay(450)
                        startWakeWordStandbyIfAllowed()
                    } else if (uiState.value.wakeWordEnabled && !isEnrollmentActive && !shownError.isNullOrBlank()) {
                        // Do not hijack mic immediately on serious hardware error unless user taps again
                        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
                    }
                }
            },
            onSpeakingStateChanged = { speaking ->
                viewModelScope.launch(Dispatchers.Main) {
                    val streamActive = activeSendJob?.isActive == true
                    val bargePolicy = com.example.voice.CrowdModeBargeInPolicy.evaluate(
                        crowdModeEnabled = latestPrefsSnapshot.crowdModeEnabled,
                        speakerLockActive = speakerVerifier.shouldGateSpeech()
                    )
                    runtimeState.update { state ->
                        val nextVoiceState = when {
                            speaking -> VoiceSessionState.SPEAKING
                            !streamActive && (state.voiceState == VoiceSessionState.SPEAKING || state.voiceState == VoiceSessionState.THINKING) -> VoiceSessionState.IDLE
                            else -> state.voiceState
                        }
                        state.copy(
                            voiceState = nextVoiceState,
                            previewingMayaStyleId = if (speaking) state.previewingMayaStyleId else null,
                            isVoiceCheckPausedForSpeech = speaking &&
                                latestPrefsSnapshot.bargeInEnabled &&
                                bargePolicy.pauseVoiceCheckWhileSpeaking
                        )
                    }
                    if (speaking) {
                        val canBargeIn = latestPrefsSnapshot.bargeInEnabled &&
                            !isEnrollmentActive &&
                            !liveVoiceController.isLiveActive() &&
                            LiveVoiceServiceBus.hasMicrophonePermission(getApplication())
                        if (canBargeIn) {
                            wakeWordController.stopStandbyAndWait()
                            bargeInListener.crowdModeEnabled = latestPrefsSnapshot.crowdModeEnabled
                            bargeInListener.start()
                        }
                    } else {
                        bargeInListener.stop()
                    }
                    if (!speaking && !streamActive) {
                        if (resumeWakeAfterGoodbye && !farewellManualRestartRequired) {
                            resumeWakeAfterGoodbye = false
                            delay(300)
                            startWakeWordStandbyIfAllowed()
                        } else if (runtimeState.value.isHandsFreeSession &&
                            !farewellManualRestartRequired &&
                            runtimeState.value.voiceState == VoiceSessionState.IDLE
                        ) {
                            // Continue hands-free conversation turn-by-turn until farewell/stop
                            delay(320)
                            if (runtimeState.value.isHandsFreeSession &&
                                !farewellManualRestartRequired &&
                                runtimeState.value.voiceState == VoiceSessionState.IDLE &&
                                activeSendJob?.isActive != true &&
                                !voiceController.isSpeaking()
                            ) {
                                startVoiceCapture()
                            }
                        } else if (uiState.value.wakeWordEnabled &&
                            !farewellManualRestartRequired &&
                            runtimeState.value.voiceState == VoiceSessionState.IDLE &&
                            !runtimeState.value.isHandsFreeSession &&
                            activeSendJob?.isActive != true &&
                            !voiceController.isSpeaking()
                        ) {
                            delay(250)
                            startWakeWordStandbyIfAllowed()
                        }
                    }
                }
            },
            onStatusEvent = { status ->
                viewModelScope.launch(Dispatchers.Main) {
                    appendDiagnostic(status)
                }
            },
            onListeningReady = {
                viewModelScope.launch(Dispatchers.Main) {
                    voiceStartupWatchdogJob?.cancel()
                }
            },
            onTtsError = { info ->
                viewModelScope.launch(Dispatchers.Main) {
                    appendDiagnostic("TTS error (${info.reason}, code ${info.errorCode}): ${info.detail}")
                    runtimeState.update { it.copy(ttsError = info) }
                }
            }
        )
    }

    @Volatile
    private var lastLiveMusicToolHandledAtMs: Long = 0L
    private val musicPlayDeduper = com.example.music.MusicPlayDeduper()

    @Volatile
    private var offlineVoiceController: com.example.jarvis.offline.OfflineVoiceController? = null

    private fun getOrCreateOfflineController(): com.example.jarvis.offline.OfflineVoiceController {
        val existing = offlineVoiceController
        if (existing != null) return existing
        return synchronized(this) {
            offlineVoiceController ?: com.example.jarvis.offline.OfflineVoiceController(getApplication()).also {
                offlineVoiceController = it
            }
        }
    }

    private val liveVoiceController: LiveVoiceController = LiveVoiceController(
        context = application,
        speakerVerifier = speakerVerifier,
        onSetupReady = {
            viewModelScope.launch(Dispatchers.Main) {
                lastStopWasUserEnd = false
                voiceStartupWatchdogJob?.cancel()
                LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = true)
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = "SETUP_COMPLETE",
                    component = "JarvisViewModel.onSetupReady",
                    message = "Live setup ready"
                )
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = "START_DONE",
                    component = "JarvisViewModel.onSetupReady",
                    message = "mode=online status=LIVE_ACTIVE"
                )
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LIVE_ACTIVE,
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.Live,
                        isWakeWordStandby = false,
                        partialTranscript = "",
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                        liveTranscriptMissing = false,
                        liveTranscriptOpen = true,
                        statusBanner = AppStrings.forLanguage(uiState.value.language).liveSessionActive,
                        errorMessage = null
                    )
                }
                val queuedQuestion = pendingWakeTrailingQuestion
                pendingWakeTrailingQuestion = null
                if (!queuedQuestion.isNullOrBlank()) {
                    recordLocalUsageTurn()
                    liveVoiceController.sendContinuationPrompt(queuedQuestion)
                }
            }
        },
        onUserTranscriptPartial = { partial ->
            viewModelScope.launch(Dispatchers.Main) {
                micSignalObservedInTurn = true
                val ctrlCmd = com.example.voice.LiveSilenceAndFarewellPolicy.classify(partial)
                if (ctrlCmd == com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF) {
                    handleFarewellMicOff(speakGoodbye = true)
                } else if (ctrlCmd == com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON &&
                    !runtimeState.value.isSilenced
                ) {
                    enterSilenceMode()
                } else if (WakePhraseMatcher.isSleepPhrase(partial)) {
                    handleFarewellMicOff(speakGoodbye = true)
                } else if (!runtimeState.value.isSilenced) {
                    val now = System.currentTimeMillis()
                    runtimeState.update { cur ->
                        cur.copy(
                            partialTranscript = partial,
                            liveTranscriptMissing = false,
                            liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.upsertPartial(
                                current = cur.liveTranscriptMessages,
                                isUser = true,
                                text = partial,
                                nowMs = now,
                                nextId = { ++liveTranscriptSeq }
                            )
                        )
                    }
                }
            }
        },
        onUserTranscript = { transcript ->
            viewModelScope.launch(Dispatchers.Main) {
                // v2.62/v2.63: Intercept Silence ON / OFF, wake word + trailing question, and Farewell Mic-Off before any reply or tool action
                when (com.example.voice.LiveSilenceAndFarewellPolicy.classify(transcript)) {
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF -> {
                        handleFarewellMicOff(speakGoodbye = true)
                        return@launch
                    }
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON -> {
                        enterSilenceMode()
                        return@launch
                    }
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_OFF -> {
                        if (runtimeState.value.isSilenced) {
                            exitSilenceMode()
                        }
                        return@launch
                    }
                    null -> {
                        if (runtimeState.value.isSilenced) {
                            val wakeMatch = com.example.voice.LiveSilenceAndFarewellPolicy.matchWakeWord(
                                transcript,
                                uiState.value.customWakeWords
                            )
                            if (wakeMatch != null) {
                                com.example.voice.LiveSilenceAndFarewellPolicy.logWakeWordHeard(
                                    wakeMatch.matchedWord,
                                    "LiveVoiceController.onUserTranscript"
                                )
                                exitSilenceMode(trailingQuestion = wakeMatch.trailingText)
                            } else {
                                // Remain silent with mic open; produce zero audio or text response
                                runtimeState.update { it.copy(partialTranscript = "") }
                            }
                            return@launch
                        }
                    }
                }
                recordLocalUsageTurn()
                val state = uiState.value
                val verifiedInTurn = if (speakerVerifier.shouldGateSpeech()) true else null
                recordHeardPhrase(transcript, verifiedInTurn)
                val needsInitialPrint = state.speakerVerification.isModelPresent &&
                    !state.speakerVerification.hasVoiceprint &&
                    !isEnrollmentActive
                if (needsInitialPrint) {
                    val liveSamples = liveVoiceController.consumeRecentAudioSamplesSnapshot(clearAfterRead = true)
                    tryCreateInitialVoiceprintFromFirstSample("Live", liveSamples)
                } else if (state.speakingAloneEnabled &&
                    !isEnrollmentActive &&
                    state.enrollmentVerifiedCount < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
                ) {
                    val liveSamples = liveVoiceController.consumeRecentAudioSamplesSnapshot(clearAfterRead = true)
                    tryAutoEnrollFromConversation("Live", liveSamples)
                }
                runtimeState.update { it.copy(partialTranscript = "") }

                // v2.54 FIX 4 & 6: Intercept voice track delete (no confirmation popup) and voice seek for Maya & Jarvis
                if (tryHandleVoiceDeleteTrack(transcript, fromLiveVoice = true)) {
                    return@launch
                }
                if (tryHandleVoiceSeek(transcript, fromLiveVoice = true)) {
                    return@launch
                }
                // v2.56 FIX 5 & 6: Voice update check, install flow (shows Install button), and skill download
                if (tryHandleAppActionVoiceCommand(transcript, fromLiveVoice = true)) {
                    return@launch
                }
                // v2.56 FIX 2: Random song pick ("মন মতো গান" / "যেকোনো গান")
                if (tryHandleRandomSongRequest(transcript, fromLiveVoice = true)) {
                    return@launch
                }

                // v2.31: Intercept music voice commands for BOTH Jarvis & Maya
                // v2.42: Skip if Gemini Live already executed a music toolCall for this turn.
                val musicToolJustRan = (System.currentTimeMillis() - lastLiveMusicToolHandledAtMs) in 0L..10_000L
                val musicCmd = com.example.music.MusicVoiceCommandParser.parse(transcript)
                if (musicCmd != null && !musicToolJustRan) {
                    handleMusicVoiceCommand(musicCmd, speakReply = true, fromLiveVoice = true)
                    return@launch
                }

                val targetPersona = com.example.model.PersonaSwitchMatcher.detectTargetPersona(transcript)
                if (targetPersona != null) {
                    if (speakerVerifier.shouldGateSpeech() && verifiedInTurn != true) {
                        return@launch
                    }
                    switchPersonaWithGreeting(targetPersona, fromLiveVoice = true)
                    return@launch
                }

                when (BengaliCommandDictionary.classifyCommand(transcript)) {
                    BengaliCommandDictionary.CommandKind.SLEEP_BYE_JARVIS -> {
                        handleFarewellMicOff(speakGoodbye = true)
                        return@launch
                    }
                    BengaliCommandDictionary.CommandKind.CLEAR_CACHE -> {
                        clearChatCache(speakConfirmation = true, fromLiveVoice = true)
                        return@launch
                    }
                    BengaliCommandDictionary.CommandKind.ENABLE_ONLY_MY_VOICE -> {
                        handleVoiceLockCommand(
                            enable = true,
                            alreadyVerified = verifiedInTurn == true,
                            fromLiveVoice = true,
                            fromTapSpeechRecognizer = false
                        )
                        return@launch
                    }
                    BengaliCommandDictionary.CommandKind.DISABLE_ONLY_MY_VOICE -> {
                        handleVoiceLockCommand(
                            enable = false,
                            alreadyVerified = verifiedInTurn == true,
                            fromLiveVoice = true,
                            fromTapSpeechRecognizer = false
                        )
                        return@launch
                    }
                    else -> Unit
                }

                if (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() ||
                    PhoneCommandParser.parse(transcript) != null
                ) {
                    val liveSamples = liveVoiceController.consumeRecentAudioSamplesSnapshot()
                    val verifiedScore = if (verifiedInTurn == true) {
                        liveVoiceController.lastVerifiedScore()
                    } else {
                        null
                    }
                    tryExecuteVerifiedPhoneCommand(
                        transcript = transcript,
                        audioSamples = liveSamples,
                        alreadyVerifiedScore = verifiedScore,
                        fromLiveVoice = true,
                        fromTapSpeechRecognizer = false
                    )
                    return@launch
                }

                val extracted = repository.extractMemoryNoteIfPresent(transcript)
                if (extracted != null) {
                    val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                        state.activePersona,
                        state.sharedMemoryEnabled
                    )
                    repository.addNote(extracted, source = "voice_live", ownerPersona = owner)
                    runtimeState.update {
                        it.copy(statusBanner = "${AppStrings.forLanguage(state.language).memorySavedToast}: $extracted")
                    }
                }
                // v2.44 PART 3: Session-only in memory — do NOT save live transcripts to memory/chat history file.
                val nowUser = System.currentTimeMillis()
                runtimeState.update { cur ->
                    cur.copy(
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.finalizeTurn(
                            current = cur.liveTranscriptMessages,
                            isUser = true,
                            text = transcript,
                            nowMs = nowUser,
                            nextId = { ++liveTranscriptSeq }
                        )
                    )
                }
            }
        },
        onAssistantTranscriptPartial = { partial ->
            viewModelScope.launch(Dispatchers.Main) {
                if (runtimeState.value.isSilenced) return@launch
                val strippedBye = partial.replace("[BYE_JARVIS]", "", ignoreCase = true).trim()
                val cleanPartial = com.example.voice.LiveThoughtFilter.filterResponseText(strippedBye).cleanedText
                if (cleanPartial.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    runtimeState.update { cur ->
                        cur.copy(
                            liveTranscriptMissing = false,
                            liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.upsertPartial(
                                current = cur.liveTranscriptMessages,
                                isUser = false,
                                text = cleanPartial,
                                nowMs = now,
                                nextId = { ++liveTranscriptSeq }
                            )
                        )
                    }
                }
            }
        },
        onAssistantTurnComplete = { reply ->
            viewModelScope.launch(Dispatchers.Main) {
                if (runtimeState.value.isSilenced) return@launch
                val state = uiState.value
                val hasByeTag = reply.contains("[BYE_JARVIS]", ignoreCase = true)
                val strippedBye = reply.replace("[BYE_JARVIS]", "", ignoreCase = true).trim()
                val cleanReply = com.example.voice.LiveThoughtFilter.filterResponseText(strippedBye).cleanedText
                if (cleanReply.isNotEmpty()) {
                    activeSpokenPersona = state.activePersona
                    activeSpokenText = cleanReply
                    activeSpokenStartedAtMs = System.currentTimeMillis()
                    // v2.44/v2.45 PART 3: Session-only in memory — preserve spokenProgress until AudioTrack finishes playing.
                    runtimeState.update { cur ->
                        cur.copy(
                            liveTranscriptMissing = false,
                            liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.finalizeTurn(
                                current = cur.liveTranscriptMessages,
                                isUser = false,
                                text = cleanReply,
                                nowMs = activeSpokenStartedAtMs,
                                nextId = { ++liveTranscriptSeq },
                                preserveProgress = cur.isLiveSpeaking
                            )
                        )
                    }
                }
                // v2.55 FIX 3: Proof log on every Live response (SKILL_APPLIED or WARN SKILL_NOT_APPLIED; no skill text)
                skillManager.verifySkillApplicationOnResponse(
                    persona = state.activePersona,
                    component = "JarvisViewModel.LiveTurn"
                )
                if (hasByeTag) {
                    delay(1200L)
                    handleFarewellMicOff(speakGoodbye = false)
                }
            }
        },
        onTranscriptMissing = { _ ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { it.copy(liveTranscriptMissing = true) }
            }
        },
        onAssistantAudioProgress = { progress ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { cur ->
                    cur.copy(
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.updateAssistantAudioProgress(
                            current = cur.liveTranscriptMessages,
                            progress = progress
                        )
                    )
                }
            }
        },
        onAmplitudeChanged = { amp ->
            val safeAmp = VoiceController.sanitizeAmplitude(amp)
            if (safeAmp > 0.005f) {
                micSignalObservedInTurn = true
            }
            runtimeState.update { it.copy(audioAmplitude = safeAmp) }
        },
        onSessionEnded = {
            viewModelScope.launch(Dispatchers.Main) {
                voiceStartupWatchdogJob?.cancel()
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
                ScreenFrameBus.stopSharing(getApplication())
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        partialTranscript = "",
                        audioAmplitude = 0f,
                        isCameraLiveActive = false,
                        isHandsFreeSession = false,
                        isLiveSpeaking = false,
                        isSilenced = false,
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                        liveTranscriptMissing = false
                    )
                }
                askedGreetingInSession = false
                if (uiState.value.wakeWordEnabled &&
                    !resumeWakeAfterGoodbye &&
                    !farewellManualRestartRequired &&
                    !isEnrollmentActive
                ) {
                    delay(350)
                    startWakeWordStandbyIfAllowed()
                }
            }
        },
        onFallbackToOffline = { reason ->
            viewModelScope.launch(Dispatchers.Main) {
                voiceStartupWatchdogJob?.cancel()
                val lang = uiState.value.language
                recordActiveSpeechInterrupted()
                flushAndResetAudio()
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
                ScreenFrameBus.stopSharing(getApplication())
                runtimeState.update {
                    it.copy(
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                        liveTranscriptMissing = false
                    )
                }
                appendDiagnostic("Fallback to VoiceController: $reason")
                val fallbackNotice = AppStrings.get(lang, R.string.str_live_fallback_notice)
                val isAuthOrKeyError = reason.contains("API key", ignoreCase = true) ||
                    reason.contains("401", ignoreCase = true) ||
                    reason.contains("403", ignoreCase = true) ||
                    reason.contains("invalid key", ignoreCase = true) ||
                    reason.contains("UNAUTHENTICATED", ignoreCase = true) ||
                    reason.contains("PERMISSION_DENIED", ignoreCase = true)
                val canUseFallbackVoice = voiceController.isSpeechRecognitionAvailable() ||
                    speakerVerifier.shouldGateSpeech()
                if (isAuthOrKeyError || !canUseFallbackVoice) {
                    runtimeState.update {
                        it.copy(
                            voiceState = VoiceSessionState.IDLE,
                            activeVoiceMode = com.example.voice.ActiveVoiceMode.VoiceControllerFallback,
                            partialTranscript = "",
                            statusBanner = null,
                            errorMessage = reason,
                            audioAmplitude = 0f,
                            isCameraLiveActive = false,
                            isLiveSpeaking = false,
                            isHandsFreeSession = false
                        )
                    }
                    return@launch
                }
                val showRedMicError = reason.contains("0 audio signal", ignoreCase = true) ||
                    reason.contains("unavailable", ignoreCase = true) ||
                    reason.contains("read error", ignoreCase = true)
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LISTENING,
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.VoiceControllerFallback,
                        partialTranscript = "",
                        statusBanner = if (showRedMicError) null else fallbackNotice,
                        errorMessage = if (showRedMicError) reason else it.errorMessage,
                        audioAmplitude = 0f,
                        isCameraLiveActive = false,
                        isLiveSpeaking = false
                    )
                }
                scheduleVoiceStartupWatchdog()
                voiceController.startListening(
                    lang,
                    muteBeeps = runtimeState.value.isHandsFreeSession || uiState.value.wakeWordEnabled
                )
            }
        },
        onRetryStatus = { attempt, maxAttempts, timeoutSec, _ ->
            viewModelScope.launch(Dispatchers.Main) {
                val lang = uiState.value.language
                val retryBanner = AppStrings.get(
                    lang,
                    R.string.str_live_retrying_banner,
                    attempt,
                    maxAttempts,
                    timeoutSec
                )
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LIVE_CONNECTING,
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.LiveRetrying(
                            attempt = attempt,
                            maxAttempts = maxAttempts,
                            timeoutSeconds = timeoutSec
                        ),
                        statusBanner = retryBanner
                    )
                }
            }
        },
        onDiagnosticEvent = { event ->
            viewModelScope.launch(Dispatchers.Main) {
                appendDiagnostic(event)
            }
        },
        onStrangerRejected = { score, threshold ->
            viewModelScope.launch(Dispatchers.Main) {
                markStrangerRejected(score, threshold)
            }
        },
        onSpeakerMatched = { _ ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update {
                    it.copy(isStrangerRejected = false, lastHeardMatched = true)
                }
            }
        },
        onModelSpeakingChanged = { speaking ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { cur ->
                    val updatedTranscript = if (!speaking) {
                        com.example.voice.LiveTranscriptReducer.updateAssistantAudioProgress(
                            current = cur.liveTranscriptMessages,
                            progress = 1f
                        )
                    } else {
                        cur.liveTranscriptMessages
                    }
                    cur.copy(
                        isLiveSpeaking = speaking,
                        isVoiceCheckPausedForSpeech = speaking && latestPrefsSnapshot.bargeInEnabled,
                        liveTranscriptMessages = updatedTranscript
                    )
                }
            }
        },
        onBargeInTriggered = {
            viewModelScope.launch(Dispatchers.Main) {
                activeSendJob?.cancel()
                activeSendJob = null
                recordActiveSpeechInterrupted()
                val note = AppStrings.get(
                    latestPrefsSnapshot.language,
                    com.example.R.string.str_barge_in_paused_voice_check_note
                )
                appendDiagnostic(note)
                runtimeState.update {
                    it.copy(
                        streamingReply = "",
                        isLiveSpeaking = false,
                        isVoiceCheckPausedForSpeech = false,
                        lastRecognitionEvent = note
                    )
                }
            }
        },
        onToolCall = { _, name, args, sendResponse ->
            viewModelScope.launch(Dispatchers.Main) {
                handleLiveMusicToolCall(name, args, sendResponse)
            }
        },
        onTurnCompleteSignal = {
            viewModelScope.launch(Dispatchers.Main) {
                flushDeferredMusicAfterTurnComplete()
            }
        }
    )

    private suspend fun handleLiveMusicToolCall(
        name: String,
        args: org.json.JSONObject,
        sendResponse: (result: String, spokenConfirmation: String?) -> Unit
    ) {
        val lang = uiState.value.language
        val tracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        if (com.example.music.LocalMusicToolRegistry.isMusicTool(name)) {
            lastLiveMusicToolHandledAtMs = System.currentTimeMillis()
        }
        val (result, spoken) = when (name) {
            com.example.music.LocalMusicToolRegistry.TOOL_PLAY_LOCAL_TRACK -> {
                val requestedTitle = args.optString("title").trim()
                val savedFolderUri = latestPrefsSnapshot.musicFolderUri
                val hasMusicPerm = savedFolderUri.isNotBlank() && runCatching {
                    localMusicRepo.hasPersistedReadPermission(Uri.parse(savedFolderUri))
                }.getOrDefault(false)
                val rejection = com.example.music.LocalMusicToolRegistry.classifyTitleRejection(requestedTitle)
                val userContextText = buildString {
                    append(runtimeState.value.partialTranscript)
                    append(' ')
                    append(runtimeState.value.liveTranscriptMessages.lastOrNull { it.isUser }?.text.orEmpty())
                }.lowercase()
                val isRandomHint = com.example.music.MusicVoiceCommands.isRandomSongRequest(requestedTitle) ||
                    com.example.music.MusicVoiceCommands.isRandomSongRequest(userContextText)
                val hasExplicitPlayCue = isRandomHint ||
                    userContextText.contains("play") ||
                    userContextText.contains("song") ||
                    userContextText.contains("track") ||
                    userContextText.contains("gan") ||
                    userContextText.contains("gaan") ||
                    userContextText.contains("chalao") ||
                    userContextText.contains("bajao") ||
                    userContextText.contains("গান") ||
                    userContextText.contains("চালাও") ||
                    userContextText.contains("বাজাও") ||
                    userContextText.contains("শোনাও")
                when {
                    (musicStateMachine.isManuallyStopped() || userManuallyStoppedMusicAtMs > 0L) && !hasExplicitPlayCue -> {
                        // v2.56 FIX 1: Never auto-start or restart music during conversation after manual stop/pause!
                        com.example.music.MusicVoiceCommands.logMusicAutostartBlocked(
                            reason = "live_tool_without_explicit_request",
                            component = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = name,
                            matchedTrack = null,
                            source = "tool",
                            query = requestedTitle,
                            component = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        "blocked: manually stopped" to null
                    }
                    !hasMusicPerm && tracks.isEmpty() -> {
                        com.example.music.FilePickAndPermissionLogger.logPermissionMissing(
                            permissionName = "media",
                            source = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = name,
                            matchedTrack = null,
                            source = "tool",
                            query = requestedTitle,
                            component = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        com.example.music.MusicPlaybackGuard.logPlayFailed(
                            trackTitle = requestedTitle,
                            reason = "missing music files permission",
                            component = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        val say = AppStrings.get(lang, R.string.music_perm_saf_required)
                        "permission missing" to say
                    }
                    !isRandomHint && rejection != null -> {
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = name,
                            matchedTrack = null,
                            source = "tool",
                            query = requestedTitle,
                            component = "JarvisViewModel.handleLiveMusicToolCall"
                        )
                        val say = AppStrings.get(lang, R.string.music_voice_which_song)
                        "which song" to say
                    }
                    else -> {
                        val matched = if (isRandomHint) {
                            com.example.music.MusicVoiceCommands.pickRandomTrack(
                                tracks = tracks,
                                component = "JarvisViewModel.handleLiveMusicToolCall"
                            )
                        } else {
                            com.example.music.LocalMusicToolRegistry.findBestMatchingTrack(requestedTitle, tracks)
                        }
                        if (matched == null) {
                            com.example.music.LocalMusicToolRegistry.logMusicIntent(
                                command = name,
                                matchedTrack = null,
                                source = "tool",
                                query = requestedTitle,
                                component = "JarvisViewModel.handleLiveMusicToolCall"
                            )
                            com.example.music.MusicPlaybackGuard.logPlayFailed(
                                trackTitle = requestedTitle,
                                reason = "not found",
                                component = "JarvisViewModel.handleLiveMusicToolCall"
                            )
                            val say = AppStrings.get(lang, R.string.music_voice_song_not_found)
                            "not found" to say
                        } else {
                            val currentMedia = com.example.music.MediaPlaybackBus.state.value
                            val alreadyPlayingThis = currentMedia.isPlaying &&
                                !currentMedia.isPreparing &&
                                currentMedia.currentTrackUri == matched.uriString
                            if (alreadyPlayingThis || !musicPlayDeduper.shouldAllowPlay(matched.title)) {
                                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                                    command = name,
                                    matchedTrack = matched.title,
                                    source = "tool",
                                    query = requestedTitle,
                                    component = "JarvisViewModel.handleLiveMusicToolCall"
                                )
                                val say = AppStrings.get(lang, R.string.music_voice_started_fmt, matched.title)
                                "already playing: ${matched.title}" to say
                            } else {
                                if (tracks.isNotEmpty() && currentMedia.playlist.isEmpty()) {
                                    com.example.music.MediaPlaybackBus.setPlaylist(tracks)
                                }
                                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                                    command = name,
                                    matchedTrack = matched.title,
                                    source = "tool",
                                    query = requestedTitle,
                                    component = "JarvisViewModel.handleLiveMusicToolCall"
                                )
                                val startPosMs = com.example.music.MusicVoiceCommands.extractStartPositionMs(requestedTitle)
                                com.example.music.MediaPlaybackBus.clearError()
                                if (liveVoiceController.isLiveActive() && liveVoiceController.isModelTurnActive()) {
                                    // v2.54 FIX 5: Wait until Maya/Jarvis finishes speaking (turnComplete) before starting playback
                                    deferredMusicQueue.enqueue(matched, startPositionMs = startPosMs, log = true)
                                    val say = AppStrings.get(lang, R.string.music_deferred_notice)
                                    "deferred: ${matched.title}" to say
                                } else {
                                    playLocalMusicTrack(matched, logTap = false, startPositionMs = startPosMs)
                                    val playbackOutcome = withTimeoutOrNull(4_500L) {
                                        com.example.music.MediaPlaybackBus.state.first { st ->
                                            (st.isPlaying && !st.isPreparing && st.currentTrackUri == matched.uriString) ||
                                                !st.lastError.isNullOrBlank()
                                        }
                                    }
                                    when {
                                        playbackOutcome != null &&
                                            playbackOutcome.isPlaying &&
                                            playbackOutcome.currentTrackUri == matched.uriString -> {
                                            val say = AppStrings.get(lang, R.string.music_voice_started_fmt, matched.title)
                                            "playing: ${matched.title}" to say
                                        }
                                        playbackOutcome != null && !playbackOutcome.lastError.isNullOrBlank() -> {
                                            val errReason = playbackOutcome.lastError.orEmpty()
                                            com.example.music.MusicPlaybackGuard.logPlayFailed(
                                                trackTitle = matched.title,
                                                reason = errReason,
                                                component = "JarvisViewModel.handleLiveMusicToolCall"
                                            )
                                            musicPlayDeduper.reset()
                                            val say = AppStrings.get(lang, R.string.music_voice_cannot_play_file)
                                            "error: $errReason" to say
                                        }
                                        else -> {
                                            com.example.music.MusicPlaybackGuard.logPlayFailed(
                                                trackTitle = matched.title,
                                                reason = "playback start timeout",
                                                component = "JarvisViewModel.handleLiveMusicToolCall"
                                            )
                                            musicPlayDeduper.reset()
                                            val say = AppStrings.get(lang, R.string.music_voice_cannot_play_file)
                                            "error: playback start timeout" to say
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            com.example.music.LocalMusicToolRegistry.TOOL_PAUSE_MUSIC -> {
                val mediaState = com.example.music.MediaPlaybackBus.state.value
                if (mediaState.hasActiveTrack || runtimeState.value.isLocalMusicPlaying) {
                    musicStateMachine.onUserManualStopOrPause()
                    pauseLocalMusic()
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = mediaState.currentTrackTitle ?: "active track",
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    "paused" to AppStrings.get(lang, R.string.music_voice_paused)
                } else {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = null,
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    "nothing playing" to AppStrings.get(lang, R.string.music_voice_nothing_playing)
                }
            }
            com.example.music.LocalMusicToolRegistry.TOOL_RESUME_MUSIC -> {
                val mediaState = com.example.music.MediaPlaybackBus.state.value
                if (mediaState.hasActiveTrack || runtimeState.value.isLocalMusicPaused) {
                    musicStateMachine.onUserManualPlay()
                    resumeLocalMusic()
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = mediaState.currentTrackTitle ?: "active track",
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    "resumed" to AppStrings.get(lang, R.string.music_voice_resumed)
                } else {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = null,
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    "nothing to resume" to AppStrings.get(lang, R.string.music_voice_nothing_playing)
                }
            }
            com.example.music.LocalMusicToolRegistry.TOOL_NEXT_TRACK -> {
                if (tracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                    com.example.music.MediaPlaybackBus.setPlaylist(tracks)
                }
                val playlist = com.example.music.MediaPlaybackBus.state.value.playlist
                if (playlist.isEmpty()) {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = null,
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    com.example.diagnostics.JarvisTerminalLog.recordFailure(
                        category = com.example.diagnostics.TerminalCategory.LLM,
                        stage = com.example.music.LocalMusicToolRegistry.STAGE_TOOL_CALL,
                        component = "JarvisViewModel.handleLiveMusicToolCall",
                        message = "next_track not found: localTrackCount=${tracks.size}"
                    )
                    "not found" to AppStrings.get(lang, R.string.music_voice_nothing_playing)
                } else {
                    val curIdx = com.example.music.MediaPlaybackBus.state.value.currentIndex
                    val target = playlist.getOrNull(
                        com.example.music.MediaPlaylistNavigator.nextIndex(curIdx, playlist.size)
                    )
                    nextLocalMusicTrack()
                    val title = target?.title ?: com.example.music.MediaPlaybackBus.state.value.currentTrackTitle.orEmpty()
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = title.ifBlank { "next track" },
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    val say = if (title.isNotBlank()) {
                        AppStrings.get(lang, R.string.music_voice_next_fmt, title)
                    } else {
                        AppStrings.get(lang, R.string.music_voice_resumed)
                    }
                    "next: ${title.ifBlank { "track" }}" to say
                }
            }
            com.example.music.LocalMusicToolRegistry.TOOL_PREVIOUS_TRACK -> {
                if (tracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                    com.example.music.MediaPlaybackBus.setPlaylist(tracks)
                }
                val playlist = com.example.music.MediaPlaybackBus.state.value.playlist
                if (playlist.isEmpty()) {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = null,
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    com.example.diagnostics.JarvisTerminalLog.recordFailure(
                        category = com.example.diagnostics.TerminalCategory.LLM,
                        stage = com.example.music.LocalMusicToolRegistry.STAGE_TOOL_CALL,
                        component = "JarvisViewModel.handleLiveMusicToolCall",
                        message = "previous_track not found: localTrackCount=${tracks.size}"
                    )
                    "not found" to AppStrings.get(lang, R.string.music_voice_nothing_playing)
                } else {
                    val curIdx = com.example.music.MediaPlaybackBus.state.value.currentIndex
                    val target = playlist.getOrNull(
                        com.example.music.MediaPlaylistNavigator.previousIndex(curIdx, playlist.size)
                    )
                    previousLocalMusicTrack()
                    val title = target?.title ?: com.example.music.MediaPlaybackBus.state.value.currentTrackTitle.orEmpty()
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = name,
                        matchedTrack = title.ifBlank { "previous track" },
                        source = "tool",
                        component = "JarvisViewModel.handleLiveMusicToolCall"
                    )
                    val say = if (title.isNotBlank()) {
                        AppStrings.get(lang, R.string.music_voice_previous_fmt, title)
                    } else {
                        AppStrings.get(lang, R.string.music_voice_resumed)
                    }
                    "previous: ${title.ifBlank { "track" }}" to say
                }
            }
            com.example.music.LocalMusicToolRegistry.TOOL_STOP_MUSIC -> {
                stopAllMusic()
                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                    command = name,
                    matchedTrack = "stopped",
                    source = "tool",
                    component = "JarvisViewModel.handleLiveMusicToolCall"
                )
                "stopped" to AppStrings.get(lang, R.string.music_voice_stopped)
            }
            else -> {
                com.example.diagnostics.JarvisTerminalLog.recordFailure(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = com.example.music.LocalMusicToolRegistry.STAGE_TOOL_CALL,
                    component = "JarvisViewModel.handleLiveMusicToolCall",
                    message = "Unknown tool call: fn=$name localTrackCount=${tracks.size}"
                )
                "error: unknown tool $name" to null
            }
        }
        if (!spoken.isNullOrBlank()) {
            runtimeState.update { it.copy(statusBanner = spoken, toastMessage = spoken) }
        }
        sendResponse(result, spoken)
    }

    private fun loadInitialKeyMetadata(): RuntimeState {
        return try {
            val app = getApplication<Application>()
            RuntimeState(
                hasKeyByProvider = AiProvider.entries.associateWith { keyVault.hasApiKey(it) },
                maskedKeysByProvider = AiProvider.entries.associateWith { keyVault.getSavedKeyMask(it) },
                hasKeyBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { keyVault.hasApiKeyForSlot(it) },
                maskedKeysBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { keyVault.getSavedKeyMaskForSlot(it) },
                githubTokenMask = keyVault.getGithubTokenMask(),
                networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(app),
                isOnline = EthernetAwareHttpFactory.isInternetAvailable(app),
                mayaElevenLabsKeyMask = keyVault.getSavedKeyMaskForSlot(ELEVENLABS_KEY_SLOT),
                todayUsageCount = com.example.data.local.DhakaTimeAndUsageTracker.getTodayCount(app),
                recentUsageDays = com.example.data.local.DhakaTimeAndUsageTracker.getRecentCounts(app),
                isBatteryUnrestricted = isIgnoringBatteryOptimizationsSafe(app)
            )
        } catch (_: Throwable) {
            RuntimeState()
        }
    }

    private fun isIgnoringBatteryOptimizationsSafe(app: Application): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                val pm = app.getSystemService(android.os.PowerManager::class.java)
                pm?.isIgnoringBatteryOptimizations(app.packageName) == true
            } else {
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun refreshBatteryOptimizationStatus() {
        val unrestricted = isIgnoringBatteryOptimizationsSafe(getApplication())
        runtimeState.update { it.copy(isBatteryUnrestricted = unrestricted) }
    }

    fun onFirstRunSetupShown() {
        if (!setupShownLoggedForCurrentOpen) {
            setupShownLoggedForCurrentOpen = true
            com.example.ui.setup.FirstRunSetupPolicy.logSetupShown("JarvisViewModel.setup")
        }
    }

    fun selectSetupAi(choice: com.example.ui.setup.FirstRunSetupPolicy.SetupAiChoice) {
        if (!choice.selectable) return
        com.example.ui.setup.FirstRunSetupPolicy.logSetupAiSelected(choice, "JarvisViewModel.setup")
        runtimeState.update {
            it.copy(
                setupSelectedAi = choice,
                setupErrorMessage = null
            )
        }
    }

    fun deferFirstRunSetup() {
        setupShownLoggedForCurrentOpen = false
        val msg = AppStrings.get(uiState.value.language, R.string.setup_persistent_no_key_banner)
        runtimeState.update {
            it.copy(
                setupPopupDeferred = true,
                setupForcedOpen = false,
                setupErrorMessage = null,
                statusBanner = msg
            )
        }
    }

    fun reopenFirstRunSetup() {
        setupShownLoggedForCurrentOpen = false
        refreshBatteryOptimizationStatus()
        runtimeState.update {
            it.copy(
                setupForcedOpen = true,
                setupErrorMessage = null
            )
        }
    }

    fun verifyAndSaveSetupApiKey(rawKey: String) {
        val lang = uiState.value.language
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            com.example.ui.setup.FirstRunSetupPolicy.logSetupKeyCheck(
                success = false,
                statusLabel = "empty",
                component = "JarvisViewModel.setup"
            )
            runtimeState.update {
                it.copy(
                    setupIsVerifying = false,
                    setupErrorMessage = AppStrings.get(lang, R.string.setup_key_empty_error)
                )
            }
            return
        }
        if (!com.example.ui.setup.FirstRunSetupPolicy.isPlausibleApiKey(trimmed)) {
            com.example.ui.setup.FirstRunSetupPolicy.logSetupKeyCheck(
                success = false,
                statusLabel = "invalid_format",
                component = "JarvisViewModel.setup"
            )
            runtimeState.update {
                it.copy(
                    setupIsVerifying = false,
                    setupErrorMessage = AppStrings.get(lang, R.string.setup_key_invalid_error)
                )
            }
            return
        }

        runtimeState.update { it.copy(setupIsVerifying = true, setupErrorMessage = null) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (ok, statusCodeLabel) = withContext(Dispatchers.IO) {
                try {
                    val client = EthernetAwareHttpFactory.createBuilder(
                        context = app,
                        connectTimeoutSeconds = 8,
                        readTimeoutSeconds = 8,
                        writeTimeoutSeconds = 8
                    ).build()
                    val req = okhttp3.Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models")
                        .addHeader("x-goog-api-key", trimmed)
                        .addHeader("User-Agent", "Jarvis-Android-App")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        resp.isSuccessful to "HTTP_${resp.code}"
                    }
                } catch (e: Throwable) {
                    false to e.javaClass.simpleName
                }
            }

            if (ok) {
                keyVault.saveApiKey(AiProvider.GEMINI, trimmed)
                refreshKeyMetadata()
                prefsRepo.setActiveProvider(AiProvider.GEMINI)
                com.example.ui.setup.FirstRunSetupPolicy.logSetupKeyCheck(
                    success = true,
                    statusLabel = statusCodeLabel,
                    component = "JarvisViewModel.setup"
                )
                com.example.ui.setup.FirstRunSetupPolicy.logSetupCompleted(
                    choice = com.example.ui.setup.FirstRunSetupPolicy.SetupAiChoice.GEMINI,
                    component = "JarvisViewModel.setup"
                )
                setupShownLoggedForCurrentOpen = false
                runtimeState.update {
                    it.copy(
                        setupIsVerifying = false,
                        setupErrorMessage = null,
                        setupPopupDeferred = false,
                        setupForcedOpen = false,
                        statusBanner = AppStrings.get(lang, R.string.setup_key_verified_ok),
                        errorMessage = null
                    )
                }
            } else {
                com.example.ui.setup.FirstRunSetupPolicy.logSetupKeyCheck(
                    success = false,
                    statusLabel = statusCodeLabel,
                    component = "JarvisViewModel.setup"
                )
                runtimeState.update {
                    it.copy(
                        setupIsVerifying = false,
                        setupErrorMessage = AppStrings.get(lang, R.string.setup_key_invalid_error)
                    )
                }
            }
        }
    }

    private fun refreshKeyMetadata() {
        runtimeState.update {
            it.copy(
                hasKeyByProvider = AiProvider.entries.associateWith { p -> keyVault.hasApiKey(p) },
                maskedKeysByProvider = AiProvider.entries.associateWith { p -> keyVault.getSavedKeyMask(p) },
                hasKeyBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { s -> keyVault.hasApiKeyForSlot(s) },
                maskedKeysBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { s -> keyVault.getSavedKeyMaskForSlot(s) },
                githubTokenMask = keyVault.getGithubTokenMask(),
                mayaElevenLabsKeyMask = keyVault.getSavedKeyMaskForSlot(ELEVENLABS_KEY_SLOT)
            )
        }
    }

    private fun resolveApiKeyForState(state: JarvisUiState): String {
        val slotKey = keyVault.getApiKeyForSlot(state.activeSlotId)
        if (slotKey.isNotBlank()) return slotKey
        return if (state.activeSlotId == "custom") {
            keyVault.getApiKey(AiProvider.CUSTOM)
        } else {
            keyVault.getApiKey(state.activeProvider)
        }
    }

    private fun hasRequiredWakePermissions(): Boolean {
        val app = getApplication<Application>()
        val hasMic = LiveVoiceServiceBus.hasMicrophonePermission(app)
        val hasNotif = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                app,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return hasMic && hasNotif
    }

    fun setWakeWordEnabled(
        enabled: Boolean,
        hasAudioPermission: Boolean,
        onRequestPermission: () -> Unit
    ) {
        val lang = uiState.value.language
        if (enabled && (!hasAudioPermission || !hasRequiredWakePermissions())) {
            pendingEnableWakeWordAfterPermission = true
            runtimeState.update {
                it.copy(
                    statusBanner = AppStrings.get(lang, R.string.wake_permissions_missing_banner),
                    lastRecognitionEvent = AppStrings.get(lang, R.string.wake_permissions_missing_banner)
                )
            }
            onRequestPermission()
            return
        }
        pendingEnableWakeWordAfterPermission = false
        viewModelScope.launch {
            prefsRepo.setWakeWordEnabled(enabled)
        }
        if (enabled) {
            wakeWordController.customWakeWords = uiState.value.customWakeWords
            wakeWordController.onDeviceOnlyWakeMode = true
            com.example.voice.LiveSilenceAndFarewellPolicy.logWakeListenerOn("JarvisViewModel.setWakeWordEnabled")
            if (uiState.value.voiceState == VoiceSessionState.IDLE) {
                startWakeWordStandbyIfAllowed(lang, wakeEnabledOverride = true)
            }
        } else {
            resumeWakeAfterGoodbye = false
            wakeWordController.stopStandbyAndWait()
            LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
            if (!LiveVoiceServiceBus.isLiveSessionActive.value) {
                LiveVoiceServiceBus.stop(getApplication())
            }
            com.example.voice.WakeWordController.logMicReleased("switch_turned_off")
            com.example.voice.LiveSilenceAndFarewellPolicy.logWakeListenerOff("JarvisViewModel.setWakeWordEnabled")
            runtimeState.update {
                it.copy(
                    isWakeWordStandby = false,
                    isHandsFreeSession = false,
                    audioAmplitude = 0f
                )
            }
        }
    }

    fun addCustomWakeWord(word: String) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val current = uiState.value.customWakeWords
        val updated = (current + trimmed).distinctBy {
            com.example.voice.LiveSilenceAndFarewellPolicy.normalize(it)
        }
        wakeWordController.customWakeWords = updated
        viewModelScope.launch {
            prefsRepo.setCustomWakeWords(updated)
        }
    }

    fun removeCustomWakeWord(word: String) {
        val normTarget = com.example.voice.LiveSilenceAndFarewellPolicy.normalize(word)
        val filtered = uiState.value.customWakeWords.filterNot {
            com.example.voice.LiveSilenceAndFarewellPolicy.normalize(it) == normTarget
        }
        val updated = filtered.ifEmpty { com.example.voice.LiveSilenceAndFarewellPolicy.DEFAULT_WAKE_WORDS }
        wakeWordController.customWakeWords = updated
        viewModelScope.launch {
            prefsRepo.setCustomWakeWords(updated)
        }
    }

    fun resetCustomWakeWords() {
        val defaults = com.example.voice.LiveSilenceAndFarewellPolicy.DEFAULT_WAKE_WORDS
        wakeWordController.customWakeWords = defaults
        viewModelScope.launch {
            prefsRepo.setCustomWakeWords(defaults)
        }
    }

    fun setActiveIndicatorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setActiveIndicatorEnabled(enabled)
        }
    }

    fun setActiveIndicatorPosition(xFraction: Float, yFraction: Float) {
        viewModelScope.launch {
            prefsRepo.setActiveIndicatorPosition(xFraction, yFraction)
        }
    }

    private fun recordLocalUsageTurn() {
        val app = getApplication<Application>()
        val today = com.example.data.local.DhakaTimeAndUsageTracker.recordTurn(app)
        val recent = com.example.data.local.DhakaTimeAndUsageTracker.getRecentCounts(app)
        runtimeState.update {
            it.copy(todayUsageCount = today, recentUsageDays = recent)
        }
    }

    fun clearLocalUsageStats() {
        val app = getApplication<Application>()
        com.example.data.local.DhakaTimeAndUsageTracker.clearAll(app)
        runtimeState.update {
            it.copy(
                todayUsageCount = 0,
                recentUsageDays = emptyMap(),
                statusBanner = AppStrings.get(uiState.value.language, R.string.local_usage_cleared_banner)
            )
        }
    }

    fun ensureWakeWordOnLaunchIfPermitted() {
        refreshAccessibilityLockStatus()
        if (isEnrollmentActive) return
        val prefs = latestPrefsSnapshot
        val wakeEnabled = prefs.wakeWordEnabled || uiState.value.wakeWordEnabled
        if (!wakeEnabled) return
        val strings = AppStrings.forLanguage(prefs.language)
        if (!LiveVoiceServiceBus.hasMicrophonePermission(getApplication())) {
            runtimeState.update {
                it.copy(errorMessage = strings.micPermissionNeeded)
            }
            return
        }
        if (runtimeState.value.voiceState == VoiceSessionState.IDLE &&
            !runtimeState.value.isHandsFreeSession &&
            !wakeWordController.isRunning()
        ) {
            startWakeWordStandbyIfAllowed(
                language = prefs.language,
                wakeEnabledOverride = true
            )
        }
    }

    private fun startWakeWordStandbyIfAllowed(
        language: AppLanguage = uiState.value.language,
        wakeEnabledOverride: Boolean? = null
    ) {
        if (isEnrollmentActive || farewellManualRestartRequired) return
        val wakeEnabled = wakeEnabledOverride ?: (latestPrefsSnapshot.wakeWordEnabled || uiState.value.wakeWordEnabled)
        if (!wakeEnabled) return
        val strings = AppStrings.forLanguage(language)
        if (!LiveVoiceServiceBus.hasMicrophonePermission(getApplication())) {
            runtimeState.update { it.copy(errorMessage = strings.micPermissionNeeded) }
            return
        }
        if (runtimeState.value.voiceState != VoiceSessionState.IDLE) return

        LiveVoiceServiceBus.startIfPermitted(getApplication())
        LiveVoiceServiceBus.updateWakeStandby(getApplication(), true)
        runtimeState.update {
            it.copy(
                isWakeWordStandby = true,
                isStrangerRejected = false,
                liveStatusDetail = strings.wakeStandbyStatus,
                lastRecognitionEvent = strings.wakeStandbyStatus
            )
        }
        wakeWordController.startStandby(language)
    }

    private fun handleWakePhraseTriggered(phrase: String) {
        if (isEnrollmentActive) return
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val wakeMatch = com.example.voice.LiveSilenceAndFarewellPolicy.matchWakeWord(
            phrase,
            state.customWakeWords
        )
        val matchedWord = wakeMatch?.matchedWord ?: "wake"
        // Log ONLY the matched wake word token — never the rest of the user's speech
        com.example.voice.LiveSilenceAndFarewellPolicy.logWakeWordHeard(
            matchedWord,
            "JarvisViewModel.handleWakePhraseTriggered"
        )

        // If user said "হেই জারভিস <ফোন কমান্ড>" directly, execute that phone action immediately
        val remainder = wakeMatch?.trailingText?.takeIf { it.isNotBlank() } ?: stripWakeHeader(phrase)
        if (remainder.isNotEmpty() &&
            (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() ||
                PhoneCommandParser.parse(remainder) != null)
        ) {
            tryExecuteVerifiedPhoneCommand(
                transcript = remainder,
                audioSamples = lastWakeCapturedSamples,
                alreadyVerifiedScore = speakerVerifier.state.value.lastSimilarityScore,
                fromLiveVoice = false,
                fromTapSpeechRecognizer = false
            )
            return
        }

        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        FloatingOrbBus.setLiveOrWakeState(getApplication(), true)
        LiveVoiceServiceBus.bringAppToFrontOnWake(getApplication())
        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
        runtimeState.update {
            it.copy(
                isWakeWordStandby = false,
                isStrangerRejected = false,
                statusBanner = "${strings.wakeTriggeredBanner} (\"$matchedWord\")",
                lastRecognitionEvent = "${strings.wakeTriggeredBanner} (\"$matchedWord\")",
                errorMessage = null
            )
        }
        if (online && !state.hasActiveKey) {
            runtimeState.update { it.copy(errorMessage = strings.noKeySubtitle) }
            voiceController.speak(strings.noKeySubtitle, state.language, state.selectedVoice)
            return
        }
        pendingWakeTrailingQuestion = remainder.takeIf { it.isNotBlank() }
        runtimeState.update { it.copy(isHandsFreeSession = true) }
        startVoiceCapture()
    }

    private fun stripWakeHeader(phrase: String): String {
        var cleaned = phrase.trim()
        val prefixes = listOf(
            "হেই জারভিস", "হে জারভিস", "হ্যালো জারভিস", "হাই জারভিস",
            "হেই মায়া", "হে মায়া", "হ্যালো মায়া", "হাই মায়া",
            "হেই সার্ভিস", "হে সার্ভিস", "হ্যালো সার্ভিস",
            "হেই জারভিজ", "হেই যারভিস", "হেই জার্ভিজ", "হেই চারভিস", "হেই জারবিস", "হেই জার্বিস",
            "জারভিস", "মায়া", "hey jarvis", "hi jarvis", "hello jarvis", "hey maya", "hi maya", "hello maya", "hey service", "jarvis", "maya"
        )
        for (p in prefixes) {
            if (cleaned.startsWith(p, ignoreCase = true)) {
                cleaned = cleaned.substring(p.length).trim(' ', ',', '।', ':', '-')
                break
            }
        }
        return cleaned
    }

    /**
     * v2.62/v2.63 FIX 1: Immediately halts ongoing speech, replies ONLY "ওকে"/"Okay",
     * and suppresses all further audio/text replies while keeping the mic open for wake words.
     */
    private fun enterSilenceMode() {
        val state = uiState.value
        val alreadySilenced = runtimeState.value.isSilenced
        activeSendJob?.cancel()
        activeSendJob = null
        liveVoiceController.setSilenced(true)
        offlineVoiceController?.setSilenced(true)
        voiceController.stopSpeaking()
        bargeInListener.stop()
        val banner = AppStrings.get(state.language, R.string.silence_on_wake_banner)
        runtimeState.update {
            it.copy(
                isSilenced = true,
                isLiveSpeaking = false,
                streamingReply = "",
                statusBanner = banner
            )
        }
        if (!alreadySilenced) {
            com.example.voice.LiveSilenceAndFarewellPolicy.logSilenceOn("JarvisViewModel.enterSilenceMode")
            val okOnly = AppStrings.get(state.language, R.string.silence_ok_voice)
            voiceController.speak(
                text = okOnly,
                language = state.language,
                voice = state.activeVoice,
                flushExisting = true
            )
        }
    }

    /**
     * v2.62/v2.63 FIX 1: Exits silence mode after a wake word or explicit resume phrase.
     * If [trailingQuestion] is non-blank (e.g. "হেই মায়া, কী করো?"), answers THAT exact question.
     */
    private fun exitSilenceMode(trailingQuestion: String = "") {
        val state = uiState.value
        liveVoiceController.setSilenced(false)
        offlineVoiceController?.setSilenced(false)
        val banner = AppStrings.get(state.language, R.string.live_silence_off_banner)
        runtimeState.update {
            it.copy(
                isSilenced = false,
                statusBanner = banner
            )
        }
        com.example.voice.LiveSilenceAndFarewellPolicy.logSilenceOff("JarvisViewModel.exitSilenceMode")
        val cleanedQuestion = trailingQuestion.trim()
        if (cleanedQuestion.isNotEmpty()) {
            recordLocalUsageTurn()
            if (liveVoiceController.isLiveActive()) {
                liveVoiceController.sendContinuationPrompt(cleanedQuestion)
            } else {
                sendMessage(cleanedQuestion, fromVoice = true)
            }
            return
        }
        val greeting = com.example.data.local.DhakaTimeAndUsageTracker.pickNaturalGreeting(
            isBengali = state.language == AppLanguage.BENGALI,
            alreadyAskedInSession = askedGreetingInSession
        )
        askedGreetingInSession = true
        if (liveVoiceController.isLiveActive()) {
            liveVoiceController.sendContinuationPrompt(greeting)
        } else if (offlineVoiceController?.isRunning() != true) {
            speakAsActivePersona(greeting, state, flushExisting = true)
        }
    }

    /**
     * v2.62 FIX 2: Says farewell, shuts down the microphone, releases mic ownership,
     * and blocks automatic wake/restart until the user explicitly taps Start/Live.
     */
    private fun handleFarewellMicOff(speakGoodbye: Boolean) {
        val state = uiState.value
        farewellManualRestartRequired = true
        resumeWakeAfterGoodbye = false
        lastStopWasUserEnd = true

        voiceStartupWatchdogJob?.cancel()
        activeSendJob?.cancel()
        activeSendJob = null
        liveVoiceController.setSilenced(false)
        liveVoiceController.stopSession(notifyEnded = false)
        offlineVoiceController?.stop()
        voiceController.stopListening()
        wakeWordController.stopStandbyAndWait()
        MicOwnershipManager.release(LiveVoiceController.MIC_OWNER_ID)
        MicOwnershipManager.release(VoiceController.MIC_OWNER_ID)
        LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
        ScreenFrameBus.stopSharing(getApplication())

        com.example.voice.LiveSilenceAndFarewellPolicy.logFarewellMicOff("JarvisViewModel.handleFarewellMicOff")
        val banner = AppStrings.get(state.language, R.string.farewell_mic_off_banner)
        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.IDLE,
                partialTranscript = "",
                audioAmplitude = 0f,
                streamingReply = "",
                isCameraLiveActive = false,
                isHandsFreeSession = false,
                isWakeWordStandby = false,
                isLiveSpeaking = false,
                isSilenced = false,
                liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                liveTranscriptMissing = false,
                statusBanner = banner,
                lastRecognitionEvent = banner,
                errorMessage = null
            )
        }

        if (speakGoodbye) {
            voiceController.speak(
                text = AppStrings.get(state.language, R.string.farewell_voice_reply),
                language = state.language,
                voice = state.selectedVoice,
                flushExisting = true
            )
        }
    }

    private fun handleSleepPhraseTriggered(speakGoodbye: Boolean) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        resumeWakeAfterGoodbye = state.wakeWordEnabled && speakGoodbye && !isEnrollmentActive

        lastStopWasUserEnd = true
        voiceStartupWatchdogJob?.cancel()
        activeSendJob?.cancel()
        activeSendJob = null
        liveVoiceController.stopSession(notifyEnded = false)
        voiceController.stopListening()
        MicOwnershipManager.release(LiveVoiceController.MIC_OWNER_ID)
        MicOwnershipManager.release(VoiceController.MIC_OWNER_ID)
        LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
        ScreenFrameBus.stopSharing(getApplication())
        appendDiagnostic("Bye Jarvis -> session stopped & mic released")

        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.IDLE,
                partialTranscript = "",
                audioAmplitude = 0f,
                streamingReply = "",
                isCameraLiveActive = false,
                isHandsFreeSession = false,
                isWakeWordStandby = false,
                liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                liveTranscriptMissing = false,
                statusBanner = strings.byeSessionStoppedMicReleased,
                lastRecognitionEvent = strings.byeSessionStoppedMicReleased,
                errorMessage = null
            )
        }

        if (speakGoodbye) {
            voiceController.speak(
                text = strings.byeGoodbyeVoice,
                language = state.language,
                voice = state.selectedVoice,
                flushExisting = true
            )
            // Fallback timer in case TTS on this device finishes silently or is unavailable
            viewModelScope.launch {
                delay(2400L)
                if (resumeWakeAfterGoodbye &&
                    !isEnrollmentActive &&
                    runtimeState.value.voiceState == VoiceSessionState.IDLE &&
                    uiState.value.wakeWordEnabled
                ) {
                    resumeWakeAfterGoodbye = false
                    startWakeWordStandbyIfAllowed()
                }
            }
        } else if (state.wakeWordEnabled && !isEnrollmentActive) {
            viewModelScope.launch {
                delay(350L)
                startWakeWordStandbyIfAllowed()
            }
        }
    }

    fun onMicTapped(hasAudioPermission: Boolean, onRequestPermission: () -> Unit) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)

        when (state.voiceState) {
            VoiceSessionState.LISTENING -> {
                FloatingOrbBus.setMutedState(getApplication(), muted = true)
                voiceController.stopListening()
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        audioAmplitude = 0f,
                        isHandsFreeSession = false
                    )
                }
                if (state.wakeWordEnabled) {
                    viewModelScope.launch {
                        delay(300)
                        startWakeWordStandbyIfAllowed()
                    }
                }
                return
            }
            VoiceSessionState.LIVE_CONNECTING,
            VoiceSessionState.LIVE_ACTIVE -> {
                lastStopWasUserEnd = true
                FloatingOrbBus.setMutedState(getApplication(), muted = true)
                runtimeState.update {
                    it.copy(
                        isHandsFreeSession = false,
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                        liveTranscriptMissing = false
                    )
                }
                val activeOffline = offlineVoiceController
                if (activeOffline != null && activeOffline.isRunning()) {
                    activeOffline.stop()
                } else {
                    liveVoiceController.stopSession(notifyEnded = true)
                }
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        audioAmplitude = 0f,
                        isLiveSpeaking = false,
                        isSilenced = false
                    )
                }
                return
            }
            VoiceSessionState.SPEAKING -> {
                voiceController.stopSpeaking()
                runtimeState.update {
                    it.copy(voiceState = VoiceSessionState.IDLE, isHandsFreeSession = false)
                }
                if (state.wakeWordEnabled) {
                    viewModelScope.launch {
                        delay(300)
                        startWakeWordStandbyIfAllowed()
                    }
                }
                return
            }
            VoiceSessionState.THINKING -> {
                activeSendJob?.cancel()
                activeSendJob = null
                voiceController.stopSpeaking()
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        streamingReply = "",
                        audioAmplitude = 0f,
                        isHandsFreeSession = false
                    )
                }
                if (state.wakeWordEnabled) {
                    viewModelScope.launch {
                        delay(300)
                        startWakeWordStandbyIfAllowed()
                    }
                }
                return
            }
            VoiceSessionState.IDLE -> Unit
        }

        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        refreshConnectivitySnapshot()

        if (state.isMicMutedForAd) {
            val msg = AppStrings.get(state.language, R.string.music_mic_muted_ad_notice)
            runtimeState.update { it.copy(statusBanner = msg) }
            return
        }

        // v2.36: Enrollment sentences are optional; never block starting conversation.

        // Main prerequisite gate: API key required before starting online voice (even if user tapped "Later")
        if (!state.offlineModeEnabled && !com.example.ui.setup.FirstRunSetupPolicy.canStartVoiceWithKey(state.hasSavedGeminiKey)) {
            val needKeyMsg = AppStrings.get(state.language, R.string.setup_persistent_no_key_banner)
            runtimeState.update { it.copy(errorMessage = needKeyMsg, statusBanner = needKeyMsg) }
            return
        }

        if (state.speakerVerification.enabled && !state.speakerVerification.isModelPresent) {
            val missingPack = resourceManager.findPackById(AppResourceManager.SPEAKER_MODEL_PACK_ID)
            val packName = missingPack?.let {
                if (state.language == AppLanguage.BENGALI) it.titleBn else it.titleEn
            } ?: "ECAPA-TDNN512"
            val promptMsg = String.format(strings.missingResourcePromptFormat, packName)
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = missingPack,
                    errorMessage = promptMsg
                )
            }
            return
        }

        if (!hasAudioPermission) {
            onRequestPermission()
            return
        }

        if (wakeWordController.isRunning() || state.isWakeWordStandby) {
            LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
            runtimeState.update { it.copy(isWakeWordStandby = false, audioAmplitude = 0f) }
            wakeWordController.stopStandbyAndWait {
                startVoiceCapture()
            }
        } else {
            startVoiceCapture()
        }
    }

    fun onPermissionGrantedStartVoice() {
        if (pendingEnableWakeWordAfterPermission) {
            pendingEnableWakeWordAfterPermission = false
            viewModelScope.launch {
                prefsRepo.setWakeWordEnabled(true)
                startWakeWordStandbyIfAllowed()
            }
            return
        }
        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        if (!online || uiState.value.hasActiveKey) {
            startVoiceCapture()
        }
    }

    fun onPermissionDenied() {
        pendingEnableWakeWordAfterPermission = false
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(errorMessage = strings.micPermissionNeeded) }
    }

    private fun scheduleVoiceStartupWatchdog() {
        voiceStartupWatchdogJob?.cancel()
        micSignalObservedInTurn = false
        voiceStartupWatchdogJob = viewModelScope.launch(Dispatchers.Main) {
            delay(16_000L)
            val st = runtimeState.value
            val timedOutWaitingConnect = st.voiceState == VoiceSessionState.LIVE_CONNECTING
            val timedOutSilentMic = st.voiceState == VoiceSessionState.LISTENING && !micSignalObservedInTurn
            if (timedOutWaitingConnect || timedOutSilentMic) {
                val strings = AppStrings.forLanguage(uiState.value.language)
                liveVoiceController.stopSession(notifyEnded = false)
                voiceController.stopListening()
                val err = strings.voiceStartupTimeoutError
                appendDiagnostic("Watchdog timeout: $err")
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        audioAmplitude = 0f,
                        partialTranscript = "",
                        isHandsFreeSession = false,
                        errorMessage = err,
                        lastRecognitionEvent = err
                    )
                }
            }
        }
    }

    private fun startVoiceCapture() {
        farewellManualRestartRequired = false
        askedGreetingInSession = false
        liveVoiceController.setSilenced(false)
        offlineVoiceController?.setSilenced(false)
        runtimeState.update { it.copy(isSilenced = false) }
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        com.example.diagnostics.JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = "START_BEGIN",
            component = "JarvisViewModel.startVoiceCapture",
            message = "provider=${state.activeProvider.id} live=${state.useGeminiLive}"
        )
        com.example.diagnostics.JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = "OFFLINE_CHECK",
            component = "JarvisViewModel.startVoiceCapture",
            message = if (state.offlineModeEnabled) "mode=offline" else "mode=online"
        )
        if (state.offlineModeEnabled) {
            startOfflineVoiceCapture(state)
            return
        }
        if (!com.example.ui.setup.FirstRunSetupPolicy.canStartVoiceWithKey(state.hasSavedGeminiKey)) {
            val needKeyMsg = AppStrings.get(state.language, R.string.setup_persistent_no_key_banner)
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.IDLE,
                    isHandsFreeSession = false,
                    statusBanner = needKeyMsg,
                    errorMessage = needKeyMsg
                )
            }
            return
        }

        val failed = runLiveStartSafely(
            onCleanup = {
                try {
                    voiceStartupWatchdogJob?.cancel()
                } catch (_: Throwable) {
                }
                try {
                    liveVoiceController.stopSession(notifyEnded = false)
                } catch (_: Throwable) {
                }
                try {
                    voiceController.stopListening()
                } catch (_: Throwable) {
                }
                try {
                    flushAndResetAudio()
                } catch (_: Throwable) {
                }
                try {
                    MicOwnershipManager.releaseAllBlocking(settleDelayMs = 0L)
                } catch (_: Throwable) {
                }
                try {
                    val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                    am?.abandonAudioFocus(null)
                } catch (_: Throwable) {
                }
                val errMsg = AppStrings.get(state.language, R.string.live_could_not_start)
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        isLiveSpeaking = false,
                        audioAmplitude = 0f,
                        partialTranscript = "",
                        isHandsFreeSession = false,
                        statusBanner = errMsg,
                        errorMessage = errMsg
                    )
                }
            }
        ) {
            val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
            refreshConnectivitySnapshot()
            val geminiKey = keyVault.getApiKey(AiProvider.GEMINI)
            val useLiveVoice = !state.weakInternetClearVoiceEnabled && LiveVoiceController.shouldUseLiveVoice(
                liveSwitchEnabled = state.useGeminiLive,
                isInternetAvailable = online,
                hasGeminiKey = geminiKey.isNotBlank()
            ) && state.activeProvider == AiProvider.GEMINI

            wakeWordController.stopStandbyAndWait()
            LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
            flushAndResetAudio()

            if (useLiveVoice) {
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.SERVICE,
                    stage = "SERVICE_START",
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "Starting LiveVoiceService"
                )
                LiveVoiceServiceBus.startIfPermitted(getApplication())
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = true)
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LIVE_CONNECTING,
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.LiveRetrying(
                            attempt = 1,
                            maxAttempts = com.example.voice.LiveRetryPolicy.MAX_ATTEMPTS,
                            timeoutSeconds = com.example.voice.LiveRetryPolicy.TIMEOUT_SCHEDULE_SEC.first()
                        ),
                        isWakeWordStandby = false,
                        errorMessage = null,
                        statusBanner = strings.connectingLive
                    )
                }
                FloatingOrbBus.setMutedState(getApplication(), muted = false)
                scheduleVoiceStartupWatchdog()
                val baseSysPrompt = repository.buildSystemPrompt(
                    language = state.language,
                    notes = state.memoryNotes,
                    recentCrossProviderContext = state.chatMessages.takeLast(12),
                    personalItems = state.personalMemoryItems,
                    persona = state.activePersona,
                    mayaMood = state.mayaConfig.moodPreset,
                    mayaMoods = state.mayaConfig.effectiveMoods,
                    mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
                    mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
                    mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
                    mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
                    mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
                    activeSkillsBlock = skillManager.resolveActiveSkillsPromptBlock(
                        userMessage = "",
                        language = state.language,
                        persona = state.activePersona
                    ),
                    recurringRequests = state.recurringRequests,
                    sharedMemoryEnabled = state.sharedMemoryEnabled,
                    capabilitiesBlock = currentCapabilitiesPromptBlock()
                )
                val wakeHint = if (state.wakeWordEnabled) {
                    "\nIf the user says 'Bye Jarvis' or 'বাই জারভিস' to end the conversation, reply briefly with goodbye and append [BYE_JARVIS]."
                } else {
                    ""
                }
                val voiceLockHint = "\nIf user asks 'শুধু আমার কথায় উত্তর দাও' or 'Only respond to my voice', respond with '[ENABLE_ONLY_MY_VOICE]'. " +
                    "If user asks 'সবার কথায় উত্তর দাও' or 'Respond to everyone', respond with '[DISABLE_ONLY_MY_VOICE]'."
                val inAppMusicRule = "\nPlay all songs inside this app using play_local_track; never suggest external music players."
                val sysPrompt = appendInstalledResourceContext(baseSysPrompt) + wakeHint + voiceLockHint + inAppMusicRule
                val resolvedVoice = com.example.model.PersonaVoiceResolver.resolveVoice(
                    persona = state.activePersona,
                    jarvisVoice = state.selectedVoice,
                    mayaConfig = state.mayaConfig
                )
                val liveLocalTracks = runtimeState.value.localMusicTracks.ifEmpty {
                    com.example.music.MediaPlaybackBus.state.value.playlist
                }
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.MIC,
                    stage = "MIC_ACQUIRE",
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "Handing mic to liveVoiceController owner=${MicOwnershipManager.activeOwner() ?: "none"}"
                )
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.NETWORK,
                    stage = "WS_START",
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "Starting Gemini Live session model=${state.activeModel}"
                )
                liveVoiceController.startSession(
                    apiKey = geminiKey,
                    preferredModel = state.activeModel,
                    systemInstruction = sysPrompt,
                    voiceName = resolvedVoice.apiVoiceName,
                    localTrackTitles = com.example.music.LocalMusicToolRegistry.buildCleanTrackList(liveLocalTracks)
                )
            } else {
                val offlineBanner = if (state.useGeminiLive && !online) {
                    appendDiagnostic("Offline detected -> VoiceController fallback")
                    strings.offlineFallbackActive
                } else {
                    null
                }
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.MIC,
                    stage = "MIC_ACQUIRE",
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "Starting VoiceController fallback"
                )
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LISTENING,
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.VoiceControllerManual,
                        isWakeWordStandby = false,
                        partialTranscript = "",
                        statusBanner = offlineBanner ?: it.statusBanner,
                        errorMessage = null
                    )
                }
                FloatingOrbBus.setMutedState(getApplication(), muted = false)
                scheduleVoiceStartupWatchdog()
                voiceController.startListening(
                    state.language,
                    muteBeeps = runtimeState.value.isHandsFreeSession || state.wakeWordEnabled
                )
                com.example.diagnostics.JarvisTerminalLog.recordOk(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = "START_DONE",
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "mode=online fallback=VoiceController"
                )
            }
        }
        if (failed != null) {
            appendDiagnostic("Live start failed: ${failed.javaClass.simpleName}: ${failed.message.orEmpty()}")
        }
    }

    fun flushAndResetAudio() {
        try {
            liveVoiceController.flushPlaybackBuffer()
        } catch (_: Exception) {
        }
        try {
            elevenLabsTtsClient.stop()
        } catch (_: Exception) {
        }
        try {
            voiceController.stopSpeaking()
        } catch (_: Exception) {
        }
    }

    private fun recordActiveSpeechInterrupted() {
        val text = activeSpokenText
        if (text.isBlank() || activeSpokenStartedAtMs <= 0L) return
        val elapsedMs = (System.currentTimeMillis() - activeSpokenStartedAtMs).coerceAtLeast(0L)
        val estimatedTotalMs = (text.length * 68L).coerceAtLeast(1800L)
        val fraction = (elapsedMs.toFloat() / estimatedTotalMs.toFloat()).coerceIn(0f, 0.85f)
        val remaining = com.example.voice.IncompleteSpeechTracker.computeRemainingSlice(text, fraction)
        if (remaining.length >= 12) {
            incompleteSpeechTracker.recordInterrupted(
                persona = activeSpokenPersona,
                fullText = text,
                remainingText = remaining
            )
            runtimeState.update { it.copy(incompleteSpeechPending = true) }
        }
        activeSpokenStartedAtMs = 0L
    }

    fun resumeIncompleteSpeech() {
        val state = uiState.value
        val entry = incompleteSpeechTracker.consumeIfValid(state.activePersona) ?: run {
            runtimeState.update { it.copy(incompleteSpeechPending = false) }
            return
        }
        val prefix = AppStrings.get(state.language, R.string.str_incomplete_resume_prefix)
        val resumed = "$prefix ${entry.remainingText}"
        runtimeState.update { it.copy(incompleteSpeechPending = false) }
        postLocalAssistantReply(resumed, state, fromVoice = true)
    }

    fun stopSpeaking() {
        recordActiveSpeechInterrupted()
        bargeInListener.stop()
        flushAndResetAudio()
        runtimeState.update {
            if (it.voiceState == VoiceSessionState.SPEAKING) {
                it.copy(voiceState = VoiceSessionState.IDLE)
            } else {
                it
            }
        }
    }

    /**
     * Stops Jarvis's current speech output ONLY (both TTS and Live AudioTrack playback),
     * without closing the Live session or disabling hands-free/wake standby.
     */
    fun stopSpeechOnly() {
        recordActiveSpeechInterrupted()
        bargeInListener.stop()
        flushAndResetAudio()
        if (liveVoiceController.isLiveActive()) {
            liveVoiceController.interruptCurrentPlayback()
        }
        FloatingOrbBus.setMutedState(getApplication(), muted = true)
        runtimeState.update {
            it.copy(
                voiceState = if (it.voiceState == VoiceSessionState.SPEAKING) VoiceSessionState.IDLE else it.voiceState,
                isLiveSpeaking = false
            )
        }
    }

    private fun speakAsActivePersona(
        text: String,
        state: JarvisUiState,
        flushExisting: Boolean = true
    ) {
        activeSpokenPersona = state.activePersona
        activeSpokenText = text
        activeSpokenStartedAtMs = System.currentTimeMillis()
        if (state.activePersona == AssistantPersona.MAYA) {
            val mayaCfg = state.mayaConfig
            val mayaVoice = mayaCfg.voice // Isolated Maya voice (default Aoede -> female device TTS)
            val elevenKey = keyVault.getApiKeyForSlot(ELEVENLABS_KEY_SLOT)
            if (mayaCfg.ttsProvider == MayaTtsProvider.ELEVENLABS &&
                elevenKey.isNotBlank() &&
                mayaCfg.elevenLabsVoiceId.isNotBlank()
            ) {
                elevenLabsTtsClient.speakOrFallback(
                    text = text,
                    apiKey = elevenKey,
                    voiceId = mayaCfg.elevenLabsVoiceId,
                    onFallbackNeeded = {
                        voiceController.speak(
                            text = text,
                            language = state.language,
                            voice = mayaVoice,
                            flushExisting = flushExisting,
                            speechRateOverride = mayaCfg.speechRate,
                            pitchOverride = mayaCfg.pitch
                        )
                    }
                )
            } else {
                voiceController.speak(
                    text = text,
                    language = state.language,
                    voice = mayaVoice,
                    flushExisting = flushExisting,
                    speechRateOverride = mayaCfg.speechRate,
                    pitchOverride = mayaCfg.pitch
                )
            }
        } else {
            voiceController.speak(
                text = text,
                language = state.language,
                voice = state.selectedVoice, // Isolated Jarvis voice (default Puck)
                flushExisting = flushExisting
            )
        }
    }

    fun setCameraLiveActive(enabled: Boolean) {
        runtimeState.update { it.copy(isCameraLiveActive = enabled) }
        if (enabled && uiState.value.voiceState == VoiceSessionState.IDLE) {
            ensureGeminiLiveStartedForVision()
        }
    }

    fun toggleFrontCamera() {
        runtimeState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun onCameraPermissionDenied() {
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(errorMessage = strings.cameraPermissionNeeded) }
    }

    fun onScreenShareStarted() {
        if (uiState.value.voiceState == VoiceSessionState.IDLE) {
            ensureGeminiLiveStartedForVision()
        }
    }

    fun sendLiveVisionFrame(jpegBytes: ByteArray) {
        liveVoiceController.sendImageFrame(jpegBytes)
    }

    private fun ensureGeminiLiveStartedForVision() {
        val state = uiState.value
        val geminiKey = keyVault.getApiKey(AiProvider.GEMINI)
        if (geminiKey.isBlank()) {
            runtimeState.update {
                it.copy(errorMessage = AppStrings.forLanguage(state.language).noKeySubtitle)
            }
            return
        }
        LiveVoiceServiceBus.startIfPermitted(getApplication())
        LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = true)
        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.LIVE_CONNECTING,
                errorMessage = null,
                statusBanner = AppStrings.forLanguage(state.language).connectingLive
            )
        }
        val sysPrompt = repository.buildSystemPrompt(
            language = state.language,
            notes = state.memoryNotes,
            recentCrossProviderContext = state.chatMessages.takeLast(12),
            personalItems = state.personalMemoryItems,
            persona = state.activePersona,
            mayaMood = state.mayaConfig.moodPreset,
            mayaMoods = state.mayaConfig.effectiveMoods,
            mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
            mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
            mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
            mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
            mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
            activeSkillsBlock = skillManager.resolveActiveSkillsPromptBlock(
                userMessage = "",
                language = state.language,
                persona = state.activePersona
            ),
            recurringRequests = state.recurringRequests,
            sharedMemoryEnabled = state.sharedMemoryEnabled,
            capabilitiesBlock = currentCapabilitiesPromptBlock()
        ) + "\nPlay all songs inside this app using play_local_track; never suggest external music players."
        val resolvedVoice = com.example.model.PersonaVoiceResolver.resolveVoice(
            persona = state.activePersona,
            jarvisVoice = state.selectedVoice,
            mayaConfig = state.mayaConfig
        )
        val liveLocalTracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        liveVoiceController.startSession(
            apiKey = geminiKey,
            preferredModel = state.modelsByProvider[AiProvider.GEMINI] ?: AiProvider.GEMINI.defaultModel,
            systemInstruction = sysPrompt,
            voiceName = resolvedVoice.apiVoiceName,
            localTrackTitles = com.example.music.LocalMusicToolRegistry.buildCleanTrackList(liveLocalTracks)
        )
        viewModelScope.launch {
            if (state.activeProvider != AiProvider.GEMINI) {
                prefsRepo.setActiveProvider(AiProvider.GEMINI)
            }
            if (!state.useGeminiLive) {
                prefsRepo.setUseGeminiLive(true)
            }
        }
    }

    private fun appendInstalledResourceContext(basePrompt: String): String {
        val snippets = resourceManager.loadInstalledKnowledgeSnippets()
        if (snippets.isEmpty()) return basePrompt
        return buildString {
            append(basePrompt)
            append("\nInstalled Expansion Pack Guidance:\n")
            for (s in snippets) {
                append("- ").append(s).append('\n')
            }
        }.trim()
    }

    private fun handleVerifiedVoiceAudio(wavBytes: ByteArray, pcmBytes: ByteArray) {
        val state = uiState.value
        val lastScore = speakerVerifier.state.value.lastSimilarityScore
        if (lastScore != null) {
            appendDiagnostic(String.format(Locale.US, "Speaker matched (%.2f)", lastScore))
        }
        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        val geminiKey = resolveApiKeyForState(state)
        if (state.activeProvider == AiProvider.GEMINI && online && geminiKey.isNotBlank()) {
            sendVerifiedVoiceAudioToGemini(wavBytes)
        } else {
            // Non-Gemini providers use Android SpeechRecognizer via single-mic handoff/pipe
            runtimeState.update { it.copy(voiceState = VoiceSessionState.LISTENING) }
            voiceController.transcribeVerifiedPcm(pcmBytes, state.language)
        }
    }

    private fun sendVerifiedVoiceAudioToGemini(wavBytes: ByteArray) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val apiKey = resolveApiKeyForState(state)
        if (apiKey.isBlank()) {
            runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE, errorMessage = strings.noKeySubtitle) }
            return
        }

        activeSendJob?.cancel()
        activeSendJob = viewModelScope.launch {
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.THINKING,
                    streamingReply = "",
                    errorMessage = null
                )
            }
            try {
                val allNotes = repository.getAllNotesSnapshot()
                val recentHistory = repository.getRecentMessages(limit = 18)
                val basePrompt = repository.buildSystemPrompt(
                    language = state.language,
                    notes = allNotes,
                    personalItems = repository.getAllPersonalMemorySnapshot(),
                    persona = state.activePersona,
                    mayaMood = state.mayaConfig.moodPreset,
                    mayaMoods = state.mayaConfig.effectiveMoods,
                    mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
                    mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
                    mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
                    mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
                    mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
                    activeSkillsBlock = skillManager.resolveActiveSkillsPromptBlock(
                        userMessage = "",
                        language = state.language,
                        persona = state.activePersona
                    ),
                    recurringRequests = state.recurringRequests,
                    sharedMemoryEnabled = state.sharedMemoryEnabled,
                    capabilitiesBlock = currentCapabilitiesPromptBlock()
                )
                val systemPrompt = appendInstalledResourceContext(basePrompt) +
                    "\nIf the spoken audio asks to end/stop the conversation (e.g. 'Bye Jarvis' or 'বাই জারভিস'), respond starting with [BYE_JARVIS]. " +
                    "If the spoken audio asks to clear/clean cache (e.g. 'clear cache' or 'ক্যাশ ক্লিন করো'), respond starting with [CLEAR_CACHE]. " +
                    "If the spoken audio asks to enable Only My Voice (e.g. 'শুধু আমার কথায় উত্তর দাও' or 'only respond to my voice'), respond ONLY with [ENABLE_ONLY_MY_VOICE]. " +
                    "If the spoken audio asks to allow all voices (e.g. 'সবার কথায় উত্তর দাও' or 'respond to everyone'), respond ONLY with [DISABLE_ONLY_MY_VOICE]. " +
                    "If the user asks a phone control action, respond ONLY with one exact tag: [PHONE_CMD: CALL|<name_or_number>], [PHONE_CMD: ANSWER_CALL], [PHONE_CMD: END_CALL], [PHONE_CMD: SPEAKER|ON], [PHONE_CMD: SPEAKER|OFF], [PHONE_CMD: TIMER|<seconds>], [PHONE_CMD: ALARM|<HH:MM>], [PHONE_CMD: DISMISS_ALARM], [PHONE_CMD: EVENTS_TODAY], [PHONE_CMD: NAV|<destination>], [PHONE_CMD: LOCK_SCREEN], or [PHONE_CMD: OPEN|<app_name>]. " +
                    "If it asks to remember something (e.g. 'remember that' or 'মনে রাখো'), start with [REMEMBER: <fact>]."

                val audioB64 = withContext(Dispatchers.Default) {
                    Base64.encodeToString(wavBytes, Base64.NO_WRAP)
                }
                val spokeStreamingSentence = java.util.concurrent.atomic.AtomicBoolean(false)

                val result = withTimeout(45_000L) {
                    aiClient.sendMessage(
                        provider = AiProvider.GEMINI,
                        apiKey = apiKey,
                        model = state.activeModel,
                        customBaseUrl = state.customBaseUrl,
                        systemPrompt = systemPrompt,
                        recentHistory = recentHistory,
                        userMessage = "[Verified Voice Message]",
                        audioBase64 = audioB64,
                        audioMimeType = "audio/wav",
                        onPartialText = { partial ->
                            runtimeState.update { it.copy(streamingReply = partial) }
                        },
                        onSentenceReady = { sentence, isFirst ->
                            if (state.autoSpeakReplies &&
                                !sentence.startsWith("[CLEAR_CACHE]") &&
                                !sentence.startsWith("[BYE_JARVIS]") &&
                                !sentence.startsWith("[ENABLE_ONLY_MY_VOICE]") &&
                                !sentence.startsWith("[DISABLE_ONLY_MY_VOICE]") &&
                                !sentence.startsWith("[PHONE_CMD:") &&
                                !sentence.startsWith("[REMEMBER:")
                            ) {
                                spokeStreamingSentence.set(true)
                                voiceController.speak(
                                    text = sentence,
                                    language = state.language,
                                    voice = state.selectedVoice,
                                    flushExisting = isFirst
                                )
                            }
                        }
                    )
                }

                result.fold(
                    onSuccess = { rawReply ->
                        var cleanReply = rawReply.trim()
                        if (cleanReply.contains("[BYE_JARVIS]", ignoreCase = true)) {
                            handleSleepPhraseTriggered(speakGoodbye = true)
                            return@fold
                        }
                        if (cleanReply.contains("[CLEAR_CACHE]", ignoreCase = true)) {
                            clearChatCache(speakConfirmation = true, fromLiveVoice = false)
                            runtimeState.update { it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE) }
                            return@fold
                        }
                        if (cleanReply.contains("[ENABLE_ONLY_MY_VOICE]", ignoreCase = true)) {
                            runtimeState.update { it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE) }
                            handleVoiceLockCommand(
                                enable = true,
                                alreadyVerified = true,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = false
                            )
                            return@fold
                        }
                        if (cleanReply.contains("[DISABLE_ONLY_MY_VOICE]", ignoreCase = true)) {
                            runtimeState.update { it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE) }
                            handleVoiceLockCommand(
                                enable = false,
                                alreadyVerified = true,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = false
                            )
                            return@fold
                        }
                        parsePhoneCmdTag(cleanReply)?.let { taggedAction ->
                            runtimeState.update { it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE) }
                            tryExecuteVerifiedPhoneActionDirectly(
                                action = taggedAction,
                                audioSamples = voiceController.getLastCapturedSamples(),
                                alreadyVerifiedScore = speakerVerifier.state.value.lastSimilarityScore,
                                fromLiveVoice = false,
                                fromTapSpeechRecognizer = false
                            )
                            return@fold
                        }
                        if (cleanReply.startsWith("[REMEMBER:", ignoreCase = true)) {
                            val endIdx = cleanReply.indexOf(']')
                            if (endIdx > 10) {
                                val note = cleanReply.substring(10, endIdx).trim()
                                if (note.isNotEmpty()) {
                                    val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                                        state.activePersona,
                                        state.sharedMemoryEnabled
                                    )
                                    repository.addNote(note, source = "voice", ownerPersona = owner)
                                    runtimeState.update {
                                        it.copy(statusBanner = "${strings.memorySavedToast}: $note")
                                    }
                                }
                                cleanReply = cleanReply.substring(endIdx + 1).trim()
                            }
                        }
                        repository.addMessage(
                            role = "user",
                            content = "[Voice message]",
                            providerId = AiProvider.GEMINI.id,
                            modelName = state.activeModel,
                            languageCode = state.language.code
                        )
                        if (cleanReply.isNotEmpty()) {
                            repository.addMessage(
                                role = "assistant",
                                content = cleanReply,
                                providerId = AiProvider.GEMINI.id,
                                modelName = state.activeModel,
                                languageCode = state.language.code
                            )
                        }
                        val shouldSpeakFull = state.autoSpeakReplies && !spokeStreamingSentence.get() && cleanReply.isNotEmpty()
                        if (shouldSpeakFull) {
                            speakAsActivePersona(cleanReply, state, flushExisting = true)
                        }
                        val keepSpeakingState = shouldSpeakFull || voiceController.isSpeaking()
                        runtimeState.update {
                            it.copy(
                                streamingReply = "",
                                voiceState = if (keepSpeakingState) VoiceSessionState.SPEAKING else VoiceSessionState.IDLE
                            )
                        }
                        if (!keepSpeakingState) {
                            if (runtimeState.value.isHandsFreeSession) {
                                delay(320)
                                if (runtimeState.value.isHandsFreeSession &&
                                    runtimeState.value.voiceState == VoiceSessionState.IDLE &&
                                    !voiceController.isSpeaking()
                                ) {
                                    startVoiceCapture()
                                }
                            } else if (uiState.value.wakeWordEnabled &&
                                !isEnrollmentActive &&
                                !voiceController.isSpeaking()
                            ) {
                                delay(250)
                                startWakeWordStandbyIfAllowed()
                            }
                        }
                    },
                    onFailure = { err ->
                        runtimeState.update {
                            it.copy(
                                streamingReply = "",
                                voiceState = VoiceSessionState.IDLE,
                                errorMessage = err.message ?: "Voice request failed."
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                runtimeState.update { it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE) }
            } catch (t: Throwable) {
                runtimeState.update {
                    it.copy(
                        streamingReply = "",
                        voiceState = VoiceSessionState.IDLE,
                        errorMessage = t.message ?: "Request timed out. Please try again."
                    )
                }
            }
        }
    }

    fun sendMessage(
        rawText: String,
        fromVoice: Boolean = false,
        imageBase64: String? = null,
        voiceVerifiedInTurn: Boolean = false
    ) {
        val text = BengaliCommandDictionary.normalizeTranscriptForAssistant(rawText)
        if (text.isEmpty() && imageBase64.isNullOrBlank()) return
        if (text.isNotEmpty() && imageBase64.isNullOrBlank()) {
            // v2.54 FIX 4 & 6: Handle voice/text track deletion (no popup) & seek before LLM call
            if (tryHandleVoiceDeleteTrack(text, fromLiveVoice = false)) {
                return
            }
            if (tryHandleVoiceSeek(text, fromLiveVoice = false)) {
                return
            }
            // v2.56 FIX 5 & 6: Voice update check, install button flow & skill download
            if (tryHandleAppActionVoiceCommand(text, fromLiveVoice = false)) {
                return
            }
            // v2.56 FIX 2: Random song pick ("মন মতো গান" / "যেকোনো গান")
            if (tryHandleRandomSongRequest(text, fromLiveVoice = false)) {
                return
            }
            when (com.example.voice.LiveSilenceAndFarewellPolicy.classify(text)) {
                com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF -> {
                    handleFarewellMicOff(speakGoodbye = true)
                    return
                }
                com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON -> {
                    enterSilenceMode()
                    return
                }
                com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_OFF -> {
                    if (runtimeState.value.isSilenced) {
                        exitSilenceMode()
                    }
                    return
                }
                null -> Unit
            }
            when (BengaliCommandDictionary.classifyCommand(text)) {
                BengaliCommandDictionary.CommandKind.SLEEP_BYE_JARVIS -> {
                    handleFarewellMicOff(speakGoodbye = true)
                    return
                }
                BengaliCommandDictionary.CommandKind.CLEAR_CACHE -> {
                    clearChatCache(speakConfirmation = true, fromLiveVoice = false)
                    return
                }
                BengaliCommandDictionary.CommandKind.ENABLE_ONLY_MY_VOICE -> {
                    handleVoiceLockCommand(
                        enable = true,
                        alreadyVerified = voiceVerifiedInTurn || !fromVoice,
                        fromLiveVoice = false,
                        fromTapSpeechRecognizer = fromVoice && !voiceVerifiedInTurn
                    )
                    return
                }
                BengaliCommandDictionary.CommandKind.DISABLE_ONLY_MY_VOICE -> {
                    handleVoiceLockCommand(
                        enable = false,
                        alreadyVerified = voiceVerifiedInTurn || !fromVoice,
                        fromLiveVoice = false,
                        fromTapSpeechRecognizer = fromVoice && !voiceVerifiedInTurn
                    )
                    return
                }
                else -> Unit
            }
            if (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() ||
                PhoneCommandParser.parse(text) != null
            ) {
                tryExecuteVerifiedPhoneCommand(
                    transcript = text,
                    audioSamples = if (fromVoice) voiceController.getLastCapturedSamples() else null,
                    alreadyVerifiedScore = if (voiceVerifiedInTurn) {
                        speakerVerifier.state.value.lastSimilarityScore
                    } else {
                        null
                    },
                    fromLiveVoice = false,
                    fromTapSpeechRecognizer = true
                )
                return
            }
        }
        val promptText = text.ifEmpty { "Read any text in this image and explain what is shown." }
        recordLocalUsageTurn()

        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)

        // v2.22 local intent, emotion hint, external API guard, and offline-first recall
        if (imageBase64.isNullOrBlank() && text.isNotBlank()) {
            // Mandatory safety / life-threatening emergency response for BOTH Maya and Jarvis (Fix 1.1)
            if (com.example.model.MayaBehaviorConfig.containsEmergencySafetyRisk(text)) {
                val emergencyReply = com.example.model.MayaBehaviorConfig.buildSafeEmergencyFallbackMessage(state.language)
                viewModelScope.launch {
                    repository.addMessage(
                        role = "user",
                        content = text,
                        providerId = state.activeProvider.id,
                        modelName = state.activeModel,
                        languageCode = state.language.code
                    )
                    repository.addMessage(
                        role = "assistant",
                        content = emergencyReply,
                        providerId = "safety_guard",
                        modelName = "safety_emergency",
                        languageCode = state.language.code
                    )
                    if (state.autoSpeakReplies) {
                        speakAsActivePersona(emergencyReply, state)
                    }
                }
                appendDiagnostic("MAYA_EMERGENCY_SAFETY_SHOWN")
                return
            }
            // 0. Voice/text persona handoff ("মায়াকে ডাকো" / "জার্ভিসকে দাও" / English equivalents)
            val targetPersona = com.example.model.PersonaSwitchMatcher.detectTargetPersona(text)
            if (targetPersona != null) {
                switchPersonaWithGreeting(targetPersona, fromLiveVoice = false)
                return
            }

            // 0b. Incomplete-speech resume ("continue" / "বাকিটা বলো" / "শেষ করো")
            if (com.example.voice.IncompleteSpeechTracker.isContinueIntent(text) &&
                incompleteSpeechTracker.peekValid(state.activePersona) != null
            ) {
                resumeIncompleteSpeech()
                return
            }
            // Refresh pending indicator if expired (10-min TTL)
            if (incompleteSpeechTracker.peekValid(state.activePersona) == null &&
                runtimeState.value.incompleteSpeechPending
            ) {
                runtimeState.update { it.copy(incompleteSpeechPending = false) }
            }

            // 1. Emotion keyword hint: NEVER auto-classify or auto-save; always ask "এটা কি ধরে রাখবেন?"
            val emotionHint = JarvisRecallAndHints.detectEmotionHint(text)
            if (emotionHint != null) {
                runtimeState.update {
                    it.copy(
                        pendingEmotionHint = PendingEmotionHintPrompt(
                            text = text,
                            keyword = emotionHint.keyword,
                            fromVoice = fromVoice
                        )
                    )
                }
            }

            // 1b. Silent automatic memory saving (likes, dislikes, recurring requests, important facts)
            // Strictly skips sensitive data (health, passwords/PIN/OTP, bank/card, NID/passport).
            // Never announces, speaks, or shows a toast when auto-saving.
            val autoSaveCandidate = MemoryFileCodec.detectAutoSaveCandidate(
                input = text,
                source = if (fromVoice) "spoken" else "typed",
                language = state.language.code
            )
            if (autoSaveCandidate != null) {
                autoSaveMemorySilently(autoSaveCandidate, state)
            }

            // 2. Personal memory list intent ("এটা পছন্দ", "এটা শেখো", etc.): ask with 4 buttons if unclear
            val listIntent = JarvisRecallAndHints.detectMemoryListIntent(text)
            if (listIntent != null) {
                val request = PendingListSaveRequest(
                    text = listIntent.textToSave,
                    listType = listIntent.suggestedList,
                    polarity = listIntent.suggestedPolarity,
                    source = if (fromVoice) "spoken" else "typed",
                    language = state.language.code
                )
                if (listIntent.suggestedList == null) {
                    runtimeState.update { it.copy(pendingListPicker = request) }
                } else {
                    requestSaveToPersonalList(request)
                }
                return
            }

            // 3. Optional external API check (default OFF; never guess if off or missing)
            val matchedApi = JarvisRecallAndHints.matchExternalApiByPurpose(text, state.externalApis)
            if (matchedApi != null && (!matchedApi.enabled || !keyVault.hasExternalApiKey(matchedApi.id))) {
                val msg = AppStrings.get(state.language, R.string.str_external_api_off_or_missing, matchedApi.name)
                postLocalAssistantReply(msg, state, fromVoice)
                return
            }

            // 4. Recall routing: offline packs first, then Knowledge list, never fabricate
            when (JarvisRecallAndHints.classifyRecallQuery(text)) {
                RecallQueryKind.PAST_EVENT -> {
                    val packHit = offlinePackManager.searchPacks(text, newsOnly = false).firstOrNull()
                    if (packHit != null) {
                        val answer = JarvisRecallAndHints.formatOfflinePackAnswer(packHit, state.language)
                        postLocalAssistantReply(answer, state, fromVoice)
                        return
                    }
                    val knowledgeHit = JarvisRecallAndHints.searchKnowledgeList(text, state.personalMemoryItems)
                    if (knowledgeHit != null) {
                        val (item, score) = knowledgeHit
                        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(item.dateAdded))
                        val conf = AppStrings.get(
                            state.language,
                            when {
                                score >= 0.72f -> R.string.str_confidence_high
                                score >= 0.48f -> R.string.str_confidence_medium
                                else -> R.string.str_confidence_low
                            }
                        )
                        val sourceLabel = AppStrings.get(state.language, R.string.str_list_knowledge)
                        val reply = "${item.text}\n${AppStrings.get(state.language, R.string.str_recall_source_line, sourceLabel, dateStr, conf)}"
                        postLocalAssistantReply(reply, state, fromVoice)
                        return
                    }
                    if (!state.onlineSearchPastEventsEnabled || !state.isOnline) {
                        val noMatch = AppStrings.get(state.language, R.string.str_recall_nothing_found)
                        postLocalAssistantReply(noMatch, state, fromVoice)
                        return
                    }
                }
                RecallQueryKind.PERSON_NEWS -> {
                    val newsHit = offlinePackManager.searchPacks(text, newsOnly = true).firstOrNull()
                    if (newsHit != null) {
                        val answer = JarvisRecallAndHints.formatOfflinePackAnswer(newsHit, state.language)
                        postLocalAssistantReply(answer, state, fromVoice)
                        return
                    }
                    val knowledgeHit = JarvisRecallAndHints.searchKnowledgeList(text, state.personalMemoryItems)
                    if (knowledgeHit != null) {
                        val (item, score) = knowledgeHit
                        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(item.dateAdded))
                        val conf = AppStrings.get(
                            state.language,
                            when {
                                score >= 0.72f -> R.string.str_confidence_high
                                score >= 0.48f -> R.string.str_confidence_medium
                                else -> R.string.str_confidence_low
                            }
                        )
                        val sourceLabel = AppStrings.get(state.language, R.string.str_list_knowledge)
                        val reply = "${item.text}\n${AppStrings.get(state.language, R.string.str_recall_source_line, sourceLabel, dateStr, conf)}"
                        postLocalAssistantReply(reply, state, fromVoice)
                        return
                    }
                    if (state.isOnline && state.onlineSearchPersonNewsEnabled) {
                        runtimeState.update { it.copy(pendingOnlineNewsConfirm = text) }
                        return
                    } else {
                        val reply = AppStrings.get(state.language, R.string.str_news_online_disabled_reply)
                        postLocalAssistantReply(reply, state, fromVoice)
                        return
                    }
                }
                RecallQueryKind.NONE -> Unit
            }
        }

        val provider = state.activeProvider
        val model = state.activeModel
        val apiKey = resolveApiKeyForState(state)

        if (apiKey.isBlank()) {
            val honest = JarvisRecallAndHints.formatCantDoReply(state.language, strings.noKeySubtitle)
            runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE, errorMessage = honest) }
            return
        }

        activeSendJob?.cancel()
        activeSendJob = viewModelScope.launch {
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.THINKING,
                    streamingReply = "",
                    errorMessage = null
                )
            }

            try {
                // 1. Check if user asked Jarvis to remember a note
                val extractedNote = repository.extractMemoryNoteIfPresent(promptText)
                if (extractedNote != null) {
                    val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                        state.activePersona,
                        state.sharedMemoryEnabled
                    )
                    repository.addNote(
                        content = extractedNote,
                        source = if (fromVoice) "voice" else "chat",
                        ownerPersona = owner
                    )
                    runtimeState.update {
                        it.copy(statusBanner = "${strings.memorySavedToast}: $extractedNote")
                    }
                }

                // 2. Snapshot all saved notes + personal memory lists + recent cross-provider chat history
                val allNotes = repository.getAllNotesSnapshot()
                val allPersonalItems = repository.getAllPersonalMemorySnapshot()
                val recentHistory = repository.getRecentMessages(limit = 18)

                // 3. Persist user turn locally
                val storedUserText = if (!imageBase64.isNullOrBlank()) {
                    "[Image] $promptText"
                } else {
                    promptText
                }
                repository.addMessage(
                    role = "user",
                    content = storedUserText,
                    providerId = provider.id,
                    modelName = model,
                    languageCode = state.language.code
                )

                // 4. Build system prompt containing ALL saved memory notes + personal lists + installed resource packs
                val basePrompt = repository.buildSystemPrompt(
                    language = state.language,
                    notes = allNotes,
                    personalItems = allPersonalItems,
                    persona = state.activePersona,
                    mayaMood = state.mayaConfig.moodPreset,
                    mayaMoods = state.mayaConfig.effectiveMoods,
                    mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
                    mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
                    mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
                    mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
                    mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
                    activeSkillsBlock = skillManager.resolveActiveSkillsPromptBlock(
                        userMessage = promptText,
                        language = state.language,
                        persona = state.activePersona
                    ),
                    recurringRequests = state.recurringRequests,
                    sharedMemoryEnabled = state.sharedMemoryEnabled,
                    capabilitiesBlock = currentCapabilitiesPromptBlock()
                )
                val systemPrompt = appendInstalledResourceContext(basePrompt)

                val spokeStreamingSentence = java.util.concurrent.atomic.AtomicBoolean(false)

                // 5. Stream response in real time with hard 45s timeout so UI never hangs loading
                val result = withTimeout(45_000L) {
                    aiClient.sendMessage(
                        provider = provider,
                        apiKey = apiKey,
                        model = model,
                        customBaseUrl = state.customBaseUrl,
                        systemPrompt = systemPrompt,
                        recentHistory = recentHistory,
                        userMessage = promptText,
                        imageBase64 = imageBase64,
                        onPartialText = { partial ->
                            runtimeState.update { it.copy(streamingReply = partial) }
                        },
                        onSentenceReady = { sentence, isFirst ->
                            if (state.autoSpeakReplies) {
                                spokeStreamingSentence.set(true)
                                voiceController.speak(
                                    text = sentence,
                                    language = state.language,
                                    voice = state.selectedVoice,
                                    flushExisting = isFirst
                                )
                            }
                        }
                    )
                }

                result.fold(
                    onSuccess = { reply ->
                        repository.addMessage(
                            role = "assistant",
                            content = reply,
                            providerId = provider.id,
                            modelName = model,
                            languageCode = state.language.code
                        )
                        // v2.55 FIX 3: Proof log on every REST/text response (SKILL_APPLIED or WARN SKILL_NOT_APPLIED)
                        skillManager.verifySkillApplicationOnResponse(
                            persona = state.activePersona,
                            component = "JarvisViewModel.sendMessage"
                        )
                        val shouldSpeakFull = state.autoSpeakReplies && !spokeStreamingSentence.get() && reply.isNotBlank()
                        if (shouldSpeakFull) {
                            speakAsActivePersona(reply, state, flushExisting = true)
                        }
                        val keepSpeakingState = shouldSpeakFull || voiceController.isSpeaking()
                        runtimeState.update {
                            it.copy(
                                streamingReply = "",
                                voiceState = if (keepSpeakingState) VoiceSessionState.SPEAKING else VoiceSessionState.IDLE
                            )
                        }
                        if (!keepSpeakingState) {
                            if (runtimeState.value.isHandsFreeSession) {
                                delay(320)
                                if (runtimeState.value.isHandsFreeSession &&
                                    runtimeState.value.voiceState == VoiceSessionState.IDLE &&
                                    !voiceController.isSpeaking()
                                ) {
                                    startVoiceCapture()
                                }
                            } else if (uiState.value.wakeWordEnabled &&
                                !isEnrollmentActive &&
                                !voiceController.isSpeaking()
                            ) {
                                delay(250)
                                startWakeWordStandbyIfAllowed()
                            }
                        }
                    },
                    onFailure = { error ->
                        runtimeState.update {
                            it.copy(
                                streamingReply = "",
                                voiceState = VoiceSessionState.IDLE,
                                errorMessage = error.message ?: "Request failed."
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                runtimeState.update {
                    it.copy(streamingReply = "", voiceState = VoiceSessionState.IDLE)
                }
            } catch (t: Throwable) {
                runtimeState.update {
                    it.copy(
                        streamingReply = "",
                        voiceState = VoiceSessionState.IDLE,
                        errorMessage = t.message ?: "Request timed out. Please try again."
                    )
                }
            }
        }
    }

    fun selectProvider(provider: AiProvider) {
        if (uiState.value.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            uiState.value.voiceState == VoiceSessionState.LIVE_CONNECTING
        ) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setActiveProvider(provider)
        }
    }

    fun selectCatalogModel(catalogModel: CatalogModel) {
        if (uiState.value.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            uiState.value.voiceState == VoiceSessionState.LIVE_CONNECTING
        ) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setActiveProvider(catalogModel.provider)
            prefsRepo.setModelForProvider(catalogModel.provider, catalogModel.modelId)
            if (catalogModel.provider == AiProvider.CUSTOM) {
                prefsRepo.setCustomBaseUrl(catalogModel.baseUrl)
            }
        }
        runtimeState.update {
            it.copy(
                statusBanner = "${catalogModel.displayName} • ${catalogModel.websiteName}",
                errorMessage = null
            )
        }
    }

    fun saveApiKey(provider: AiProvider, rawKey: String) {
        val state = uiState.value
        val targetSlot = if (provider == state.activeProvider) state.activeSlotId else provider.id
        saveApiKeyForSlot(targetSlot, rawKey)
    }

    fun removeApiKey(provider: AiProvider) {
        val state = uiState.value
        val targetSlot = if (provider == state.activeProvider) state.activeSlotId else provider.id
        removeApiKeyForSlot(targetSlot)
    }

    fun saveApiKeyForSlot(slotId: String, rawKey: String) {
        keyVault.saveApiKeyForSlot(slotId, rawKey)
        refreshKeyMetadata()
        val hasNow = keyVault.hasApiKeyForSlot(slotId)
        val lang = uiState.value.language
        com.example.ui.setup.FirstRunSetupPolicy.logKeyPresenceOnly(
            hasKey = hasNow,
            isBengali = lang == AppLanguage.BENGALI,
            component = "JarvisViewModel.saveApiKeyForSlot"
        )
        val strings = AppStrings.forLanguage(lang)
        runtimeState.update { it.copy(statusBanner = strings.keySavedToast, errorMessage = null) }
    }

    fun removeApiKeyForSlot(slotId: String) {
        keyVault.removeApiKeyForSlot(slotId)
        refreshKeyMetadata()
        val lang = uiState.value.language
        com.example.ui.setup.FirstRunSetupPolicy.logKeyPresenceOnly(
            hasKey = false,
            isBengali = lang == AppLanguage.BENGALI,
            component = "JarvisViewModel.removeApiKeyForSlot"
        )
        val strings = AppStrings.forLanguage(lang)
        runtimeState.update { it.copy(statusBanner = strings.keyRemovedToast) }
    }

    fun updateModelForProvider(provider: AiProvider, modelName: String) {
        viewModelScope.launch {
            prefsRepo.setModelForProvider(provider, modelName)
        }
    }

    fun updateCustomBaseUrl(url: String) {
        viewModelScope.launch {
            prefsRepo.setCustomBaseUrl(url)
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(language)
        }
    }

    fun setUseGeminiLive(enabled: Boolean) {
        val state = uiState.value
        if (!enabled && (state.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                state.voiceState == VoiceSessionState.LIVE_CONNECTING)
        ) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        if (enabled && state.voiceState == VoiceSessionState.LISTENING) {
            voiceController.stopListening()
            runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE, audioAmplitude = 0f) }
        }
        refreshConnectivitySnapshot()
        viewModelScope.launch {
            prefsRepo.setUseGeminiLive(enabled)
            if (enabled && state.activeProvider != AiProvider.GEMINI && keyVault.hasApiKey(AiProvider.GEMINI)) {
                prefsRepo.setActiveProvider(AiProvider.GEMINI)
            }
        }
        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        val modeDesc = if (enabled && online) {
            "LiveVoiceController (online)"
        } else {
            "VoiceController (offline fallback)"
        }
        appendDiagnostic("Voice mode switch: $modeDesc")
    }

    fun setAutoSpeakReplies(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoSpeakReplies(enabled)
        }
        if (!enabled) {
            voiceController.stopSpeaking()
        }
    }

    fun setSelectedVoice(voice: JarvisVoice) {
        val currentState = uiState.value
        val wasLive = currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        if (currentState.activePersona == AssistantPersona.MAYA) {
            setMayaVoice(voice)
            return
        }
        viewModelScope.launch {
            prefsRepo.setSelectedVoice(voice)
        }
        appendDiagnostic("Jarvis voice set to ${voice.apiVoiceName}")
        if (!wasLive) {
            previewVoice(voice)
        }
    }

    fun previewVoice(voice: JarvisVoice = uiState.value.selectedVoice) {
        val lang = uiState.value.language
        val sampleText = when (lang) {
            AppLanguage.ENGLISH -> "Hello, I am Jarvis. My speaker voice ${voice.apiVoiceName} is ready."
            AppLanguage.BENGALI -> "হ্যালো, আমি জারভিস। ${voice.apiVoiceName} ভয়েস এখন স্পিকারে শোনা যাচ্ছে।"
        }
        runtimeState.update { it.copy(voiceState = VoiceSessionState.SPEAKING) }
        voiceController.speak(
            text = sampleText,
            language = lang,
            voice = voice,
            flushExisting = true
        )
    }

    fun checkForUpdates(autoDownloadIfAvailable: Boolean = true) {
        viewModelScope.launch {
            runtimeState.update { it.copy(updateCheckResult = UpdateCheckResult.Checking) }
            if (EthernetAwareHttpFactory.isInternetAvailable(getApplication())) {
                launch {
                    resourceManager.syncBengaliDictionaryFromGithub(uiState.value.githubRepo)
                }
            }
            val result = updateChecker.checkForUpdate(
                repoInput = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME,
                githubToken = keyVault.getGithubToken()
            )
            val downloadUrl = if (autoDownloadIfAvailable && result is UpdateCheckResult.UpdateAvailable) {
                result.downloadUrl
            } else {
                null
            }
            runtimeState.update {
                it.copy(
                    updateCheckResult = result,
                    pendingUpdateDownloadUrl = downloadUrl
                )
            }
        }
    }

    fun consumePendingUpdateDownload() {
        runtimeState.update { it.copy(pendingUpdateDownloadUrl = null) }
    }

    fun runDiagnostics() {
        if (runtimeState.value.isRunningDiagnostics) return
        viewModelScope.launch {
            runtimeState.update { it.copy(isRunningDiagnostics = true) }
            val app = getApplication<Application>()
            val netName = EthernetAwareHttpFactory.describeActiveNetwork(app)
            appendDiagnostic("Network: $netName")

            val speechOk = voiceController.isSpeechRecognitionAvailable()
            appendDiagnostic("Device SpeechRecognizer: ${if (speechOk) "Available" else "Not installed"}")

            val githubProbe = withContext(Dispatchers.IO) {
                EthernetAwareHttpFactory.probeUrl(
                    app,
                    "https://raw.githubusercontent.com/${JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO}/main/app/build.gradle.kts"
                )
            }
            appendDiagnostic("GitHub CDN: $githubProbe")

            val geminiKey = keyVault.getApiKey(AiProvider.GEMINI)
            if (geminiKey.isBlank()) {
                appendDiagnostic("Gemini Key: Not saved yet")
            } else {
                val geminiProbe = withContext(Dispatchers.IO) {
                    EthernetAwareHttpFactory.probeUrl(
                        app,
                        "https://generativelanguage.googleapis.com/v1beta/models?key=${geminiKey.trim()}"
                    )
                }
                appendDiagnostic("Gemini API check: $geminiProbe")
            }
            runtimeState.update { it.copy(isRunningDiagnostics = false) }
        }
    }

    fun addMemoryNote(content: String) {
        viewModelScope.launch {
            val state = uiState.value
            val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                state.activePersona,
                state.sharedMemoryEnabled
            )
            repository.addNote(content, source = "bookmark", ownerPersona = owner)
            val strings = AppStrings.forLanguage(state.language)
            runtimeState.update { it.copy(statusBanner = strings.memorySavedToast) }
        }
    }

    fun updateMemoryNote(note: MemoryNoteEntity, newContent: String) {
        viewModelScope.launch {
            repository.updateNote(note, newContent)
        }
    }

    fun deleteMemoryNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNoteById(id)
        }
    }

    fun pinMessageToMemory(message: ChatMessageEntity) {
        viewModelScope.launch {
            val state = uiState.value
            val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                state.activePersona,
                state.sharedMemoryEnabled
            )
            repository.addNote(message.content, source = "pinned", ownerPersona = owner)
            val strings = AppStrings.forLanguage(state.language)
            runtimeState.update { it.copy(statusBanner = strings.memorySavedToast) }
        }
    }

    // === v2.22 Personal Memory Lists, Emotion Hints, Offline Packs & External APIs ===

    fun addPersonalMemoryItem(
        text: String,
        listType: PersonalMemoryListType,
        polarity: String = "",
        optionalLink: String = "",
        source: String = "typed"
    ) {
        viewModelScope.launch {
            val state = uiState.value
            val lang = state.language
            val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                state.activePersona,
                state.sharedMemoryEnabled
            )
            repository.addPersonalMemoryItem(
                text = text,
                listType = listType,
                polarity = polarity,
                source = source,
                language = lang.code,
                optionalLink = optionalLink,
                ownerPersona = owner
            )
            val label = localizedListLabel(lang, listType, polarity)
            runtimeState.update {
                it.copy(statusBanner = AppStrings.get(lang, R.string.str_list_saved_confirmation, label))
            }
        }
    }

    fun updatePersonalMemoryItem(
        item: PersonalMemoryEntity,
        newText: String,
        newPolarity: String,
        newLink: String
    ) {
        viewModelScope.launch {
            repository.updatePersonalMemoryItem(item, newText, newPolarity, newLink)
        }
    }

    fun deletePersonalMemoryItem(id: Long) {
        viewModelScope.launch {
            repository.deletePersonalMemoryItemById(id)
        }
    }

    fun chooseListFromPicker(listType: PersonalMemoryListType, polarity: String = "") {
        val pending = runtimeState.value.pendingListPicker ?: return
        val updated = pending.copy(listType = listType, polarity = polarity)
        runtimeState.update { it.copy(pendingListPicker = null) }
        requestSaveToPersonalList(updated)
    }

    fun dismissListPicker() {
        runtimeState.update { it.copy(pendingListPicker = null) }
    }

    private fun requestSaveToPersonalList(request: PendingListSaveRequest) {
        val listType = request.listType ?: run {
            runtimeState.update { it.copy(pendingListPicker = request) }
            return
        }
        val categoryKey = if (listType == PersonalMemoryListType.LIKES_DISLIKES && request.polarity.isNotBlank()) {
            "${listType.storageKey}_${request.polarity}"
        } else listType.storageKey

        if (!uiState.value.confirmedMemoryCategories.contains(categoryKey.lowercase())) {
            runtimeState.update { it.copy(pendingFirstTimeConfirm = request) }
        } else {
            addPersonalMemoryItem(
                text = request.text,
                listType = listType,
                polarity = request.polarity,
                source = request.source
            )
        }
    }

    fun confirmFirstTimeListSave() {
        val pending = runtimeState.value.pendingFirstTimeConfirm ?: return
        val listType = pending.listType ?: return
        val categoryKey = if (listType == PersonalMemoryListType.LIKES_DISLIKES && pending.polarity.isNotBlank()) {
            "${listType.storageKey}_${pending.polarity}"
        } else listType.storageKey
        runtimeState.update { it.copy(pendingFirstTimeConfirm = null) }
        viewModelScope.launch {
            prefsRepo.markMemoryCategoryConfirmed(categoryKey)
            addPersonalMemoryItem(
                text = pending.text,
                listType = listType,
                polarity = pending.polarity,
                source = pending.source
            )
        }
    }

    fun dismissFirstTimeConfirm() {
        runtimeState.update { it.copy(pendingFirstTimeConfirm = null) }
    }

    fun acceptEmotionHintAndPickList() {
        val hint = runtimeState.value.pendingEmotionHint ?: return
        runtimeState.update {
            it.copy(
                pendingEmotionHint = null,
                pendingListPicker = PendingListSaveRequest(
                    text = hint.text,
                    listType = null,
                    polarity = "",
                    source = if (hint.fromVoice) "spoken" else "typed",
                    language = uiState.value.language.code
                )
            )
        }
    }

    fun dismissEmotionHint() {
        runtimeState.update { it.copy(pendingEmotionHint = null) }
    }

    fun confirmOnlineNewsSearch() {
        val query = runtimeState.value.pendingOnlineNewsConfirm ?: return
        runtimeState.update { it.copy(pendingOnlineNewsConfirm = null) }
        val state = uiState.value
        val apiKey = resolveApiKeyForState(state)
        if (apiKey.isBlank()) {
            postLocalAssistantReply(
                JarvisRecallAndHints.formatCantDoReply(state.language, AppStrings.forLanguage(state.language).noKeySubtitle),
                state,
                fromVoice = false
            )
            return
        }
        viewModelScope.launch {
            repository.addMessage("user", query, state.activeProvider.id, state.activeModel, state.language.code)
            val basePrompt = repository.buildSystemPrompt(
                language = state.language,
                notes = repository.getAllNotesSnapshot(),
                personalItems = repository.getAllPersonalMemorySnapshot(),
                persona = state.activePersona,
                mayaMood = state.mayaConfig.moodPreset,
                mayaMoods = state.mayaConfig.effectiveMoods,
                mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
                mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
                mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
                mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
                mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
                recurringRequests = state.recurringRequests,
                sharedMemoryEnabled = state.sharedMemoryEnabled,
                capabilitiesBlock = currentCapabilitiesPromptBlock()
            )
            val result = aiClient.sendMessage(
                provider = state.activeProvider,
                apiKey = apiKey,
                model = state.activeModel,
                customBaseUrl = state.customBaseUrl,
                systemPrompt = basePrompt + "\nThe user explicitly allowed an online news check. If you are not certain of verified facts, state that honestly and do not fabricate headlines.",
                recentHistory = emptyList(),
                userMessage = query,
                onPartialText = { partial -> runtimeState.update { it.copy(streamingReply = partial) } },
                onSentenceReady = { _, _ -> }
            )
            result.fold(
                onSuccess = { reply -> postLocalAssistantReply(reply, state, fromVoice = false) },
                onFailure = { err ->
                    postLocalAssistantReply(
                        JarvisRecallAndHints.formatCantDoReply(state.language, err.message ?: "Request failed"),
                        state,
                        fromVoice = false
                    )
                }
            )
        }
    }

    fun dismissOnlineNewsConfirm() {
        runtimeState.update { it.copy(pendingOnlineNewsConfirm = null) }
    }

    fun setOnlineSearchPastEventsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOnlineSearchPastEventsEnabled(enabled) }
    }

    fun setOnlineSearchPersonNewsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOnlineSearchPersonNewsEnabled(enabled) }
    }

    fun setOnlineSearchGeneralEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOnlineSearchGeneralEnabled(enabled) }
    }

    fun importOfflinePackUri(uri: Uri, fallbackName: String) {
        viewModelScope.launch {
            val lang = uiState.value.language
            try {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(getApplication(), uri)
                offlinePackManager.importFromUri(uri, fallbackName).fold(
                    onSuccess = { pack ->
                        runtimeState.update {
                            it.copy(statusBanner = AppStrings.get(lang, R.string.str_pack_import_success, pack.fileName, pack.items.size))
                        }
                    },
                    onFailure = { err ->
                        com.example.music.FilePickAndPermissionLogger.logPickError("importOfflinePackUri", err)
                        val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                        runtimeState.update {
                            it.copy(errorMessage = retryMsg, toastMessage = retryMsg)
                        }
                    }
                )
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("importOfflinePackUri", t)
                val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
            }
        }
    }

    fun downloadOfflinePackUrl(url: String) {
        viewModelScope.launch {
            val lang = uiState.value.language
            offlinePackManager.downloadPackFromUrl(url).fold(
                onSuccess = { pack ->
                    runtimeState.update {
                        it.copy(statusBanner = AppStrings.get(lang, R.string.str_pack_import_success, pack.fileName, pack.items.size))
                    }
                },
                onFailure = { err ->
                    runtimeState.update {
                        it.copy(errorMessage = JarvisRecallAndHints.formatCantDoReply(lang, err.message ?: "Download failed"))
                    }
                }
            )
        }
    }

    fun deleteOfflinePack(fileName: String) {
        offlinePackManager.deletePack(fileName)
        val lang = uiState.value.language
        runtimeState.update {
            it.copy(statusBanner = AppStrings.get(lang, R.string.str_pack_deleted_toast, fileName))
        }
    }

    fun buildWikipediaPack(packName: String, pageTitles: List<String>, wikiLang: String) {
        wikiBuildJob?.cancel()
        wikiBuildJob = viewModelScope.launch {
            offlinePackManager.buildPackFromWikipedia(packName, pageTitles, wikiLang)
        }
    }

    fun cancelWikipediaPackBuild() {
        wikiBuildJob?.cancel()
        wikiBuildJob = null
    }

    fun addApprovedNewsSummary(
        title: String,
        date: String,
        sourceName: String,
        link: String,
        approvedSummary: String
    ) {
        viewModelScope.launch {
            val lang = uiState.value.language
            offlinePackManager.addApprovedNewsItem(title, date, sourceName, link, approvedSummary, lang.code).fold(
                onSuccess = { pack ->
                    runtimeState.update {
                        it.copy(statusBanner = AppStrings.get(lang, R.string.str_pack_import_success, pack.fileName, pack.items.size))
                    }
                },
                onFailure = { err ->
                    runtimeState.update {
                        it.copy(errorMessage = JarvisRecallAndHints.formatCantDoReply(lang, err.message ?: "Invalid news summary"))
                    }
                }
            )
        }
    }

    fun addExternalApi(name: String, purpose: String, baseUrl: String, apiKey: String) {
        viewModelScope.launch {
            val id = "ext_${UUID.randomUUID().toString().take(8)}"
            val newApi = ExternalApiConfig(
                id = id,
                name = name.trim(),
                purpose = purpose.trim(),
                baseUrl = baseUrl.trim(),
                enabled = false // Always off by default
            )
            if (apiKey.isNotBlank()) {
                keyVault.saveExternalApiKey(id, apiKey)
            }
            val updated = uiState.value.externalApis + newApi
            prefsRepo.saveExternalApis(updated)
        }
    }

    fun toggleExternalApiEnabled(apiId: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = uiState.value.externalApis.map { api ->
                if (api.id == apiId) api.copy(enabled = enabled) else api
            }
            prefsRepo.saveExternalApis(updated)
        }
    }

    fun deleteExternalApi(apiId: String) {
        viewModelScope.launch {
            keyVault.removeExternalApiKey(apiId)
            val updated = uiState.value.externalApis.filterNot { it.id == apiId }
            prefsRepo.saveExternalApis(updated)
        }
    }

    private fun postLocalAssistantReply(reply: String, state: JarvisUiState, fromVoice: Boolean) {
        viewModelScope.launch {
            repository.addMessage(
                role = "assistant",
                content = reply,
                providerId = state.activeProvider.id,
                modelName = "Jarvis",
                languageCode = state.language.code
            )
            if (state.autoSpeakReplies && reply.isNotBlank()) {
                speakAsActivePersona(reply, state, flushExisting = true)
            }
            runtimeState.update {
                it.copy(
                    streamingReply = "",
                    voiceState = if (state.autoSpeakReplies) VoiceSessionState.SPEAKING else VoiceSessionState.IDLE
                )
            }
        }
    }

    private fun localizedListLabel(lang: AppLanguage, listType: PersonalMemoryListType, polarity: String): String {
        return when (listType) {
            PersonalMemoryListType.LIKES_DISLIKES -> when (polarity) {
                "like" -> AppStrings.get(lang, R.string.str_list_like_only)
                "dislike" -> AppStrings.get(lang, R.string.str_list_dislike_only)
                else -> AppStrings.get(lang, R.string.str_list_likes_dislikes)
            }
            PersonalMemoryListType.KNOWLEDGE -> AppStrings.get(lang, R.string.str_list_knowledge)
            PersonalMemoryListType.LEARN_MODE -> AppStrings.get(lang, R.string.str_list_learn_mode)
        }
    }

    fun clearChatHistory() {
        clearChatCache(speakConfirmation = false, fromLiveVoice = false)
    }

    /**
     * Deletes ONLY ChatMessageEntity rows (chat cache), keeping MemoryNoteEntity intact.
     * Shows a short toast/banner and confirms by voice when requested.
     */
    fun clearChatCache(
        speakConfirmation: Boolean = true,
        fromLiveVoice: Boolean = false
    ) {
        viewModelScope.launch {
            repository.clearChatHistory()
            val state = uiState.value
            val strings = AppStrings.forLanguage(state.language)
            runtimeState.update {
                it.copy(
                    streamingReply = "",
                    statusBanner = strings.cacheClearedToast,
                    toastMessage = strings.cacheClearedToast
                )
            }
            if (fromLiveVoice) {
                liveVoiceController.interruptCurrentPlayback()
            }
            if (speakConfirmation) {
                if (!fromLiveVoice && state.voiceState != VoiceSessionState.LIVE_ACTIVE) {
                    runtimeState.update { it.copy(voiceState = VoiceSessionState.SPEAKING) }
                }
                voiceController.speak(
                    text = strings.cacheClearedVoice,
                    language = state.language,
                    voice = state.selectedVoice,
                    flushExisting = true
                )
            }
        }
    }

    private fun recordHeardPhrase(
        phrase: String,
        verifiedAccepted: Boolean?,
        score: Float? = speakerVerifier.state.value.lastSimilarityScore
    ) {
        val cleaned = phrase.replace('\n', ' ').trim().take(90)
        if (cleaned.isEmpty()) return
        runtimeState.update {
            it.copy(
                lastHeardPhrase = cleaned,
                lastHeardMatched = verifiedAccepted,
                lastHeardScore = score,
                isStrangerRejected = false
            )
        }
    }

    private fun markStrangerRejected(score: Float?, threshold: Float?) {
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update {
            it.copy(
                isStrangerRejected = true,
                strangerRejectedSeq = it.strangerRejectedSeq + 1,
                lastHeardMatched = false,
                lastHeardScore = score,
                liveStatusDetail = "",
                lastRecognitionEvent = strings.strangerRejectedWarning
            )
        }
    }

    fun setNoiseSuppressionEnabled(enabled: Boolean) {
        wakeWordController.noiseSuppressionEnabled = enabled
        liveVoiceController.noiseSuppressionEnabled = enabled
        viewModelScope.launch {
            prefsRepo.setNoiseSuppressionEnabled(enabled)
        }
    }

    fun setBargeInEnabled(enabled: Boolean) {
        liveVoiceController.bargeInEnabled = enabled
        if (!enabled) {
            bargeInListener.stop()
            runtimeState.update { it.copy(isVoiceCheckPausedForSpeech = false) }
        }
        viewModelScope.launch {
            prefsRepo.setBargeInEnabled(enabled)
        }
    }

    fun setFloatingOrbEnabled(enabled: Boolean) {
        FloatingOrbBus.logOutsideOrbToggle(enabled)
        FloatingOrbBus.syncService(getApplication(), enabled)
        viewModelScope.launch {
            prefsRepo.setFloatingOrbEnabled(enabled)
        }
    }

    fun setFloatingOrbSizeDp(sizeDp: Float) {
        val clamped = FloatingOrbState.sanitizeSizeDp(sizeDp)
        FloatingOrbBus.updateState { it.copy(sizeDp = clamped) }
        viewModelScope.launch {
            prefsRepo.setFloatingOrbSizeDp(clamped)
        }
    }

    fun setAppIconChoice(choice: com.example.model.AppIconChoice) {
        viewModelScope.launch {
            prefsRepo.setAppIconChoice(choice)
        }
    }

    fun setMayaBubbleSizeDp(sizeDp: Float) {
        val clamped = com.example.model.MayaBubbleDefaults.sanitizeSizeDp(sizeDp)
        viewModelScope.launch {
            prefsRepo.setMayaBubbleSizeDp(clamped)
        }
    }

    fun clearLiveTranscript() {
        runtimeState.update {
            it.copy(
                liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.clear(),
                liveTranscriptMissing = false
            )
        }
    }

    fun setLiveTranscriptOpen(open: Boolean) {
        runtimeState.update { it.copy(liveTranscriptOpen = open) }
    }

    fun wasLastLiveStopUserInitiated(): Boolean = lastStopWasUserEnd

    fun refreshFloatingOrbPermission() {
        FloatingOrbBus.syncService(getApplication(), latestPrefsSnapshot.floatingOrbEnabled)
    }

    fun setCrowdModeEnabled(enabled: Boolean) {
        liveVoiceController.crowdModeEnabled = enabled
        bargeInListener.crowdModeEnabled = enabled
        viewModelScope.launch {
            prefsRepo.setCrowdModeEnabled(enabled)
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(
                    statusBanner = AppStrings.get(
                        lang,
                        if (enabled) R.string.str_crowd_mode_on_toast else R.string.str_crowd_mode_off_toast
                    )
                )
            }
        }
    }

    fun setWeakInternetClearVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setWeakInternetClearVoiceEnabled(enabled)
            if (enabled) {
                flushAndResetAudio()
                if (liveVoiceController.isLiveActive()) {
                    liveVoiceController.stopSession(notifyEnded = false)
                }
                runtimeState.update {
                    it.copy(
                        activeVoiceMode = com.example.voice.ActiveVoiceMode.VoiceControllerManual,
                        statusBanner = AppStrings.get(
                            uiState.value.language,
                            R.string.str_weak_internet_clear_voice_on_note
                        )
                    )
                }
            }
        }
    }

    fun setSpeakingAloneEnabled(enabled: Boolean) {
        speakerVerifier.speakingAloneLearningEnabled = enabled
        speakerVerifier.autoEnrollmentIncomplete =
            enrollmentEmbeddingsList.size < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
        viewModelScope.launch {
            prefsRepo.setSpeakingAloneEnabled(enabled)
            if (!enabled) {
                pendingUncertainVoiceEmbedding = null
                runtimeState.update {
                    it.copy(
                        pendingUncertainVoicePrompt = false,
                        statusBanner = AppStrings.get(
                            uiState.value.language,
                            R.string.str_speaking_alone_off_note
                        )
                    )
                }
            } else {
                runtimeState.update {
                    it.copy(
                        statusBanner = AppStrings.get(
                            uiState.value.language,
                            R.string.str_speaking_alone_on_note
                        )
                    )
                }
            }
        }
    }

    fun confirmSpeakingAloneYes() {
        val sample = pendingUncertainVoiceEmbedding
        val turnId = pendingUncertainVoiceTurnId ?: "unknown"
        val score = pendingUncertainVoiceScore
        val source = pendingUncertainVoiceSource.ifBlank { "Conversation" }
        val forEnrollment = pendingUncertainVoiceForEnrollment
        pendingUncertainVoiceEmbedding = null
        pendingUncertainVoiceTurnId = null
        pendingUncertainVoiceScore = null
        pendingUncertainVoiceSource = ""
        pendingUncertainVoiceForEnrollment = false
        runtimeState.update { it.copy(pendingUncertainVoicePrompt = false) }
        if (sample != null) {
            if (forEnrollment) {
                val newCount = forceAddConfirmedEnrollmentEmbedding(sample)
                if (speakerVerifier.state.value.hasVoiceprint) {
                    speakerVerifier.confirmBlendVoiceSample(sample)
                }
                val detail = "decision=YES, turnId=$turnId, src=$source, score=${score?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: "n/a"}, progress=$newCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET}"
                appendDiagnostic("Enrollment tick YES: $detail")
                com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                    category = "VoiceEnrollment",
                    summary = "User confirmed voice tick YES ($newCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET})",
                    detail = detail
                )
            } else {
                speakerVerifier.confirmBlendVoiceSample(sample).onSuccess {
                    runtimeState.update {
                        it.copy(
                            statusBanner = AppStrings.get(
                                uiState.value.language,
                                R.string.str_speaking_alone_learned_note
                            )
                        )
                    }
                }
                val curCount = uiState.value.enrollmentVerifiedCount
                val detail = "decision=YES, turnId=$turnId, src=$source, mode=blend_only, score=${score?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: "n/a"}, progress=$curCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET}"
                appendDiagnostic("Enrollment tick YES (blend): $detail")
                com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                    category = "VoiceEnrollment",
                    summary = "User confirmed voice tick YES (blended)",
                    detail = detail
                )
            }
        }
    }

    fun confirmSpeakingAloneNo() {
        val turnId = pendingUncertainVoiceTurnId ?: "unknown"
        val score = pendingUncertainVoiceScore
        val source = pendingUncertainVoiceSource.ifBlank { "Conversation" }
        val curCount = uiState.value.enrollmentVerifiedCount
        pendingUncertainVoiceEmbedding = null
        pendingUncertainVoiceTurnId = null
        pendingUncertainVoiceScore = null
        pendingUncertainVoiceSource = ""
        pendingUncertainVoiceForEnrollment = false
        runtimeState.update {
            it.copy(
                pendingUncertainVoicePrompt = false,
                statusBanner = AppStrings.get(
                    uiState.value.language,
                    R.string.str_speaking_alone_discarded_note
                )
            )
        }
        val detail = "decision=NO, turnId=$turnId, src=$source, score=${score?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: "n/a"}, progress=$curCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET}"
        appendDiagnostic("Enrollment tick NO: $detail")
        com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
            category = "VoiceEnrollment",
            summary = "User rejected voice tick NO (bar unchanged $curCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET})",
            detail = detail
        )
    }

    fun setSharedMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSharedMemoryEnabled(enabled)
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(
                    statusBanner = AppStrings.get(
                        lang,
                        if (enabled) R.string.str_memory_share_on_toast else R.string.str_memory_share_off_toast
                    )
                )
            }
        }
    }

    fun setActivePersona(persona: AssistantPersona) {
        switchPersonaWithGreeting(persona, fromLiveVoice = false, speakGreeting = false)
    }

    private fun switchPersonaWithGreeting(
        persona: AssistantPersona,
        fromLiveVoice: Boolean,
        speakGreeting: Boolean = true
    ) {
        val prevState = uiState.value
        val wasLive = fromLiveVoice ||
            prevState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            prevState.voiceState == VoiceSessionState.LIVE_CONNECTING
        if (wasLive && prevState.activePersona != persona) {
            liveVoiceController.stopSession(notifyEnded = false)
        }
        viewModelScope.launch {
            prefsRepo.setActivePersona(persona)
            val lang = prevState.language
            val bannerRes = if (persona == AssistantPersona.MAYA) {
                R.string.str_persona_switched_maya_toast
            } else {
                R.string.str_persona_switched_jarvis_toast
            }
            val banner = AppStrings.get(lang, bannerRes)
            runtimeState.update {
                it.copy(statusBanner = banner)
            }
            if (speakGreeting) {
                val greetingRes = if (persona == AssistantPersona.MAYA) {
                    R.string.str_persona_maya_greeting
                } else {
                    R.string.str_persona_jarvis_greeting
                }
                val greetState = prevState.copy(activePersona = persona)
                speakAsActivePersona(AppStrings.get(lang, greetingRes), greetState, flushExisting = true)
            }
        }
    }

    fun setMayaVoice(voice: JarvisVoice) {
        val currentState = uiState.value
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setMayaVoice(voice)
        }
        appendDiagnostic("Maya voice set to ${voice.apiVoiceName}")
        if (!wasLive) {
            val previewState = currentState.copy(
                activePersona = AssistantPersona.MAYA,
                mayaConfig = currentState.mayaConfig.copy(voice = voice)
            )
            speakAsActivePersona(
                AppStrings.get(currentState.language, R.string.str_maya_preview_sample),
                previewState,
                flushExisting = true
            )
        }
    }

    fun setMayaStylePreset(style: com.example.model.MayaStylePreset) {
        val currentState = uiState.value
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setMayaStylePreset(style)
        }
        val labelRes = when (style) {
            com.example.model.MayaStylePreset.WARM_CARING -> R.string.str_maya_mood_warm
            com.example.model.MayaStylePreset.WARM_AFFECTIONATE -> R.string.str_maya_mood_affectionate
            com.example.model.MayaStylePreset.PLAYFUL_CHEERFUL -> R.string.str_maya_mood_playful
            com.example.model.MayaStylePreset.CALM_THOUGHTFUL -> R.string.str_maya_mood_calm
            com.example.model.MayaStylePreset.SUPPORTIVE_HONEST -> R.string.str_maya_mood_supportive
            com.example.model.MayaStylePreset.CUSTOM -> R.string.str_maya_mood_custom
        }
        val styleLabel = AppStrings.get(currentState.language, labelRes)
        runtimeState.update {
            it.copy(
                statusBanner = if (style == com.example.model.MayaStylePreset.CUSTOM) {
                    AppStrings.get(currentState.language, R.string.str_maya_custom_mood_only_active)
                } else {
                    AppStrings.get(
                        currentState.language,
                        R.string.str_maya_style_saved_toast,
                        "$styleLabel • ${style.voice.apiVoiceName}"
                    )
                }
            )
        }
        ActiveFeatureTracker.set("MayaStyle:${style.id}")
        appendDiagnostic("Maya style set to ${style.id} (${style.voice.apiVoiceName})")
    }

    fun setMayaCustomMoodEnabled(enabled: Boolean) {
        val currentState = uiState.value
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        val prevStandard = currentState.mayaConfig.activeMoods
            .filter { it != MayaMoodPreset.CUSTOM }
            .toSet()
            .ifEmpty {
                currentState.mayaConfig.previousMoodsBeforeCustom
                    .filter { it != MayaMoodPreset.CUSTOM }
                    .toSet()
                    .ifEmpty { setOf(MayaMoodPreset.DEFAULT) }
            }
        viewModelScope.launch {
            if (enabled) {
                prefsRepo.setMayaCustomMoodState(enabled = true, previousMoodsToSave = prevStandard)
            } else {
                prefsRepo.setMayaCustomMoodState(
                    enabled = false,
                    restoredMoods = currentState.mayaConfig.previousMoodsBeforeCustom
                )
            }
        }
        val banner = AppStrings.get(
            currentState.language,
            if (enabled) R.string.str_maya_custom_mood_only_active else R.string.str_maya_custom_mood_restored
        )
        runtimeState.update { it.copy(statusBanner = banner) }
        ActiveFeatureTracker.set(if (enabled) "MayaMoods:custom_only" else "MayaMoods:restored")
        appendDiagnostic(
            if (enabled) "Maya Custom mood ON (saved previous: ${MayaMoodPreset.encodeSet(prevStandard)})"
            else "Maya Custom mood OFF (restored previous: ${MayaMoodPreset.encodeSet(currentState.mayaConfig.previousMoodsBeforeCustom)})"
        )
    }

    fun setEnrollmentSentenceLengthMode(mode: com.example.voice.EnrollmentSentenceLengthMode) {
        viewModelScope.launch {
            prefsRepo.setEnrollmentSentenceLengthMode(mode)
        }
        // Strictly NEVER alters or resets enrollmentVerifiedCount or saved voiceprint.
        appendDiagnostic("Enrollment sentence length mode set to ${mode.id} (progress unchanged=${runtimeState.value.enrollmentVerifiedCount}/20)")
    }

    fun addMayaCustomForbiddenItem(rawText: String) {
        val current = uiState.value.mayaConfig.customForbiddenItems
        val updated = com.example.model.CustomMoodSafetyGuard.addCustomForbiddenItem(current, rawText)
        if (updated === current || updated.size == current.size) return
        viewModelScope.launch {
            prefsRepo.setMayaCustomForbiddenItems(updated)
        }
        appendDiagnostic("Maya custom forbidden item added (total=${updated.size})")
    }

    fun toggleMayaCustomForbiddenItem(itemId: String, enabled: Boolean) {
        val current = uiState.value.mayaConfig.customForbiddenItems
        val updated = com.example.model.CustomMoodSafetyGuard.toggleCustomForbiddenItem(current, itemId, enabled)
        if (updated === current) return
        viewModelScope.launch {
            prefsRepo.setMayaCustomForbiddenItems(updated)
        }
        appendDiagnostic("Maya custom forbidden item toggled id=$itemId enabled=$enabled")
    }

    fun removeMayaCustomForbiddenItem(itemId: String) {
        val current = uiState.value.mayaConfig.customForbiddenItems
        val updated = com.example.model.CustomMoodSafetyGuard.removeCustomForbiddenItem(current, itemId)
        if (updated.size == current.size) return
        viewModelScope.launch {
            prefsRepo.setMayaCustomForbiddenItems(updated)
        }
        appendDiagnostic("Maya custom forbidden item removed id=$itemId (remaining=${updated.size})")
    }

    fun saveMayaCustomMoodDescription(
        rawDescription: String,
        rawForbiddenBehaviors: String = uiState.value.mayaConfig.customForbiddenBehaviors
    ) {
        val currentState = uiState.value
        val activeItems = currentState.mayaConfig.customForbiddenItems.ifEmpty {
            com.example.model.CustomMoodSafetyGuard.decodeForbiddenItems("", rawForbiddenBehaviors)
        }
        val sanitizedResult = com.example.model.CustomMoodSafetyGuard.sanitizeWithDetails(
            raw = rawDescription,
            customItems = activeItems
        )
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setMayaCustomMoodDescription(
                description = sanitizedResult.cleanedText,
                forbiddenBehaviors = activeItems.filter { it.enabled }.joinToString("\n") { it.text }
            )
        }
        val lang = currentState.language
        val reasonParts = buildList {
            sanitizedResult.removedPermanentCategories.forEach { cat ->
                add(if (lang == AppLanguage.BENGALI) cat.labelBn else cat.labelEn)
            }
            addAll(sanitizedResult.removedCustomEntries)
        }
        val banner = if (sanitizedResult.hadAnyRemoval) {
            AppStrings.get(
                lang,
                R.string.str_maya_custom_removed_reason_fmt,
                reasonParts.joinToString(", ")
            )
        } else {
            AppStrings.get(lang, R.string.str_maya_custom_mood_saved)
        }
        runtimeState.update { it.copy(statusBanner = banner) }
        appendDiagnostic(
            if (sanitizedResult.hadAnyRemoval) {
                "Maya Custom mood sanitized (removedRules=${reasonParts.joinToString(", ")})"
            } else {
                "Maya Custom mood saved (${sanitizedResult.cleanedText.length} chars, customForbiddenCount=${activeItems.count { it.enabled }})"
            }
        )
        if (sanitizedResult.hadAnyRemoval) {
            com.example.diagnostics.JarvisTerminalLog.record(
                category = com.example.diagnostics.TerminalCategory.LLM,
                stage = com.example.skills.SkillStages.STAGE_MAYA_PERSONA_FILTERED,
                status = com.example.diagnostics.TerminalStatus.WARN,
                component = "MayaPersona",
                screen = "Settings",
                message = "MAYA_PERSONA_FILTERED removedCount=${reasonParts.size} permanent=${sanitizedResult.removedPermanentCategories.size} custom=${sanitizedResult.removedCustomEntries.size}"
            )
        }
    }

    fun downloadCatalogSkill(entry: com.example.skills.SkillCatalogEntry) {
        viewModelScope.launch {
            skillManager.downloadCatalogSkill(entry)
        }
    }

    fun downloadCustomSkill(rawUrl: String, customName: String) {
        viewModelScope.launch {
            skillManager.downloadCustomSkill(rawUrl, customName)
        }
    }

    fun cancelSkillDownload(skillId: String?) {
        skillManager.cancelDownload(skillId)
    }

    fun setSkillEnabled(skillId: String, enabled: Boolean) {
        skillManager.setSkillEnabled(skillId, enabled)
    }

    fun logSkillSearch(query: String, resultCount: Int) {
        skillManager.searchLocalCatalog(query)
    }

    fun deleteSkill(skillId: String) {
        skillManager.deleteSkill(skillId)
    }

    fun refreshSkillCatalog() {
        viewModelScope.launch {
            skillManager.refreshCatalogStatus()
        }
    }

    fun saveMayaBehaviorInstructions(rawText: String) {
        val wordCount = com.example.model.MayaBehaviorConfig.countWords(rawText)
        val overLimit = wordCount > com.example.model.MayaBehaviorConfig.MAX_WORDS
        val lang = uiState.value.language
        viewModelScope.launch {
            prefsRepo.setMayaBehaviorInstructions(rawText)
        }
        val countFormatted = com.example.model.MayaBehaviorConfig.formatWordCount(wordCount, lang)
        val banner = if (overLimit) {
            AppStrings.get(
                lang,
                R.string.str_maya_behavior_saved_over_limit_fmt,
                countFormatted
            )
        } else {
            AppStrings.get(
                lang,
                R.string.str_maya_behavior_saved_fmt,
                countFormatted
            )
        }
        runtimeState.update { it.copy(statusBanner = banner) }
        // Privacy rule: NEVER log the behavior text itself — log ONLY the word count.
        appendDiagnostic("MAYA_BEHAVIOR_SAVED words=$wordCount overLimit=$overLimit")
    }

    fun resetMayaBehaviorInstructions() {
        val lang = uiState.value.language
        viewModelScope.launch {
            prefsRepo.resetMayaBehaviorInstructions()
        }
        runtimeState.update {
            it.copy(
                statusBanner = AppStrings.get(lang, R.string.str_maya_behavior_reset_done)
            )
        }
        // Privacy rule: log ONLY word count.
        appendDiagnostic("MAYA_BEHAVIOR_RESET words=0")
    }

    fun showBannerMessage(message: String) {
        runtimeState.update { it.copy(statusBanner = message) }
    }

    fun setMayaMoodPreset(preset: MayaMoodPreset) {
        setMayaStylePreset(com.example.model.MayaStylePreset.fromMoodAndVoice(preset))
    }

    fun toggleMayaMood(mood: MayaMoodPreset) {
        val currentState = uiState.value
        if (mood == MayaMoodPreset.CUSTOM) {
            setMayaCustomMoodEnabled(!currentState.mayaConfig.customMoodEnabled)
            return
        }
        if (currentState.mayaConfig.customMoodEnabled) {
            // Switching any standard mood exits exclusive Custom mode cleanly.
            val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
                currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                    currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
                )
            if (wasLive) {
                liveVoiceController.stopSession(notifyEnded = true)
            }
            val next = setOf(mood)
            viewModelScope.launch {
                prefsRepo.setMayaActiveMoods(next)
            }
            ActiveFeatureTracker.set("MayaMoods:${MayaMoodPreset.encodeSet(next)}")
            appendDiagnostic("Maya exited Custom mood -> ${MayaMoodPreset.encodeSet(next)}")
            return
        }
        val currentMoods = currentState.mayaConfig.effectiveMoods
        if (mood in currentMoods && currentMoods.size <= 1) {
            runtimeState.update {
                it.copy(
                    statusBanner = AppStrings.get(
                        currentState.language,
                        R.string.str_maya_mood_blend_min_one_toast
                    )
                )
            }
            return
        }
        val nextMoods = MayaMoodPreset.toggle(currentMoods, mood)
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setMayaActiveMoods(nextMoods)
        }
        ActiveFeatureTracker.set("MayaMoods:${MayaMoodPreset.encodeSet(nextMoods)}")
        appendDiagnostic("Maya active moods: ${MayaMoodPreset.encodeSet(nextMoods)}")
    }

    fun toggleAllMayaMoods() {
        val currentState = uiState.value
        val currentMoods = currentState.mayaConfig.effectiveMoods
        val nextMoods = MayaMoodPreset.toggleAll(
            current = currentMoods,
            primaryFallback = currentState.mayaConfig.stylePreset.moodPreset
        )
        val wasLive = currentState.activePersona == AssistantPersona.MAYA && (
            currentState.voiceState == VoiceSessionState.LIVE_ACTIVE ||
                currentState.voiceState == VoiceSessionState.LIVE_CONNECTING
            )
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setMayaActiveMoods(nextMoods)
        }
        ActiveFeatureTracker.set("MayaMoods:${MayaMoodPreset.encodeSet(nextMoods)}")
        appendDiagnostic("Maya active moods (toggleAll): ${MayaMoodPreset.encodeSet(nextMoods)}")
    }

    fun previewMayaStyle(style: com.example.model.MayaStylePreset) {
        val state = uiState.value
        val styleLabelRes = when (style) {
            com.example.model.MayaStylePreset.WARM_CARING -> R.string.str_maya_mood_warm
            com.example.model.MayaStylePreset.WARM_AFFECTIONATE -> R.string.str_maya_mood_affectionate
            com.example.model.MayaStylePreset.PLAYFUL_CHEERFUL -> R.string.str_maya_mood_playful
            com.example.model.MayaStylePreset.CALM_THOUGHTFUL -> R.string.str_maya_mood_calm
            com.example.model.MayaStylePreset.SUPPORTIVE_HONEST -> R.string.str_maya_mood_supportive
            com.example.model.MayaStylePreset.CUSTOM -> R.string.str_maya_mood_custom
        }
        val styleNameBn = AppStrings.get(AppLanguage.BENGALI, styleLabelRes)
        val sampleText = AppStrings.get(AppLanguage.BENGALI, R.string.str_maya_style_sample_line, styleNameBn)
        runtimeState.update { it.copy(previewingMayaStyleId = style.id, ttsError = null) }
        val mayaCfg = state.mayaConfig
        val elevenKey = keyVault.getApiKeyForSlot(ELEVENLABS_KEY_SLOT)
        if (mayaCfg.ttsProvider == MayaTtsProvider.ELEVENLABS &&
            elevenKey.isNotBlank() &&
            mayaCfg.elevenLabsVoiceId.isNotBlank()
        ) {
            elevenLabsTtsClient.speakOrFallback(
                text = sampleText,
                apiKey = elevenKey,
                voiceId = mayaCfg.elevenLabsVoiceId,
                onFallbackNeeded = {
                    voiceController.speak(
                        text = sampleText,
                        language = AppLanguage.BENGALI,
                        voice = style.voice,
                        flushExisting = true,
                        speechRateOverride = style.sampleRate,
                        pitchOverride = style.samplePitch
                    )
                }
            )
        } else {
            voiceController.speak(
                text = sampleText,
                language = AppLanguage.BENGALI,
                voice = style.voice,
                flushExisting = true,
                speechRateOverride = style.sampleRate,
                pitchOverride = style.samplePitch
            )
        }
        ActiveFeatureTracker.set("MayaStylePreview:${style.id}")
    }

    fun dismissTtsError() {
        runtimeState.update { it.copy(ttsError = null) }
    }

    fun retryTtsAfterError() {
        runtimeState.update { it.copy(ttsError = null) }
        voiceController.retryLastTts()
    }

    fun openAndroidTtsSettings() {
        val opened = com.example.voice.TtsSettingsHelper.openTtsSettings(getApplication())
        if (!opened) {
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(statusBanner = AppStrings.get(lang, R.string.str_tts_settings_unavailable_toast))
            }
        }
    }

    fun switchMayaToElevenLabsFromTtsError() {
        viewModelScope.launch {
            prefsRepo.setMayaTtsProvider(MayaTtsProvider.ELEVENLABS)
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(
                    ttsError = null,
                    statusBanner = AppStrings.get(lang, R.string.str_tts_elevenlabs_selected_toast)
                )
            }
        }
    }

    fun setMayaTtsProvider(provider: MayaTtsProvider) {
        viewModelScope.launch { prefsRepo.setMayaTtsProvider(provider) }
    }

    fun saveMayaVoiceSettings(
        speechRate: Float,
        pitch: Float,
        elevenLabsVoiceId: String,
        elevenLabsApiKey: String
    ) {
        viewModelScope.launch {
            prefsRepo.setMayaSpeechSettings(speechRate, pitch, elevenLabsVoiceId)
            if (elevenLabsApiKey.isNotBlank()) {
                keyVault.saveApiKeyForSlot(ELEVENLABS_KEY_SLOT, elevenLabsApiKey)
            }
            refreshKeyMetadata()
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(statusBanner = AppStrings.get(lang, R.string.str_maya_voice_saved_toast))
            }
        }
    }

    fun removeMayaElevenLabsKey() {
        keyVault.removeApiKeyForSlot(ELEVENLABS_KEY_SLOT)
        refreshKeyMetadata()
    }

    fun previewMayaVoice() {
        val state = uiState.value
        val sample = AppStrings.get(state.language, R.string.str_maya_preview_sample)
        val previewState = state.copy(activePersona = AssistantPersona.MAYA)
        speakAsActivePersona(sample, previewState, flushExisting = true)
    }

    fun saveMayaPortraitFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(app, uri)
                val target = File(app.filesDir, "maya_portrait.jpg")
                val input = app.contentResolver.openInputStream(uri) ?: run {
                    val retryMsg = AppStrings.get(uiState.value.language, R.string.file_pick_error_retry)
                    runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
                    return@launch
                }
                input.use { src ->
                    FileOutputStream(target).use { dst ->
                        src.copyTo(dst)
                    }
                }
                prefsRepo.setMayaPortraitPath(target.absolutePath)
                runtimeState.update {
                    it.copy(statusBanner = AppStrings.get(uiState.value.language, R.string.str_maya_portrait_updated_toast))
                }
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("saveMayaPortraitFromUri", t)
                val retryMsg = AppStrings.get(uiState.value.language, R.string.file_pick_error_retry)
                runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
            }
        }
    }

    fun resetMayaPortrait() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val target = File(app.filesDir, "maya_portrait.jpg")
                if (target.exists()) target.delete()
            } catch (_: Exception) {
            }
            prefsRepo.setMayaPortraitPath("")
            runtimeState.update {
                it.copy(statusBanner = AppStrings.get(uiState.value.language, R.string.str_maya_portrait_reset_toast))
            }
        }
    }

    fun confirmPendingMemorySave() {
        val pending = runtimeState.value.pendingMemoryConfirm ?: return
        runtimeState.update { it.copy(pendingMemoryConfirm = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val state = uiState.value
            val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                state.activePersona,
                state.sharedMemoryEnabled
            )
            when (pending.kind) {
                PendingMemoryKind.PREFERENCE_LIKE -> {
                    repository.addPersonalMemoryItem(
                        text = pending.text,
                        listType = PersonalMemoryListType.LIKES_DISLIKES,
                        polarity = "like",
                        source = pending.source,
                        language = pending.language,
                        ownerPersona = owner
                    )
                }
                PendingMemoryKind.PREFERENCE_DISLIKE -> {
                    repository.addPersonalMemoryItem(
                        text = pending.text,
                        listType = PersonalMemoryListType.LIKES_DISLIKES,
                        polarity = "dislike",
                        source = pending.source,
                        language = pending.language,
                        ownerPersona = owner
                    )
                }
                PendingMemoryKind.RECURRING_REQUEST -> {
                    val updated = runtimeState.value.recurringRequests + RecurringRequestItem(
                        text = pending.text,
                        scheduleHint = pending.scheduleHint,
                        source = pending.source,
                        language = pending.language,
                        ownerPersona = owner
                    )
                    val snapshot = MemoryJsonSnapshot(
                        notes = repository.getAllNotesSnapshot(),
                        personalItems = repository.getAllPersonalMemorySnapshot(),
                        recurringRequests = updated
                    )
                    memoryFileStore.saveAtomic(snapshot)
                    runtimeState.update {
                        it.copy(
                            recurringRequests = updated,
                            memoryJsonCount = snapshot.totalCount
                        )
                    }
                }
                PendingMemoryKind.NOTE -> {
                    repository.addNote(pending.text, source = pending.source, ownerPersona = owner)
                }
            }
            val lang = uiState.value.language
            runtimeState.update {
                it.copy(statusBanner = AppStrings.get(lang, R.string.str_memory_saved_toast))
            }
        }
    }

    private fun autoSaveMemorySilently(candidate: PendingMemoryConfirmRequest, state: JarvisUiState) {
        if (com.example.data.local.SensitiveMemoryFilter.isSensitive(candidate.text)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val owner = com.example.model.MemoryScopeFilter.ownerForNewItem(
                    state.activePersona,
                    state.sharedMemoryEnabled
                )
                val normalizedText = candidate.text.trim().lowercase(Locale.ROOT)
                when (candidate.kind) {
                    PendingMemoryKind.PREFERENCE_LIKE, PendingMemoryKind.PREFERENCE_DISLIKE -> {
                        val existing = repository.getAllPersonalMemorySnapshot()
                        val exists = existing.any {
                            it.listName == PersonalMemoryListType.LIKES_DISLIKES.storageKey &&
                                it.text.trim().lowercase(Locale.ROOT) == normalizedText
                        }
                        if (!exists) {
                            repository.addPersonalMemoryItem(
                                text = candidate.text,
                                listType = PersonalMemoryListType.LIKES_DISLIKES,
                                polarity = if (candidate.kind == PendingMemoryKind.PREFERENCE_LIKE) "like" else "dislike",
                                source = candidate.source,
                                language = candidate.language,
                                ownerPersona = owner
                            )
                        }
                    }
                    PendingMemoryKind.RECURRING_REQUEST -> {
                        val currentRecurring = runtimeState.value.recurringRequests
                        val exists = currentRecurring.any {
                            it.text.trim().lowercase(Locale.ROOT) == normalizedText
                        }
                        if (!exists) {
                            val updated = currentRecurring + RecurringRequestItem(
                                text = candidate.text,
                                scheduleHint = candidate.scheduleHint,
                                source = candidate.source,
                                language = candidate.language,
                                ownerPersona = owner
                            )
                            val snapshot = MemoryJsonSnapshot(
                                notes = repository.getAllNotesSnapshot(),
                                personalItems = repository.getAllPersonalMemorySnapshot(),
                                recurringRequests = updated
                            )
                            memoryFileStore.saveAtomic(snapshot)
                            runtimeState.update {
                                it.copy(
                                    recurringRequests = updated,
                                    memoryJsonCount = snapshot.totalCount
                                )
                            }
                        }
                    }
                    PendingMemoryKind.NOTE -> {
                        val existing = repository.getAllNotesSnapshot()
                        val exists = existing.any {
                            it.content.trim().lowercase(Locale.ROOT) == normalizedText
                        }
                        if (!exists) {
                            repository.addNote(
                                content = candidate.text,
                                source = "auto_${candidate.source}",
                                ownerPersona = owner
                            )
                        }
                    }
                }
                // Intentionally silent: NO toast, NO banner, NO spoken confirmation.
            } catch (_: Exception) {
            }
        }
    }

    fun dismissPendingMemorySave() {
        runtimeState.update { it.copy(pendingMemoryConfirm = null) }
    }

    fun deleteRecurringRequest(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = runtimeState.value.recurringRequests.filterNot { it.id == id }
            val snapshot = MemoryJsonSnapshot(
                notes = repository.getAllNotesSnapshot(),
                personalItems = repository.getAllPersonalMemorySnapshot(),
                recurringRequests = updated
            )
            memoryFileStore.saveAtomic(snapshot)
            runtimeState.update {
                it.copy(
                    recurringRequests = updated,
                    memoryJsonCount = snapshot.totalCount
                )
            }
        }
    }

    fun exportMemoryToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val lang = uiState.value.language
            try {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(getApplication(), uri, includeWrite = true)
                val snapshot = MemoryJsonSnapshot(
                    notes = repository.getAllNotesSnapshot(),
                    personalItems = repository.getAllPersonalMemorySnapshot(),
                    recurringRequests = runtimeState.value.recurringRequests
                )
                memoryFileStore.saveAtomic(snapshot)
                memoryFileStore.exportToUri(uri, snapshot).fold(
                    onSuccess = { count ->
                        runtimeState.update {
                            it.copy(statusBanner = AppStrings.get(lang, R.string.str_memory_export_success, count))
                        }
                    },
                    onFailure = { err ->
                        com.example.music.FilePickAndPermissionLogger.logPickError("exportMemoryToUri", err)
                        val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                        runtimeState.update {
                            it.copy(errorMessage = retryMsg, toastMessage = retryMsg)
                        }
                    }
                )
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("exportMemoryToUri", t)
                val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
            }
        }
    }

    fun importMemoryFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val lang = uiState.value.language
            memoryFileStore.importFromUri(uri).fold(
                onSuccess = { incoming ->
                    val current = MemoryJsonSnapshot(
                        notes = repository.getAllNotesSnapshot(),
                        personalItems = repository.getAllPersonalMemorySnapshot(),
                        recurringRequests = runtimeState.value.recurringRequests
                    )
                    val merged = MemoryFileCodec.merge(current, incoming)
                    val existingNoteKeys = current.notes.mapTo(mutableSetOf()) { it.content.trim().lowercase(Locale.ROOT) }
                    merged.notes.forEach { n ->
                        if (existingNoteKeys.add(n.content.trim().lowercase(Locale.ROOT))) {
                            repository.addNote(n.content, source = n.source, ownerPersona = n.ownerPersona)
                        }
                    }
                    val existingPersonalKeys = current.personalItems.mapTo(mutableSetOf()) {
                        "${it.listName}|${it.text.trim().lowercase(Locale.ROOT)}"
                    }
                    merged.personalItems.forEach { p ->
                        val k = "${p.listName}|${p.text.trim().lowercase(Locale.ROOT)}"
                        if (existingPersonalKeys.add(k)) {
                            repository.addPersonalMemoryItem(
                                text = p.text,
                                listType = PersonalMemoryListType.fromKey(p.listName),
                                polarity = p.polarity,
                                source = p.source,
                                language = p.language,
                                optionalLink = p.optionalLink,
                                ownerPersona = p.ownerPersona
                            )
                        }
                    }
                    memoryFileStore.saveAtomic(merged)
                    runtimeState.update {
                        it.copy(
                            recurringRequests = merged.recurringRequests,
                            memoryJsonCount = merged.totalCount,
                            statusBanner = AppStrings.get(lang, R.string.str_memory_import_success, incoming.totalCount)
                        )
                    }
                },
                onFailure = { err ->
                    runtimeState.update {
                        it.copy(errorMessage = AppStrings.get(lang, R.string.str_memory_import_failed, err.message ?: "error"))
                    }
                }
            )
        }
    }

    fun setHomeUpdatePanelOpen(open: Boolean) {
        _homeUpdatePanelOpen.value = open
    }

    fun onHomeUpdateButtonTapped() {
        val currentApk = apkUpdater.state.value
        val currentCheck = runtimeState.value.updateCheckResult
        if (currentApk is ApkUpdateUiState.ReadyToInstall ||
            currentApk is ApkUpdateUiState.Downloading ||
            currentApk is ApkUpdateUiState.NeedsInstallPermission ||
            currentCheck is UpdateCheckResult.UpdateAvailable
        ) {
            _homeUpdatePanelOpen.value = true
            return
        }
        if (currentCheck is UpdateCheckResult.Checking) return
        viewModelScope.launch {
            val lang = uiState.value.language
            val checkingMsg = AppStrings.get(lang, R.string.home_update_checking_msg)
            runtimeState.update {
                it.copy(
                    updateCheckResult = UpdateCheckResult.Checking,
                    statusBanner = checkingMsg
                )
            }
            val result = updateChecker.checkForUpdate(
                repoInput = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME,
                githubToken = keyVault.getGithubToken()
            )
            runtimeState.update {
                it.copy(updateCheckResult = result, pendingUpdateDownloadUrl = null)
            }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _homeUpdatePanelOpen.value = true
                }
                is UpdateCheckResult.UpToDate -> {
                    val msg = AppStrings.get(lang, R.string.home_update_up_to_date_msg)
                    runtimeState.update { it.copy(statusBanner = msg, toastMessage = msg) }
                }
                is UpdateCheckResult.Error -> {
                    runtimeState.update { it.copy(statusBanner = result.message, toastMessage = result.message) }
                }
                else -> Unit
            }
        }
    }

    fun startInAppUpdate(downloadUrl: String, speakStatus: Boolean = false) {
        if (speakStatus) {
            val state = uiState.value
            val dlVoice = AppStrings.get(state.language, R.string.home_update_downloading_voice)
            runtimeState.update { it.copy(statusBanner = dlVoice, toastMessage = dlVoice) }
            if (state.autoSpeakReplies) {
                speakAsActivePersona(dlVoice, state)
            }
        }
        viewModelScope.launch {
            apkUpdater.downloadAndInstall(downloadUrl)
        }
    }

    fun retryInAppInstall() {
        apkUpdater.retryInstallIfReady()
    }

    fun openInstallPermissionSettings() {
        apkUpdater.openInstallPermissionSettings()
    }

    fun resetInAppUpdate() {
        apkUpdater.reset()
    }

    fun downloadCustomModel(url: String, sha256: String) {
        viewModelScope.launch {
            prefsRepo.setCustomModelDownloadInput(url, sha256)
            customModelDownloader.downloadModel(url, sha256)
        }
    }

    fun deleteCustomModel(fileName: String) {
        customModelDownloader.deleteModel(fileName)
    }

    fun saveCustomModelDraft(url: String, sha256: String) {
        viewModelScope.launch {
            prefsRepo.setCustomModelDownloadInput(url, sha256)
        }
    }

    /**
     * Strict Voiceprint Gate for ALL Phone Control commands (always required even if "Only My Voice" toggle is OFF).
     * Calls and Screen Lock enforce a higher similarity threshold (`speakerVerifier.sensitiveThreshold()`).
     */
    private fun tryExecuteVerifiedPhoneCommand(
        transcript: String,
        audioSamples: FloatArray?,
        alreadyVerifiedScore: Float?,
        fromLiveVoice: Boolean,
        fromTapSpeechRecognizer: Boolean
    ) {
        val pendingCandidates = runtimeState.value.pendingDisambiguationContacts
        if (pendingCandidates.isNotEmpty()) {
            val picked = PhoneCommandParser.parseDisambiguationChoice(transcript, pendingCandidates)
            if (picked != null) {
                tryExecuteVerifiedPhoneActionDirectly(
                    action = PhoneAction.CallContact(picked.phoneNumber),
                    audioSamples = audioSamples,
                    alreadyVerifiedScore = alreadyVerifiedScore,
                    fromLiveVoice = fromLiveVoice,
                    fromTapSpeechRecognizer = fromTapSpeechRecognizer,
                    resolvedContactOverride = picked
                )
                return
            } else {
                runtimeState.update { it.copy(pendingDisambiguationContacts = emptyList()) }
            }
        }
        val parsed = PhoneCommandParser.parse(transcript) ?: return
        tryExecuteVerifiedPhoneActionDirectly(
            action = parsed,
            audioSamples = audioSamples,
            alreadyVerifiedScore = alreadyVerifiedScore,
            fromLiveVoice = fromLiveVoice,
            fromTapSpeechRecognizer = fromTapSpeechRecognizer
        )
    }

    private fun tryExecuteVerifiedPhoneActionDirectly(
        action: PhoneAction,
        audioSamples: FloatArray?,
        alreadyVerifiedScore: Float?,
        fromLiveVoice: Boolean,
        fromTapSpeechRecognizer: Boolean,
        resolvedContactOverride: ContactEntry? = null
    ) {
        speakerVerifier.refreshModelAndVoiceprintState()
        resourceManager.refreshState(uiState.value.githubRepo)
        val snap = speakerVerifier.state.value
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)

        if (!snap.isModelPresent) {
            val missingPack = resourceManager.findPackById(AppResourceManager.SPEAKER_MODEL_PACK_ID)
            if (fromLiveVoice) liveVoiceController.interruptCurrentPlayback()
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = missingPack,
                    errorMessage = strings.phoneVoiceprintRequiredWarning
                )
            }
            voiceController.speak(strings.phoneVoiceprintRequiredWarning, state.language, state.selectedVoice, flushExisting = true)
            return
        }

        if (!snap.hasVoiceprint) {
            if (fromLiveVoice) liveVoiceController.interruptCurrentPlayback()
            runtimeState.update {
                it.copy(
                    errorMessage = strings.phoneVoiceprintRequiredWarning,
                    statusBanner = strings.phoneVoiceprintRequiredWarning
                )
            }
            voiceController.speak(strings.phoneVoiceprintRequiredWarning, state.language, state.selectedVoice, flushExisting = true)
            return
        }

        val requiredThreshold = if (action.isHighSecurity) {
            speakerVerifier.sensitiveThreshold()
        } else {
            snap.threshold
        }

        // Fast path: if we already captured verified audio in this turn, re-check against required threshold
        if (alreadyVerifiedScore != null && alreadyVerifiedScore >= requiredThreshold) {
            executeResolvedPhoneAction(action, resolvedContactOverride, fromLiveVoice)
            return
        }

        // Evaluate available captured samples off the main thread
        if (audioSamples != null && audioSamples.isNotEmpty()) {
            viewModelScope.launch {
                val eval = withContext(Dispatchers.Default) {
                    speakerVerifier.evaluateWithOutcome(
                        samples = audioSamples,
                        thresholdOverride = requiredThreshold,
                        allowAdaptiveLearning = !action.isHighSecurity,
                        isAssistantSpeaking = voiceController.isSpeaking() || runtimeState.value.isLiveSpeaking
                    )
                }
                when (eval.status) {
                    SpeakerEvalStatus.MATCHED -> {
                        executeResolvedPhoneAction(action, resolvedContactOverride, fromLiveVoice)
                    }
                    SpeakerEvalStatus.REJECTED_STRANGER -> {
                        if (fromLiveVoice) liveVoiceController.interruptCurrentPlayback()
                        runtimeState.update { it.copy(errorMessage = strings.phoneStrangerBlockedWarning) }
                        markStrangerRejected(eval.score, eval.threshold)
                        voiceController.speak(strings.phoneStrangerBlockedWarning, state.language, state.selectedVoice, flushExisting = true)
                    }
                    SpeakerEvalStatus.SILENCE_NO_SPEECH,
                    SpeakerEvalStatus.ERROR -> {
                        if (!fromTapSpeechRecognizer) {
                            requestInteractivePhoneVoiceVerification(action, requiredThreshold, resolvedContactOverride, fromLiveVoice)
                        } else {
                            requestInteractivePhoneVoiceVerification(action, requiredThreshold, resolvedContactOverride, fromLiveVoice)
                        }
                    }
                }
            }
            return
        }

        // Fallback: ask owner for a 2.5s spoken confirmation when invoked without audio samples (e.g. typed text)
        requestInteractivePhoneVoiceVerification(action, requiredThreshold, resolvedContactOverride, fromLiveVoice)
    }

    private fun requestInteractivePhoneVoiceVerification(
        action: PhoneAction,
        requiredThreshold: Float,
        resolvedContactOverride: ContactEntry?,
        fromLiveVoice: Boolean
    ) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        if (fromLiveVoice) {
            viewModelScope.launch {
                val eval = withContext(Dispatchers.Default) {
                    liveVoiceController.evaluateRecentSpeakerSync(thresholdOverride = requiredThreshold)
                }
                if (eval != null && eval.accepted) {
                    executeResolvedPhoneAction(action, resolvedContactOverride, fromLiveVoice = true)
                } else {
                    liveVoiceController.interruptCurrentPlayback()
                    runtimeState.update { it.copy(errorMessage = strings.phoneStrangerBlockedWarning) }
                    if (eval?.status == SpeakerEvalStatus.REJECTED_STRANGER) {
                        markStrangerRejected(eval.score, requiredThreshold)
                    }
                    voiceController.speak(strings.phoneStrangerBlockedWarning, state.language, state.selectedVoice, flushExisting = true)
                }
            }
            return
        }

        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.LISTENING,
                statusBanner = strings.voiceLockVerifyingPrompt
            )
        }
        voiceController.speak(
            text = strings.voiceLockVerifyingPrompt,
            language = state.language,
            voice = state.selectedVoice,
            flushExisting = true
        )
        viewModelScope.launch {
            delay(2000L)
            voiceController.captureSampleAndVerifySpeaker(
                thresholdOverride = requiredThreshold,
                onVerifiedResult = { accepted, score, threshold ->
                    if (accepted) {
                        executeResolvedPhoneAction(action, resolvedContactOverride, fromLiveVoice = false)
                    } else {
                        runtimeState.update {
                            it.copy(
                                voiceState = VoiceSessionState.IDLE,
                                errorMessage = strings.phoneStrangerBlockedWarning
                            )
                        }
                        markStrangerRejected(score, threshold)
                        voiceController.speak(strings.phoneStrangerBlockedWarning, state.language, state.selectedVoice, flushExisting = true)
                    }
                },
                onVerifyError = { err ->
                    runtimeState.update {
                        it.copy(voiceState = VoiceSessionState.IDLE, errorMessage = err)
                    }
                }
            )
        }
    }

    private fun executeResolvedPhoneAction(
        action: PhoneAction,
        resolvedContactOverride: ContactEntry?,
        fromLiveVoice: Boolean
    ) {
        val state = uiState.value
        val isBn = state.language == AppLanguage.BENGALI
        val outcome = if (resolvedContactOverride != null) {
            phoneActionExecutor.placeDirectCall(resolvedContactOverride, isBn)
        } else {
            phoneActionExecutor.execute(
                action = action,
                prefs = state.phoneControl,
                language = state.language
            )
        }
        if (fromLiveVoice) {
            liveVoiceController.interruptCurrentPlayback()
        }
        when (outcome) {
            is PhoneActionOutcome.Executed -> {
                runtimeState.update {
                    it.copy(
                        voiceState = if (fromLiveVoice) it.voiceState else VoiceSessionState.IDLE,
                        pendingDisambiguationContacts = emptyList(),
                        isStrangerRejected = false,
                        errorMessage = null,
                        statusBanner = outcome.spokenReply,
                        toastMessage = outcome.spokenReply
                    )
                }
                if (state.autoSpeakReplies && outcome.spokenReply.isNotBlank()) {
                    voiceController.speak(outcome.spokenReply, state.language, state.selectedVoice, flushExisting = true)
                }
                if (state.wakeWordEnabled &&
                    !isEnrollmentActive &&
                    (action is PhoneAction.OpenApp || action is PhoneAction.NavigateTo)
                ) {
                    viewModelScope.launch {
                        delay(700L)
                        startWakeWordStandbyIfAllowed(state.language, wakeEnabledOverride = true)
                    }
                }
            }
            is PhoneActionOutcome.DisambiguationNeeded -> {
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        pendingDisambiguationContacts = outcome.candidates,
                        statusBanner = outcome.spokenPrompt
                    )
                }
                voiceController.speak(outcome.spokenPrompt, state.language, state.selectedVoice, flushExisting = true)
                viewModelScope.launch {
                    delay(2600L)
                    if (runtimeState.value.pendingDisambiguationContacts.isNotEmpty() &&
                        runtimeState.value.voiceState == VoiceSessionState.IDLE
                    ) {
                        startVoiceCapture()
                    }
                }
            }
            is PhoneActionOutcome.FeatureDisabledOrPermissionMissing -> {
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        pendingDisambiguationContacts = emptyList(),
                        errorMessage = outcome.spokenPrompt
                    )
                }
                voiceController.speak(outcome.spokenPrompt, state.language, state.selectedVoice, flushExisting = true)
            }
            is PhoneActionOutcome.Failed -> {
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        pendingDisambiguationContacts = emptyList(),
                        errorMessage = outcome.spokenReason
                    )
                }
                voiceController.speak(outcome.spokenReason, state.language, state.selectedVoice, flushExisting = true)
            }
        }
    }

    private fun parsePhoneCmdTag(reply: String): PhoneAction? {
        val m = Regex("\\[PHONE_CMD:\\s*([^\\]]+)\\]", RegexOption.IGNORE_CASE).find(reply) ?: return null
        val payload = m.groupValues[1].trim()
        val parts = payload.split("|").map { it.trim() }
        val cmd = parts.firstOrNull()?.uppercase(Locale.US) ?: return null
        val arg = parts.getOrNull(1).orEmpty()
        return when (cmd) {
            "CALL" -> if (arg.isNotEmpty()) PhoneAction.CallContact(arg) else null
            "ANSWER_CALL" -> PhoneAction.AnswerIncomingCall
            "END_CALL" -> PhoneAction.EndIncomingCall
            "SPEAKER" -> PhoneAction.ToggleSpeakerCall(enable = arg.equals("ON", ignoreCase = true))
            "TIMER" -> arg.toIntOrNull()?.takeIf { it > 0 }?.let { PhoneAction.SetTimer(it, "Jarvis Timer") }
            "ALARM" -> PhoneCommandParser.parseTimeFromText(arg)?.let {
                PhoneAction.SetAlarm(it.first, it.second, "Jarvis Alarm")
            }
            "DISMISS_ALARM" -> PhoneAction.DismissAlarm
            "EVENTS_TODAY" -> PhoneAction.ReadTodayEvents
            "NAV" -> if (arg.isNotEmpty()) PhoneAction.NavigateTo(arg) else null
            "LOCK_SCREEN" -> PhoneAction.LockPhoneScreen
            "OPEN" -> if (arg.isNotEmpty()) PhoneAction.OpenApp(arg) else null
            else -> null
        }
    }

    /**
     * Executes voice-triggered Only My Voice ON/OFF commands ONLY after speaker verification succeeds.
     * Speaks a confirmation aloud without touching chat history.
     */
    fun handleVoiceLockCommand(
        enable: Boolean,
        alreadyVerified: Boolean,
        fromLiveVoice: Boolean,
        fromTapSpeechRecognizer: Boolean
    ) {
        speakerVerifier.refreshModelAndVoiceprintState()
        resourceManager.refreshState(uiState.value.githubRepo)
        val snap = speakerVerifier.state.value
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)

        if (!snap.isModelPresent) {
            val missingPack = resourceManager.findPackById(AppResourceManager.SPEAKER_MODEL_PACK_ID)
            val packName = missingPack?.let {
                if (state.language == AppLanguage.BENGALI) it.titleBn else it.titleEn
            } ?: "ECAPA-TDNN512"
            val promptMsg = String.format(strings.missingResourcePromptFormat, packName)
            if (fromLiveVoice) liveVoiceController.interruptCurrentPlayback()
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = missingPack,
                    errorMessage = promptMsg,
                    statusBanner = null
                )
            }
            voiceController.speak(promptMsg, state.language, state.selectedVoice, flushExisting = true)
            return
        }

        if (!snap.hasVoiceprint) {
            if (fromLiveVoice) liveVoiceController.interruptCurrentPlayback()
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = null,
                    statusBanner = strings.enrollFirstPrompt,
                    toastMessage = strings.enrollFirstPrompt
                )
            }
            voiceController.speak(strings.enrollFirstPrompt, state.language, state.selectedVoice, flushExisting = true)
            return
        }

        if (!alreadyVerified) {
            if (fromLiveVoice) {
                viewModelScope.launch {
                    val eval = withContext(Dispatchers.Default) {
                        liveVoiceController.evaluateRecentSpeakerSync()
                    }
                    if (eval == null || !eval.accepted) {
                        liveVoiceController.interruptCurrentPlayback()
                        if (eval?.status == SpeakerEvalStatus.REJECTED_STRANGER) {
                            markStrangerRejected(eval.score, snap.threshold)
                        }
                    } else {
                        applyVoiceLockToggleConfirmed(enable, fromLiveVoice = true)
                    }
                }
                return
            }

            if (fromTapSpeechRecognizer) {
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LISTENING,
                        statusBanner = strings.voiceLockVerifyingPrompt
                    )
                }
                voiceController.speak(
                    text = strings.voiceLockVerifyingPrompt,
                    language = state.language,
                    voice = state.selectedVoice,
                    flushExisting = true
                )
                viewModelScope.launch {
                    delay(2100L)
                    voiceController.captureSampleAndVerifySpeaker(
                        onVerifiedResult = { accepted, score, threshold ->
                            if (accepted) {
                                applyVoiceLockToggleConfirmed(enable, fromLiveVoice = false)
                            } else {
                                runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE) }
                                markStrangerRejected(score, threshold)
                            }
                        },
                        onVerifyError = { err ->
                            runtimeState.update {
                                it.copy(voiceState = VoiceSessionState.IDLE, errorMessage = err)
                            }
                        }
                    )
                }
                return
            }
        }

        applyVoiceLockToggleConfirmed(enable, fromLiveVoice)
    }

    private fun applyVoiceLockToggleConfirmed(enable: Boolean, fromLiveVoice: Boolean) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val confirmText = if (enable) strings.onlyMyVoiceEnabledVoice else strings.onlyMyVoiceDisabledVoice
        viewModelScope.launch {
            prefsRepo.setSpeakerVerificationEnabled(enable)
        }
        if (fromLiveVoice) {
            liveVoiceController.interruptCurrentPlayback()
        }
        appendDiagnostic(confirmText)
        runtimeState.update {
            it.copy(
                missingResourcePrompt = null,
                isStrangerRejected = false,
                errorMessage = null,
                statusBanner = confirmText,
                toastMessage = confirmText,
                voiceState = if (fromLiveVoice) it.voiceState else VoiceSessionState.SPEAKING
            )
        }
        voiceController.speak(
            text = confirmText,
            language = state.language,
            voice = state.selectedVoice,
            flushExisting = true
        )
    }

    fun setOnlyMyVoiceEnabled(enabled: Boolean, onRequireEnrollment: () -> Unit) {
        speakerVerifier.refreshModelAndVoiceprintState()
        resourceManager.refreshState(uiState.value.githubRepo)
        val snap = speakerVerifier.state.value
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        if (enabled && !snap.isModelPresent) {
            val missingPack = resourceManager.findPackById(AppResourceManager.SPEAKER_MODEL_PACK_ID)
            val packName = missingPack?.let {
                if (state.language == AppLanguage.BENGALI) it.titleBn else it.titleEn
            } ?: "ECAPA-TDNN512"
            val promptMsg = String.format(strings.missingResourcePromptFormat, packName)
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = missingPack,
                    errorMessage = promptMsg,
                    statusBanner = null
                )
            }
            return
        }
        if (enabled && !snap.hasVoiceprint) {
            runtimeState.update {
                it.copy(
                    missingResourcePrompt = null,
                    statusBanner = strings.enrollFirstPrompt,
                    toastMessage = strings.enrollFirstPrompt
                )
            }
            onRequireEnrollment()
            return
        }
        runtimeState.update { it.copy(missingResourcePrompt = null) }
        viewModelScope.launch {
            prefsRepo.setSpeakerVerificationEnabled(enabled)
        }
    }

    fun dismissMissingResourcePrompt() {
        runtimeState.update { it.copy(missingResourcePrompt = null) }
    }

    fun setSpeakerSimilarityThreshold(threshold: Float) {
        viewModelScope.launch {
            prefsRepo.setSpeakerSimilarityThreshold(threshold)
        }
    }

    suspend fun computeEnrollmentEmbedding(samples: FloatArray): Result<FloatArray> {
        val deferred = CompletableDeferred<Result<FloatArray>>()
        viewModelScope.launch(Dispatchers.Default) {
            deferred.complete(speakerVerifier.computePhraseEmbedding(samples))
        }
        return try {
            withTimeout(10_000L) { deferred.await() }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun enterEnrollmentScreen() {
        isEnrollmentActive = true
        pauseVoiceForEnrollment()
        viewModelScope.launch(Dispatchers.IO) {
            MicOwnershipManager.releaseAllBlocking(100L)
        }
    }

    fun leaveEnrollmentScreen() {
        isEnrollmentActive = false
        refreshVoiceprintStatus()
        if (uiState.value.wakeWordEnabled &&
            uiState.value.voiceState == VoiceSessionState.IDLE &&
            !runtimeState.value.isHandsFreeSession
        ) {
            viewModelScope.launch {
                delay(250L)
                startWakeWordStandbyIfAllowed()
            }
        }
    }

    fun pauseVoiceForEnrollment() {
        voiceStartupWatchdogJob?.cancel()
        try {
            wakeWordController.stopStandbyAndWait()
            LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
        } catch (_: Exception) {
        }
        try {
            liveVoiceController.stopSession(notifyEnded = false)
        } catch (_: Exception) {
        }
        try {
            voiceController.stopListening()
        } catch (_: Exception) {
        }
        try {
            bargeInListener.stop()
        } catch (_: Exception) {
        }
        try {
            voiceController.stopSpeaking()
        } catch (_: Exception) {
        }
        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.IDLE,
                isWakeWordStandby = false,
                isHandsFreeSession = false,
                audioAmplitude = 0f,
                partialTranscript = ""
            )
        }
    }

    suspend fun preloadSpeakerModel(): Result<Unit> {
        isEnrollmentActive = true
        pauseVoiceForEnrollment()
        withContext(Dispatchers.IO) {
            MicOwnershipManager.releaseAllBlocking(100L)
        }
        val deferred = CompletableDeferred<Result<Unit>>()
        viewModelScope.launch(Dispatchers.Default) {
            deferred.complete(speakerVerifier.preloadModel())
        }
        return try {
            withTimeout(10_000L) { deferred.await() }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun enrollmentRejectionMessage(
        lang: AppLanguage,
        reason: com.example.voice.AutoEnrollmentRejectionReason
    ): String {
        val res = when (reason) {
            com.example.voice.AutoEnrollmentRejectionReason.MODEL_MISSING -> R.string.str_enroll_reject_model_missing
            com.example.voice.AutoEnrollmentRejectionReason.TOO_QUIET -> R.string.str_enroll_reject_too_quiet
            com.example.voice.AutoEnrollmentRejectionReason.TOO_SHORT -> R.string.str_enroll_reject_too_short
            com.example.voice.AutoEnrollmentRejectionReason.TOO_LONG -> R.string.str_enroll_reject_too_long
            com.example.voice.AutoEnrollmentRejectionReason.NO_CLEAR_SPEECH -> R.string.str_enroll_reject_no_speech
            com.example.voice.AutoEnrollmentRejectionReason.MULTI_SPEAKER_NOISE -> R.string.str_enroll_reject_noise
            com.example.voice.AutoEnrollmentRejectionReason.OTHER_VOICE -> R.string.str_enroll_reject_other_voice
            com.example.voice.AutoEnrollmentRejectionReason.EMBEDDING_ERROR -> R.string.str_enroll_reject_error
            com.example.voice.AutoEnrollmentRejectionReason.ALREADY_COMPLETE -> R.string.str_enrollment_milestone_20
            com.example.voice.AutoEnrollmentRejectionReason.SPEAKING_ALONE_OFF -> R.string.str_enroll_reject_no_speech
        }
        return AppStrings.get(lang, res)
    }

    private fun recordEnrollmentRejection(
        source: String,
        reason: com.example.voice.AutoEnrollmentRejectionReason,
        metrics: com.example.voice.AutoEnrollmentMetrics
    ) {
        val lang = uiState.value.language
        val currentCount = enrollmentEmbeddingsList.size
        val uiMsg = enrollmentRejectionMessage(lang, reason)
        val diagDetail = metrics.toDiagnosticDetail(reason, currentCount)
        runtimeState.update { it.copy(enrollmentLastFailureReason = uiMsg) }
        appendDiagnostic("Enrollment skipped: $diagDetail")
        com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
            category = "VoiceEnrollment",
            summary = "Bar unchanged ($currentCount/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET}): ${reason.code}",
            detail = diagDetail
        )
    }

    fun skipVoiceEnrollment() {
        val lang = uiState.value.language
        val hasExisting = speakerVerifier.state.value.hasVoiceprint
        val notice = if (hasExisting) {
            AppStrings.get(lang, R.string.enrollment_skip_notice_existing)
        } else {
            AppStrings.get(lang, R.string.enrollment_skip_notice_auto)
        }
        runtimeState.update {
            it.copy(
                enrollmentSkipped = true,
                errorMessage = null,
                statusBanner = notice,
                toastMessage = notice
            )
        }
        appendDiagnostic(
            if (hasExisting) {
                "Voice enrollment skipped (keeping existing voiceprint)"
            } else {
                "Voice enrollment skipped (will create voiceprint from first available speech sample)"
            }
        )
    }

    private fun tryCreateInitialVoiceprintFromFirstSample(source: String, samples: FloatArray?) {
        if (speakerVerifier.state.value.hasVoiceprint) return
        if (!speakerVerifier.state.value.isModelPresent) return
        if (samples == null || samples.size < 8_000) return
        viewModelScope.launch(Dispatchers.Default) {
            val embResult = speakerVerifier.computePhraseEmbedding(samples)
            val emb = embResult.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                if (!speakerVerifier.state.value.hasVoiceprint) {
                    saveEnrolledEmbeddings(listOf(emb))
                    appendDiagnostic("Voiceprint created automatically from first speech sample ($source)")
                }
            }
        }
    }

    fun tryAutoEnrollFromConversation(
        source: String,
        samples: FloatArray?,
        turnId: String = "${source}_${System.currentTimeMillis()}_${++uncertainTurnSeq}"
    ) {
        if (runtimeState.value.enrollmentVerifiedCount >= com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET) {
            speakerVerifier.autoEnrollmentIncomplete = false
            return
        }
        if (samples == null || samples.isEmpty()) {
            recordEnrollmentRejection(
                source = source,
                reason = com.example.voice.AutoEnrollmentRejectionReason.NO_CLEAR_SPEECH,
                metrics = com.example.voice.AutoEnrollmentMetrics(source = source)
            )
            return
        }
        val sessionSnapshot = enrollmentEmbeddingsList.toList()
        val lengthMode = uiState.value.enrollmentSentenceLengthMode
        viewModelScope.launch(Dispatchers.Default) {
            val outcome = speakerVerifier.evaluateTurnForAutoEnrollment(
                source = source,
                samples = samples,
                acceptedSessionEmbeddings = sessionSnapshot,
                sentenceLengthMode = lengthMode
            )
            withContext(Dispatchers.Main) {
                if (!uiState.value.speakingAloneEnabled) return@withContext
                when (outcome) {
                    is com.example.voice.AutoEnrollmentEvalOutcome.Accepted -> {
                        val added = submitEnrollmentEmbedding(outcome.embedding)
                        if (!added) {
                            // Hold for single-tap confirmation instead of discarding
                            if (uncertainPromptDeduper.tryMarkPrompted(turnId)) {
                                pendingUncertainVoiceEmbedding = outcome.embedding
                                pendingUncertainVoiceTurnId = turnId
                                pendingUncertainVoiceScore = outcome.metrics.similarityScore
                                pendingUncertainVoiceSource = source
                                pendingUncertainVoiceForEnrollment = true
                                runtimeState.update { it.copy(pendingUncertainVoicePrompt = true) }
                            }
                        }
                    }
                    is com.example.voice.AutoEnrollmentEvalOutcome.NeedsConfirmation -> {
                        if (uncertainPromptDeduper.tryMarkPrompted(turnId)) {
                            pendingUncertainVoiceEmbedding = outcome.embedding
                            pendingUncertainVoiceTurnId = turnId
                            pendingUncertainVoiceScore = outcome.metrics.similarityScore
                            pendingUncertainVoiceSource = source
                            pendingUncertainVoiceForEnrollment = true
                            val detail = outcome.metrics.toDiagnosticDetail(
                                reason = outcome.reason,
                                currentCount = runtimeState.value.enrollmentVerifiedCount
                            ) + ", turnId=$turnId, awaitingUserTick=true"
                            appendDiagnostic("Enrollment awaiting confirmation: $detail")
                            com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                                category = "VoiceEnrollment",
                                summary = "Awaiting user tick (${runtimeState.value.enrollmentVerifiedCount}/${com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET}): ${outcome.reason.code}",
                                detail = detail
                            )
                            runtimeState.update { it.copy(pendingUncertainVoicePrompt = true) }
                        }
                    }
                    is com.example.voice.AutoEnrollmentEvalOutcome.Rejected -> {
                        if (outcome.reason != com.example.voice.AutoEnrollmentRejectionReason.ALREADY_COMPLETE) {
                            recordEnrollmentRejection(source, outcome.reason, outcome.metrics)
                        }
                    }
                }
            }
        }
    }

    /**
     * Adds an embedding explicitly confirmed by the user's YES tick above the progress bar,
     * advancing the bar by +1 step and triggering Stage 1 (10/20) / Complete (20/20) milestones.
     */
    private fun forceAddConfirmedEnrollmentEmbedding(embedding: FloatArray): Int {
        val lang = uiState.value.language
        enrollmentEmbeddingsList.add(embedding)
        val baseCount = if (speakerVerifier.state.value.hasVoiceprint) {
            maxOf(
                com.example.voice.MandatoryEnrollmentPolicy.INITIAL_BAR_START,
                runtimeState.value.enrollmentVerifiedCount + 1
            )
        } else {
            maxOf(enrollmentEmbeddingsList.size, runtimeState.value.enrollmentVerifiedCount + 1)
        }
        val count = baseCount.coerceAtMost(com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET)
        if (speakerVerifier.state.value.hasVoiceprint) {
            speakerVerifier.updateEnrollmentProgressCount(count)
        }
        speakerVerifier.autoEnrollmentIncomplete =
            count < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
        val milestone = com.example.voice.EnrollmentStagePolicy.milestoneReached(count)
        val milestoneMsg = when (milestone) {
            com.example.voice.EnrollmentStagePolicy.STAGE_ONE_TARGET -> {
                if (!speakerVerifier.state.value.hasVoiceprint) {
                    saveEnrolledEmbeddings(enrollmentEmbeddingsList.toList())
                }
                AppStrings.get(lang, R.string.str_enrollment_milestone_10)
            }
            com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET -> {
                if (!speakerVerifier.state.value.hasVoiceprint) {
                    saveEnrolledEmbeddings(enrollmentEmbeddingsList.toList())
                }
                AppStrings.get(lang, R.string.str_enrollment_milestone_20)
            }
            else -> null
        }
        val banner = milestoneMsg ?: AppStrings.get(lang, R.string.str_speaking_alone_confirmed_added)
        runtimeState.update {
            it.copy(
                enrollmentVerifiedCount = count,
                enrollmentMilestoneMessage = milestoneMsg,
                enrollmentLastFailureReason = null,
                statusBanner = banner
            )
        }
        return count
    }

    fun submitEnrollmentEmbedding(embedding: FloatArray): Boolean {
        val lang = uiState.value.language
        val eval = com.example.voice.verification.EnrollmentConsistencyGate.evaluatePhrase(
            candidate = embedding,
            acceptedEmbeddings = enrollmentEmbeddingsList
        )
        if (eval !is com.example.voice.verification.EnrollmentConsistencyResult.Accepted) {
            val reason = when (eval) {
                is com.example.voice.verification.EnrollmentConsistencyResult.RejectedOtherVoice ->
                    com.example.voice.AutoEnrollmentRejectionReason.OTHER_VOICE
                com.example.voice.verification.EnrollmentConsistencyResult.RejectedInvalidEmbedding ->
                    com.example.voice.AutoEnrollmentRejectionReason.EMBEDDING_ERROR
                is com.example.voice.verification.EnrollmentConsistencyResult.Accepted ->
                    com.example.voice.AutoEnrollmentRejectionReason.EMBEDDING_ERROR
            }
            val sim = (eval as? com.example.voice.verification.EnrollmentConsistencyResult.RejectedOtherVoice)?.similarityToSession
            recordEnrollmentRejection(
                source = "Enrollment",
                reason = reason,
                metrics = com.example.voice.AutoEnrollmentMetrics(source = "Enrollment", similarityScore = sim)
            )
            return false
        }
        enrollmentEmbeddingsList.add(embedding)
        val baseCount = if (speakerVerifier.state.value.hasVoiceprint) {
            maxOf(
                com.example.voice.MandatoryEnrollmentPolicy.INITIAL_BAR_START,
                runtimeState.value.enrollmentVerifiedCount + 1
            )
        } else {
            enrollmentEmbeddingsList.size
        }
        val count = baseCount.coerceAtMost(
            com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
        )
        if (speakerVerifier.state.value.hasVoiceprint) {
            speakerVerifier.updateEnrollmentProgressCount(count)
        }
        speakerVerifier.autoEnrollmentIncomplete =
            count < com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
        val milestone = com.example.voice.EnrollmentStagePolicy.milestoneReached(count)
        val milestoneMsg = when (milestone) {
            com.example.voice.EnrollmentStagePolicy.STAGE_ONE_TARGET -> {
                if (!speakerVerifier.state.value.hasVoiceprint) {
                    saveEnrolledEmbeddings(enrollmentEmbeddingsList.toList())
                }
                AppStrings.get(lang, R.string.str_enrollment_milestone_10)
            }
            com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET -> {
                if (!speakerVerifier.state.value.hasVoiceprint) {
                    saveEnrolledEmbeddings(enrollmentEmbeddingsList.toList())
                }
                AppStrings.get(lang, R.string.str_enrollment_milestone_20)
            }
            else -> null
        }
        runtimeState.update {
            it.copy(
                enrollmentVerifiedCount = count,
                enrollmentMilestoneMessage = milestoneMsg,
                enrollmentLastFailureReason = null,
                statusBanner = milestoneMsg ?: it.statusBanner
            )
        }
        return true
    }

    fun resetEnrollmentSession() {
        enrollmentEmbeddingsList.clear()
        speakerVerifier.autoEnrollmentIncomplete = true
        runtimeState.update {
            it.copy(
                enrollmentVerifiedCount = 0,
                enrollmentMilestoneMessage = null,
                enrollmentLastFailureReason = null
            )
        }
    }

    fun saveEnrolledEmbeddings(embeddings: List<FloatArray>) {
        val strings = AppStrings.forLanguage(uiState.value.language)
        speakerVerifier.saveEnrolledEmbeddings(embeddings).fold(
            onSuccess = { saved ->
                viewModelScope.launch {
                    prefsRepo.setLastEnrolledVersionCode(BuildConfig.VERSION_CODE)
                }
                val minSc = saved.enrolledMinScore
                val maxSc = saved.enrolledMaxScore
                val banner = if (minSc != null && maxSc != null) {
                    AppStrings.get(
                        uiState.value.language,
                        com.example.R.string.str_enrollment_score_range_saved,
                        minSc,
                        maxSc
                    )
                } else {
                    String.format(strings.enrollmentSavedCountBanner, saved.phraseCount)
                }
                runtimeState.update {
                    it.copy(
                        missingResourcePrompt = null,
                        statusBanner = banner,
                        toastMessage = banner
                    )
                }
            },
            onFailure = { err ->
                runtimeState.update {
                    it.copy(errorMessage = err.message ?: "Failed to save voiceprint.")
                }
            }
        )
    }

    fun deleteVoiceprint() {
        val strings = AppStrings.forLanguage(uiState.value.language)
        speakerVerifier.deleteVoiceprint()
        viewModelScope.launch {
            prefsRepo.setSpeakerVerificationEnabled(false)
        }
        runtimeState.update {
            it.copy(
                statusBanner = strings.enrollmentDeletedBanner,
                toastMessage = strings.enrollmentDeletedBanner
            )
        }
    }

    fun refreshVoiceprintStatus() {
        speakerVerifier.refreshModelAndVoiceprintState()
        resourceManager.refreshState(uiState.value.githubRepo)
    }

    suspend fun testVoiceprintSample(samples: FloatArray): Result<Pair<Float, Boolean>> {
        val deferred = CompletableDeferred<Result<Pair<Float, Boolean>>>()
        viewModelScope.launch(Dispatchers.Default) {
            deferred.complete(speakerVerifier.evaluateDetailed(samples))
        }
        return try {
            withTimeout(10_000L) { deferred.await() }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun downloadSpeakerModel() {
        runtimeState.update { it.copy(modelDownloadDeferred = false) }
        downloadResourcePack(AppResourceManager.SPEAKER_MODEL_PACK_ID)
    }

    fun allowMeteredModelDownload() {
        runtimeState.update { it.copy(modelDownloadDeferred = false) }
        downloadSpeakerModel()
    }

    fun dismissModelDownloadPrompt() {
        runtimeState.update { it.copy(modelDownloadDeferred = true) }
    }

    fun retryModelDownload() {
        runtimeState.update { it.copy(modelDownloadDeferred = false) }
        downloadSpeakerModel()
    }

    private fun evaluateFirstLaunchModelDownload() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                speakerVerifier.refreshModelAndVoiceprintState()
                val verification = speakerVerifier.state.value
                val app = getApplication<Application>()
                val online = EthernetAwareHttpFactory.isInternetAvailable(app)
                val metered = EthernetAwareHttpFactory.isMeteredConnection(app)
                val action = com.example.voice.verification.StartupModelDownloadPolicy.evaluate(
                    isModelPresent = verification.isModelPresent,
                    isOnline = online,
                    isMetered = metered,
                    isDownloading = verification.isDownloadingModel,
                    userDeferredThisSession = runtimeState.value.modelDownloadDeferred
                )
                runtimeState.update { it.copy(isOnline = online) }
                if (action == com.example.voice.verification.StartupModelDownloadAction.AUTO_START_WIFI &&
                    !verification.isDownloadingModel &&
                    !verification.isModelPresent
                ) {
                    appendDiagnostic("First-launch model download auto-started over unmetered Wi-Fi/Ethernet")
                    withContext(Dispatchers.Main) {
                        downloadSpeakerModel()
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun importSpeakerModel(uri: Uri) {
        importResourcePack(AppResourceManager.SPEAKER_MODEL_PACK_ID, uri)
    }

    fun syncResourceCatalog() {
        viewModelScope.launch {
            resourceManager.syncCatalogFromGithub(uiState.value.githubRepo)
        }
    }

    fun pauseResourceDownload(packId: String) {
        resourceManager.cancelOrPauseDownload(packId)
    }

    fun downloadResourcePack(packId: String) {
        viewModelScope.launch {
            val strings = AppStrings.forLanguage(uiState.value.language)
            try {
                resourceManager.downloadPack(packId).fold(
                    onSuccess = {
                        val msg = if (packId == AppResourceManager.SPEAKER_MODEL_PACK_ID) {
                            strings.modelSavedToast
                        } else {
                            "Resource downloaded & saved inside app"
                        }
                        runtimeState.update {
                            it.copy(
                                missingResourcePrompt = if (it.missingResourcePrompt?.id == packId) null else it.missingResourcePrompt,
                                statusBanner = msg,
                                toastMessage = msg,
                                errorMessage = null
                            )
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) return@fold
                        val readableMsg = when (err) {
                            is ChecksumMismatchException -> strings.resourceChecksumMismatchError
                            is InsufficientStorageException -> String.format(
                                Locale.US,
                                strings.resourceLowStorageError,
                                err.requiredMb,
                                err.freeMb
                            )
                            else -> err.message ?: "Failed to download resource pack."
                        }
                        runtimeState.update {
                            it.copy(
                                errorMessage = readableMsg
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                // Paused by user; keep .part intact
            }
        }
    }

    fun importResourcePack(packId: String, uri: Uri) {
        viewModelScope.launch {
            val lang = uiState.value.language
            val strings = AppStrings.forLanguage(lang)
            try {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(getApplication(), uri)
                resourceManager.importPackFromUri(packId, uri).fold(
                    onSuccess = {
                        val msg = if (packId == AppResourceManager.SPEAKER_MODEL_PACK_ID) {
                            strings.modelSavedToast
                        } else {
                            "Resource imported inside app"
                        }
                        runtimeState.update {
                            it.copy(
                                missingResourcePrompt = if (it.missingResourcePrompt?.id == packId) null else it.missingResourcePrompt,
                                statusBanner = msg,
                                toastMessage = msg,
                                errorMessage = null
                            )
                        }
                    },
                    onFailure = { err ->
                        com.example.music.FilePickAndPermissionLogger.logPickError("importResourcePack", err)
                        val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                        runtimeState.update {
                            it.copy(errorMessage = retryMsg, toastMessage = retryMsg)
                        }
                    }
                )
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("importResourcePack", t)
                val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
            }
        }
    }

    fun deleteResourcePack(packId: String) {
        resourceManager.deletePack(packId)
        runtimeState.update {
            it.copy(toastMessage = "Resource removed from device storage")
        }
    }

    fun setPhoneCallsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneCallsEnabled(enabled) }
    }

    fun setPhoneContactsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneContactsEnabled(enabled) }
    }

    fun setPhoneAlarmsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneAlarmsEnabled(enabled) }
    }

    fun setPhoneCalendarEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneCalendarEnabled(enabled) }
    }

    fun setPhoneNavigationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneNavigationEnabled(enabled) }
    }

    fun setPhoneLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneLockEnabled(enabled) }
        refreshAccessibilityLockStatus()
    }

    fun setPhoneOpenAppsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPhoneOpenAppsEnabled(enabled) }
    }

    fun refreshAccessibilityLockStatus() {
        try {
            val enabled = JarvisLockAccessibilityService.isEnabled(getApplication())
            runtimeState.update { it.copy(isAccessibilityLockEnabled = enabled) }
        } catch (_: Throwable) {
        }
        refreshCapabilities()
    }

    fun openAccessibilityLockSettings() {
        JarvisLockAccessibilityService.openAccessibilitySettings(getApplication())
    }

    // ---- v2.31 Capability Registry ----
    fun refreshCapabilities() {
        try {
            val ctx = getApplication<Application>()
            val prefs = latestPrefsSnapshot
            val callPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.CALL_PHONE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val calPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.READ_CALENDAR
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val lockEnabled = JarvisLockAccessibilityService.isEnabled(ctx)
            val notifAccess = com.example.music.JarvisMediaNotificationListener.isNotificationAccessEnabled(ctx)
            val savedLinks = com.example.music.MusicUrlPolicy.decodeLinks(prefs.musicSavedUrlsJson)
            val items = com.example.domain.CapabilityRegistry.evaluate(
                com.example.domain.CapabilityInputs(
                    callPermissionGranted = callPerm,
                    callToggleEnabled = prefs.phoneControl.callsEnabled,
                    alarmToggleEnabled = prefs.phoneControl.alarmsEnabled,
                    calendarPermissionGranted = calPerm,
                    calendarToggleEnabled = prefs.phoneControl.calendarEnabled,
                    navigationToggleEnabled = prefs.phoneControl.navigationEnabled,
                    openAppsToggleEnabled = prefs.phoneControl.openAppsEnabled,
                    lockAccessibilityEnabled = lockEnabled,
                    lockToggleEnabled = prefs.phoneControl.lockScreenEnabled,
                    musicFolderSelected = prefs.musicFolderUri.isNotBlank(),
                    notificationAccessGranted = notifAccess,
                    savedMusicUrlCount = savedLinks.size
                )
            )
            runtimeState.update {
                it.copy(
                    capabilities = items,
                    notificationAccessGranted = notifAccess,
                    isAccessibilityLockEnabled = lockEnabled
                )
            }
        } catch (_: Throwable) {
        }
    }

    private fun currentCapabilitiesPromptBlock(): String {
        val state = uiState.value
        val items = state.capabilities.ifEmpty {
            com.example.domain.CapabilityRegistry.evaluate(com.example.domain.CapabilityInputs())
        }
        return com.example.domain.CapabilityRegistry.formatPromptBlock(
            items = items,
            isBangla = state.language == AppLanguage.BENGALI
        )
    }

    // ---- v2.31 Voiceprint Backup & Restore ----
    fun backupVoiceprintForReEnrollment() {
        speakerVerifier.backupCurrentVoiceprint()
        resetEnrollmentSession()
    }

    fun restoreBackupVoiceprint() {
        val lang = uiState.value.language
        speakerVerifier.restoreBackupVoiceprint().fold(
            onSuccess = { rec ->
                val count = rec.enrollmentProgressCount.coerceIn(
                    com.example.voice.MandatoryEnrollmentPolicy.INITIAL_BAR_START,
                    com.example.voice.EnrollmentStagePolicy.TOTAL_TARGET
                )
                val msg = AppStrings.get(lang, R.string.enrollment_backup_restored_toast)
                runtimeState.update {
                    it.copy(
                        enrollmentVerifiedCount = count,
                        statusBanner = msg,
                        toastMessage = msg,
                        errorMessage = null
                    )
                }
            },
            onFailure = { err ->
                runtimeState.update {
                    it.copy(errorMessage = err.message ?: "No backup voiceprint found.")
                }
            }
        )
    }

    // ---- v2.31 Music Subsystem ----
    fun setMusicFolderUri(uri: android.net.Uri) {
        val lang = uiState.value.language
        viewModelScope.launch {
            try {
                val permResult = localMusicRepo.takePersistableFolderPermission(uri)
                val uriStr = uri.toString()
                prefsRepo.setMusicFolderUri(uriStr)
                val scan = withContext(Dispatchers.IO) { localMusicRepo.scanFolderWithResult(uriStr) }
                val errorMsg = scan.errorMessage ?: permResult.exceptionOrNull()?.let {
                    "${it.javaClass.simpleName}: ${it.message ?: "Permission not persisted"}"
                }
                val msg = if (errorMsg != null) {
                    AppStrings.get(lang, R.string.music_local_error_prefix, errorMsg)
                } else {
                    AppStrings.get(lang, R.string.music_folder_loaded_fmt, scan.tracks.size)
                }
                runtimeState.update {
                    it.copy(
                        localMusicTracks = scan.tracks,
                        localMusicError = errorMsg,
                        toastMessage = msg,
                        statusBanner = msg
                    )
                }
                refreshCapabilities()
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("setMusicFolderUri", t)
                val retryMsg = AppStrings.get(lang, R.string.file_pick_error_retry)
                runtimeState.update { it.copy(localMusicError = retryMsg, toastMessage = retryMsg, statusBanner = retryMsg) }
            }
        }
    }

    fun clearMusicFolderUri() {
        stopAllMusic()
        viewModelScope.launch {
            prefsRepo.setMusicFolderUri("")
            runtimeState.update { it.copy(localMusicTracks = emptyList()) }
            refreshCapabilities()
        }
    }

    fun addMusicSavedUrl(rawUrl: String, customLabel: String = ""): Boolean {
        val valid = com.example.music.MusicUrlPolicy.normalizeAndValidate(rawUrl) ?: return false
        val current = com.example.music.MusicUrlPolicy.decodeLinks(latestPrefsSnapshot.musicSavedUrlsJson)
        val label = customLabel.trim().ifBlank { com.example.music.MusicUrlPolicy.deriveLabelFromUrl(valid) }
        val updated = (current.filterNot { it.url == valid } + com.example.music.MusicWebLink(
            label = label,
            url = valid
        )).take(com.example.music.MusicUrlPolicy.MAX_SAVED_LINKS)
        viewModelScope.launch {
            prefsRepo.setMusicSavedUrlsJson(com.example.music.MusicUrlPolicy.encodeLinks(updated))
            refreshCapabilities()
        }
        return true
    }

    fun removeMusicSavedUrl(linkId: String) {
        val current = com.example.music.MusicUrlPolicy.decodeLinks(latestPrefsSnapshot.musicSavedUrlsJson)
        val target = current.firstOrNull { it.id == linkId }
        val updated = current.filterNot { it.id == linkId }
        if (target != null && runtimeState.value.activeMiniWebUrl == target.url) {
            closeMiniWebOverlay()
        }
        viewModelScope.launch {
            prefsRepo.setMusicSavedUrlsJson(com.example.music.MusicUrlPolicy.encodeLinks(updated))
            refreshCapabilities()
        }
    }

    fun setMusicPauseSeconds(seconds: Int) {
        viewModelScope.launch { prefsRepo.setMusicPauseSeconds(seconds) }
    }

    fun setMusicMuteMicDuringAds(enabled: Boolean) {
        val muted = musicStateMachine.onMuteMicDuringAdsChanged(enabled)
        runtimeState.update { it.copy(isMicMutedForAd = muted) }
        viewModelScope.launch { prefsRepo.setMusicMuteMicDuringAds(enabled) }
    }

    fun openNotificationAccessSettings() {
        com.example.music.JarvisMediaNotificationListener.openNotificationAccessSettings(getApplication())
    }

    fun refreshNotificationAccessStatus() {
        refreshCapabilities()
    }

    fun openMusicWebLink(link: com.example.music.MusicWebLink) {
        localMusicRepo.stop()
        miniWebPauseTimerJob?.cancel()
        musicStateMachine.onPageOpened()
        runtimeState.update {
            it.copy(
                isLocalMusicPlaying = false,
                activeTrackTitle = null,
                activeMiniWebUrl = link.url,
                activeMiniWebTitle = link.label,
                isMiniWebPausedTemp = false,
                miniWebPauseCountdownSec = 0,
                isAdDetectedInWeb = false,
                miniWebControlReady = false,
                miniWebResetReason = null
            )
        }
    }

    private fun logMiniWebReset(
        reason: com.example.music.MusicControlResetReason,
        pageUrl: String?,
        pageTitle: String?
    ) {
        val host = com.example.music.MusicUrlPolicy.extractSafeHost(pageUrl)
        val safeTitle = pageTitle?.trim().orEmpty().ifBlank { "untitled" }
        val detail = reason.toDiagnosticDetail(host = host, title = safeTitle)
        com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
            category = "MusicWebControl",
            summary = "Music control reset: ${reason.code}",
            detail = detail
        )
    }

    fun onMiniWebPageClosed(currentUrl: String? = null, pageTitle: String? = null) {
        val url = currentUrl ?: runtimeState.value.activeMiniWebUrl
        val title = pageTitle ?: runtimeState.value.activeMiniWebTitle
        if (url != null) {
            logMiniWebReset(com.example.music.MusicControlResetReason.PAGE_CLOSED, url, title)
        }
        miniWebPauseTimerJob?.cancel()
        val mutedAfter = musicStateMachine.onControlReset(com.example.music.MusicControlResetReason.PAGE_CLOSED)
        runtimeState.update {
            it.copy(
                activeMiniWebUrl = null,
                activeMiniWebTitle = "",
                isMiniWebPausedTemp = false,
                miniWebPauseCountdownSec = 0,
                isAdDetectedInWeb = false,
                isMicMutedForAd = mutedAfter,
                miniWebControlReady = false,
                miniWebResetReason = com.example.music.MusicControlResetReason.PAGE_CLOSED
            )
        }
    }

    fun onMiniWebBackgrounded(currentUrl: String? = null, pageTitle: String? = null) {
        val url = currentUrl ?: runtimeState.value.activeMiniWebUrl
        val title = pageTitle ?: runtimeState.value.activeMiniWebTitle
        if (url != null) {
            logMiniWebReset(com.example.music.MusicControlResetReason.APP_BACKGROUNDED, url, title)
        }
        miniWebPauseTimerJob?.cancel()
        val mutedAfter = musicStateMachine.onControlReset(com.example.music.MusicControlResetReason.APP_BACKGROUNDED)
        runtimeState.update {
            it.copy(
                activeMiniWebUrl = null,
                activeMiniWebTitle = "",
                isMiniWebPausedTemp = false,
                miniWebPauseCountdownSec = 0,
                isAdDetectedInWeb = false,
                isMicMutedForAd = mutedAfter,
                miniWebControlReady = false,
                miniWebResetReason = com.example.music.MusicControlResetReason.APP_BACKGROUNDED
            )
        }
    }

    fun onMiniWebPageReloaded(pageUrl: String?, pageTitle: String?) {
        val url = pageUrl ?: runtimeState.value.activeMiniWebUrl
        val title = pageTitle ?: runtimeState.value.activeMiniWebTitle
        logMiniWebReset(com.example.music.MusicControlResetReason.PAGE_RELOADED, url, title)
        miniWebPauseTimerJob?.cancel()
        val mutedAfter = musicStateMachine.onControlReset(com.example.music.MusicControlResetReason.PAGE_RELOADED)
        runtimeState.update {
            it.copy(
                isMiniWebPausedTemp = false,
                miniWebPauseCountdownSec = 0,
                isAdDetectedInWeb = false,
                isMicMutedForAd = mutedAfter,
                miniWebControlReady = false,
                miniWebResetReason = com.example.music.MusicControlResetReason.PAGE_RELOADED
            )
        }
    }

    fun closeMiniWebOverlay() {
        onMiniWebPageClosed()
    }

    /**
     * Dispatches Play / Pause / Next / Stop strictly via Jarvis's own local music player
     * or Android MediaSessionManager — NEVER via WebView JS injection or DOM clicks.
     */
    private fun dispatchMediaSessionOrLocal(
        action: com.example.music.MediaTransportAction
    ): com.example.music.MusicTransportResult {
        val cur = runtimeState.value
        val mediaState = com.example.music.MediaPlaybackBus.state.value
        val hasLocalContext = cur.isLocalMusicPlaying ||
            cur.isLocalMusicPaused ||
            mediaState.hasActiveTrack ||
            !cur.activeTrackTitle.isNullOrBlank()
        if (hasLocalContext) {
            return when (action) {
                com.example.music.MediaTransportAction.PLAY -> {
                    if (localMusicRepo.resume()) {
                        runtimeState.update { it.copy(isLocalMusicPlaying = true) }
                        com.example.music.MusicTransportResult.HandledLocal
                    } else {
                        tryDispatchMediaSession(action)
                    }
                }
                com.example.music.MediaTransportAction.PAUSE -> {
                    localMusicRepo.pause()
                    runtimeState.update { it.copy(isLocalMusicPlaying = false) }
                    com.example.music.MusicTransportResult.HandledLocal
                }
                com.example.music.MediaTransportAction.NEXT -> {
                    val next = localMusicRepo.playNext()
                    runtimeState.update {
                        it.copy(activeTrackTitle = next?.title, isLocalMusicPlaying = next != null)
                    }
                    if (next != null) {
                        com.example.music.MusicTransportResult.HandledLocal
                    } else {
                        tryDispatchMediaSession(action)
                    }
                }
                com.example.music.MediaTransportAction.PREVIOUS -> {
                    val prev = localMusicRepo.playPrevious()
                    runtimeState.update {
                        it.copy(activeTrackTitle = prev?.title, isLocalMusicPlaying = prev != null)
                    }
                    if (prev != null) {
                        com.example.music.MusicTransportResult.HandledLocal
                    } else {
                        tryDispatchMediaSession(action)
                    }
                }
                com.example.music.MediaTransportAction.STOP -> {
                    localMusicRepo.stop()
                    runtimeState.update { it.copy(isLocalMusicPlaying = false, activeTrackTitle = null) }
                    com.example.music.MusicTransportResult.HandledLocal
                }
            }
        }
        val externalResult = tryDispatchMediaSession(action)
        if (externalResult is com.example.music.MusicTransportResult.UnavailableNoSession &&
            cur.localMusicTracks.isNotEmpty()
        ) {
            return when (action) {
                com.example.music.MediaTransportAction.PLAY,
                com.example.music.MediaTransportAction.NEXT -> {
                    val next = localMusicRepo.playNext()
                    if (next != null) {
                        com.example.music.MusicTransportResult.HandledLocal
                    } else {
                        externalResult
                    }
                }
                com.example.music.MediaTransportAction.PREVIOUS -> {
                    val prev = localMusicRepo.playPrevious()
                    if (prev != null) {
                        com.example.music.MusicTransportResult.HandledLocal
                    } else {
                        externalResult
                    }
                }
                else -> externalResult
            }
        }
        return externalResult
    }

    private fun tryDispatchMediaSession(
        action: com.example.music.MediaTransportAction
    ): com.example.music.MusicTransportResult {
        if (!runtimeState.value.notificationAccessGranted) {
            com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                category = "MusicControl",
                summary = "MediaSession unavailable: notification access disabled",
                detail = "action=${action.name}, reason=notification_access_off"
            )
            return com.example.music.MusicTransportResult.UnavailableNoSession("notification_access_off")
        }
        val dispatched = com.example.music.JarvisMediaNotificationListener.sendTransportAction(
            getApplication(),
            action
        )
        return if (dispatched) {
            com.example.music.MusicTransportResult.HandledMediaSession
        } else {
            com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                category = "MusicControl",
                summary = "MediaSession unavailable: no active session",
                detail = "action=${action.name}, reason=no_active_mediasession"
            )
            com.example.music.MusicTransportResult.UnavailableNoSession("no_active_mediasession")
        }
    }

    fun triggerMiniWebPlay() {
        miniWebPauseTimerJob?.cancel()
        val result = dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.PLAY)
        if (result is com.example.music.MusicTransportResult.UnavailableNoSession) {
            val msg = AppStrings.get(uiState.value.language, R.string.music_mediasession_unavailable_msg)
            runtimeState.update {
                it.copy(
                    statusBanner = msg,
                    toastMessage = msg,
                    miniWebControlReady = false
                )
            }
            return
        }
        musicStateMachine.onUserManualPlay()
        runtimeState.update {
            it.copy(
                isMiniWebPausedTemp = false,
                miniWebPauseCountdownSec = 0,
                miniWebControlReady = true,
                miniWebResetReason = null
            )
        }
    }

    fun triggerMiniWebPauseTimer() {
        miniWebPauseTimerJob?.cancel()
        val result = dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.PAUSE)
        if (result is com.example.music.MusicTransportResult.UnavailableNoSession) {
            val msg = AppStrings.get(uiState.value.language, R.string.music_mediasession_unavailable_msg)
            runtimeState.update { it.copy(statusBanner = msg, toastMessage = msg) }
            return
        }
        val pauseSec = latestPrefsSnapshot.musicPauseSeconds
        runtimeState.update {
            it.copy(isMiniWebPausedTemp = true, miniWebPauseCountdownSec = pauseSec)
        }
        miniWebPauseTimerJob = viewModelScope.launch {
            var remaining = pauseSec
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                runtimeState.update { it.copy(miniWebPauseCountdownSec = remaining) }
            }
            if (runtimeState.value.activeMiniWebUrl != null && runtimeState.value.isMiniWebPausedTemp) {
                triggerMiniWebPlay()
            }
        }
    }

    fun triggerMiniWebNext() {
        val result = dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.NEXT)
        if (result is com.example.music.MusicTransportResult.UnavailableNoSession) {
            val msg = AppStrings.get(uiState.value.language, R.string.music_mediasession_unavailable_msg)
            runtimeState.update { it.copy(statusBanner = msg, toastMessage = msg) }
        }
    }

    fun onMiniWebAdStateChanged(isAdPlaying: Boolean) {
        // v2.34 zero-DOM policy: DOM ad detection is intentionally disabled; always keep mic unmuted.
        val muted = musicStateMachine.onAdPlaybackDetected(false)
        runtimeState.update {
            it.copy(isAdDetectedInWeb = false, isMicMutedForAd = muted)
        }
    }

    fun playLocalMusicTrack(
        track: com.example.music.LocalAudioTrack,
        logTap: Boolean = true,
        startPositionMs: Long = 0L
    ) {
        com.example.diagnostics.JarvisTerminalLog.recordDebug(
            component = "JarvisViewModel",
            function = "playLocalMusicTrack",
            stage = com.example.music.MediaPlaybackBus.STAGE_PLAY_TAP,
            message = "enter title=${track.title} logTap=$logTap startPositionMs=$startPositionMs"
        )
        try {
            val cur = runtimeState.value
            val isLiveActive = cur.voiceState != VoiceSessionState.IDLE || cur.isLiveSpeaking
            val isSpeaking = cur.voiceState == VoiceSessionState.SPEAKING || cur.isLiveSpeaking
            val isLoading = latestPrefsSnapshot.musicFolderUri.isNotBlank() &&
                cur.localMusicTracks.isEmpty() &&
                cur.localMusicError.isNullOrBlank()
            if (logTap) {
                com.example.music.MediaPlaybackBus.logPlayTap(
                    track = track,
                    source = "JarvisViewModel.playLocalMusicTrack",
                    isLiveVoiceActive = isLiveActive,
                    isVoiceSpeaking = isSpeaking,
                    isMusicListLoading = isLoading
                )
            }
            try {
                closeMiniWebOverlay()
            } catch (t: Throwable) {
                com.example.diagnostics.JarvisTerminalLog.recordFailure(
                    category = com.example.diagnostics.TerminalCategory.MUSIC,
                    stage = com.example.music.MediaPlaybackBus.STAGE_PLAY_TAP,
                    component = "JarvisViewModel",
                    message = "PLAY: closeMiniWebOverlay failed",
                    throwable = t
                )
            }
            try {
                com.example.music.MediaPlaybackBus.clearError()
                userManuallyStoppedMusicAtMs = 0L
                musicStateMachine.onUserManualPlay()
                runtimeState.update { it.copy(localMusicError = null) }
            } catch (t: Throwable) {
                com.example.diagnostics.JarvisTerminalLog.recordFailure(
                    category = com.example.diagnostics.TerminalCategory.MUSIC,
                    stage = com.example.music.MediaPlaybackBus.STAGE_PLAY_TAP,
                    component = "JarvisViewModel",
                    message = "PLAY: clearError/state update failed",
                    throwable = t
                )
            }
            com.example.diagnostics.JarvisTerminalLog.recordDebug(
                component = "JarvisViewModel",
                function = "playLocalMusicTrack",
                stage = com.example.music.MediaPlaybackBus.STAGE_SERVICE_START,
                message = "PLAY: before localMusicRepo.playTrack title=${track.title}"
            )
            localMusicRepo.playTrack(track, logTap = false, startPositionMs = startPositionMs)
        } catch (t: Throwable) {
            com.example.diagnostics.JarvisTerminalLog.recordFailure(
                category = com.example.diagnostics.TerminalCategory.MUSIC,
                stage = com.example.music.MediaPlaybackBus.STAGE_SERVICE_START,
                component = "JarvisViewModel",
                message = "PLAY: JarvisViewModel.playLocalMusicTrack failed",
                throwable = t
            )
        } finally {
            com.example.diagnostics.JarvisTerminalLog.recordDebug(
                component = "JarvisViewModel",
                function = "playLocalMusicTrack",
                stage = com.example.music.MediaPlaybackBus.STAGE_SERVICE_START,
                message = "exit title=${track.title}"
            )
        }
    }

    fun pauseLocalMusic() {
        userManuallyStoppedMusicAtMs = System.currentTimeMillis()
        musicStateMachine.onUserManualStopOrPause()
        deferredMusicQueue.consume()
        localMusicRepo.pause()
    }

    fun resumeLocalMusic() {
        userManuallyStoppedMusicAtMs = 0L
        musicStateMachine.onUserManualPlay()
        localMusicRepo.resume()
    }

    fun nextLocalMusicTrack() {
        localMusicRepo.playNext()
    }

    fun previousLocalMusicTrack() {
        localMusicRepo.playPrevious()
    }

    fun stopAllMusic() {
        userManuallyStoppedMusicAtMs = System.currentTimeMillis()
        musicStateMachine.onUserManualStopOrPause()
        deferredMusicQueue.consume()
        localMusicRepo.stop()
        closeMiniWebOverlay()
        if (runtimeState.value.notificationAccessGranted) {
            com.example.music.JarvisMediaNotificationListener.sendTransportAction(
                getApplication(),
                com.example.music.MediaTransportAction.STOP
            )
        }
        runtimeState.update {
            it.copy(isLocalMusicPlaying = false, activeTrackTitle = null)
        }
    }

    // v2.54 FIX 5 + v2.56 FIX 1: Flush deferred music ONLY if user did not manually stop/pause it
    private fun flushDeferredMusicAfterTurnComplete() {
        val req = deferredMusicQueue.consume() ?: return
        if (musicStateMachine.isManuallyStopped() || userManuallyStoppedMusicAtMs > 0L) {
            com.example.music.MusicVoiceCommands.logMusicAutostartBlocked(
                reason = "deferred_blocked_after_manual_stop",
                component = "JarvisViewModel.flushDeferredMusicAfterTurnComplete"
            )
            return
        }
        playLocalMusicTrack(req.track, logTap = false, startPositionMs = req.startPositionMs)
    }

    // v2.56 FIX 2: Random pick on "মন মতো গান" / "যেকোনো গান" (never excludes previously played tracks)
    private fun tryHandleRandomSongRequest(transcript: String, fromLiveVoice: Boolean): Boolean {
        if (!com.example.music.MusicVoiceCommands.isRandomSongRequest(transcript)) return false
        val state = uiState.value
        val lang = state.language
        val tracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        if (tracks.isEmpty()) {
            val savedFolderUri = latestPrefsSnapshot.musicFolderUri
            val hasPerm = savedFolderUri.isNotBlank() && runCatching {
                localMusicRepo.hasPersistedReadPermission(Uri.parse(savedFolderUri))
            }.getOrDefault(false)
            if (!hasPerm) {
                com.example.music.FilePickAndPermissionLogger.logPermissionMissing(
                    permissionName = "media",
                    source = "JarvisViewModel.tryHandleRandomSongRequest"
                )
            }
            val msg = if (!hasPerm) {
                AppStrings.get(lang, R.string.music_perm_saf_required)
            } else {
                AppStrings.get(lang, R.string.music_voice_song_not_found)
            }
            runtimeState.update { it.copy(statusBanner = msg, toastMessage = msg) }
            if (!fromLiveVoice && state.autoSpeakReplies) speakAsActivePersona(msg, state)
            return true
        }
        val chosen = com.example.music.MusicVoiceCommands.pickRandomTrack(
            tracks = tracks,
            component = "JarvisViewModel.tryHandleRandomSongRequest"
        ) ?: return false
        userManuallyStoppedMusicAtMs = 0L
        musicStateMachine.onUserManualPlay()
        lastLiveMusicToolHandledAtMs = System.currentTimeMillis()
        if (com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
            com.example.music.MediaPlaybackBus.setPlaylist(tracks)
        }
        com.example.music.LocalMusicToolRegistry.logMusicIntent(
            command = "random_play",
            matchedTrack = chosen.title,
            source = if (fromLiveVoice) "voice_live" else "voice_text",
            query = transcript,
            component = "JarvisViewModel.tryHandleRandomSongRequest"
        )
        playLocalMusicTrack(chosen, logTap = false)
        val msg = AppStrings.get(lang, R.string.music_voice_playing_fmt, chosen.title)
        runtimeState.update { it.copy(statusBanner = msg, toastMessage = msg) }
        if (!fromLiveVoice && state.autoSpeakReplies) speakAsActivePersona(msg, state)
        return true
    }

    // v2.56 FIX 5 & 6: Voice-triggered in-app update check, Install button flow, and verified skill download
    private fun tryHandleAppActionVoiceCommand(transcript: String, fromLiveVoice: Boolean): Boolean {
        val cmd = com.example.voice.AppActionVoiceCommands.parse(transcript) ?: return false
        val state = uiState.value
        val lang = state.language
        when (cmd) {
            com.example.voice.AppActionVoiceCommands.Command.CheckUpdate -> {
                val checkingMsg = AppStrings.get(lang, R.string.update_voice_checking)
                runtimeState.update { it.copy(statusBanner = checkingMsg, toastMessage = checkingMsg) }
                if (!fromLiveVoice && state.autoSpeakReplies) speakAsActivePersona(checkingMsg, state)
                viewModelScope.launch {
                    runtimeState.update { it.copy(updateCheckResult = UpdateCheckResult.Checking) }
                    val result = updateChecker.checkForUpdate(
                        repoInput = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        githubToken = keyVault.getGithubToken()
                    )
                    runtimeState.update {
                        it.copy(updateCheckResult = result, pendingUpdateDownloadUrl = null)
                    }
                    val reply = when (result) {
                        is UpdateCheckResult.UpdateAvailable -> AppStrings.get(
                            lang,
                            R.string.update_voice_available_fmt,
                            result.latestVersionName
                        )
                        is UpdateCheckResult.UpToDate -> AppStrings.get(
                            lang,
                            R.string.update_voice_up_to_date_fmt,
                            result.currentVersionName
                        )
                        is UpdateCheckResult.Error -> result.message
                        else -> checkingMsg
                    }
                    runtimeState.update { it.copy(statusBanner = reply, toastMessage = reply) }
                    if (state.autoSpeakReplies) speakAsActivePersona(reply, state)
                }
                return true
            }
            com.example.voice.AppActionVoiceCommands.Command.InstallUpdate -> {
                val currentUpd = apkUpdater.state.value
                if (currentUpd is ApkUpdateUiState.ReadyToInstall || currentUpd is ApkUpdateUiState.NeedsInstallPermission) {
                    _homeUpdatePanelOpen.value = true
                    val readyMsg = AppStrings.get(lang, R.string.update_ready_banner)
                    runtimeState.update { it.copy(statusBanner = readyMsg, toastMessage = readyMsg) }
                    if (state.autoSpeakReplies) speakAsActivePersona(readyMsg, state)
                    return true
                }
                val available = runtimeState.value.updateCheckResult as? UpdateCheckResult.UpdateAvailable
                if (available != null) {
                    _homeUpdatePanelOpen.value = true
                    val dlMsg = AppStrings.get(lang, R.string.home_update_downloading_voice)
                    runtimeState.update { it.copy(statusBanner = dlMsg, toastMessage = dlMsg) }
                    if (state.autoSpeakReplies) speakAsActivePersona(dlMsg, state)
                    startInAppUpdate(available.downloadUrl, speakStatus = false)
                    return true
                }
                // Check first strictly against user's GitHub repo config/version.json, then download & open top Update panel
                val checkingMsg = AppStrings.get(lang, R.string.update_voice_checking)
                runtimeState.update { it.copy(statusBanner = checkingMsg, toastMessage = checkingMsg) }
                viewModelScope.launch {
                    val result = updateChecker.checkForUpdate(
                        repoInput = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        githubToken = keyVault.getGithubToken()
                    )
                    runtimeState.update { it.copy(updateCheckResult = result, pendingUpdateDownloadUrl = null) }
                    if (result is UpdateCheckResult.UpdateAvailable) {
                        _homeUpdatePanelOpen.value = true
                        val dlMsg = AppStrings.get(lang, R.string.home_update_downloading_voice)
                        runtimeState.update { it.copy(statusBanner = dlMsg, toastMessage = dlMsg) }
                        if (state.autoSpeakReplies) speakAsActivePersona(dlMsg, state)
                        startInAppUpdate(result.downloadUrl, speakStatus = false)
                    } else {
                        val upToDateMsg = AppStrings.get(lang, R.string.home_update_up_to_date_msg)
                        runtimeState.update { it.copy(statusBanner = upToDateMsg, toastMessage = upToDateMsg) }
                        if (state.autoSpeakReplies) speakAsActivePersona(upToDateMsg, state)
                    }
                }
                return true
            }
            is com.example.voice.AppActionVoiceCommands.Command.DownloadSkill -> {
                val matched = com.example.voice.AppActionVoiceCommands.findCatalogSkillForVoice(
                    query = cmd.query,
                    catalog = skillManager.catalogEntries.value,
                    unavailableIds = skillManager.unavailableCatalogIds.value
                )
                if (matched == null) {
                    val notFoundMsg = AppStrings.get(lang, R.string.skills_voice_not_found)
                    runtimeState.update { it.copy(statusBanner = notFoundMsg, toastMessage = notFoundMsg) }
                    if (!fromLiveVoice && state.autoSpeakReplies) speakAsActivePersona(notFoundMsg, state)
                } else {
                    val dlMsg = AppStrings.get(lang, R.string.skills_voice_downloading_fmt, matched.localizedName(lang))
                    runtimeState.update { it.copy(statusBanner = dlMsg, toastMessage = dlMsg) }
                    if (!fromLiveVoice && state.autoSpeakReplies) speakAsActivePersona(dlMsg, state)
                    viewModelScope.launch {
                        skillManager.downloadCatalogSkill(matched)
                    }
                }
                return true
            }
        }
    }

    // v2.54 FIX 4: Voice delete local track without confirmation popup (strict unique/active match, NO title spoken before delete)
    private fun tryHandleVoiceDeleteTrack(transcript: String, fromLiveVoice: Boolean): Boolean {
        if (!com.example.music.MusicVoiceCommands.isDeleteTrackRequest(transcript)) return false
        val state = uiState.value
        val lang = state.language
        val tracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        val activeUri = com.example.music.MediaPlaybackBus.state.value.currentTrackUri
        val (matches, matchMode) = com.example.music.MusicVoiceCommands.findUniqueTracksForDelete(
            rawText = transcript,
            tracks = tracks,
            activeTrackUri = activeUri
        )
        if (matches.size != 1) {
            // 0 or >1 matches -> delete NOTHING and ask which song (NEVER speak a title)
            val askMsg = AppStrings.get(lang, R.string.music_track_delete_which)
            runtimeState.update { it.copy(statusBanner = askMsg, toastMessage = askMsg) }
            if (!fromLiveVoice && state.autoSpeakReplies) {
                speakAsActivePersona(askMsg, state)
            }
            return true
        }
        val target = matches.first()
        val wasActive = activeUri == target.uriString
        val result = com.example.music.MusicVoiceCommands.deleteTrackFile(getApplication(), target, matchMode)
        val reply = when (result) {
            is com.example.music.MusicVoiceCommands.DeleteResult.Deleted -> {
                if (wasActive) {
                    stopAllMusic()
                }
                val remaining = tracks.filterNot { it.uriString == target.uriString }
                runtimeState.update { it.copy(localMusicTracks = remaining) }
                com.example.music.MediaPlaybackBus.setPlaylist(remaining)
                AppStrings.get(lang, R.string.music_track_deleted)
            }
            is com.example.music.MusicVoiceCommands.DeleteResult.Failed -> {
                AppStrings.get(lang, R.string.music_track_delete_failed_fmt, result.reason)
            }
        }
        runtimeState.update { it.copy(statusBanner = reply, toastMessage = reply) }
        if (!fromLiveVoice) {
            postLocalAssistantReply(reply, state, fromVoice = true)
        } else {
            speakAsActivePersona(reply, state)
        }
        return true
    }

    // v2.54 FIX 6: Voice seek for active local track (Bengali & English)
    private fun tryHandleVoiceSeek(transcript: String, fromLiveVoice: Boolean): Boolean {
        val seekReq = com.example.music.MusicVoiceCommands.parseSeekRequest(transcript) ?: return false
        val mediaState = com.example.music.MediaPlaybackBus.state.value
        if (!mediaState.hasActiveTrack) return false
        val state = uiState.value
        val ok = when (seekReq) {
            is com.example.music.MusicVoiceCommands.SeekRequest.Absolute -> {
                com.example.music.MediaPlaybackBus.seekTo(
                    getApplication(),
                    seekReq.positionMs,
                    source = if (fromLiveVoice) "voice_live" else "voice_text"
                )
            }
            is com.example.music.MusicVoiceCommands.SeekRequest.Relative -> {
                com.example.music.MediaPlaybackBus.seekRelative(
                    getApplication(),
                    seekReq.deltaMs,
                    source = if (fromLiveVoice) "voice_live" else "voice_text"
                )
            }
        }
        if (ok) {
            val pos = com.example.music.MediaPlaybackBus.state.value.positionMs
            val notice = com.example.music.AudioFormatDetector.formatDurationMs(pos)
            runtimeState.update { it.copy(statusBanner = notice) }
        }
        return true
    }

    private fun handleAssistantSpeakingTransitionForMusic(isSpeakingNow: Boolean) {
        val cur = runtimeState.value
        val mediaState = com.example.music.MediaPlaybackBus.state.value
        val localPlaying = mediaState.isPlaying || cur.isLocalMusicPlaying
        val localPaused = mediaState.isPaused || cur.isLocalMusicPaused
        val musicActive = localPlaying ||
            (cur.notificationAccessGranted && com.example.music.JarvisMediaNotificationListener.getActiveMediaLabel(getApplication()) != null)
        if (isSpeakingNow) {
            if (musicStateMachine.onAssistantSpeechStarted(musicActive)) {
                if (localPlaying) localMusicRepo.pause()
                if (cur.notificationAccessGranted) {
                    com.example.music.JarvisMediaNotificationListener.sendTransportAction(
                        getApplication(),
                        com.example.music.MediaTransportAction.PAUSE
                    )
                }
            }
        } else {
            // v2.56 FIX 1: Never auto-resume music after assistant speech if user stopped/paused it!
            if (musicStateMachine.isManuallyStopped() || userManuallyStoppedMusicAtMs > 0L) {
                com.example.music.MusicVoiceCommands.logMusicAutostartBlocked(
                    reason = "assistant_speech_end_after_manual_stop",
                    component = "JarvisViewModel.handleAssistantSpeakingTransitionForMusic"
                )
            } else if (musicStateMachine.onAssistantSpeechFinished()) {
                if (localPaused && !mediaState.currentTrackUri.isNullOrBlank()) localMusicRepo.resume()
                if (cur.notificationAccessGranted) {
                    com.example.music.JarvisMediaNotificationListener.sendTransportAction(
                        getApplication(),
                        com.example.music.MediaTransportAction.PLAY
                    )
                }
            }
        }
    }

    private fun handleMusicVoiceCommand(
        cmd: com.example.music.MusicVoiceCommand,
        speakReply: Boolean,
        fromLiveVoice: Boolean
    ) {
        val lang = uiState.value.language
        val isBn = lang == AppLanguage.BENGALI
        val unavailableMsg = AppStrings.get(lang, R.string.music_mediasession_unavailable_msg)
        val localTracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        var shouldSpeakNotFoundInLive = false
        val reply: String = when (cmd) {
            is com.example.music.MusicVoiceCommand.PlaySong -> {
                val rejection = com.example.music.LocalMusicToolRegistry.classifyTitleRejection(cmd.query)
                if (rejection != null) {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = "play",
                        matchedTrack = null,
                        source = "transcript",
                        query = cmd.query,
                        component = "JarvisViewModel.handleMusicVoiceCommand"
                    )
                    shouldSpeakNotFoundInLive = true
                    AppStrings.get(lang, R.string.music_voice_which_song)
                } else {
                    val track = com.example.music.LocalMusicToolRegistry.findBestMatchingTrack(cmd.query, localTracks)
                    if (track != null) {
                        if (localTracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                            com.example.music.MediaPlaybackBus.setPlaylist(localTracks)
                        }
                        playLocalMusicTrack(track, logTap = false)
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = "play",
                            matchedTrack = track.title,
                            source = "transcript",
                            query = cmd.query,
                            component = "JarvisViewModel.handleMusicVoiceCommand"
                        )
                        AppStrings.get(lang, R.string.music_voice_playing_fmt, track.title)
                    } else {
                        // v2.45: Reject unmatched requests without playing anything.
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = "play",
                            matchedTrack = null,
                            source = "transcript",
                            query = cmd.query,
                            component = "JarvisViewModel.handleMusicVoiceCommand"
                        )
                        shouldSpeakNotFoundInLive = true
                        AppStrings.get(lang, R.string.music_voice_song_not_found)
                    }
                }
            }
            com.example.music.MusicVoiceCommand.Pause -> {
                musicStateMachine.onUserManualStopOrPause()
                miniWebPauseTimerJob?.cancel()
                val res = dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.PAUSE)
                val handled = res is com.example.music.MusicTransportResult.HandledLocal ||
                    res is com.example.music.MusicTransportResult.HandledMediaSession
                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                    command = "pause",
                    matchedTrack = if (handled) (runtimeState.value.activeTrackTitle ?: "active track") else null,
                    source = "transcript",
                    component = "JarvisViewModel.handleMusicVoiceCommand"
                )
                if (handled) {
                    if (runtimeState.value.activeMiniWebUrl != null) {
                        runtimeState.update { it.copy(isMiniWebPausedTemp = true, miniWebPauseCountdownSec = 0) }
                    }
                    AppStrings.get(lang, R.string.music_voice_paused)
                } else {
                    unavailableMsg
                }
            }
            com.example.music.MusicVoiceCommand.Resume -> {
                val res = dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.PLAY)
                val handled = res is com.example.music.MusicTransportResult.HandledLocal ||
                    res is com.example.music.MusicTransportResult.HandledMediaSession
                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                    command = "resume",
                    matchedTrack = if (handled) (runtimeState.value.activeTrackTitle ?: "active track") else null,
                    source = "transcript",
                    component = "JarvisViewModel.handleMusicVoiceCommand"
                )
                if (handled) {
                    musicStateMachine.onUserManualPlay()
                    runtimeState.update {
                        it.copy(
                            isMiniWebPausedTemp = false,
                            miniWebPauseCountdownSec = 0,
                            miniWebControlReady = true,
                            miniWebResetReason = null
                        )
                    }
                    AppStrings.get(lang, R.string.music_voice_resumed)
                } else {
                    unavailableMsg
                }
            }
            com.example.music.MusicVoiceCommand.Stop -> {
                stopAllMusic()
                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                    command = "stop",
                    matchedTrack = "stopped",
                    source = "transcript",
                    component = "JarvisViewModel.handleMusicVoiceCommand"
                )
                AppStrings.get(lang, R.string.music_voice_stopped)
            }
            com.example.music.MusicVoiceCommand.Next -> {
                if (localTracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                    com.example.music.MediaPlaybackBus.setPlaylist(localTracks)
                }
                when (dispatchMediaSessionOrLocal(com.example.music.MediaTransportAction.NEXT)) {
                    com.example.music.MusicTransportResult.HandledLocal -> {
                        val title = runtimeState.value.activeTrackTitle
                            ?: com.example.music.MediaPlaybackBus.state.value.currentTrackTitle
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = "next",
                            matchedTrack = title ?: "next track",
                            source = "transcript",
                            component = "JarvisViewModel.handleMusicVoiceCommand"
                        )
                        if (!title.isNullOrBlank()) {
                            AppStrings.get(lang, R.string.music_voice_next_fmt, title)
                        } else {
                            if (isBn) "পরের গানে যাচ্ছি।" else "Playing next song."
                        }
                    }
                    com.example.music.MusicTransportResult.HandledMediaSession -> {
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = "next",
                            matchedTrack = "media session",
                            source = "transcript",
                            component = "JarvisViewModel.handleMusicVoiceCommand"
                        )
                        if (isBn) "পরের গানে যাচ্ছি।" else "Playing next song."
                    }
                    is com.example.music.MusicTransportResult.UnavailableNoSession -> {
                        com.example.music.LocalMusicToolRegistry.logMusicIntent(
                            command = "next",
                            matchedTrack = null,
                            source = "transcript",
                            component = "JarvisViewModel.handleMusicVoiceCommand"
                        )
                        unavailableMsg
                    }
                }
            }
            com.example.music.MusicVoiceCommand.Previous -> {
                if (localTracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                    com.example.music.MediaPlaybackBus.setPlaylist(localTracks)
                }
                val playlist = com.example.music.MediaPlaybackBus.state.value.playlist
                if (playlist.isNotEmpty()) {
                    val curIdx = com.example.music.MediaPlaybackBus.state.value.currentIndex
                    val target = playlist.getOrNull(
                        com.example.music.MediaPlaylistNavigator.previousIndex(curIdx, playlist.size)
                    )
                    previousLocalMusicTrack()
                    val title = target?.title ?: com.example.music.MediaPlaybackBus.state.value.currentTrackTitle
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = "previous",
                        matchedTrack = title ?: "previous track",
                        source = "transcript",
                        component = "JarvisViewModel.handleMusicVoiceCommand"
                    )
                    if (!title.isNullOrBlank()) {
                        AppStrings.get(lang, R.string.music_voice_previous_fmt, title)
                    } else {
                        AppStrings.get(lang, R.string.music_voice_resumed)
                    }
                } else {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent(
                        command = "previous",
                        matchedTrack = null,
                        source = "transcript",
                        component = "JarvisViewModel.handleMusicVoiceCommand"
                    )
                    AppStrings.get(lang, R.string.music_voice_nothing_playing)
                }
            }
            is com.example.music.MusicVoiceCommand.BlockedWebAction -> {
                com.example.diagnostics.CrashAndAnrMonitor.recordInfoEventAsync(
                    category = "MusicWebControl",
                    summary = "Blocked webpage search/auto-click request",
                    detail = "reason=policy_zero_dom, query=${cmd.query.take(60)}"
                )
                com.example.music.LocalMusicToolRegistry.logMusicIntent(
                    command = "blocked_web_action",
                    matchedTrack = null,
                    source = "transcript",
                    query = cmd.query,
                    component = "JarvisViewModel.handleMusicVoiceCommand"
                )
                AppStrings.get(lang, R.string.music_web_action_blocked_msg)
            }
        }
        runtimeState.update { it.copy(statusBanner = reply, toastMessage = reply) }
        if (speakReply && uiState.value.autoSpeakReplies && (!fromLiveVoice || shouldSpeakNotFoundInLive)) {
            speakAsActivePersona(reply, uiState.value)
        }
    }

    fun resetLearnedVoiceprint() {
        val strings = AppStrings.forLanguage(uiState.value.language)
        speakerVerifier.resetLearnedVoiceprint().fold(
            onSuccess = {
                runtimeState.update {
                    it.copy(
                        statusBanner = strings.resetLearnedVoiceprintToast,
                        toastMessage = strings.resetLearnedVoiceprintToast,
                        errorMessage = null
                    )
                }
            },
            onFailure = { err ->
                runtimeState.update {
                    it.copy(errorMessage = err.message ?: "Failed to reset learned voiceprint.")
                }
            }
        )
    }

    fun consumeToast() {
        runtimeState.update { it.copy(toastMessage = null) }
    }

    fun dismissBanner() {
        runtimeState.update { it.copy(statusBanner = null) }
    }

    fun dismissError() {
        runtimeState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            networkCallback?.let { cb ->
                val cm = getApplication<Application>()
                    .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        } catch (_: Exception) {
        }
        networkCallback = null
        miniWebPauseTimerJob?.cancel()
        // Keep foreground MediaPlaybackService playing across Activity/ViewModel teardown.
        LiveVoiceServiceBus.onStopLiveRequested = null
        FloatingOrbBus.onOrbTapped = null
        FloatingOrbBus.onOrbPositionChanged = null
        ScreenFrameBus.onFrameCaptured = null
        ScreenFrameBus.stopSharing(getApplication())
        bargeInListener.release()
        elevenLabsTtsClient.stop()
        wakeWordController.release()
        offlineVoiceController?.stop()
        liveVoiceController.release()
        LiveVoiceServiceBus.stop(getApplication())
        voiceController.release()
        speakerVerifier.release()
    }

    private fun startOfflineVoiceCapture(state: JarvisUiState) {
        wakeWordController.stopStandbyAndWait()
        LiveVoiceServiceBus.updateWakeStandby(getApplication(), false)
        flushAndResetAudio()

        val sysPrompt = repository.buildSystemPrompt(
            language = state.language,
            notes = state.memoryNotes,
            recentCrossProviderContext = state.chatMessages.takeLast(8),
            personalItems = state.personalMemoryItems,
            persona = state.activePersona,
            mayaMood = state.mayaConfig.moodPreset,
            mayaMoods = state.mayaConfig.effectiveMoods,
            mayaCustomMoodEnabled = state.mayaConfig.customMoodEnabled,
            mayaCustomMoodDescription = state.mayaConfig.customMoodDescription,
            mayaCustomForbiddenBehaviors = state.mayaConfig.customForbiddenBehaviors,
            mayaCustomForbiddenItems = state.mayaConfig.customForbiddenItems,
            mayaBehaviorInstructions = state.mayaConfig.behaviorInstructions,
            recurringRequests = state.recurringRequests,
            sharedMemoryEnabled = state.sharedMemoryEnabled,
            capabilitiesBlock = currentCapabilitiesPromptBlock()
        )

        getOrCreateOfflineController().start(
            languageCode = state.language.code,
            systemPrompt = sysPrompt,
            onSessionStarted = {
                lastStopWasUserEnd = false
                farewellManualRestartRequired = false
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LIVE_ACTIVE,
                        isWakeWordStandby = false,
                        isLiveSpeaking = false,
                        isSilenced = false,
                        errorMessage = null,
                        liveTranscriptMissing = false,
                        liveTranscriptOpen = true,
                        statusBanner = AppStrings.get(state.language, R.string.voice_mode_offline)
                    )
                }
            },
            onUserTranscript = { userText ->
                when (com.example.voice.LiveSilenceAndFarewellPolicy.classify(userText)) {
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.FAREWELL_MIC_OFF -> {
                        handleFarewellMicOff(speakGoodbye = true)
                        return@start
                    }
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_ON -> {
                        enterSilenceMode()
                        return@start
                    }
                    com.example.voice.LiveSilenceAndFarewellPolicy.ControlCommand.SILENCE_OFF -> {
                        if (runtimeState.value.isSilenced) {
                            exitSilenceMode()
                        }
                        return@start
                    }
                    null -> {
                        if (runtimeState.value.isSilenced) {
                            val wakeMatch = com.example.voice.LiveSilenceAndFarewellPolicy.matchWakeWord(
                                userText,
                                uiState.value.customWakeWords
                            )
                            if (wakeMatch != null) {
                                com.example.voice.LiveSilenceAndFarewellPolicy.logWakeWordHeard(
                                    wakeMatch.matchedWord,
                                    "OfflineVoiceController.onUserTranscript"
                                )
                                exitSilenceMode(trailingQuestion = wakeMatch.trailingText)
                            }
                            return@start
                        }
                    }
                }
                recordLocalUsageTurn()
                val now = System.currentTimeMillis()
                runtimeState.update { cur ->
                    cur.copy(
                        liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.finalizeTurn(
                            current = cur.liveTranscriptMessages,
                            isUser = true,
                            text = userText,
                            nowMs = now,
                            nextId = { ++liveTranscriptSeq }
                        )
                    )
                }
                if (!tryHandleVoiceDeleteTrack(userText, fromLiveVoice = false) &&
                    !tryHandleVoiceSeek(userText, fromLiveVoice = false) &&
                    !tryHandleAppActionVoiceCommand(userText, fromLiveVoice = false)
                ) {
                    tryHandleRandomSongRequest(userText, fromLiveVoice = false)
                }
            },
            onAssistantReply = { reply ->
                if (runtimeState.value.isSilenced) return@start
                val clean = com.example.voice.LiveThoughtFilter.filterResponseText(reply).cleanedText
                if (clean.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    runtimeState.update { cur ->
                        cur.copy(
                            liveTranscriptMessages = com.example.voice.LiveTranscriptReducer.finalizeTurn(
                                current = cur.liveTranscriptMessages,
                                isUser = false,
                                text = clean,
                                nowMs = now,
                                nextId = { ++liveTranscriptSeq }
                            )
                        )
                    }
                }
            },
            onSpeakingChanged = { speaking ->
                runtimeState.update { it.copy(isLiveSpeaking = speaking) }
            },
            onAmplitudeChanged = { amp ->
                runtimeState.update { it.copy(audioAmplitude = amp) }
            },
            onMusicCommand = { cmd ->
                executeOfflineMusicCommand(cmd)
            },
            onKillSwitchFallbackToOnline = { reasonMessage, missingComponent ->
                handleOfflineKillSwitch(reasonMessage, missingComponent)
            },
            onSessionEnded = {
                runtimeState.update {
                    if (it.voiceState == VoiceSessionState.LIVE_ACTIVE || it.voiceState == VoiceSessionState.LIVE_CONNECTING) {
                        it.copy(voiceState = VoiceSessionState.IDLE, isLiveSpeaking = false, audioAmplitude = 0f)
                    } else {
                        it.copy(isLiveSpeaking = false, audioAmplitude = 0f)
                    }
                }
            }
        )
    }

    private fun executeOfflineMusicCommand(cmd: com.example.music.MusicVoiceCommand): String? {
        val lang = uiState.value.language
        val localTracks = runtimeState.value.localMusicTracks.ifEmpty {
            com.example.music.MediaPlaybackBus.state.value.playlist
        }
        return when (cmd) {
            is com.example.music.MusicVoiceCommand.PlaySong -> {
                val rejection = com.example.music.LocalMusicToolRegistry.classifyTitleRejection(cmd.query)
                if (rejection != null) {
                    com.example.music.LocalMusicToolRegistry.logMusicIntent("play", null, "offline", cmd.query, "OfflineVoice")
                    AppStrings.get(lang, R.string.music_voice_which_song)
                } else {
                    val track = com.example.music.LocalMusicToolRegistry.findBestMatchingTrack(cmd.query, localTracks)
                    if (track != null) {
                        if (localTracks.isNotEmpty() && com.example.music.MediaPlaybackBus.state.value.playlist.isEmpty()) {
                            com.example.music.MediaPlaybackBus.setPlaylist(localTracks)
                        }
                        playLocalMusicTrack(track, logTap = false)
                        com.example.music.LocalMusicToolRegistry.logMusicIntent("play", track.title, "offline", cmd.query, "OfflineVoice")
                        AppStrings.get(lang, R.string.music_voice_playing_fmt, track.title)
                    } else {
                        com.example.music.LocalMusicToolRegistry.logMusicIntent("play", null, "offline", cmd.query, "OfflineVoice")
                        AppStrings.get(lang, R.string.music_voice_song_not_found)
                    }
                }
            }
            com.example.music.MusicVoiceCommand.Pause -> {
                handleMusicVoiceCommand(cmd, speakReply = false, fromLiveVoice = false)
                AppStrings.get(lang, R.string.music_voice_paused)
            }
            com.example.music.MusicVoiceCommand.Resume -> {
                handleMusicVoiceCommand(cmd, speakReply = false, fromLiveVoice = false)
                AppStrings.get(lang, R.string.music_voice_resumed)
            }
            com.example.music.MusicVoiceCommand.Stop -> {
                handleMusicVoiceCommand(cmd, speakReply = false, fromLiveVoice = false)
                AppStrings.get(lang, R.string.music_voice_stopped)
            }
            com.example.music.MusicVoiceCommand.Next,
            com.example.music.MusicVoiceCommand.Previous -> {
                handleMusicVoiceCommand(cmd, speakReply = false, fromLiveVoice = false)
                runtimeState.value.activeTrackTitle?.let {
                    AppStrings.get(lang, R.string.music_voice_playing_fmt, it)
                } ?: AppStrings.get(lang, R.string.music_voice_nothing_playing)
            }
            is com.example.music.MusicVoiceCommand.BlockedWebAction -> {
                AppStrings.get(lang, R.string.music_web_action_blocked_msg)
            }
        }
    }

    private fun handleOfflineKillSwitch(
        reasonMessage: String,
        missingComponent: com.example.jarvis.offline.OfflineComponentType?
    ) {
        val lang = uiState.value.language
        val fallbackTitle = AppStrings.get(lang, R.string.offline_could_not_start)
        val banner = if (missingComponent != null) {
            "$fallbackTitle: $reasonMessage"
        } else if (reasonMessage.isNotBlank()) {
            "$fallbackTitle ($reasonMessage)"
        } else {
            fallbackTitle
        }
        // v2.49: Never fall back to Online silently. Mode stays Offline until the user chooses Online.
        com.example.diagnostics.JarvisTerminalLog.recordFailure(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = com.example.jarvis.offline.OfflineModelConfig.STAGE_OFFLINE_START_BLOCKED,
            component = "JarvisViewModel.offlineBlock",
            message = "missing=${missingComponent?.logName ?: "UNKNOWN"} reason=$reasonMessage (mode remains offline)"
        )
        runtimeState.update {
            it.copy(
                voiceState = VoiceSessionState.IDLE,
                isLiveSpeaking = false,
                audioAmplitude = 0f,
                statusBanner = banner,
                errorMessage = banner
            )
        }
    }

    fun setOfflineModeEnabled(enabled: Boolean) {
        val current = uiState.value
        val activeState = current.voiceState
        val activeOffline = offlineVoiceController
        val isSessionActive = activeState == VoiceSessionState.LIVE_ACTIVE ||
            activeState == VoiceSessionState.LIVE_CONNECTING ||
            activeState == VoiceSessionState.LISTENING ||
            activeState == VoiceSessionState.SPEAKING ||
            (activeOffline != null && activeOffline.isRunning())
        if (current.offlineModeEnabled == enabled && !isSessionActive) return
        val fromMode = if (current.offlineModeEnabled) "offline" else "online"
        val toMode = if (enabled) "offline" else "online"

        if (current.offlineModeEnabled != enabled) {
            com.example.diagnostics.JarvisTerminalLog.recordOk(
                category = com.example.diagnostics.TerminalCategory.LLM,
                stage = "MODE_SWITCH",
                component = "JarvisViewModel",
                message = "from=$fromMode to=$toMode active=$isSessionActive"
            )
        }

        if (isSessionActive) {
            lastStopWasUserEnd = true
            activeOffline?.stop()
            liveVoiceController.stopSession(notifyEnded = false)
            voiceController.stopListening()
            voiceController.stopSpeaking()
            flushAndResetAudio()
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.IDLE,
                    isLiveSpeaking = false,
                    audioAmplitude = 0f
                )
            }
        }

        val hasMicPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            getApplication(),
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        viewModelScope.launch {
            prefsRepo.setOfflineModeEnabled(enabled)
            // v2.49: When switching to Offline, do NOT auto-start — Offline Setup screen gates start.
            if (!enabled && isSessionActive && hasMicPerm) {
                delay(180L)
                startVoiceCapture()
            }
        }
    }

    fun recordOfflineSetupOpened() {
        val ctx = getApplication<android.app.Application>()
        com.example.jarvis.offline.OfflineModelDownloadBus.refreshFromDisk(ctx)
        com.example.jarvis.offline.PhoneBuiltInSpeechChecker.checkAll(ctx)
        val states = com.example.jarvis.offline.OfflineModelDownloadBus.states.value
        val freeBytes = currentOfflineFreeBytes()
        val wifi = isOfflineWifiConnected()
        val checklist = com.example.jarvis.offline.OfflineModelConfig.evaluateSetupChecklist(
            modelStates = states,
            freeBytes = freeBytes,
            isWifiConnected = wifi
        )
        com.example.diagnostics.JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = com.example.jarvis.offline.OfflineModelConfig.STAGE_OFFLINE_SETUP_OPEN,
            component = "JarvisViewModel",
            message = "offlineMode=${uiState.value.offlineModeEnabled} wifi=$wifi free=${com.example.jarvis.offline.OfflineModelConfig.formatBytes(freeBytes)}"
        )
        com.example.diagnostics.JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = com.example.jarvis.offline.OfflineModelConfig.STAGE_OFFLINE_CHECKLIST,
            component = "JarvisViewModel",
            message = "ready=${checklist.readyCount}/${checklist.totalCount} storageOk=${checklist.hasEnoughStorage} wifi=$wifi"
        )
        viewModelScope.launch(Dispatchers.IO) {
            if (com.example.jarvis.offline.HuggingFaceTokenStore(ctx).hasToken()) {
                com.example.jarvis.offline.HuggingFaceOAuthManager.checkGemmaLicenseStatus(ctx)
            }
        }
    }

    fun startHuggingFaceSignIn() {
        com.example.jarvis.offline.HuggingFaceOAuthManager.startSignIn(getApplication())
    }

    fun handleHuggingFaceCallback(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.jarvis.offline.HuggingFaceOAuthManager.handleCallbackUri(getApplication(), uri)
        }
    }

    fun checkHuggingFaceLicense() {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.jarvis.offline.HuggingFaceOAuthManager.checkGemmaLicenseStatus(getApplication())
        }
    }

    fun currentOfflineFreeBytes(): Long {
        return com.example.jarvis.offline.OfflineModelFileStore(getApplication()).availableFreeBytes()
    }

    fun isOfflineWifiConnected(): Boolean {
        return try {
            val cm = getApplication<android.app.Application>()
                .getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Throwable) {
            false
        }
    }

    fun startOfflineIfReady(): Boolean {
        val ctx = getApplication<android.app.Application>()
        val store = com.example.jarvis.offline.OfflineModelFileStore(ctx)
        val isGemmaReady = store.isInstalled(com.example.jarvis.offline.OfflineComponentType.LLM)
        val engineState = com.example.jarvis.offline.PhoneBuiltInSpeechChecker.state.value
        val blocking = com.example.jarvis.offline.PhoneBuiltInSpeechChecker.firstBlockingItem(
            isGemmaModelReady = isGemmaReady,
            sttAvailable = engineState.sttAvailable,
            ttsAvailable = engineState.ttsAvailable
        )
        if (blocking != null) {
            val msg = AppStrings.get(uiState.value.language, R.string.offline_setup_blocking_fmt, blocking)
            com.example.diagnostics.JarvisTerminalLog.recordFailure(
                category = com.example.diagnostics.TerminalCategory.LLM,
                stage = com.example.jarvis.offline.OfflineModelConfig.STAGE_OFFLINE_START_BLOCKED,
                component = "JarvisViewModel.startOfflineIfReady",
                message = "missing=$blocking (mode remains offline)"
            )
            runtimeState.update { it.copy(errorMessage = msg, statusBanner = msg) }
            return false
        }
        if (!com.example.jarvis.offline.PhoneBuiltInSpeechChecker.isMediaPipeLlmRuntimeLinked()) {
            val msg = AppStrings.get(uiState.value.language, R.string.offline_runtime_not_included)
            com.example.diagnostics.JarvisTerminalLog.recordFailure(
                category = com.example.diagnostics.TerminalCategory.LLM,
                stage = "FAIL",
                component = "JarvisViewModel.startOfflineIfReady",
                message = msg
            )
            runtimeState.update { it.copy(errorMessage = msg, statusBanner = msg) }
            return false
        }
        viewModelScope.launch {
            prefsRepo.setOfflineModeEnabled(true)
        }
        startVoiceCapture()
        return true
    }

    fun setOfflineWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            prefsRepo.setOfflineWifiOnly(wifiOnly)
        }
    }

    fun refreshOfflineModelsStatus() {
        com.example.jarvis.offline.OfflineModelDownloadBus.refreshFromDisk(getApplication())
    }

    fun downloadOfflineModel(
        type: com.example.jarvis.offline.OfflineComponentType,
        url: String,
        sha256: String
    ) {
        com.example.jarvis.offline.OfflineModelDownloadService.startDownload(
            context = getApplication(),
            type = type,
            customUrl = url,
            customSha256 = sha256,
            wifiOnly = uiState.value.offlineWifiOnly
        )
    }

    fun cancelOfflineModelDownload() {
        com.example.jarvis.offline.OfflineModelDownloadService.cancelDownload(getApplication())
    }

    fun deleteOfflineModel(type: com.example.jarvis.offline.OfflineComponentType) {
        val store = com.example.jarvis.offline.OfflineModelFileStore(getApplication())
        store.deleteModel(type)
        com.example.jarvis.offline.OfflineModelDownloadBus.markDeleted(getApplication(), type)
    }

    fun importOfflineModel(
        type: com.example.jarvis.offline.OfflineComponentType,
        uri: Uri,
        expectedSha256: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(getApplication(), uri)
                val store = com.example.jarvis.offline.OfflineModelFileStore(getApplication())
                val res = store.importFromUri(type, uri, expectedSha256)
                if (res.isSuccess) {
                    val sha = runCatching {
                        com.example.jarvis.offline.OfflineModelConfig.computeSha256(res.getOrThrow())
                    }.getOrNull()
                    com.example.jarvis.offline.OfflineModelDownloadBus.markInstalled(getApplication(), type, sha)
                } else {
                    val err = res.exceptionOrNull()
                    if (err != null) {
                        com.example.music.FilePickAndPermissionLogger.logPickError("importOfflineModel", err)
                    }
                    com.example.jarvis.offline.OfflineModelDownloadBus.markFailed(
                        type,
                        AppStrings.get(uiState.value.language, R.string.file_pick_error_retry)
                    )
                }
            } catch (t: Throwable) {
                com.example.music.FilePickAndPermissionLogger.logPickError("importOfflineModel", t)
                val retryMsg = AppStrings.get(uiState.value.language, R.string.file_pick_error_retry)
                com.example.jarvis.offline.OfflineModelDownloadBus.markFailed(type, retryMsg)
                runtimeState.update { it.copy(errorMessage = retryMsg, toastMessage = retryMsg) }
            }
        }
    }

    fun saveCustomOfflineModelSource(
        type: com.example.jarvis.offline.OfflineComponentType,
        url: String,
        sha256: String
    ) {
        viewModelScope.launch {
            when (type) {
                com.example.jarvis.offline.OfflineComponentType.ASR -> prefsRepo.setOfflineAsrSource(url, sha256)
                com.example.jarvis.offline.OfflineComponentType.TTS -> prefsRepo.setOfflineTtsSource(url, sha256)
                com.example.jarvis.offline.OfflineComponentType.LLM -> Unit
            }
        }
    }

    companion object {
        const val ELEVENLABS_KEY_SLOT = "elevenlabs"
        const val STAGE_LIVE_START_FAILED = "LIVE_START_FAILED"

        internal fun runLiveStartSafely(
            onCleanup: () -> Unit,
            block: () -> Unit
        ): Throwable? {
            return try {
                block()
                null
            } catch (t: Throwable) {
                val excClass = t.javaClass.simpleName.ifBlank { t.javaClass.name }
                val msg = t.message?.takeIf { it.isNotBlank() } ?: excClass
                com.example.diagnostics.JarvisTerminalLog.recordFailure(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = STAGE_LIVE_START_FAILED,
                    component = "JarvisViewModel.startVoiceCapture",
                    message = "$excClass: $msg",
                    throwable = t
                )
                try {
                    onCleanup()
                } catch (_: Throwable) {
                }
                t
            }
        }
    }
}
