package com.example.ui

import android.app.Activity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.i18n.AppStrings
import com.example.model.VoiceSessionState
import com.example.diagnostics.ActiveFeatureTracker
import com.example.diagnostics.DiagnosticsStore
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.PhoneControlScreen
import com.example.ui.screens.ResourceManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TalkScreen
import com.example.ui.screens.VoiceEnrollmentScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import androidx.compose.foundation.shape.RoundedCornerShape

object JarvisRoutes {
    const val TALK = "talk"
    const val MEMORY = "memory"
    const val GUIDE = "guide"
    const val SETTINGS = "settings"
    const val VOICE_ENROLLMENT = "voice_enrollment"
    const val RESOURCE_MANAGER = "resource_manager"
    const val PHONE_CONTROL = "phone_control"
    const val DIAGNOSTICS = "diagnostics"
    const val PERSONAL_LIST = "personal_list/{listType}"
    fun personalListRoute(listType: com.example.data.local.PersonalMemoryListType): String =
        "personal_list/${listType.storageKey}"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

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
    val customModelDownloadState by viewModel.customModelDownloadState.collectAsStateWithLifecycle()
    val savedCustomModels by viewModel.savedCustomModels.collectAsStateWithLifecycle()
    val offlinePacks by viewModel.offlinePacks.collectAsStateWithLifecycle()
    val wikiBuildState by viewModel.wikiBuildState.collectAsStateWithLifecycle()
    val strings = AppStrings.forLanguage(uiState.language)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: JarvisRoutes.TALK
    val snackbarHostState = remember { SnackbarHostState() }
    var scrollToSpeakerTrigger by remember { mutableIntStateOf(0) }
    var crashAnrEventCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(currentRoute, uiState.activePersona, uiState.voiceState) {
        val feature = when {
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

    val appLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCapabilities()
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep screen awake only while actively listening, thinking, or talking; release immediately when stopped.
    val keepScreenOn = uiState.voiceState != VoiceSessionState.IDLE || uiState.isLiveSpeaking
    DisposableEffect(context, keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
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

    val destinations = listOf(
        NavDestinationItem(
            route = JarvisRoutes.TALK,
            label = strings.navTalk,
            selectedIcon = JarvisIcons.Mic,
            unselectedIcon = JarvisIcons.MicNone,
            testTag = "nav_talk"
        ),
        NavDestinationItem(
            route = JarvisRoutes.MEMORY,
            label = strings.navMemory,
            selectedIcon = JarvisIcons.Psychology,
            unselectedIcon = JarvisIcons.Psychology,
            testTag = "nav_memory"
        ),
        NavDestinationItem(
            route = JarvisRoutes.GUIDE,
            label = strings.navGuide,
            selectedIcon = JarvisIcons.HelpOutline,
            unselectedIcon = JarvisIcons.HelpOutline,
            testTag = "nav_guide"
        ),
        NavDestinationItem(
            route = JarvisRoutes.SETTINGS,
            label = strings.navSettings,
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            testTag = "nav_settings"
        )
    )

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    uiState.ttsError?.let { ttsErr ->
        val msgRes = when (ttsErr.reason) {
            com.example.voice.TtsErrorReason.MISSING_ENGINE -> com.example.R.string.str_tts_error_missing_engine
            com.example.voice.TtsErrorReason.MISSING_LANGUAGE -> com.example.R.string.str_tts_error_missing_language
            com.example.voice.TtsErrorReason.SYNTHESIS_ERROR -> com.example.R.string.str_tts_error_generic
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::dismissTtsError,
            containerColor = com.example.ui.theme.SurfaceElevated,
            title = {
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_tts_error_banner_title),
                    color = com.example.ui.theme.TextPrimary
                )
            },
            text = {
                Text(
                    text = AppStrings.get(uiState.language, msgRes, ttsErr.errorCode),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = com.example.ui.theme.TextSecondary
                )
            },
            confirmButton = {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
                ) {
                    androidx.compose.material3.TextButton(
                        onClick = viewModel::retryTtsAfterError,
                        modifier = Modifier.testTag("tts_retry_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, com.example.R.string.str_tts_retry_button),
                            color = com.example.ui.theme.AmberWarn
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            viewModel.dismissTtsError()
                            viewModel.openAndroidTtsSettings()
                        },
                        modifier = Modifier.testTag("tts_open_settings_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, com.example.R.string.str_tts_open_settings_button),
                            color = CyanPulse
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            viewModel.switchMayaToElevenLabsFromTtsError()
                            navigateTo(JarvisRoutes.SETTINGS)
                        },
                        modifier = Modifier.testTag("tts_use_elevenlabs_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, com.example.R.string.str_tts_use_elevenlabs_button),
                            color = com.example.ui.theme.EmeraldOk
                        )
                    }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = viewModel::dismissTtsError,
                    modifier = Modifier.testTag("tts_dismiss_error_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, com.example.R.string.str_tts_dismiss_button),
                        color = TextSecondary
                    )
                }
            }
        )
    }

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = BgObsidian,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                if (currentRoute != JarvisRoutes.TALK) {
                    SnackbarHost(hostState = snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = SurfaceCard,
                            contentColor = CyanPulse
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail && !isImeVisible) {
                    Box(
                        modifier = Modifier
                            .glassPanel(
                                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                                borderColor = JarvisGlass.BorderLight,
                                tint = SurfaceNavy.copy(alpha = 0.58f),
                                elevation = 12.dp
                            )
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0)
                        ) {
                            destinations.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    alwaysShowLabel = true,
                                    onClick = { navigateTo(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = BgObsidian,
                                        selectedTextColor = CyanPulse,
                                        indicatorColor = CyanPulse,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = Color.Transparent,
                        modifier = Modifier.glassPanel(
                            shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                            borderColor = JarvisGlass.BorderLight,
                            tint = SurfaceNavy.copy(alpha = 0.45f),
                            elevation = 12.dp
                        )
                    ) {
                        destinations.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = BgObsidian,
                                    selectedTextColor = CyanPulse,
                                    indicatorColor = CyanPulse,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = JarvisRoutes.TALK
                    ) {
                        composable(JarvisRoutes.TALK) {
                            TalkScreen(
                                uiState = uiState,
                                onMicTapped = { hasPerm, requestPerm ->
                                    viewModel.onMicTapped(hasPerm, requestPerm)
                                },
                                onPermissionGranted = viewModel::onPermissionGrantedStartVoice,
                                onPermissionDenied = viewModel::onPermissionDenied,
                                onStopSpeaking = viewModel::stopSpeaking,
                                onStopSpeechOnly = viewModel::stopSpeechOnly,
                                onSendText = { txt, imgB64 ->
                                    viewModel.sendMessage(txt, fromVoice = false, imageBase64 = imgB64)
                                },
                                onSelectProvider = viewModel::selectProvider,
                                onSelectLanguage = viewModel::setLanguage,
                                onSelectCatalogModel = viewModel::selectCatalogModel,
                                onSaveApiKeyForSlot = viewModel::saveApiKeyForSlot,
                                onSelectVoice = viewModel::setSelectedVoice,
                                onToggleLiveVoice = viewModel::setUseGeminiLive,
                                onToggleWakeWord = viewModel::setWakeWordEnabled,
                                onToggleCamera = viewModel::setCameraLiveActive,
                                onFlipCamera = viewModel::toggleFrontCamera,
                                onCameraPermissionDenied = viewModel::onCameraPermissionDenied,
                                onScreenShareStarted = viewModel::onScreenShareStarted,
                                onSendLiveVisionFrame = viewModel::sendLiveVisionFrame,
                                onAddBookmarkNote = viewModel::addMemoryNote,
                                onPinMessageToMemory = viewModel::pinMessageToMemory,
                                onOpenSettings = { navigateTo(JarvisRoutes.SETTINGS) },
                                onOpenOnlyMyVoiceSettings = {
                                    scrollToSpeakerTrigger++
                                    navigateTo(JarvisRoutes.SETTINGS)
                                },
                                onOpenGuide = { navigateTo(JarvisRoutes.GUIDE) },
                                onOpenMemory = { navigateTo(JarvisRoutes.MEMORY) },
                                onOpenResourceManager = { navController.navigate(JarvisRoutes.RESOURCE_MANAGER) },
                                onDismissMissingResource = viewModel::dismissMissingResourcePrompt,
                                onResumeEnsureWakeWord = viewModel::ensureWakeWordOnLaunchIfPermitted,
                                onStartInAppUpdate = viewModel::startInAppUpdate,
                                onOpenInstallPermissionSettings = viewModel::openInstallPermissionSettings,
                                onRetryInAppInstall = viewModel::retryInAppInstall,
                                apkUpdateState = apkUpdateState,
                                onOpenEnrollment = {
                                    viewModel.pauseVoiceForEnrollment()
                                    viewModel.refreshVoiceprintStatus()
                                    navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                                },
                                onChooseListPicker = viewModel::chooseListFromPicker,
                                onDismissListPicker = viewModel::dismissListPicker,
                                onConfirmFirstTimeListSave = viewModel::confirmFirstTimeListSave,
                                onDismissFirstTimeConfirm = viewModel::dismissFirstTimeConfirm,
                                onAcceptEmotionHint = viewModel::acceptEmotionHintAndPickList,
                                onDismissEmotionHint = viewModel::dismissEmotionHint,
                                onConfirmOnlineNewsSearch = viewModel::confirmOnlineNewsSearch,
                                onDismissOnlineNewsConfirm = viewModel::dismissOnlineNewsConfirm,
                                onSelectPersona = viewModel::setActivePersona,
                                onConfirmMemorySave = viewModel::confirmPendingMemorySave,
                                onDismissMemoryConfirm = viewModel::dismissPendingMemorySave,
                                onDownloadVoiceModel = viewModel::allowMeteredModelDownload,
                                onRetryVoiceModelDownload = viewModel::retryModelDownload,
                                onDismissVoiceModelPrompt = viewModel::dismissModelDownloadPrompt,
                                onToggleSpeakingAlone = viewModel::setSpeakingAloneEnabled,
                                onConfirmSpeakingAloneYes = viewModel::confirmSpeakingAloneYes,
                                onConfirmSpeakingAloneNo = viewModel::confirmSpeakingAloneNo,
                                onResumeIncompleteSpeech = viewModel::resumeIncompleteSpeech,
                                onDismissBanner = viewModel::dismissBanner,
                                onDismissError = viewModel::dismissError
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
                                onDeleteRecurringRequest = viewModel::deleteRecurringRequest
                            )
                        }
                        composable(JarvisRoutes.PERSONAL_LIST) { entry ->
                            val rawType = entry.arguments?.getString("listType")
                            val listType = com.example.data.local.PersonalMemoryListType.fromKey(rawType)
                            com.example.ui.screens.PersonalMemoryListScreen(
                                listType = listType,
                                language = uiState.language,
                                items = uiState.personalMemoryItems,
                                onAddItem = { text, type, pol, link ->
                                    viewModel.addPersonalMemoryItem(text, type, pol, link, source = "typed")
                                },
                                onUpdateItem = viewModel::updatePersonalMemoryItem,
                                onDeleteItem = viewModel::deletePersonalMemoryItem,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(JarvisRoutes.GUIDE) {
                            GuideScreen(
                                uiState = uiState,
                                onOpenSettings = { navigateTo(JarvisRoutes.SETTINGS) },
                                onOpenTalk = { navigateTo(JarvisRoutes.TALK) }
                            )
                        }
                        composable(JarvisRoutes.SETTINGS) {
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
                                onPlayLocalTrack = viewModel::playLocalMusicTrack,
                                onStopAllMusic = viewModel::stopAllMusic,
                                onOpenNotificationAccess = viewModel::openNotificationAccessSettings,
                                onRefreshCapabilitiesAndMusic = viewModel::refreshCapabilities,
                                onMusicPauseSecondsChange = viewModel::setMusicPauseSeconds,
                                onMusicMuteMicDuringAdsChange = viewModel::setMusicMuteMicDuringAds,
                                onAddMusicSavedUrl = viewModel::addMusicSavedUrl,
                                onRemoveMusicSavedUrl = viewModel::removeMusicSavedUrl,
                                onOpenMusicSavedUrl = viewModel::openMusicWebLink,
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
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() }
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
                                onBack = { navController.popBackStack() }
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
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(JarvisRoutes.DIAGNOSTICS) {
                            DiagnosticsScreen(
                                uiState = uiState,
                                onRunConnectionDiagnostics = viewModel::runDiagnostics,
                                onShowMessage = viewModel::showBannerMessage,
                                onLogsChanged = { crashAnrEventCount = it },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // v2.36 Optional voice enrollment banner on Talk screen (skippable, non-blocking)
                    if (currentRoute == JarvisRoutes.TALK &&
                        uiState.speakerVerification.isModelPresent &&
                        !uiState.speakerVerification.hasVoiceprint &&
                        !uiState.enrollmentSkipped
                    ) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier
                                .align(androidx.compose.ui.Alignment.TopCenter)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("mandatory_enrollment_gate_banner"),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                            color = com.example.ui.theme.SurfaceElevated.copy(alpha = 0.95f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.AmberWarn)
                        ) {
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(com.example.R.string.enrollment_gate_banner_title),
                                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                    color = com.example.ui.theme.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                androidx.compose.material3.TextButton(
                                    onClick = { viewModel.skipVoiceEnrollment() },
                                    modifier = Modifier.testTag("enrollment_banner_skip_button")
                                ) {
                                    Text(androidx.compose.ui.res.stringResource(com.example.R.string.enrollment_skip_button))
                                }
                                androidx.compose.material3.Button(
                                    onClick = {
                                        viewModel.pauseVoiceForEnrollment()
                                        viewModel.refreshVoiceprintStatus()
                                        navController.navigate(JarvisRoutes.VOICE_ENROLLMENT)
                                    },
                                    modifier = Modifier.testTag("mandatory_enrollment_gate_cta")
                                ) {
                                    Text(androidx.compose.ui.res.stringResource(com.example.R.string.enrollment_gate_banner_cta))
                                }
                            }
                        }
                    }

                    // v2.34 Zero-Injection Corner Playlist Webpage Viewer (foreground only)
                    val miniUrl = uiState.activeMiniWebUrl
                    if (!miniUrl.isNullOrBlank()) {
                        com.example.music.MiniAudioWebViewOverlay(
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
                                .align(androidx.compose.ui.Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

