package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.ChatCacheCommands
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisPreferencesSnapshot
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryNoteEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SecureKeyVault
import com.example.data.network.AiProviderClient
import com.example.data.network.AppUpdateChecker
import com.example.data.network.EthernetAwareHttpFactory
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.CatalogModel
import com.example.model.JarvisVoice
import com.example.model.TopModelsCatalog
import com.example.model.VoiceSessionState
import com.example.vision.ScreenFrameBus
import com.example.voice.LiveVoiceController
import com.example.voice.LiveVoiceServiceBus
import com.example.voice.VoiceController
import com.example.voice.verification.SpeakerVerificationCoordinator
import com.example.voice.verification.SpeakerVerificationSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val speakerVerification: SpeakerVerificationSnapshot = SpeakerVerificationSnapshot()
) {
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
        get() = LiveVoiceController.shouldUseLiveVoice(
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
    private val aiClient = AiProviderClient(application)
    private val updateChecker = AppUpdateChecker(application)
    private val speakerVerifier = SpeakerVerificationCoordinator(application)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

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
        val toastMessage: String? = null
    )

    private val runtimeState = MutableStateFlow(loadInitialKeyMetadata())

    private val persistedDataFlow = combine(
        prefsRepo.preferencesFlow,
        repository.allNotesFlow,
        repository.allMessagesFlow
    ) { prefs, notes, messages ->
        speakerVerifier.syncPreferences(
            enabled = prefs.speakerVerificationEnabled,
            threshold = prefs.speakerSimilarityThreshold
        )
        Triple(prefs, notes, messages)
    }

    val uiState: StateFlow<JarvisUiState> = combine(
        persistedDataFlow,
        runtimeState,
        ScreenFrameBus.isSharing,
        speakerVerifier.state
    ) { persisted, runtime, screenSharing, verification ->
        val (prefs, notes, messages) = persisted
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
            speakerVerification = verification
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
            speakerVerification = speakerVerifier.state.value
        )
    )

    init {
        ScreenFrameBus.onFrameCaptured = { bytes ->
            liveVoiceController.sendImageFrame(bytes)
        }
        LiveVoiceServiceBus.onStopLiveRequested = {
            viewModelScope.launch(Dispatchers.Main) {
                liveVoiceController.stopSession(notifyEnded = true)
            }
        }
        registerNetworkMonitor()
        appendDiagnostic("App v${BuildConfig.VERSION_NAME} (${EthernetAwareHttpFactory.describeActiveNetwork(application)})")
        checkForUpdates(autoDownloadIfAvailable = false)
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
        runtimeState.update { state ->
            val updated = (state.diagnosticLogs + entry).takeLast(14)
            state.copy(
                diagnosticLogs = updated,
                liveStatusDetail = message,
                isOnline = EthernetAwareHttpFactory.isInternetAvailable(app),
                networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(app)
            )
        }
    }

    private val voiceController = VoiceController(
        context = application,
        speakerVerifier = speakerVerifier,
        onPartialResult = { partial ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { it.copy(partialTranscript = partial) }
            }
        },
        onFinalResult = { transcript ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update {
                    it.copy(
                        partialTranscript = "",
                        audioAmplitude = 0f,
                        voiceState = VoiceSessionState.IDLE
                    )
                }
                sendMessage(transcript, fromVoice = true)
            }
        },
        onVerificationRejected = {
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update {
                    it.copy(
                        partialTranscript = "",
                        audioAmplitude = 0f,
                        voiceState = VoiceSessionState.IDLE
                    )
                }
            }
        },
        onRmsChanged = { amp ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { it.copy(audioAmplitude = amp) }
            }
        },
        onRecognitionError = { message ->
            viewModelScope.launch(Dispatchers.Main) {
                appendDiagnostic("Speech error: $message")
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        partialTranscript = "",
                        audioAmplitude = 0f,
                        errorMessage = message
                    )
                }
            }
        },
        onSpeakingStateChanged = { speaking ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { state ->
                    val nextVoiceState = when {
                        speaking -> VoiceSessionState.SPEAKING
                        state.voiceState == VoiceSessionState.SPEAKING -> VoiceSessionState.IDLE
                        else -> state.voiceState
                    }
                    state.copy(voiceState = nextVoiceState)
                }
            }
        }
    )

    private val liveVoiceController = LiveVoiceController(
        context = application,
        speakerVerifier = speakerVerifier,
        onSetupReady = {
            viewModelScope.launch(Dispatchers.Main) {
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = true)
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LIVE_ACTIVE,
                        partialTranscript = "",
                        statusBanner = AppStrings.forLanguage(uiState.value.language).liveSessionActive,
                        errorMessage = null
                    )
                }
            }
        },
        onUserTranscriptPartial = { partial ->
            viewModelScope.launch(Dispatchers.Main) {
                runtimeState.update { it.copy(partialTranscript = partial) }
            }
        },
        onUserTranscript = { transcript ->
            viewModelScope.launch(Dispatchers.Main) {
                val state = uiState.value
                runtimeState.update { it.copy(partialTranscript = "") }
                if (ChatCacheCommands.isClearCacheCommand(transcript)) {
                    clearChatCache(speakConfirmation = true, fromLiveVoice = true)
                    return@launch
                }
                val extracted = repository.extractMemoryNoteIfPresent(transcript)
                if (extracted != null) {
                    repository.addNote(extracted, source = "voice_live")
                    runtimeState.update {
                        it.copy(statusBanner = "${AppStrings.forLanguage(state.language).memorySavedToast}: $extracted")
                    }
                }
                repository.addMessage(
                    role = "user",
                    content = transcript,
                    providerId = AiProvider.GEMINI.id,
                    modelName = state.activeModel,
                    languageCode = state.language.code
                )
            }
        },
        onAssistantTurnComplete = { reply ->
            viewModelScope.launch(Dispatchers.Main) {
                val state = uiState.value
                repository.addMessage(
                    role = "assistant",
                    content = reply,
                    providerId = AiProvider.GEMINI.id,
                    modelName = state.activeModel,
                    languageCode = state.language.code
                )
            }
        },
        onAmplitudeChanged = { amp ->
            runtimeState.update { it.copy(audioAmplitude = amp) }
        },
        onSessionEnded = {
            viewModelScope.launch(Dispatchers.Main) {
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
                ScreenFrameBus.stopSharing(getApplication())
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.IDLE,
                        partialTranscript = "",
                        audioAmplitude = 0f,
                        isCameraLiveActive = false
                    )
                }
            }
        },
        onFallbackToOffline = { reason ->
            viewModelScope.launch(Dispatchers.Main) {
                val lang = uiState.value.language
                LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = false)
                ScreenFrameBus.stopSharing(getApplication())
                appendDiagnostic("Fallback to VoiceController: $reason")
                runtimeState.update {
                    it.copy(
                        voiceState = VoiceSessionState.LISTENING,
                        partialTranscript = "",
                        statusBanner = reason,
                        audioAmplitude = 0f,
                        isCameraLiveActive = false
                    )
                }
                voiceController.startListening(lang)
            }
        },
        onDiagnosticEvent = { event ->
            viewModelScope.launch(Dispatchers.Main) {
                appendDiagnostic(event)
            }
        }
    )

    private fun loadInitialKeyMetadata(): RuntimeState {
        val app = getApplication<Application>()
        return RuntimeState(
            hasKeyByProvider = AiProvider.entries.associateWith { keyVault.hasApiKey(it) },
            maskedKeysByProvider = AiProvider.entries.associateWith { keyVault.getSavedKeyMask(it) },
            hasKeyBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { keyVault.hasApiKeyForSlot(it) },
            maskedKeysBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { keyVault.getSavedKeyMaskForSlot(it) },
            githubTokenMask = keyVault.getGithubTokenMask(),
            networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(app),
            isOnline = EthernetAwareHttpFactory.isInternetAvailable(app)
        )
    }

    private fun refreshKeyMetadata() {
        runtimeState.update {
            it.copy(
                hasKeyByProvider = AiProvider.entries.associateWith { p -> keyVault.hasApiKey(p) },
                maskedKeysByProvider = AiProvider.entries.associateWith { p -> keyVault.getSavedKeyMask(p) },
                hasKeyBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { s -> keyVault.hasApiKeyForSlot(s) },
                maskedKeysBySlot = TopModelsCatalog.allPlatformSlotIds.associateWith { s -> keyVault.getSavedKeyMaskForSlot(s) },
                githubTokenMask = keyVault.getGithubTokenMask()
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

    fun onMicTapped(hasAudioPermission: Boolean, onRequestPermission: () -> Unit) {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)

        when (state.voiceState) {
            VoiceSessionState.LISTENING -> {
                voiceController.stopListening()
                runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE, audioAmplitude = 0f) }
                return
            }
            VoiceSessionState.LIVE_CONNECTING,
            VoiceSessionState.LIVE_ACTIVE -> {
                liveVoiceController.stopSession(notifyEnded = true)
                runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE, audioAmplitude = 0f) }
                return
            }
            VoiceSessionState.SPEAKING -> {
                voiceController.stopSpeaking()
                runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE) }
                return
            }
            VoiceSessionState.THINKING -> return
            VoiceSessionState.IDLE -> Unit
        }

        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        refreshConnectivitySnapshot()

        // Allow offline VoiceController fallback when offline; check active key when online
        if (online && !state.hasActiveKey) {
            runtimeState.update { it.copy(errorMessage = strings.noKeySubtitle) }
            return
        }

        if (!hasAudioPermission) {
            onRequestPermission()
            return
        }

        startVoiceCapture()
    }

    fun onPermissionGrantedStartVoice() {
        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        if (!online || uiState.value.hasActiveKey) {
            startVoiceCapture()
        }
    }

    fun onPermissionDenied() {
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(errorMessage = strings.micPermissionNeeded) }
    }

    private fun startVoiceCapture() {
        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val online = EthernetAwareHttpFactory.isInternetAvailable(getApplication())
        refreshConnectivitySnapshot()
        val geminiKey = keyVault.getApiKey(AiProvider.GEMINI)
        val useLiveVoice = LiveVoiceController.shouldUseLiveVoice(
            liveSwitchEnabled = state.useGeminiLive,
            isInternetAvailable = online,
            hasGeminiKey = geminiKey.isNotBlank()
        ) && state.activeProvider == AiProvider.GEMINI

        voiceController.stopSpeaking()

        if (useLiveVoice) {
            LiveVoiceServiceBus.startIfPermitted(getApplication())
            LiveVoiceServiceBus.updateLiveState(getApplication(), isLiveActive = true)
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.LIVE_CONNECTING,
                    errorMessage = null,
                    statusBanner = strings.connectingLive
                )
            }
            val sysPrompt = repository.buildSystemPrompt(
                language = state.language,
                notes = state.memoryNotes,
                recentCrossProviderContext = state.chatMessages.takeLast(12)
            )
            liveVoiceController.startSession(
                apiKey = geminiKey,
                preferredModel = state.activeModel,
                systemInstruction = sysPrompt,
                voiceName = state.selectedVoice.apiVoiceName
            )
        } else {
            val offlineBanner = if (state.useGeminiLive && !online) {
                appendDiagnostic("Offline detected -> VoiceController fallback")
                strings.offlineFallbackActive
            } else {
                null
            }
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.LISTENING,
                    partialTranscript = "",
                    statusBanner = offlineBanner ?: it.statusBanner,
                    errorMessage = null
                )
            }
            voiceController.startListening(state.language)
        }
    }

    fun stopSpeaking() {
        voiceController.stopSpeaking()
        runtimeState.update {
            if (it.voiceState == VoiceSessionState.SPEAKING) {
                it.copy(voiceState = VoiceSessionState.IDLE)
            } else {
                it
            }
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
            recentCrossProviderContext = state.chatMessages.takeLast(12)
        )
        liveVoiceController.startSession(
            apiKey = geminiKey,
            preferredModel = state.modelsByProvider[AiProvider.GEMINI] ?: AiProvider.GEMINI.defaultModel,
            systemInstruction = sysPrompt,
            voiceName = state.selectedVoice.apiVoiceName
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

    fun sendMessage(
        rawText: String,
        fromVoice: Boolean = false,
        imageBase64: String? = null
    ) {
        val text = rawText.trim()
        if (text.isEmpty() && imageBase64.isNullOrBlank()) return
        if (text.isNotEmpty() && imageBase64.isNullOrBlank() && ChatCacheCommands.isClearCacheCommand(text)) {
            clearChatCache(speakConfirmation = true, fromLiveVoice = false)
            return
        }
        val promptText = text.ifEmpty { "Read any text in this image and explain what is shown." }

        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val provider = state.activeProvider
        val model = state.activeModel
        val apiKey = resolveApiKeyForState(state)

        if (apiKey.isBlank()) {
            runtimeState.update { it.copy(errorMessage = strings.noKeySubtitle) }
            return
        }

        viewModelScope.launch {
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.THINKING,
                    streamingReply = "",
                    errorMessage = null
                )
            }

            // 1. Check if user asked Jarvis to remember a note
            val extractedNote = repository.extractMemoryNoteIfPresent(promptText)
            if (extractedNote != null) {
                repository.addNote(
                    content = extractedNote,
                    source = if (fromVoice) "voice" else "chat"
                )
                runtimeState.update {
                    it.copy(statusBanner = "${strings.memorySavedToast}: $extractedNote")
                }
            }

            // 2. Snapshot all saved notes + recent cross-provider chat history BEFORE adding current turn
            val allNotes = repository.getAllNotesSnapshot()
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

            // 4. Build system prompt containing ALL saved memory notes
            val systemPrompt = repository.buildSystemPrompt(
                language = state.language,
                notes = allNotes
            )

            val spokeStreamingSentence = java.util.concurrent.atomic.AtomicBoolean(false)

            // 5. Stream response in real time and speak each sentence immediately
            val result = aiClient.sendMessage(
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
                        viewModelScope.launch(Dispatchers.Main) {
                            runtimeState.update { it.copy(voiceState = VoiceSessionState.SPEAKING) }
                            voiceController.speak(
                                text = sentence,
                                language = state.language,
                                voice = state.selectedVoice,
                                flushExisting = isFirst
                            )
                        }
                    }
                }
            )

            result.fold(
                onSuccess = { reply ->
                    runtimeState.update { it.copy(streamingReply = "") }
                    repository.addMessage(
                        role = "assistant",
                        content = reply,
                        providerId = provider.id,
                        modelName = model,
                        languageCode = state.language.code
                    )
                    if (state.autoSpeakReplies) {
                        if (!spokeStreamingSentence.get()) {
                            runtimeState.update { it.copy(voiceState = VoiceSessionState.SPEAKING) }
                            voiceController.speak(reply, state.language, state.selectedVoice)
                        }
                    } else {
                        runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE) }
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
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(statusBanner = strings.keySavedToast, errorMessage = null) }
    }

    fun removeApiKeyForSlot(slotId: String) {
        keyVault.removeApiKeyForSlot(slotId)
        refreshKeyMetadata()
        val strings = AppStrings.forLanguage(uiState.value.language)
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
        val wasLive = uiState.value.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            uiState.value.voiceState == VoiceSessionState.LIVE_CONNECTING
        if (wasLive) {
            liveVoiceController.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setSelectedVoice(voice)
        }
        appendDiagnostic("Voice set to ${voice.apiVoiceName}")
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
            repository.addNote(content, source = "bookmark")
            val strings = AppStrings.forLanguage(uiState.value.language)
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
            repository.addNote(message.content, source = "pinned")
            val strings = AppStrings.forLanguage(uiState.value.language)
            runtimeState.update { it.copy(statusBanner = strings.memorySavedToast) }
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

    fun setOnlyMyVoiceEnabled(enabled: Boolean, onRequireEnrollment: () -> Unit) {
        speakerVerifier.refreshModelAndVoiceprintState()
        val snap = speakerVerifier.state.value
        val strings = AppStrings.forLanguage(uiState.value.language)
        if (enabled && !snap.hasVoiceprint) {
            runtimeState.update {
                it.copy(
                    statusBanner = strings.enrollFirstPrompt,
                    toastMessage = strings.enrollFirstPrompt
                )
            }
            onRequireEnrollment()
            return
        }
        viewModelScope.launch {
            prefsRepo.setSpeakerVerificationEnabled(enabled)
        }
    }

    fun setSpeakerSimilarityThreshold(threshold: Float) {
        viewModelScope.launch {
            prefsRepo.setSpeakerSimilarityThreshold(threshold)
        }
    }

    suspend fun computeEnrollmentEmbedding(samples: FloatArray): Result<FloatArray> {
        return withContext(Dispatchers.Default) {
            speakerVerifier.computePhraseEmbedding(samples)
        }
    }

    fun saveEnrolledEmbeddings(embeddings: List<FloatArray>) {
        val strings = AppStrings.forLanguage(uiState.value.language)
        speakerVerifier.saveEnrolledEmbeddings(embeddings).fold(
            onSuccess = {
                runtimeState.update {
                    it.copy(
                        statusBanner = strings.enrollmentSavedBanner,
                        toastMessage = strings.enrollmentSavedBanner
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
    }

    fun downloadSpeakerModel() {
        viewModelScope.launch {
            val strings = AppStrings.forLanguage(uiState.value.language)
            speakerVerifier.downloadDefaultModel().fold(
                onSuccess = {
                    runtimeState.update {
                        it.copy(
                            statusBanner = strings.modelSavedToast,
                            toastMessage = strings.modelSavedToast,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    runtimeState.update {
                        it.copy(
                            errorMessage = err.message ?: "Failed to download voice model."
                        )
                    }
                }
            )
        }
    }

    fun importSpeakerModel(uri: Uri) {
        viewModelScope.launch {
            val strings = AppStrings.forLanguage(uiState.value.language)
            speakerVerifier.importModelFromUri(uri).fold(
                onSuccess = {
                    runtimeState.update {
                        it.copy(
                            statusBanner = strings.modelSavedToast,
                            toastMessage = strings.modelSavedToast,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    runtimeState.update {
                        it.copy(
                            errorMessage = err.message ?: "Failed to import ONNX file."
                        )
                    }
                }
            )
        }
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
        LiveVoiceServiceBus.onStopLiveRequested = null
        ScreenFrameBus.onFrameCaptured = null
        ScreenFrameBus.stopSharing(getApplication())
        liveVoiceController.release()
        LiveVoiceServiceBus.stop(getApplication())
        voiceController.release()
        speakerVerifier.release()
    }
}
