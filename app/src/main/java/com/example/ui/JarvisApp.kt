package com.example.ui

import android.app.Activity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.local.PersonalMemoryListType
import com.example.diagnostics.ActiveFeatureTracker
import com.example.diagnostics.DiagnosticsStore
import com.example.diagnostics.JarvisTerminalLog
import com.example.i18n.AppStrings
import com.example.model.VoiceSessionState
import com.example.music.MiniAudioWebViewOverlay
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.PersonalMemoryListScreen
import com.example.ui.screens.PhoneControlScreen
import com.example.ui.screens.ResourceManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TalkScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.screens.TermsScreen
import com.example.ui.screens.VoiceEnrollmentScreen
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisMotion
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.JarvisTheme
import com.example.ui.components.ActiveIndicatorDotOverlay
import com.example.model.AppLanguage
import com.example.model.AssistantPersona
import com.example.voice.TtsErrorReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object JarvisRoutes {
    const val TALK = "talk"
    const val MEMORY = "memory"
    const val GUIDE = "guide"
    const val SETTINGS = "settings"
    const val VOICE_ENROLLMENT = "voice_enrollment"
    const val RESOURCE_MANAGER = "resource_manager"
    const val PHONE_CONTROL = "phone_control"
    const val DIAGNOSTICS = "diagnostics"
    const val TERMINAL = "terminal"
    const val TERMS = "terms"
    const val OFFLINE_SETUP = "offline_setup"
    const val PERSONAL_LIST = "personal_list/{listType}"
    fun personalListRoute(listType: PersonalMemoryListType): String =
        "personal_list/${listType.storageKey}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisApp(
    viewModel: JarvisViewModel = viewModel()
) {
    val context = LocalContext.current
    remember(context) {
        AppStrings.init(context)
        true
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val apkUpdateState by viewModel.apkUpdateState.collectAsStateWithLifecycle()
    val homeUpdatePanelOpen by viewModel.homeUpdatePanelOpen.collectAsStateWithLifecycle()
    val customModelDownloadState by viewModel.customModelDownloadState.collectAsStateWithLifecycle()
    val savedCustomModels by viewModel.savedCustomModels.collectAsStateWithLifecycle()
    val offlinePacks by viewModel.offlinePacks.collectAsStateWithLifecycle()
    val wikiBuildState by viewModel.wikiBuildState.collectAsStateWithLifecycle()
    val installedSkillsGlobal by viewModel.installedSkills.collectAsStateWithLifecycle()
    val activeSkillNames = remember(installedSkillsGlobal) {
        installedSkillsGlobal.filter { it.enabled && it.verified }.map { it.name }
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: JarvisRoutes.TALK
    val snackbarHostState = remember { SnackbarHostState() }
    var scrollToSpeakerTrigger by remember { mutableIntStateOf(0) }
    var openUpdatesTrigger by remember { mutableIntStateOf(0) }
    var openTextInputTrigger by remember { mutableIntStateOf(0) }
    var crashAnrEventCount by remember { mutableIntStateOf(0) }

    val hasUpdateAvailable = uiState.updateCheckResult is com.example.data.network.UpdateCheckResult.UpdateAvailable ||
        apkUpdateState is com.example.data.network.ApkUpdateUiState.ReadyToInstall ||
        apkUpdateState is com.example.data.network.ApkUpdateUiState.NeedsInstallPermission ||
        apkUpdateState is com.example.data.network.ApkUpdateUiState.Downloading

    val hasLastCrashNotice by JarvisTerminalLog.lastCrashNoticePending.collectAsStateWithLifecycle()

    LaunchedEffect(currentRoute, uiState.activePersona, uiState.voiceState) {
        val feature = when {
            currentRoute == JarvisRoutes.TERMINAL -> "Terminal"
            currentRoute == JarvisRoutes.OFFLINE_SETUP -> "OfflineSetup"
            currentRoute == JarvisRoutes.DIAGNOSTICS -> "Diagnostics"
            currentRoute == JarvisRoutes.SETTINGS -> "Settings"
            currentRoute == JarvisRoutes.MEMORY -> "Memory"
            currentRoute == JarvisRoutes.GUIDE -> "Guide"
            currentRoute == JarvisRoutes.VOICE_ENROLLMENT -> "VoiceEnrollment"
            currentRoute == JarvisRoutes.RESOURCE_MANAGER -> "ResourceManager"
            currentRoute == JarvisRoutes.PHONE_CONTROL -> "PhoneControl"
            currentRoute.startsWith("personal_list") -> "PersonalList"
            else -> "Talk:${uiState.activePersona.id}:${uiState.voiceState.name}"
        }
        ActiveFeatureTracker.set(feature)
    }

    LaunchedEffect(currentRoute, context) {
        if (currentRoute == JarvisRoutes.SETTINGS || currentRoute == JarvisRoutes.DIAGNOSTICS) {
            val count = withContext(Dispatchers.IO) {
                DiagnosticsStore(context.applicationContext).loadEvents().size
            }
            crashAnrEventCount = count
        }
        viewModel.refreshCapabilities()
    }

    val appLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCapabilities()
                viewModel.refreshBatteryOptimizationStatus()
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep screen awake only while actively listening, thinking, or talking; release immediately when stopped.
    val isLiveSessionActive = uiState.voiceState != VoiceSessionState.IDLE || uiState.isLiveSpeaking
    val liveStatusKind = com.example.voice.LiveTranscriptReducer.resolveStatus(
        voiceState = uiState.voiceState,
        isLiveSpeaking = uiState.isLiveSpeaking,
        isSilenced = uiState.isSilenced
    )
    var wasLiveOnSecondaryScreen by remember { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(liveStatusKind) {
        JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.LLM,
            stage = com.example.voice.LiveTranscriptReducer.STAGE_LIVE_STATUS,
            component = "JarvisApp",
            message = "status=${liveStatusKind.label} persona=${uiState.activePersona.id} screen=$currentRoute"
        )
    }

    LaunchedEffect(currentRoute, isLiveSessionActive) {
        val isSecondaryScreen = currentRoute != JarvisRoutes.TALK
        if (isSecondaryScreen && isLiveSessionActive) {
            wasLiveOnSecondaryScreen = true
            JarvisTerminalLog.recordOk(
                category = com.example.diagnostics.TerminalCategory.LLM,
                stage = com.example.voice.LiveTranscriptReducer.STAGE_LIVE_KEEP_ALIVE,
                component = "JarvisApp",
                message = "screen=$currentRoute persona=${uiState.activePersona.id} voiceState=${uiState.voiceState.name} micOwner=${com.example.voice.MicOwnershipManager.activeOwner() ?: "none"}"
            )
        } else if (isSecondaryScreen && !isLiveSessionActive && wasLiveOnSecondaryScreen) {
            wasLiveOnSecondaryScreen = false
            if (!viewModel.wasLastLiveStopUserInitiated()) {
                JarvisTerminalLog.recordFailure(
                    category = com.example.diagnostics.TerminalCategory.LLM,
                    stage = com.example.voice.LiveTranscriptReducer.STAGE_LIVE_KEEP_ALIVE,
                    component = "JarvisApp",
                    message = "Live session stopped unexpectedly while on screen=$currentRoute persona=${uiState.activePersona.id} micOwner=${com.example.voice.MicOwnershipManager.activeOwner() ?: "none"}"
                )
            }
        } else if (!isSecondaryScreen) {
            wasLiveOnSecondaryScreen = false
        }
    }

    DisposableEffect(context, isLiveSessionActive) {
        val window = (context as? Activity)?.window
        if (isLiveSessionActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        val banner = uiState.statusBanner
        if (banner != null) {
            snackbarHostState.showSnackbar(banner)
            viewModel.dismissBanner()
        }
    }

    LaunchedEffect(uiState.toastMessage) {
        val toastMsg = uiState.toastMessage
        if (!toastMsg.isNullOrBlank()) {
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun goToAppHome(fromScreen: String) {
        JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.UI,
            stage = "BACK_TO_APP_HOME",
            component = "JarvisApp",
            message = "BACK_TO_APP_HOME from=$fromScreen live=$isLiveSessionActive"
        )
        val popped = navController.popBackStack(JarvisRoutes.TALK, inclusive = false)
        if (!popped) {
            navController.navigate(JarvisRoutes.TALK) {
                launchSingleTop = true
            }
        }
    }

    androidx.activity.compose.BackHandler(enabled = currentRoute != JarvisRoutes.TALK) {
        goToAppHome(currentRoute)
    }

    uiState.ttsError?.let { ttsErr ->
        val msgRes = when (ttsErr.reason) {
            TtsErrorReason.MISSING_ENGINE -> R.string.str_tts_error_missing_engine
            TtsErrorReason.MISSING_LANGUAGE -> R.string.str_tts_error_missing_language
            TtsErrorReason.SYNTHESIS_ERROR -> R.string.str_tts_error_generic
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissTtsError,
            containerColor = SurfaceElevated,
            title = {
                Text(
                    text = AppStrings.get(uiState.language, R.string.str_tts_error_banner_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = AppStrings.get(uiState.language, msgRes, ttsErr.errorCode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = viewModel::retryTtsAfterError,
                        modifier = Modifier.testTag("tts_retry_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, R.string.str_tts_retry_button),
                            color = AmberWarn
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.dismissTtsError()
                            viewModel.openAndroidTtsSettings()
                        },
                        modifier = Modifier.testTag("tts_open_settings_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, R.string.str_tts_open_settings_button),
                            color = CyanPulse
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.switchMayaToElevenLabsFromTtsError()
                            navigateTo(JarvisRoutes.SETTINGS)
                        },
                        modifier = Modifier.testTag("tts_use_elevenlabs_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, R.string.str_tts_use_elevenlabs_button),
                            color = EmeraldOk
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissTtsError,
                    modifier = Modifier.testTag("tts_dismiss_error_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, R.string.str_tts_dismiss_button),
                        color = TextSecondary
                    )
                }
            }
        )
    }

    // Old bottom navigation tabs and side rail are removed in v2.37 (PART 6).
    // Navigation flows from Home -> top-right Settings gear OR bottom Memory Hub button.
    JarvisTheme(isBengali = uiState.language == AppLanguage.BENGALI) {
    Scaffold(
        containerColor = BgObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            if (!isLiveSessionActive) {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = SurfaceCard,
                        contentColor = CyanPulse
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BgObsidian)
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            NavHost(
                navController = navController,
                startDestination = JarvisRoutes.TALK,
                enterTransition = {
                    val dest = targetState.destination.route
                    val origin = when (dest) {
                        JarvisRoutes.SETTINGS, JarvisRoutes.TERMINAL -> TransformOrigin(0.90f, 0.08f)
                        JarvisRoutes.MEMORY -> TransformOrigin(0.50f, 0.92f)
                        else -> null
                    }
                    if (origin != null) {
                        scaleIn(
                            initialScale = 0.88f,
                            transformOrigin = origin,
                            animationSpec = JarvisMotion.ScreenTransitionSpring
                        ) + fadeIn(tween(180))
                    } else {
                        slideInHorizontally(JarvisMotion.PanelSpringOffset) { it / 4 } + fadeIn(tween(160))
                    }
                },
                exitTransition = {
                    scaleOut(
                        targetScale = 0.96f,
                        animationSpec = JarvisMotion.ScreenTransitionSpring
                    ) + fadeOut(tween(130))
                },
                popEnterTransition = {
                    scaleIn(
                        initialScale = 0.96f,
                        animationSpec = JarvisMotion.ScreenTransitionSpring
                    ) + fadeIn(tween(170))
                },
                popExitTransition = {
                    val src = initialState.destination.route
                    val origin = when (src) {
                        JarvisRoutes.SETTINGS, JarvisRoutes.TERMINAL -> TransformOrigin(0.90f, 0.08f)
                        JarvisRoutes.MEMORY -> TransformOrigin(0.50f, 0.92f)
                        else -> null
                    }
                    if (origin != null) {
                        scaleOut(
                            targetScale = 0.88f,
                            transformOrigin = origin,
                            animationSpec = JarvisMotion.ScreenTransitionSpring
                        ) + fadeOut(tween(150))
                    } else {
                        slideOutHorizontally(JarvisMotion.PanelSpringOffset) { it / 4 } + fadeOut(tween(140))
                    }
                }
            ) {
                composable(JarvisRoutes.TALK) {
                    TalkScreen(
                        uiState = uiState,
                        onMicTapped = { hasPerm, requestPerm ->
                            viewModel.onMicTapped(hasPerm, requestPerm)
                        },
                        onPermissionGranted = viewModel::onPermissionGrantedStartVoice,
                        onPermissionDenied = viewModel::onPermissionDenied,
                        onSendText = { txt, imgB64 ->
                            viewModel.sendMessage(txt, fromVoice = false, imageBase64 = imgB64)
                        },
                        onSelectProvider = viewModel::selectProvider,
                        onSelectPersona = viewModel::setActivePersona,
                        onToggleCamera = viewModel::setCameraLiveActive,
                        onFlipCamera = viewModel::toggleFrontCamera,
                        onSendLiveVisionFrame = viewModel::sendLiveVisionFrame,
                        onOpenSettings = { navigateTo(JarvisRoutes.SETTINGS) },
                        onOpenTerminal = { navController.navigate(JarvisRoutes.TERMINAL) },
                        hasLastCrashNotice = hasLastCrashNotice,
                        onDismissCrashNotice = JarvisTerminalLog::dismissLastCrashNotice,
                        onToggleOfflineMode = { enabled ->
                            viewModel.setOfflineModeEnabled(enabled)
                            if (enabled) {
                                viewModel.recordOfflineSetupOpened()
                                navController.navigate(JarvisRoutes.OFFLINE_SETUP)
                            }
                        },
                        onOpenMemory = { navigateTo(JarvisRoutes.MEMORY) },
                        onOpenEnrollment = {
                            viewModel.pauseVoiceForEnrollment()
                            viewModel.refreshVoiceprintStatus()
                            navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                        },
                        onToggleSpeakingAlone = viewModel::setSpeakingAloneEnabled,
                        onBubbleSizeChanged = viewModel::setMayaBubbleSizeDp,
                        onResumeEnsureWakeWord = viewModel::ensureWakeWordOnLaunchIfPermitted,
                        onDismissError = viewModel::dismissError,
                        onStopSpeechOnly = viewModel::stopSpeechOnly,
                        onClearLiveTranscript = viewModel::clearLiveTranscript,
                        onSetLiveTranscriptOpen = viewModel::setLiveTranscriptOpen,
                        activeSkillNames = activeSkillNames,
                        apkUpdateState = apkUpdateState,
                        hasUpdateAvailable = hasUpdateAvailable,
                        homeUpdatePanelOpen = homeUpdatePanelOpen,
                        onOpenUpdates = {
                            openUpdatesTrigger += 1
                            navigateTo(JarvisRoutes.SETTINGS)
                        },
                        onUpdateButtonClick = viewModel::onHomeUpdateButtonTapped,
                        onDismissUpdatePanel = { viewModel.setHomeUpdatePanelOpen(false) },
                        onStartUpdateDownload = { url -> viewModel.startInAppUpdate(url, speakStatus = true) },
                        onCheckUpdatesNow = { viewModel.checkForUpdates(autoDownloadIfAvailable = false) },
                        onInstallUpdateClick = viewModel::retryInAppInstall,
                        onOpenInstallPermissionSettings = viewModel::openInstallPermissionSettings,
                        openTextInputTrigger = openTextInputTrigger,
                        onConsumeOpenTextInput = { openTextInputTrigger = 0 },
                        onReopenSetup = viewModel::reopenFirstRunSetup
                    )
                }
                composable(JarvisRoutes.MEMORY) {
                    MemoryScreen(
                        uiState = uiState,
                        onAddNote = viewModel::addMemoryNote,
                        onUpdateNote = viewModel::updateMemoryNote,
                        onDeleteNote = viewModel::deleteMemoryNote,
                        onClearChatHistory = viewModel::clearChatHistory,
                        onOpenPersonalList = { listType ->
                            navController.navigate(JarvisRoutes.personalListRoute(listType))
                        },
                        onDeleteRecurringRequest = viewModel::deleteRecurringRequest,
                        onBack = { goToAppHome(JarvisRoutes.MEMORY) },
                        onOpenGuide = { navController.navigate(JarvisRoutes.GUIDE) },
                        onOpenSettings = { navigateTo(JarvisRoutes.SETTINGS) },
                        onOpenEnrollment = {
                            viewModel.pauseVoiceForEnrollment()
                            viewModel.refreshVoiceprintStatus()
                            navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                        },
                        onOpenResourceManager = { navController.navigate(JarvisRoutes.RESOURCE_MANAGER) },
                        onOpenPhoneControl = {
                            viewModel.refreshAccessibilityLockStatus()
                            navController.navigate(JarvisRoutes.PHONE_CONTROL)
                        },
                        onOpenDiagnostics = { navController.navigate(JarvisRoutes.DIAGNOSTICS) },
                        onToggleCamera = { enable ->
                            viewModel.setCameraLiveActive(enable)
                            if (enable) navigateTo(JarvisRoutes.TALK)
                        },
                        onCameraPermissionDenied = viewModel::onCameraPermissionDenied,
                        onScreenShareStarted = viewModel::onScreenShareStarted,
                        onSendPhotoBase64 = { b64 ->
                            viewModel.sendMessage("", fromVoice = false, imageBase64 = b64)
                            navigateTo(JarvisRoutes.TALK)
                        },
                        onOpenTextInput = {
                            openTextInputTrigger++
                            navigateTo(JarvisRoutes.TALK)
                        },
                        onPlayLocalTrack = { track ->
                            viewModel.playLocalMusicTrack(track, logTap = false)
                        },
                        onStopAllMusic = viewModel::stopAllMusic
                    )
                }
                composable(JarvisRoutes.PERSONAL_LIST) { entry ->
                    val rawType = entry.arguments?.getString("listType")
                    val listType = PersonalMemoryListType.fromKey(rawType)
                    PersonalMemoryListScreen(
                        listType = listType,
                        language = uiState.language,
                        items = uiState.personalMemoryItems,
                        onAddItem = { text, type, pol, link ->
                            viewModel.addPersonalMemoryItem(text, type, pol, link, source = "typed")
                        },
                        onUpdateItem = viewModel::updatePersonalMemoryItem,
                        onDeleteItem = viewModel::deletePersonalMemoryItem,
                        onBack = { goToAppHome(JarvisRoutes.PERSONAL_LIST) }
                    )
                }
                composable(JarvisRoutes.GUIDE) {
                    GuideScreen(
                        uiState = uiState,
                        onOpenSettings = { navigateTo(JarvisRoutes.SETTINGS) },
                        onOpenTalk = { navigateTo(JarvisRoutes.TALK) },
                        onBack = { goToAppHome(JarvisRoutes.GUIDE) }
                    )
                }
                composable(JarvisRoutes.SETTINGS) {
                    val skillCatalogEntries by viewModel.skillCatalogEntries.collectAsStateWithLifecycle()
                    val installedSkills by viewModel.installedSkills.collectAsStateWithLifecycle()
                    val skillDownloadState by viewModel.skillDownloadState.collectAsStateWithLifecycle()
                    val unavailableSkillCatalogIds by viewModel.unavailableSkillCatalogIds.collectAsStateWithLifecycle()
                    val isRefreshingSkillCatalog by viewModel.isRefreshingSkillCatalog.collectAsStateWithLifecycle()
                    SettingsScreen(
                        uiState = uiState,
                        onSelectLanguage = viewModel::setLanguage,
                        onSelectProvider = viewModel::selectProvider,
                        onSelectCatalogModel = viewModel::selectCatalogModel,
                        onSaveApiKey = viewModel::saveApiKey,
                        onSaveApiKeyForSlot = viewModel::saveApiKeyForSlot,
                        onRemoveApiKey = viewModel::removeApiKey,
                        onUpdateModel = viewModel::updateModelForProvider,
                        onUpdateCustomBaseUrl = viewModel::updateCustomBaseUrl,
                        onToggleGeminiLive = viewModel::setUseGeminiLive,
                        onToggleWakeWord = viewModel::setWakeWordEnabled,
                        onToggleAutoSpeak = viewModel::setAutoSpeakReplies,
                        onSelectVoice = viewModel::setSelectedVoice,
                        onPreviewVoice = { viewModel.previewVoice() },
                        onCheckForUpdates = { viewModel.checkForUpdates(autoDownloadIfAvailable = true) },
                        onConsumePendingUpdateDownload = viewModel::consumePendingUpdateDownload,
                        onRunDiagnostics = viewModel::runDiagnostics,
                        onClearChatCache = { viewModel.clearChatCache(speakConfirmation = true) },
                        onToggleOnlyMyVoice = { enabled ->
                            viewModel.setOnlyMyVoiceEnabled(enabled) {
                                viewModel.pauseVoiceForEnrollment()
                                viewModel.refreshVoiceprintStatus()
                                navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                            }
                        },
                        onUpdateSpeakerThreshold = viewModel::setSpeakerSimilarityThreshold,
                        onOpenEnrollment = {
                            viewModel.pauseVoiceForEnrollment()
                            viewModel.refreshVoiceprintStatus()
                            navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                        },
                        onDownloadSpeakerModel = viewModel::downloadSpeakerModel,
                        onSyncResourceCatalog = viewModel::syncResourceCatalog,
                        onDownloadResourcePack = viewModel::downloadResourcePack,
                        onImportResourcePack = viewModel::importResourcePack,
                        onDeleteResourcePack = viewModel::deleteResourcePack,
                        onOpenResourceManager = { navController.navigate(JarvisRoutes.RESOURCE_MANAGER) },
                        onDismissMissingResource = viewModel::dismissMissingResourcePrompt,
                        onOpenPhoneControl = {
                            viewModel.refreshAccessibilityLockStatus()
                            navController.navigate(JarvisRoutes.PHONE_CONTROL)
                        },
                        onResetLearnedVoiceprint = viewModel::resetLearnedVoiceprint,
                        onToggleNoiseSuppression = viewModel::setNoiseSuppressionEnabled,
                        onToggleBargeIn = viewModel::setBargeInEnabled,
                        onToggleFloatingOrb = viewModel::setFloatingOrbEnabled,
                        onUpdateFloatingOrbSize = viewModel::setFloatingOrbSizeDp,
                        onRefreshFloatingOrbPermission = viewModel::refreshFloatingOrbPermission,
                        onStartInAppUpdate = viewModel::startInAppUpdate,
                        onOpenInstallPermissionSettings = viewModel::openInstallPermissionSettings,
                        onRetryInAppInstall = viewModel::retryInAppInstall,
                        apkUpdateState = apkUpdateState,
                        openUpdatesTrigger = openUpdatesTrigger,
                        onConsumeOpenUpdates = { openUpdatesTrigger = 0 },
                        onDownloadCustomModel = viewModel::downloadCustomModel,
                        customModelDownloadState = customModelDownloadState,
                        offlinePacks = offlinePacks,
                        wikiBuildState = wikiBuildState,
                        onToggleOnlinePastEvents = viewModel::setOnlineSearchPastEventsEnabled,
                        onToggleOnlinePersonNews = viewModel::setOnlineSearchPersonNewsEnabled,
                        onToggleOnlineGeneral = viewModel::setOnlineSearchGeneralEnabled,
                        onImportOfflinePackUri = viewModel::importOfflinePackUri,
                        onDownloadOfflinePackUrl = viewModel::downloadOfflinePackUrl,
                        onDeleteOfflinePack = viewModel::deleteOfflinePack,
                        onBuildWikipediaPack = viewModel::buildWikipediaPack,
                        onCancelWikipediaPackBuild = viewModel::cancelWikipediaPackBuild,
                        onAddApprovedNewsSummary = viewModel::addApprovedNewsSummary,
                        onAddExternalApi = viewModel::addExternalApi,
                        onToggleExternalApiEnabled = viewModel::toggleExternalApiEnabled,
                        onDeleteExternalApi = viewModel::deleteExternalApi,
                        onSelectMayaStylePreset = viewModel::setMayaStylePreset,
                        onToggleMayaMood = viewModel::toggleMayaMood,
                        onToggleAllMayaMoods = viewModel::toggleAllMayaMoods,
                        onToggleMayaCustomMood = viewModel::setMayaCustomMoodEnabled,
                        onSaveMayaCustomMoodDescription = { desc, forbidden ->
                            viewModel.saveMayaCustomMoodDescription(desc, forbidden)
                        },
                        onSaveMayaBehaviorInstructions = viewModel::saveMayaBehaviorInstructions,
                        onResetMayaBehaviorInstructions = viewModel::resetMayaBehaviorInstructions,
                        skillCatalogEntries = skillCatalogEntries,
                        installedSkills = installedSkills,
                        skillDownloadState = skillDownloadState,
                        unavailableSkillCatalogIds = unavailableSkillCatalogIds,
                        isRefreshingSkillCatalog = isRefreshingSkillCatalog,
                        onRefreshSkillCatalog = viewModel::refreshSkillCatalog,
                        onSkillSearchLogged = viewModel::logSkillSearch,
                        onDownloadCatalogSkill = viewModel::downloadCatalogSkill,
                        onDownloadCustomSkill = viewModel::downloadCustomSkill,
                        onCancelSkillDownload = viewModel::cancelSkillDownload,
                        onToggleSkillEnabled = viewModel::setSkillEnabled,
                        onDeleteSkill = viewModel::deleteSkill,
                        onAddMayaCustomForbiddenItem = viewModel::addMayaCustomForbiddenItem,
                        onToggleMayaCustomForbiddenItem = viewModel::toggleMayaCustomForbiddenItem,
                        onRemoveMayaCustomForbiddenItem = viewModel::removeMayaCustomForbiddenItem,
                        onPreviewMayaStyle = viewModel::previewMayaStyle,
                        onSelectMayaMoodPreset = viewModel::setMayaMoodPreset,
                        onSelectMayaTtsProvider = viewModel::setMayaTtsProvider,
                        onSelectMayaVoice = viewModel::setMayaVoice,
                        onToggleCrowdMode = viewModel::setCrowdModeEnabled,
                        onToggleWeakInternetClearVoice = viewModel::setWeakInternetClearVoiceEnabled,
                        onToggleSharedMemory = viewModel::setSharedMemoryEnabled,
                        onOpenDiagnostics = { navController.navigate(JarvisRoutes.DIAGNOSTICS) },
                        onOpenTerms = { navigateTo(JarvisRoutes.TERMS) },
                        crashAnrEventCount = crashAnrEventCount,
                        onShowMessage = viewModel::showBannerMessage,
                        onSaveMayaVoiceSettings = viewModel::saveMayaVoiceSettings,
                        onRemoveMayaElevenLabsKey = viewModel::removeMayaElevenLabsKey,
                        onPreviewMayaVoice = viewModel::previewMayaVoice,
                        onSaveMayaPortraitUri = viewModel::saveMayaPortraitFromUri,
                        onResetMayaPortrait = viewModel::resetMayaPortrait,
                        onExportMemoryUri = viewModel::exportMemoryToUri,
                        onImportMemoryUri = viewModel::importMemoryFromUri,
                        onOpenGuide = { navigateTo(JarvisRoutes.GUIDE) },
                        onPickMusicFolderUri = viewModel::setMusicFolderUri,
                        onClearMusicFolder = viewModel::clearMusicFolderUri,
                        onPlayLocalTrack = { track ->
                            viewModel.playLocalMusicTrack(track, logTap = false)
                        },
                        onStopAllMusic = viewModel::stopAllMusic,
                        onOpenNotificationAccess = viewModel::openNotificationAccessSettings,
                        onRefreshCapabilitiesAndMusic = viewModel::refreshCapabilities,
                        onMusicPauseSecondsChange = viewModel::setMusicPauseSeconds,
                        onMusicMuteMicDuringAdsChange = viewModel::setMusicMuteMicDuringAds,
                        onAddMusicSavedUrl = viewModel::addMusicSavedUrl,
                        onRemoveMusicSavedUrl = viewModel::removeMusicSavedUrl,
                        onOpenMusicSavedUrl = viewModel::openMusicWebLink,
                        onSelectAppIcon = viewModel::setAppIconChoice,
                        onUpdateMayaBubbleSize = viewModel::setMayaBubbleSizeDp,
                        onOpenMemoryHub = { navigateTo(JarvisRoutes.MEMORY) },
                        onToggleOfflineMode = { enabled ->
                            viewModel.setOfflineModeEnabled(enabled)
                            if (enabled) {
                                viewModel.recordOfflineSetupOpened()
                                navController.navigate(JarvisRoutes.OFFLINE_SETUP)
                            }
                        },
                        onToggleOfflineWifiOnly = viewModel::setOfflineWifiOnly,
                        onDownloadOfflineModel = viewModel::downloadOfflineModel,
                        onCancelOfflineModelDownload = viewModel::cancelOfflineModelDownload,
                        onDeleteOfflineModel = viewModel::deleteOfflineModel,
                        onImportOfflineModel = viewModel::importOfflineModel,
                        onSaveCustomOfflineModelSource = viewModel::saveCustomOfflineModelSource,
                        onRefreshOfflineModels = viewModel::refreshOfflineModelsStatus,
                        onAddWakeWord = viewModel::addCustomWakeWord,
                        onRemoveWakeWord = viewModel::removeCustomWakeWord,
                        onResetWakeWords = viewModel::resetCustomWakeWords,
                        onToggleActiveIndicator = viewModel::setActiveIndicatorEnabled,
                        onClearLocalUsage = viewModel::clearLocalUsageStats,
                        onBack = { goToAppHome(JarvisRoutes.SETTINGS) },
                        scrollToSpeakerTrigger = scrollToSpeakerTrigger
                    )
                }
                composable(JarvisRoutes.VOICE_ENROLLMENT) {
                    VoiceEnrollmentScreen(
                        uiState = uiState,
                        onEnterEnrollment = viewModel::enterEnrollmentScreen,
                        onLeaveEnrollment = viewModel::leaveEnrollmentScreen,
                        onPrepareEnrollment = viewModel::preloadSpeakerModel,
                        onComputePhraseEmbedding = viewModel::computeEnrollmentEmbedding,
                        onSaveEnrolledEmbeddings = viewModel::saveEnrolledEmbeddings,
                        onSubmitEnrollmentEmbedding = viewModel::submitEnrollmentEmbedding,
                        onResetEnrollmentSession = viewModel::resetEnrollmentSession,
                        onBackupForReEnrollment = viewModel::backupVoiceprintForReEnrollment,
                        onRestoreBackupVoiceprint = viewModel::restoreBackupVoiceprint,
                        onDeleteVoiceprint = viewModel::deleteVoiceprint,
                        onResetLearnedVoiceprint = viewModel::resetLearnedVoiceprint,
                        onDownloadModel = viewModel::downloadSpeakerModel,
                        onImportModel = viewModel::importSpeakerModel,
                        onOpenResourceManager = { navController.navigate(JarvisRoutes.RESOURCE_MANAGER) },
                        onSelectSentenceLengthMode = viewModel::setEnrollmentSentenceLengthMode,
                        onTestMyVoice = viewModel::testVoiceprintSample,
                        onSkipEnrollment = {
                            viewModel.skipVoiceEnrollment()
                            goToAppHome(JarvisRoutes.VOICE_ENROLLMENT)
                        },
                        onBack = { goToAppHome(JarvisRoutes.VOICE_ENROLLMENT) }
                    )
                }
                composable(JarvisRoutes.RESOURCE_MANAGER) {
                    ResourceManagerScreen(
                        uiState = uiState,
                        onRefreshResources = viewModel::refreshVoiceprintStatus,
                        onSyncCatalog = viewModel::syncResourceCatalog,
                        onDownloadPack = viewModel::downloadResourcePack,
                        onPauseDownload = viewModel::pauseResourceDownload,
                        onImportPack = viewModel::importResourcePack,
                        onDeletePack = viewModel::deleteResourcePack,
                        onDownloadCustomModel = viewModel::downloadCustomModel,
                        onDeleteCustomModel = viewModel::deleteCustomModel,
                        customModelDownloadState = customModelDownloadState,
                        savedCustomModels = savedCustomModels,
                        onBack = { goToAppHome(JarvisRoutes.RESOURCE_MANAGER) }
                    )
                }
                composable(JarvisRoutes.PHONE_CONTROL) {
                    PhoneControlScreen(
                        uiState = uiState,
                        onToggleCalls = viewModel::setPhoneCallsEnabled,
                        onToggleContacts = viewModel::setPhoneContactsEnabled,
                        onToggleAlarms = viewModel::setPhoneAlarmsEnabled,
                        onToggleCalendar = viewModel::setPhoneCalendarEnabled,
                        onToggleNavigation = viewModel::setPhoneNavigationEnabled,
                        onToggleLockScreen = viewModel::setPhoneLockEnabled,
                        onToggleOpenApps = viewModel::setPhoneOpenAppsEnabled,
                        onRefreshAccessibilityStatus = viewModel::refreshAccessibilityLockStatus,
                        onOpenAccessibilitySettings = viewModel::openAccessibilityLockSettings,
                        onBack = { goToAppHome(JarvisRoutes.PHONE_CONTROL) }
                    )
                }
                composable(JarvisRoutes.DIAGNOSTICS) {
                    DiagnosticsScreen(
                        uiState = uiState,
                        onRunConnectionDiagnostics = viewModel::runDiagnostics,
                        onShowMessage = viewModel::showBannerMessage,
                        onLogsChanged = { crashAnrEventCount = it },
                        onBack = { goToAppHome(JarvisRoutes.DIAGNOSTICS) }
                    )
                }
                composable(JarvisRoutes.TERMINAL) {
                    TerminalScreen(
                        onBack = { goToAppHome(JarvisRoutes.TERMINAL) }
                    )
                }
                composable(JarvisRoutes.OFFLINE_SETUP) {
                    val offlineStates by com.example.jarvis.offline.OfflineModelDownloadBus.states.collectAsStateWithLifecycle()
                    val hfOAuthState by com.example.jarvis.offline.HuggingFaceOAuthBus.state.collectAsStateWithLifecycle()
                    val pendingOAuthUri by com.example.jarvis.offline.HuggingFaceOAuthBus.pendingCallbackUri.collectAsStateWithLifecycle()
                    val phoneEngineState by com.example.jarvis.offline.PhoneBuiltInSpeechChecker.state.collectAsStateWithLifecycle()
                    val isBengali = uiState.language == com.example.model.AppLanguage.BENGALI
                    val freeBytes = remember(offlineStates) { viewModel.currentOfflineFreeBytes() }
                    val wifiConnected = remember(offlineStates) { viewModel.isOfflineWifiConnected() }

                    LaunchedEffect(pendingOAuthUri) {
                        val uri = com.example.jarvis.offline.HuggingFaceOAuthBus.consumeCallbackUri()
                        if (uri != null) {
                            viewModel.handleHuggingFaceCallback(uri)
                        }
                    }

                    com.example.jarvis.offline.OfflineSetupScreen(
                        isBengali = isBengali,
                        offlineWifiOnly = uiState.offlineWifiOnly,
                        isWifiConnected = wifiConnected,
                        freeStorageBytes = freeBytes,
                        modelStates = offlineStates,
                        hfOAuthState = hfOAuthState,
                        phoneEngineState = phoneEngineState,
                        blockingBannerMessage = uiState.errorMessage,
                        onRefresh = {
                            viewModel.recordOfflineSetupOpened()
                        },
                        onToggleWifiOnly = viewModel::setOfflineWifiOnly,
                        onHfSignInClick = viewModel::startHuggingFaceSignIn,
                        onHfCheckAgainClick = viewModel::checkHuggingFaceLicense,
                        onDownloadLlm = {
                            val spec = com.example.jarvis.offline.OfflineModelConfig.specFor(
                                com.example.jarvis.offline.OfflineComponentType.LLM
                            )
                            viewModel.downloadOfflineModel(
                                com.example.jarvis.offline.OfflineComponentType.LLM,
                                spec.downloadUrl,
                                spec.expectedSha256
                            )
                        },
                        onCancelDownload = viewModel::cancelOfflineModelDownload,
                        onDeleteLlm = {
                            viewModel.deleteOfflineModel(com.example.jarvis.offline.OfflineComponentType.LLM)
                        },
                        onImportLlm = { uri, sha ->
                            viewModel.importOfflineModel(
                                com.example.jarvis.offline.OfflineComponentType.LLM,
                                uri,
                                sha
                            )
                        },
                        onStartOffline = {
                            if (viewModel.startOfflineIfReady()) {
                                navController.popBackStack(JarvisRoutes.TALK, inclusive = false)
                            }
                        },
                        onSwitchToOnline = {
                            viewModel.setOfflineModeEnabled(false)
                            navController.popBackStack()
                        },
                        onBack = { goToAppHome(JarvisRoutes.OFFLINE_SETUP) }
                    )
                }
                composable(JarvisRoutes.TERMS) {
                    TermsScreen(
                        onBack = { goToAppHome(JarvisRoutes.TERMS) },
                        onShowMessage = viewModel::showBannerMessage
                    )
                }
            }

            // v2.34 Zero-Injection Corner Playlist Webpage Viewer (foreground only, hidden during live voice)
            val miniUrl = uiState.activeMiniWebUrl
            if (!miniUrl.isNullOrBlank() && !isLiveSessionActive) {
                MiniAudioWebViewOverlay(
                    url = miniUrl,
                    title = uiState.activeMiniWebTitle,
                    controlReady = uiState.miniWebControlReady,
                    lastResetReason = uiState.miniWebResetReason,
                    isTemporarilyPaused = uiState.isMiniWebPausedTemp,
                    pauseCountdownSec = uiState.miniWebPauseCountdownSec,
                    pauseDurationSec = uiState.musicPauseSeconds,
                    onPlayClick = viewModel::triggerMiniWebPlay,
                    onPauseClick = viewModel::triggerMiniWebPauseTimer,
                    onNextClick = viewModel::triggerMiniWebNext,
                    onCloseClick = { u, t ->
                        viewModel.onMiniWebPageClosed(u, t)
                    },
                    onBackgroundReset = { u, t ->
                        viewModel.onMiniWebBackgrounded(u, t)
                    },
                    onPageReloaded = { u, t ->
                        viewModel.onMiniWebPageReloaded(u, t)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 16.dp)
                )
            }

            // v2.63 FIX 3: Small draggable spinning indicator dot when Maya/Jarvis is active & not silenced
            ActiveIndicatorDotOverlay(
                enabled = uiState.activeIndicatorEnabled,
                isSessionActive = isLiveSessionActive,
                isSilenced = uiState.isSilenced,
                isMayaPersona = uiState.activePersona == AssistantPersona.MAYA,
                savedXFraction = uiState.activeIndicatorXFraction,
                savedYFraction = uiState.activeIndicatorYFraction,
                contentDescriptionText = AppStrings.get(uiState.language, R.string.active_indicator_title),
                onPositionSaved = viewModel::setActiveIndicatorPosition
            )

            // v2.63 First-Run Setup Popup (shown on fresh install or when no API key is saved)
            if (uiState.showFirstRunSetupPopup) {
                com.example.ui.setup.FirstRunSetupDialog(
                    language = uiState.language,
                    selectedAi = uiState.setupSelectedAi,
                    hasSavedApiKey = uiState.hasSavedGeminiKey,
                    isBatteryUnrestricted = uiState.isBatteryUnrestricted,
                    isVerifying = uiState.setupIsVerifying,
                    errorMessage = uiState.setupErrorMessage,
                    onDialogShown = viewModel::onFirstRunSetupShown,
                    onSelectAi = viewModel::selectSetupAi,
                    onVerifyAndSaveKey = viewModel::verifyAndSaveSetupApiKey,
                    onDeferLater = viewModel::deferFirstRunSetup,
                    onRefreshPermissions = viewModel::refreshBatteryOptimizationStatus
                )
            }
        }
    }
    }
}
