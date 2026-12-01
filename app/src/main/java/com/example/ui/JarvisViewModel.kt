package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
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
import com.example.data.network.GeminiLiveClient
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.JarvisVoice
import com.example.model.VoiceSessionState
import com.example.vision.ScreenFrameBus
import com.example.voice.VoiceController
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
    val memoryNotes: List<MemoryNoteEntity> = emptyList(),
    val chatMessages: List<ChatMessageEntity> = emptyList(),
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
    val isCameraLiveActive: Boolean = false,
    val useFrontCamera: Boolean = false,
    val isScreenSharing: Boolean = false
) {
    val activeModel: String
        get() = modelsByProvider[activeProvider] ?: activeProvider.defaultModel

    val hasActiveKey: Boolean
        get() = hasKeyByProvider[activeProvider] == true
}

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val database = JarvisDatabase.getInstance(application)
    private val repository = JarvisRepository(database.jarvisDao())
    private val prefsRepo = PreferencesRepository(application)
    private val keyVault = SecureKeyVault(application)
    private val aiClient = AiProviderClient(application)
    private val updateChecker = AppUpdateChecker(application)

    private data class RuntimeState(
        val hasKeyByProvider: Map<AiProvider, Boolean> = emptyMap(),
        val maskedKeysByProvider: Map<AiProvider, String> = emptyMap(),
        val githubTokenMask: String = "",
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
        val isCameraLiveActive: Boolean = false,
        val useFrontCamera: Boolean = false
    )

    private val runtimeState = MutableStateFlow(loadInitialKeyMetadata())

    val uiState: StateFlow<JarvisUiState> = combine(
        prefsRepo.preferencesFlow,
        repository.allNotesFlow,
        repository.allMessagesFlow,
        runtimeState,
        ScreenFrameBus.isSharing
    ) { prefs, notes, messages, runtime, screenSharing ->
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
            memoryNotes = notes,
            chatMessages = messages,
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
            isCameraLiveActive = runtime.isCameraLiveActive,
            useFrontCamera = runtime.useFrontCamera,
            isScreenSharing = screenSharing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = JarvisUiState(
            hasKeyByProvider = runtimeState.value.hasKeyByProvider,
            maskedKeysByProvider = runtimeState.value.maskedKeysByProvider,
            githubTokenMask = runtimeState.value.githubTokenMask,
            networkLabel = runtimeState.value.networkLabel
        )
    )

    init {
        ScreenFrameBus.onFrameCaptured = { bytes ->
            geminiLiveClient.sendImageFrame(bytes)
        }
        appendDiagnostic("App v${BuildConfig.VERSION_NAME} (${EthernetAwareHttpFactory.describeActiveNetwork(application)})")
        checkForUpdates(autoDownloadIfAvailable = false)
    }

    private fun appendDiagnostic(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$time] $message"
        runtimeState.update { state ->
            val updated = (state.diagnosticLogs + entry).takeLast(14)
            state.copy(
                diagnosticLogs = updated,
                liveStatusDetail = message,
                networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(getApplication())
            )
        }
    }

    private val voiceController = VoiceController(
        context = application,
        onPartialResult = { partial ->
            runtimeState.update { it.copy(partialTranscript = partial) }
        },
        onFinalResult = { transcript ->
            runtimeState.update {
                it.copy(
                    partialTranscript = "",
                    audioAmplitude = 0f,
                    voiceState = VoiceSessionState.IDLE
                )
            }
            sendMessage(transcript, fromVoice = true)
        },
        onRmsChanged = { amp ->
            runtimeState.update { it.copy(audioAmplitude = amp) }
        },
        onRecognitionError = { message ->
            appendDiagnostic("Speech error: $message")
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.IDLE,
                    partialTranscript = "",
                    audioAmplitude = 0f,
                    errorMessage = message
                )
            }
        },
        onSpeakingStateChanged = { speaking ->
            runtimeState.update { state ->
                val nextVoiceState = when {
                    speaking -> VoiceSessionState.SPEAKING
                    state.voiceState == VoiceSessionState.SPEAKING -> VoiceSessionState.IDLE
                    else -> state.voiceState
                }
                state.copy(voiceState = nextVoiceState)
            }
        }
    )

    private val geminiLiveClient = GeminiLiveClient(
        context = application,
        onSetupReady = {
            viewModelScope.launch(Dispatchers.Main) {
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
        onFallbackToRest = { reason ->
            viewModelScope.launch(Dispatchers.Main) {
                val lang = uiState.value.language
                ScreenFrameBus.stopSharing(getApplication())
                appendDiagnostic("Fallback: $reason")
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
        return RuntimeState(
            hasKeyByProvider = AiProvider.entries.associateWith { keyVault.hasApiKey(it) },
            maskedKeysByProvider = AiProvider.entries.associateWith { keyVault.getSavedKeyMask(it) },
            githubTokenMask = keyVault.getGithubTokenMask(),
            networkLabel = EthernetAwareHttpFactory.describeActiveNetwork(getApplication())
        )
    }

    private fun refreshKeyMetadata() {
        runtimeState.update {
            it.copy(
                hasKeyByProvider = AiProvider.entries.associateWith { p -> keyVault.hasApiKey(p) },
                maskedKeysByProvider = AiProvider.entries.associateWith { p -> keyVault.getSavedKeyMask(p) },
                githubTokenMask = keyVault.getGithubTokenMask()
            )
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
                geminiLiveClient.stopSession(notifyEnded = true)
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

        if (!state.hasActiveKey) {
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
        if (uiState.value.hasActiveKey) {
            startVoiceCapture()
        }
    }

    fun onPermissionDenied() {
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(errorMessage = strings.micPermissionNeeded) }
    }

    private fun startVoiceCapture() {
        val state = uiState.value
        val apiKey = keyVault.getApiKey(state.activeProvider)
        if (apiKey.isBlank()) {
            runtimeState.update {
                it.copy(errorMessage = AppStrings.forLanguage(state.language).noKeySubtitle)
            }
            return
        }

        voiceController.stopSpeaking()

        if (state.activeProvider == AiProvider.GEMINI && state.useGeminiLive) {
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.LIVE_CONNECTING,
                    errorMessage = null,
                    statusBanner = AppStrings.forLanguage(state.language).connectingLive
                )
            }
            viewModelScope.launch {
                val notes = repository.getAllNotesSnapshot()
                val recent = repository.getRecentMessages(12)
                val sysPrompt = repository.buildSystemPrompt(
                    language = state.language,
                    notes = notes,
                    recentCrossProviderContext = recent
                )
                geminiLiveClient.startSession(
                    apiKey = apiKey,
                    preferredModel = state.activeModel,
                    systemInstruction = sysPrompt,
                    voiceName = state.selectedVoice.apiVoiceName
                )
            }
        } else {
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.LISTENING,
                    partialTranscript = "",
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
        geminiLiveClient.sendImageFrame(jpegBytes)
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
        viewModelScope.launch {
            if (state.activeProvider != AiProvider.GEMINI) {
                prefsRepo.setActiveProvider(AiProvider.GEMINI)
            }
            if (!state.useGeminiLive) {
                prefsRepo.setUseGeminiLive(true)
            }
            runtimeState.update {
                it.copy(
                    voiceState = VoiceSessionState.LIVE_CONNECTING,
                    errorMessage = null,
                    statusBanner = AppStrings.forLanguage(state.language).connectingLive
                )
            }
            val notes = repository.getAllNotesSnapshot()
            val recent = repository.getRecentMessages(12)
            val sysPrompt = repository.buildSystemPrompt(
                language = state.language,
                notes = notes,
                recentCrossProviderContext = recent
            )
            geminiLiveClient.startSession(
                apiKey = geminiKey,
                preferredModel = state.modelsByProvider[AiProvider.GEMINI] ?: AiProvider.GEMINI.defaultModel,
                systemInstruction = sysPrompt,
                voiceName = state.selectedVoice.apiVoiceName
            )
        }
    }

    fun sendMessage(
        rawText: String,
        fromVoice: Boolean = false,
        imageBase64: String? = null
    ) {
        val text = rawText.trim()
        if (text.isEmpty() && imageBase64.isNullOrBlank()) return
        val promptText = text.ifEmpty { "Read any text in this image and explain what is shown." }

        val state = uiState.value
        val strings = AppStrings.forLanguage(state.language)
        val provider = state.activeProvider
        val model = state.activeModel
        val apiKey = keyVault.getApiKey(provider)

        if (apiKey.isBlank()) {
            runtimeState.update { it.copy(errorMessage = strings.noKeySubtitle) }
            return
        }

        viewModelScope.launch {
            runtimeState.update {
                it.copy(voiceState = VoiceSessionState.THINKING, errorMessage = null)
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

            // 5. Call active AI provider
            val result = aiClient.sendMessage(
                provider = provider,
                apiKey = apiKey,
                model = model,
                customBaseUrl = state.customBaseUrl,
                systemPrompt = systemPrompt,
                recentHistory = recentHistory,
                userMessage = promptText,
                imageBase64 = imageBase64
            )

            result.fold(
                onSuccess = { reply ->
                    repository.addMessage(
                        role = "assistant",
                        content = reply,
                        providerId = provider.id,
                        modelName = model,
                        languageCode = state.language.code
                    )
                    if (state.autoSpeakReplies) {
                        runtimeState.update { it.copy(voiceState = VoiceSessionState.SPEAKING) }
                        voiceController.speak(reply, state.language, state.selectedVoice)
                    } else {
                        runtimeState.update { it.copy(voiceState = VoiceSessionState.IDLE) }
                    }
                },
                onFailure = { error ->
                    runtimeState.update {
                        it.copy(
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
            geminiLiveClient.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setActiveProvider(provider)
        }
    }

    fun saveApiKey(provider: AiProvider, rawKey: String) {
        keyVault.saveApiKey(provider, rawKey)
        refreshKeyMetadata()
        val strings = AppStrings.forLanguage(uiState.value.language)
        runtimeState.update { it.copy(statusBanner = strings.keySavedToast, errorMessage = null) }
    }

    fun removeApiKey(provider: AiProvider) {
        keyVault.removeApiKey(provider)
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
        viewModelScope.launch {
            prefsRepo.setUseGeminiLive(enabled)
        }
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
        if (uiState.value.voiceState == VoiceSessionState.LIVE_ACTIVE ||
            uiState.value.voiceState == VoiceSessionState.LIVE_CONNECTING
        ) {
            geminiLiveClient.stopSession(notifyEnded = true)
        }
        viewModelScope.launch {
            prefsRepo.setSelectedVoice(voice)
        }
        appendDiagnostic("Voice set to ${voice.apiVoiceName}")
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
        viewModelScope.launch {
            repository.clearChatHistory()
        }
    }

    fun dismissBanner() {
        runtimeState.update { it.copy(statusBanner = null) }
    }

    fun dismissError() {
        runtimeState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        ScreenFrameBus.onFrameCaptured = null
        ScreenFrameBus.stopSharing(getApplication())
        geminiLiveClient.stopSession(notifyEnded = false)
        voiceController.release()
    }
}
