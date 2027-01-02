package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.BuildConfig
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.CatalogModel
import com.example.model.JarvisVoice
import com.example.model.TopModelsCatalog
import com.example.ui.JarvisUiState
import com.example.ui.components.Top50ModelsDialog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.data.network.ApkUpdateUiState
import com.example.data.resources.CustomModelDownloadState
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.JarvisMotion
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.overlay.FloatingOrbBus
import com.example.overlay.FloatingOrbState
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.ui.theme.refGlassCard
import com.example.ui.theme.refGlassPill
import com.example.ui.theme.springPressScale
import androidx.compose.foundation.Canvas
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.activity.result.PickVisualMediaRequest
import com.example.diagnostics.BatteryOptimizationHelper
import com.example.diagnostics.JarvisTerminalLog
import com.example.model.MayaConfig
import com.example.model.MayaMoodPreset
import com.example.model.MayaStylePreset
import com.example.model.MayaTtsProvider
import com.example.ui.components.MayaAnimatedPortrait

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    uiState: JarvisUiState,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onSelectCatalogModel: (CatalogModel) -> Unit,
    onSaveApiKey: (AiProvider, String) -> Unit,
    onSaveApiKeyForSlot: (String, String) -> Unit,
    onRemoveApiKey: (AiProvider) -> Unit,
    onUpdateModel: (AiProvider, String) -> Unit,
    onUpdateCustomBaseUrl: (String) -> Unit,
    onToggleGeminiLive: (Boolean) -> Unit,
    onToggleWakeWord: (enabled: Boolean, hasPermission: Boolean, requestPermission: () -> Unit) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onSelectVoice: (JarvisVoice) -> Unit,
    onPreviewVoice: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onConsumePendingUpdateDownload: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onClearChatCache: () -> Unit,
    onToggleOnlyMyVoice: (Boolean) -> Unit,
    onUpdateSpeakerThreshold: (Float) -> Unit,
    onOpenEnrollment: () -> Unit,
    onDownloadSpeakerModel: () -> Unit,
    onSyncResourceCatalog: () -> Unit,
    onDownloadResourcePack: (String) -> Unit,
    onImportResourcePack: (String, Uri) -> Unit,
    onDeleteResourcePack: (String) -> Unit,
    onOpenResourceManager: () -> Unit = {},
    onDismissMissingResource: () -> Unit = {},
    onOpenPhoneControl: () -> Unit = {},
    onResetLearnedVoiceprint: () -> Unit = {},
    onToggleNoiseSuppression: (Boolean) -> Unit = {},
    onToggleBargeIn: (Boolean) -> Unit = {},
    onToggleFloatingOrb: (Boolean) -> Unit = {},
    onUpdateFloatingOrbSize: (Float) -> Unit = {},
    onRefreshFloatingOrbPermission: () -> Unit = {},
    onStartInAppUpdate: (String) -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    onRetryInAppInstall: () -> Unit = {},
    apkUpdateState: ApkUpdateUiState = ApkUpdateUiState.Idle,
    onDownloadCustomModel: (String, String) -> Unit = { _, _ -> },
    customModelDownloadState: CustomModelDownloadState = CustomModelDownloadState.Idle,
    offlinePacks: List<com.example.data.resources.OfflineTextPack> = emptyList(),
    wikiBuildState: com.example.data.resources.WikiPackBuildState = com.example.data.resources.WikiPackBuildState.Idle,
    onToggleOnlinePastEvents: (Boolean) -> Unit = {},
    onToggleOnlinePersonNews: (Boolean) -> Unit = {},
    onToggleOnlineGeneral: (Boolean) -> Unit = {},
    onImportOfflinePackUri: (Uri, String) -> Unit = { _, _ -> },
    onDownloadOfflinePackUrl: (String) -> Unit = {},
    onDeleteOfflinePack: (String) -> Unit = {},
    onBuildWikipediaPack: (String, List<String>, String) -> Unit = { _, _, _ -> },
    onCancelWikipediaPackBuild: () -> Unit = {},
    onAddApprovedNewsSummary: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onAddExternalApi: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onToggleExternalApiEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteExternalApi: (String) -> Unit = {},
    onSelectMayaStylePreset: (MayaStylePreset) -> Unit = {},
    onToggleMayaMood: (MayaMoodPreset) -> Unit = {},
    onToggleAllMayaMoods: () -> Unit = {},
    onToggleMayaCustomMood: (Boolean) -> Unit = {},
    onSaveMayaCustomMoodDescription: (String, String) -> Unit = { _, _ -> },
    onSaveMayaBehaviorInstructions: (String) -> Unit = {},
    onResetMayaBehaviorInstructions: () -> Unit = {},
    skillCatalogEntries: List<com.example.skills.SkillCatalogEntry> = emptyList(),
    installedSkills: List<com.example.skills.InstalledSkillRecord> = emptyList(),
    skillDownloadState: com.example.skills.SkillDownloadState = com.example.skills.SkillDownloadState.Idle,
    unavailableSkillCatalogIds: Set<String> = emptySet(),
    isRefreshingSkillCatalog: Boolean = false,
    onRefreshSkillCatalog: () -> Unit = {},
    onSkillSearchLogged: (String, Int) -> Unit = { _, _ -> },
    onDownloadCatalogSkill: (com.example.skills.SkillCatalogEntry) -> Unit = {},
    onDownloadCustomSkill: (String, String) -> Unit = { _, _ -> },
    onCancelSkillDownload: (String?) -> Unit = {},
    onToggleSkillEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteSkill: (String) -> Unit = {},
    onAddMayaCustomForbiddenItem: (String) -> Unit = {},
    onToggleMayaCustomForbiddenItem: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveMayaCustomForbiddenItem: (String) -> Unit = {},
    onPreviewMayaStyle: (MayaStylePreset) -> Unit = {},
    onSelectMayaMoodPreset: (MayaMoodPreset) -> Unit = {},
    onSelectMayaTtsProvider: (MayaTtsProvider) -> Unit = {},
    onSelectMayaVoice: (JarvisVoice) -> Unit = {},
    onToggleCrowdMode: (Boolean) -> Unit = {},
    onToggleWeakInternetClearVoice: (Boolean) -> Unit = {},
    onToggleSharedMemory: (Boolean) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenTerms: () -> Unit = {},
    crashAnrEventCount: Int = 0,
    onShowMessage: (String) -> Unit = {},
    onSaveMayaVoiceSettings: (Float, Float, String, String) -> Unit = { _, _, _, _ -> },
    onRemoveMayaElevenLabsKey: () -> Unit = {},
    onPreviewMayaVoice: () -> Unit = {},
    onSaveMayaPortraitUri: (Uri) -> Unit = {},
    onResetMayaPortrait: () -> Unit = {},
    onExportMemoryUri: (Uri) -> Unit = {},
    onImportMemoryUri: (Uri) -> Unit = {},
    onOpenGuide: () -> Unit,
    onPickMusicFolderUri: (Uri) -> Unit = {},
    onClearMusicFolder: () -> Unit = {},
    onPlayLocalTrack: (com.example.music.LocalAudioTrack) -> Unit = {},
    onStopAllMusic: () -> Unit = {},
    onOpenNotificationAccess: () -> Unit = {},
    onRefreshCapabilitiesAndMusic: () -> Unit = {},
    onMusicPauseSecondsChange: (Int) -> Unit = {},
    onMusicMuteMicDuringAdsChange: (Boolean) -> Unit = {},
    onAddMusicSavedUrl: (String, String) -> Boolean = { _, _ -> false },
    onRemoveMusicSavedUrl: (String) -> Unit = {},
    onOpenMusicSavedUrl: (com.example.music.MusicWebLink) -> Unit = {},
    onSelectAppIcon: (com.example.model.AppIconChoice) -> Unit = {},
    onUpdateMayaBubbleSize: (Float) -> Unit = {},
    onOpenMemoryHub: () -> Unit = {},
    onToggleOfflineMode: (Boolean) -> Unit = {},
    onToggleOfflineWifiOnly: (Boolean) -> Unit = {},
    onDownloadOfflineModel: (com.example.jarvis.offline.OfflineComponentType, String, String) -> Unit = { _, _, _ -> },
    onCancelOfflineModelDownload: () -> Unit = {},
    onDeleteOfflineModel: (com.example.jarvis.offline.OfflineComponentType) -> Unit = {},
    onImportOfflineModel: (com.example.jarvis.offline.OfflineComponentType, Uri, String) -> Unit = { _, _, _ -> },
    onSaveCustomOfflineModelSource: (com.example.jarvis.offline.OfflineComponentType, String, String) -> Unit = { _, _, _ -> },
    onRefreshOfflineModels: () -> Unit = {},
    onAddWakeWord: (String) -> Unit = {},
    onRemoveWakeWord: (String) -> Unit = {},
    onResetWakeWords: () -> Unit = {},
    onToggleActiveIndicator: (Boolean) -> Unit = {},
    onClearLocalUsage: () -> Unit = {},
    onBack: () -> Unit = {},
    scrollToSpeakerTrigger: Int = 0,
    openUpdatesTrigger: Int = 0,
    onConsumeOpenUpdates: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(uiState.language)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val speakerSectionRequester = remember { BringIntoViewRequester() }

    val activeProvider = uiState.activeProvider
    val activePlatform = uiState.activePlatform
    var keyDraft by rememberSaveable(activeProvider.id, activePlatform.platformSlotId) { mutableStateOf("") }
    var showKeyPlaintext by remember { mutableStateOf(false) }
    var showTop50Dialog by remember { mutableStateOf(false) }
    var showMayaStyleDialog by remember { mutableStateOf(false) }
    var pendingImportPackId by remember { mutableStateOf<String?>(null) }
    var mayaRateDraft by remember(uiState.mayaConfig.speechRate) { mutableStateOf(uiState.mayaConfig.speechRate) }
    var mayaPitchDraft by remember(uiState.mayaConfig.pitch) { mutableStateOf(uiState.mayaConfig.pitch) }
    var mayaVoiceIdDraft by remember(uiState.mayaConfig.elevenLabsVoiceId) { mutableStateOf(uiState.mayaConfig.elevenLabsVoiceId) }
    var mayaApiKeyDraft by remember { mutableStateOf("") }
    val mayaPortraitPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        try {
            val ext = com.example.music.FilePickAndPermissionLogger.extractSafeExtension(context, uri)
            com.example.music.FilePickAndPermissionLogger.logPickResult("Settings.mayaPortrait", if (uri != null) 1 else 0, ext)
            if (uri != null) onSaveMayaPortraitUri(uri)
        } catch (t: Throwable) {
            com.example.music.FilePickAndPermissionLogger.logPickError("Settings.mayaPortrait", t)
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
        }
    }
    val exportMemoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        try {
            val ext = com.example.music.FilePickAndPermissionLogger.extractSafeExtension(context, uri)
            com.example.music.FilePickAndPermissionLogger.logPickResult("Settings.exportMemory", if (uri != null) 1 else 0, ext)
            if (uri != null) onExportMemoryUri(uri)
        } catch (t: Throwable) {
            com.example.music.FilePickAndPermissionLogger.logPickError("Settings.exportMemory", t)
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
        }
    }
    val importMemoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        try {
            val ext = com.example.music.FilePickAndPermissionLogger.extractSafeExtension(context, uri)
            com.example.music.FilePickAndPermissionLogger.logPickResult("Settings.importMemory", if (uri != null) 1 else 0, ext)
            if (uri != null) {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(context, uri)
                onImportMemoryUri(uri)
            }
        } catch (t: Throwable) {
            com.example.music.FilePickAndPermissionLogger.logPickError("Settings.importMemory", t)
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
        }
    }
    val musicFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        try {
            val ext = com.example.music.FilePickAndPermissionLogger.extractSafeExtension(context, uri, isTree = true)
            com.example.music.FilePickAndPermissionLogger.logPickResult("Settings.musicFolder", if (uri != null) 1 else 0, ext)
            if (uri != null) onPickMusicFolderUri(uri)
        } catch (t: Throwable) {
            com.example.music.FilePickAndPermissionLogger.logPickError("Settings.musicFolder", t)
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
        }
    }
    var selectedCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    val hubListState = rememberLazyListState()
    BackHandler(enabled = selectedCategory != null) {
        onBack()
    }
    LaunchedEffect(selectedCategory) {
        if (selectedCategory == SettingsCategory.CAPABILITIES || selectedCategory == SettingsCategory.MUSIC) {
            onRefreshCapabilitiesAndMusic()
        }
    }
    var hasOverlayPermission by remember { mutableStateOf(FloatingOrbBus.canDrawOverlays(context)) }
    var showOverlayPermDialog by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = FloatingOrbBus.canDrawOverlays(context)
                onRefreshFloatingOrbPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    val openOverlaySettings: () -> Unit = {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    val resourceFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val packId = pendingImportPackId
        pendingImportPackId = null
        try {
            val ext = com.example.music.FilePickAndPermissionLogger.extractSafeExtension(context, uri)
            com.example.music.FilePickAndPermissionLogger.logPickResult("Settings.resourcePack", if (uri != null) 1 else 0, ext)
            if (uri != null && packId != null) {
                com.example.music.FilePickAndPermissionLogger.safePersistUriPermission(context, uri)
                onImportResourcePack(packId, uri)
            }
        } catch (t: Throwable) {
            com.example.music.FilePickAndPermissionLogger.logPickError("Settings.resourcePack", t)
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
        }
    }

    val wakeMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val micOk = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notifOk = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            result[Manifest.permission.POST_NOTIFICATIONS] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (micOk && notifOk) {
            onToggleWakeWord(true, true) {}
        } else {
            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.wake_permissions_missing_banner))
        }
    }

    var showIssueReportDialog by remember { mutableStateOf(false) }

    var modelDraft by remember(activeProvider, uiState.activeModel) {
        mutableStateOf(uiState.activeModel)
    }
    var customUrlDraft by remember(uiState.customBaseUrl) {
        mutableStateOf(uiState.customBaseUrl)
    }

    LaunchedEffect(activeProvider, activePlatform.platformSlotId) {
        keyDraft = ""
        showKeyPlaintext = false
    }

    var customModelUrlDraft by remember(uiState.customModelUrl) {
        mutableStateOf(uiState.customModelUrl)
    }
    var customModelShaDraft by remember(uiState.customModelSha256) {
        mutableStateOf(uiState.customModelSha256)
    }

    LaunchedEffect(uiState.pendingUpdateDownloadUrl) {
        val url = uiState.pendingUpdateDownloadUrl
        if (!url.isNullOrBlank()) {
            onConsumePendingUpdateDownload()
            onStartInAppUpdate(url)
        }
    }

    LaunchedEffect(scrollToSpeakerTrigger) {
        if (scrollToSpeakerTrigger > 0) {
            selectedCategory = SettingsCategory.VOICE
            delay(220L)
            speakerSectionRequester.bringIntoView()
        }
    }

    LaunchedEffect(openUpdatesTrigger) {
        if (openUpdatesTrigger > 0) {
            selectedCategory = SettingsCategory.UPDATES
            onConsumeOpenUpdates()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                val forward = targetState != null
                (slideInHorizontally(JarvisMotion.PanelSpringOffset) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(170))) togetherWith
                    (slideOutHorizontally(JarvisMotion.PanelSpringOffset) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(140)))
            },
            label = "settings_hub_transition",
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
        ) { activeCategory ->
            if (activeCategory == null) {
                // First page: ONLY category cards with preserved LazyListState scroll position
                LazyColumn(
                    state = hubListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_hub_list"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            IconButton(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "SETTINGS_BACK",
                                        screen = "Settings",
                                        source = "Settings > Hub Header"
                                    )
                                    onBack()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_hub_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = androidx.compose.ui.res.stringResource(com.example.R.string.settings_back_to_home),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = strings.settingsTitle,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.example.R.string.settings_hub_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    // v2.65 Prominent toggle at the very top of Settings: Listen for wake word outside the app
                    item(key = "settings_wake_outside_app_top_card") {
                        val micGrantedTop = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        val notifGrantedTop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        } else {
                            true
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .refGlassCard(
                                    shape = RoundedCornerShape(24.dp),
                                    borderColor = if (uiState.wakeWordEnabled) EmeraldOk.copy(alpha = 0.55f) else JarvisGlassPalette.CardBorder,
                                    elevation = 0.dp
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(com.example.R.string.wake_outside_app_title),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = TextPrimary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(com.example.R.string.wake_outside_app_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    val triggerWordList = remember(uiState.customWakeWords) {
                                        val defaults = listOf("হেই মায়া", "মায়া", "হেই জারভিস", "জারভিস")
                                        (defaults + uiState.customWakeWords.map { it.trim() }.filter { it.isNotEmpty() })
                                            .distinct()
                                            .joinToString(", ") { "\"$it\"" }
                                    }
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(
                                            com.example.R.string.wake_trigger_words_fmt,
                                            triggerWordList
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanPulse.copy(alpha = 0.9f),
                                        modifier = Modifier.testTag("settings_wake_trigger_words_text")
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(
                                            if (uiState.wakeWordEnabled && micGrantedTop && notifGrantedTop) {
                                                com.example.R.string.wake_outside_app_status_on
                                            } else {
                                                com.example.R.string.wake_outside_app_status_off
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.wakeWordEnabled && micGrantedTop && notifGrantedTop) EmeraldOk else TextSecondary.copy(alpha = 0.8f)
                                    )
                                }
                                Switch(
                                    checked = uiState.wakeWordEnabled,
                                    onCheckedChange = { enabled ->
                                        val allGranted = micGrantedTop && notifGrantedTop
                                        if (enabled && !allGranted) {
                                            onShowMessage(AppStrings.get(uiState.language, com.example.R.string.wake_permissions_missing_banner))
                                        }
                                        onToggleWakeWord(enabled, allGranted) {
                                            val perms = buildList {
                                                add(Manifest.permission.RECORD_AUDIO)
                                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                            }.toTypedArray()
                                            wakeMicPermissionLauncher.launch(perms)
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = BgObsidian,
                                        checkedTrackColor = EmeraldOk
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_top_wake_outside_app_switch")
                                )
                            }
                        }
                    }
                    // v2.57 Quick Controls glass card matching Ref 1: Language, App Icon, Maya Bubble Size, Memory Hub
                    item(key = "settings_quick_appearance_card") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .refGlassCard(
                                    shape = RoundedCornerShape(24.dp),
                                    borderColor = JarvisGlassPalette.CardBorder,
                                    elevation = 0.dp
                                )
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(
                                        com.example.R.string.settings_quick_appearance_title
                                    ),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = TextPrimary
                                )
                                Spacer(Modifier.height(14.dp))

                                // 1. Language switch inside sleek outer capsule (Ref 1)
                                Text(
                                    text = strings.languageSection,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x55122029))
                                        .border(1.dp, JarvisGlassPalette.CardBorderSoft, RoundedCornerShape(999.dp))
                                        .padding(3.dp)
                                        .testTag("settings_quick_lang_switch"),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    AppLanguage.entries.forEach { lang ->
                                        val selected = lang == uiState.language
                                        val langInteraction = remember { MutableInteractionSource() }
                                        val shortLabel = if (lang == AppLanguage.BENGALI) {
                                            strings.langSwitchBn
                                        } else {
                                            strings.langSwitchEn
                                        }
                                        Surface(
                                            onClick = {
                                                JarvisTerminalLog.recordUiTap(
                                                    action = "LANGUAGE_SWITCH",
                                                    screen = "Settings",
                                                    source = "Settings > Quick Appearance",
                                                    detail = "lang=${lang.code}"
                                                )
                                                onSelectLanguage(lang)
                                            },
                                            interactionSource = langInteraction,
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (selected) JarvisGlassPalette.ActiveCyanFill else Color.Transparent,
                                            border = if (selected) {
                                                BorderStroke(1.3.dp, JarvisGlassPalette.ActiveCyanBorder)
                                            } else null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .springPressScale(langInteraction, 0.96f)
                                                .let { base ->
                                                    if (selected) {
                                                        base.shadow(2.dp, RoundedCornerShape(999.dp), spotColor = JarvisGlassPalette.ShadowCyanSpot)
                                                    } else base
                                                }
                                                .testTag("settings_quick_lang_${lang.code}")
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                Text(
                                                    text = "$shortLabel • ${lang.displayName}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) Color.White else TextPrimary.copy(alpha = 0.85f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                // 2. App Icon Choice (4 glass tiles with glowing cyan border on selected)
                                Text(
                                    text = androidx.compose.ui.res.stringResource(
                                        com.example.R.string.app_icon_section_title
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_app_icon_row"),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val iconMeta = listOf(
                                        com.example.model.AppIconChoice.CLASSIC to com.example.R.string.app_icon_classic,
                                        com.example.model.AppIconChoice.HOLOGRAM to com.example.R.string.app_icon_hologram,
                                        com.example.model.AppIconChoice.ORBIT to com.example.R.string.app_icon_orbit,
                                        com.example.model.AppIconChoice.MINIMAL to com.example.R.string.app_icon_minimal
                                    )
                                    iconMeta.forEach { (choice, labelRes) ->
                                        val selected = uiState.appIconChoice == choice
                                        val iconInteraction = remember { MutableInteractionSource() }
                                        Surface(
                                            onClick = {
                                                JarvisTerminalLog.recordUiTap(
                                                    action = "APP_ICON_SELECT",
                                                    screen = "Settings",
                                                    source = "Settings > Quick Appearance",
                                                    detail = "icon=${choice.id}"
                                                )
                                                onSelectAppIcon(choice)
                                            },
                                            interactionSource = iconInteraction,
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (selected) JarvisGlassPalette.ActiveCyanFill else Color(0x661C2E39),
                                            border = BorderStroke(
                                                width = if (selected) 1.6.dp else 1.dp,
                                                color = if (selected) JarvisGlassPalette.ActiveCyanBorder else JarvisGlassPalette.CardBorderSoft
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .springPressScale(iconInteraction, 0.92f)
                                                .let { base ->
                                                    if (selected) {
                                                        base.shadow(2.dp, RoundedCornerShape(16.dp), spotColor = JarvisGlassPalette.ShadowCyanSpot)
                                                    } else base
                                                }
                                                .testTag("app_icon_choice_${choice.id}")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                com.example.ui.components.JarvisAppIconBadge(
                                                    choice = choice,
                                                    contentDescription = androidx.compose.ui.res.stringResource(labelRes),
                                                    size = 38.dp
                                                )
                                                Text(
                                                    text = androidx.compose.ui.res.stringResource(labelRes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (selected) Color.White else TextSecondary,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                // 3. Maya Avatar Bubble Size (segmented capsule + glowing cyan slider)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(
                                            com.example.R.string.maya_bubble_size_title
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(
                                            com.example.R.string.maya_bubble_size_value_fmt,
                                            uiState.mayaBubbleSizeDp.roundToInt()
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = JarvisGlassPalette.CyanGlow,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("maya_bubble_size_value")
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x55122029))
                                        .border(1.dp, JarvisGlassPalette.CardBorderSoft, RoundedCornerShape(999.dp))
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        com.example.model.MayaBubbleDefaults.SMALL_SIZE_DP to com.example.R.string.maya_bubble_size_small,
                                        com.example.model.MayaBubbleDefaults.LARGE_SIZE_DP to com.example.R.string.maya_bubble_size_large
                                    ).forEach { (presetDp, labelRes) ->
                                        val isNear = kotlin.math.abs(uiState.mayaBubbleSizeDp - presetDp) <= 8f
                                        val presetInteraction = remember { MutableInteractionSource() }
                                        Surface(
                                            onClick = {
                                                JarvisTerminalLog.recordUiTap(
                                                    action = "BUBBLE_SIZE_PRESET",
                                                    screen = "Settings",
                                                    source = "Settings > Quick Appearance",
                                                    detail = "dp=${presetDp.roundToInt()}"
                                                )
                                                onUpdateMayaBubbleSize(presetDp)
                                            },
                                            interactionSource = presetInteraction,
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (isNear) Color(0xCC3B5566) else Color.Transparent,
                                            border = if (isNear) BorderStroke(1.dp, JarvisGlassPalette.PillBorder) else null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .springPressScale(presetInteraction, 0.96f)
                                                .testTag("maya_bubble_preset_${presetDp.roundToInt()}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = androidx.compose.ui.res.stringResource(labelRes),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (isNear) Color.White else TextSecondary,
                                                    fontWeight = if (isNear) FontWeight.SemiBold else FontWeight.Medium,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                Slider(
                                    value = uiState.mayaBubbleSizeDp.coerceIn(
                                        com.example.model.MayaBubbleDefaults.MIN_SIZE_DP,
                                        com.example.model.MayaBubbleDefaults.MAX_SIZE_DP
                                    ),
                                    onValueChange = onUpdateMayaBubbleSize,
                                    valueRange = com.example.model.MayaBubbleDefaults.MIN_SIZE_DP..com.example.model.MayaBubbleDefaults.MAX_SIZE_DP,
                                    colors = SliderDefaults.colors(
                                        thumbColor = JarvisGlassPalette.CyanGlow,
                                        activeTrackColor = JarvisGlassPalette.CyanGlow,
                                        inactiveTrackColor = Color(0x55223846)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("maya_bubble_size_slider")
                                )
                                Text(
                                    text = androidx.compose.ui.res.stringResource(
                                        com.example.R.string.maya_bubble_drag_hint
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary.copy(alpha = 0.80f)
                                )

                                Spacer(Modifier.height(14.dp))

                                // 4. Memory Hub glass row matching Ref 1
                                val memRowInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "MEMORY_HUB_OPEN",
                                            screen = "Settings",
                                            source = "Settings > Quick Appearance"
                                        )
                                        onOpenMemoryHub()
                                    },
                                    interactionSource = memRowInteraction,
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0x55203542),
                                    border = BorderStroke(1.dp, JarvisGlassPalette.CardBorderSoft),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .springPressScale(memRowInteraction, 0.97f)
                                        .testTag("settings_open_memory_hub_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(JarvisGlassPalette.IconTileTint),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = JarvisIcons.Psychology,
                                                contentDescription = null,
                                                tint = JarvisGlassPalette.CyanGlow,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(
                                                    com.example.R.string.settings_open_memory_hub
                                                ),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(
                                                    com.example.R.string.settings_open_memory_hub_desc
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary.copy(alpha = 0.85f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(JarvisGlassPalette.BadgePillFill),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${uiState.memoryNotes.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = JarvisGlassPalette.CyanGlow
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = TextSecondary.copy(alpha = 0.72f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // v2.57 Grouped category glass card with hairline dividers matching Ref 1
                    item(key = "settings_categories_grouped_card") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .refGlassCard(
                                    shape = RoundedCornerShape(24.dp),
                                    borderColor = JarvisGlassPalette.CardBorder,
                                    elevation = 0.dp
                                )
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val allCategories = SettingsCategory.entries
                                allCategories.forEachIndexed { idx, category ->
                                    val badge = when (category) {
                                        SettingsCategory.DIAGNOSTICS -> if (crashAnrEventCount > 0) "$crashAnrEventCount" else null
                                        SettingsCategory.PERMISSIONS -> {
                                            val missing = readAppPermissionStatus(context, uiState.musicFolderUri).missingCount
                                            if (missing > 0) "$missing" else null
                                        }
                                        SettingsCategory.CAPABILITIES -> "${uiState.capabilities.count { it.status == com.example.domain.CapabilityStatus.ENABLED }}/${uiState.capabilities.size.coerceAtLeast(12)}"
                                        SettingsCategory.SKILLS -> if (installedSkills.any { it.enabled }) "${installedSkills.count { it.enabled }}" else null
                                        SettingsCategory.MUSIC -> if (uiState.musicSavedUrls.isNotEmpty() || uiState.localMusicTracks.isNotEmpty()) "${uiState.musicSavedUrls.size + uiState.localMusicTracks.size}" else null
                                        SettingsCategory.UPDATES -> if (
                                            uiState.updateCheckResult is UpdateCheckResult.UpdateAvailable ||
                                            apkUpdateState is ApkUpdateUiState.ReadyToInstall ||
                                            apkUpdateState is ApkUpdateUiState.NeedsInstallPermission ||
                                            apkUpdateState is ApkUpdateUiState.Downloading
                                        ) {
                                            androidx.compose.ui.res.stringResource(com.example.R.string.update_badge_new)
                                        } else {
                                            null
                                        }
                                        else -> null
                                    }
                                    SettingsCategoryRow(
                                        category = category,
                                        badgeText = badge,
                                        onClick = {
                                            JarvisTerminalLog.recordUiTap(
                                                action = "SETTINGS_CATEGORY_OPEN",
                                                screen = "Settings",
                                                source = "Settings > Hub",
                                                detail = "cat=${category.name}"
                                            )
                                            selectedCategory = category
                                        }
                                    )
                                    if (idx < allCategories.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                                            thickness = 0.8.dp,
                                            color = JarvisGlassPalette.DividerSubtle
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "settings_legal_support_card") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .refGlassCard(
                                    shape = RoundedCornerShape(24.dp),
                                    borderColor = JarvisGlassPalette.CardBorder,
                                    elevation = 0.dp
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(com.example.R.string.settings_support_section_title),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = CyanPulse
                                )
                                Surface(
                                    onClick = onOpenTerms,
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0x55203542),
                                    border = BorderStroke(1.dp, JarvisGlassPalette.CardBorderSoft),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("settings_open_terms_row")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(com.example.R.string.terms_open_row_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(com.example.R.string.terms_open_row_desc),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                        Icon(
                                            imageVector = JarvisIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { showIssueReportDialog = true },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0x55203542),
                                    border = BorderStroke(1.dp, JarvisGlassPalette.CardBorderSoft),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("settings_report_issue_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(com.example.R.string.report_issue_button),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = androidx.compose.ui.res.stringResource(com.example.R.string.report_issue_row_desc),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                        Icon(
                                            imageVector = JarvisIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                JarvisTerminalLog.recordUiTap(
                                    action = "SETTINGS_CATEGORY_BACK",
                                    screen = "Settings",
                                    source = "Settings > ${activeCategory.name}"
                                )
                                onBack()
                            },
                            modifier = Modifier.testTag("settings_back_to_hub_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = androidx.compose.ui.res.stringResource(com.example.R.string.settings_back_to_hub),
                                tint = TextPrimary
                            )
                        }
                        Text(
                            text = androidx.compose.ui.res.stringResource(activeCategory.titleRes),
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                    }

                    if (activeCategory == SettingsCategory.MUSIC) {
                        SettingsMusicPage(
                            uiState = uiState,
                            onPickMusicFolder = {
                                try {
                                    com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.musicFolder", "folder")
                                    musicFolderPickerLauncher.launch(null)
                                } catch (t: Throwable) {
                                    com.example.music.FilePickAndPermissionLogger.logPickError("Settings.musicFolder", t)
                                    onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                                }
                            },
                            onClearMusicFolder = onClearMusicFolder,
                            onPlayLocalTrack = onPlayLocalTrack,
                            onStopAllMusic = onStopAllMusic,
                            onOpenNotificationAccess = onOpenNotificationAccess,
                            onRefreshNotificationAccess = onRefreshCapabilitiesAndMusic,
                            onPauseSecondsChange = onMusicPauseSecondsChange,
                            onMuteMicDuringAdsChange = onMusicMuteMicDuringAdsChange,
                            onAddMusicUrl = onAddMusicSavedUrl,
                            onRemoveMusicUrl = onRemoveMusicSavedUrl,
                            onOpenMusicUrl = onOpenMusicSavedUrl
                        )
                    }

                    if (activeCategory == SettingsCategory.CAPABILITIES) {
                        SettingsCapabilitiesPage(
                            capabilities = uiState.capabilities,
                            isBangla = uiState.language == AppLanguage.BENGALI,
                            onRefresh = onRefreshCapabilitiesAndMusic
                        )
                    }

                    if (activeCategory == SettingsCategory.PERMISSIONS) {
                        PermissionsSettingsSection(
                            language = uiState.language,
                            savedMusicFolderUri = uiState.musicFolderUri,
                            onPickMusicFolderUri = onPickMusicFolderUri,
                            onShowMessage = onShowMessage
                        )
                    }

                    if (activeCategory == SettingsCategory.LANGUAGE) {
            // 1. Language Selector (EN | বাং)
            SettingsSectionCard(title = strings.languageSection) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_lang_switch"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = lang == uiState.language
                        val shortLabel = if (lang == AppLanguage.BENGALI) strings.langSwitchBn else strings.langSwitchEn
                        Surface(
                            onClick = { onSelectLanguage(lang) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) CyanPulse.copy(alpha = 0.18f) else SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("lang_${lang.code}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "$shortLabel • ${lang.displayName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) CyanPulse else TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 2. Top 50 AI Models & Websites + Quick Provider Grid
            SettingsSectionCard(title = strings.top50SectionTitle) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${strings.websiteLabel}: ${activePlatform.websiteName} (${activePlatform.websiteDomain})",
                            style = MaterialTheme.typography.titleSmall,
                            color = CyanPulse
                        )
                        Text(
                            text = "${strings.modelInputLabel}: ${uiState.activeModel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { showTop50Dialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("browse_top50_models_button")
                ) {
                    Text(strings.browseTop50Button)
                }
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AiProvider.entries.chunked(2).forEach { rowProviders ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowProviders.forEach { provider ->
                                val isActive = provider == activeProvider
                                val hasKey = if (provider == activeProvider) {
                                    uiState.hasActiveKey
                                } else {
                                    uiState.hasKeyByProvider[provider] == true
                                }
                                Surface(
                                    onClick = { onSelectProvider(provider) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isActive) CyanPulse.copy(alpha = 0.18f) else SurfaceElevated,
                                    border = androidx.compose.foundation.BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) CyanPulse else BorderSubtle
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_provider_${provider.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = provider.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (isActive) CyanPulse else TextPrimary
                                            )
                                            if (isActive) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = strings.activeBadge,
                                                    tint = CyanPulse,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(if (hasKey) EmeraldOk else AmberWarn)
                                            )
                                            Text(
                                                text = if (hasKey) strings.apiKeySavedBadge else strings.apiKeyMissingBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (hasKey) EmeraldOk else AmberWarn
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Per-Website / Per-Provider API Key Input (On-Device Encrypted)
            SettingsSectionCard(
                title = "${activePlatform.websiteName} — ${strings.apiKeySection}"
            ) {
                Text(
                    text = "${strings.websiteLabel}: ${activePlatform.websiteName} (${activePlatform.websiteDomain})",
                    style = MaterialTheme.typography.labelMedium,
                    color = SkyAccent
                )
                Spacer(Modifier.height(8.dp))
                // Big one-tap button to open the selected website's official API key page
                OutlinedButton(
                    onClick = {
                        openExternalUrl(context, activePlatform.apiKeyUrl)
                    },
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("open_official_key_page_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.OpenInNew,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = String.format(strings.getOfficialApiKey, activePlatform.websiteName),
                        color = CyanPulse,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.getOfficialApiKeyHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(12.dp))

                val maskedKey = uiState.activeKeyMask
                if (maskedKey.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldOk.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.apiKeySavedBadge}: $maskedKey",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldOk
                            )
                            IconButton(
                                onClick = { onRemoveApiKey(activeProvider) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("remove_key_button")
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.DeleteOutline,
                                    contentDescription = strings.clearKey,
                                    tint = RoseAlert
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    placeholder = { Text(activePlatform.keyHint) },
                    singleLine = true,
                    visualTransformation = if (showKeyPlaintext) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    leadingIcon = {
                        IconButton(
                            onClick = {
                                openExternalUrl(context, activePlatform.apiKeyUrl)
                            }
                        ) {
                            Icon(
                                imageVector = JarvisIcons.OpenInNew,
                                contentDescription = String.format(
                                    strings.getOfficialApiKey,
                                    activePlatform.websiteName
                                ),
                                tint = CyanPulse
                            )
                        }
                    },
                    trailingIcon = {
                        IconButton(onClick = { showKeyPlaintext = !showKeyPlaintext }) {
                            Icon(
                                imageVector = if (showKeyPlaintext) {
                                    JarvisIcons.VisibilityOff
                                } else {
                                    JarvisIcons.Visibility
                                },
                                contentDescription = "Toggle key visibility",
                                tint = TextSecondary
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnKeyboard()
                        .testTag("api_key_input")
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboard.getText()?.text?.trim().orEmpty()
                            if (clipText.isNotEmpty()) {
                                keyDraft = clipText
                            }
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("paste_key_button")
                    ) {
                        Icon(
                            imageVector = JarvisIcons.ContentPaste,
                            contentDescription = null,
                            tint = SkyAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.pasteKey, color = TextPrimary)
                    }

                    Button(
                        onClick = {
                            if (keyDraft.isNotBlank()) {
                                onSaveApiKey(activeProvider, keyDraft)
                                keyDraft = ""
                            }
                        },
                        enabled = keyDraft.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp)
                            .testTag("save_key_button")
                    ) {
                        Text(strings.saveKey)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = EmeraldOk,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = strings.deviceOnlySecurityNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // 4. Model Selector (Presets + Top 50 Catalog + Editable Model ID + Custom Base URL)
            SettingsSectionCard(title = strings.modelSection) {
                val catalogPresets = remember(activeProvider) {
                    TopModelsCatalog.top50.filter { it.provider == activeProvider }.take(12)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    catalogPresets.forEach { preset ->
                        val selected = modelDraft == preset.modelId &&
                            (activeProvider != AiProvider.CUSTOM || uiState.customBaseUrl.equals(preset.baseUrl, ignoreCase = true))
                        FilterChip(
                            selected = selected,
                            onClick = {
                                modelDraft = preset.modelId
                                onSelectCatalogModel(preset)
                            },
                            label = {
                                Text(
                                    text = if (activeProvider == AiProvider.CUSTOM) {
                                        "#${preset.rank} ${preset.displayName}"
                                    } else {
                                        preset.modelId
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanPulse.copy(alpha = 0.22f),
                                selectedLabelColor = CyanPulse,
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text(strings.modelInputLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .bringIntoViewOnKeyboard()
                            .testTag("model_name_input")
                    )

                    Button(
                        onClick = { onUpdateModel(activeProvider, modelDraft) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("save_model_button")
                    ) {
                        Text(strings.save)
                    }
                }

                if (activeProvider == AiProvider.CUSTOM) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customUrlDraft,
                            onValueChange = { customUrlDraft = it },
                            label = { Text(strings.customBaseUrlLabel) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanPulse,
                                unfocusedBorderColor = BorderSubtle,
                                focusedContainerColor = SurfaceElevated,
                                unfocusedContainerColor = SurfaceElevated,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .bringIntoViewOnKeyboard()
                                .testTag("custom_base_url_input")
                        )

                        Button(
                            onClick = { onUpdateCustomBaseUrl(customUrlDraft) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SkyAccent,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("save_custom_url_button")
                        ) {
                            Text(strings.save)
                        }
                    }
                }
            }

            // 5. Voice & Live Audio Options
                    } // end LANGUAGE

                    if (activeCategory == SettingsCategory.VOICE) {
            SettingsSectionCard(title = strings.voiceOptionsSection) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = strings.geminiLiveLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = strings.geminiLiveDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        val badgeColor = when {
                            !uiState.useGeminiLive -> TextMuted
                            uiState.isOnline -> EmeraldOk
                            else -> AmberWarn
                        }
                        val badgeLabel = when {
                            !uiState.useGeminiLive -> strings.switchOffFallbackBadge
                            uiState.isOnline -> "${strings.liveModeOnlineBadge} (${uiState.networkLabel})"
                            else -> strings.offlineFallbackBadge
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = badgeColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Switch(
                        checked = uiState.useGeminiLive,
                        onCheckedChange = onToggleGeminiLive,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = CyanPulse
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_gemini_live")
                    )
                }

                Spacer(Modifier.height(14.dp))

                val offlineModelStates by com.example.jarvis.offline.OfflineModelDownloadBus.states.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { onRefreshOfflineModels() }
                com.example.jarvis.offline.OfflineModelsSettingsCard(
                    offlineModeEnabled = uiState.offlineModeEnabled,
                    offlineWifiOnly = uiState.offlineWifiOnly,
                    isBengali = uiState.language == AppLanguage.BENGALI,
                    modelStates = offlineModelStates,
                    customUrls = mapOf(
                        com.example.jarvis.offline.OfflineComponentType.ASR to uiState.offlineAsrUrl,
                        com.example.jarvis.offline.OfflineComponentType.TTS to uiState.offlineTtsUrl
                    ),
                    customSha256s = mapOf(
                        com.example.jarvis.offline.OfflineComponentType.ASR to uiState.offlineAsrSha256,
                        com.example.jarvis.offline.OfflineComponentType.TTS to uiState.offlineTtsSha256
                    ),
                    onToggleOfflineMode = onToggleOfflineMode,
                    onToggleWifiOnly = onToggleOfflineWifiOnly,
                    onDownloadModel = onDownloadOfflineModel,
                    onCancelDownload = onCancelOfflineModelDownload,
                    onDeleteModel = onDeleteOfflineModel,
                    onImportModel = onImportOfflineModel,
                    onSaveCustomSource = onSaveCustomOfflineModelSource
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.wake_on_call_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.wake_on_call_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            val micGranted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            val notifGranted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                            } else {
                                true
                            }
                            val allGranted = micGranted && notifGranted
                            onToggleWakeWord(enabled, allGranted) {
                                val perms = buildList {
                                    add(Manifest.permission.RECORD_AUDIO)
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray()
                                wakeMicPermissionLauncher.launch(perms)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = EmeraldOk
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_wake_word")
                    )
                }

                Spacer(Modifier.height(14.dp))

                WakeAndIndicatorSettingsSection(
                    language = uiState.language,
                    customWakeWords = uiState.customWakeWords,
                    activeIndicatorEnabled = uiState.activeIndicatorEnabled,
                    todayUsageCount = uiState.todayUsageCount,
                    recentUsageDays = uiState.recentUsageDays,
                    onAddWakeWord = onAddWakeWord,
                    onRemoveWakeWord = onRemoveWakeWord,
                    onResetWakeWords = onResetWakeWords,
                    onToggleActiveIndicator = onToggleActiveIndicator,
                    onClearLocalUsage = onClearLocalUsage
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = strings.autoSpeakLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = strings.autoSpeakDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.autoSpeakReplies,
                        onCheckedChange = onToggleAutoSpeak,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = CyanPulse
                        ),
                        modifier = Modifier.testTag("toggle_auto_speak")
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_jarvis_voice_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = strings.voiceStyleDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    JarvisVoice.entries.forEach { voice ->
                        val selected = uiState.selectedVoice == voice
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectVoice(voice) },
                            label = {
                                Text(
                                    text = voice.displayLabel(uiState.language),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanPulse.copy(alpha = 0.22f),
                                selectedLabelColor = CyanPulse,
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary
                            ),
                            modifier = Modifier.testTag("voice_chip_${voice.apiVoiceName}")
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onPreviewVoice,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("preview_voice_button")
                ) {
                    Text(
                        text = strings.previewVoiceButton,
                        color = CyanPulse,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // 5b. Only My Voice (On-Device Speaker Verification)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(speakerSectionRequester)
                    .testTag("settings_only_my_voice_section")
            ) {
            SettingsSectionCard(title = strings.speakerVerificationSection) {
                val verification = uiState.speakerVerification
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = strings.onlyMyVoiceLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = strings.onlyMyVoiceDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        val statusColor = if (verification.hasVoiceprint) EmeraldOk else AmberWarn
                        val statusText = if (verification.hasVoiceprint) {
                            String.format(strings.voiceprintEnrolledBadge, verification.enrolledPhraseCount)
                        } else {
                            strings.voiceprintNotEnrolledBadge
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = statusColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Switch(
                        checked = verification.enabled,
                        onCheckedChange = onToggleOnlyMyVoice,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = CyanPulse
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_only_my_voice")
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (verification.isModelPresent) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldOk.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.Shield,
                                contentDescription = null,
                                tint = EmeraldOk,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = String.format(
                                    java.util.Locale.US,
                                    strings.modelSavedInsideAppBadge,
                                    verification.modelAssetName ?: "speaker_embedding.onnx",
                                    verification.modelSizeMb.coerceAtLeast(0.1f)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldOk
                            )
                        }
                    }
                } else {
                    val missingPackPrompt = uiState.missingResourcePrompt
                    if (missingPackPrompt != null) {
                        val missingName = if (uiState.language == AppLanguage.BENGALI) {
                            missingPackPrompt.titleBn
                        } else {
                            missingPackPrompt.titleEn
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = RoseAlert.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = strings.missingResourceTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RoseAlert
                                )
                                Text(
                                    text = String.format(strings.missingResourcePromptFormat, missingName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(
                        onClick = onDownloadSpeakerModel,
                        enabled = !verification.isDownloadingModel,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_download_onnx_button")
                    ) {
                        Icon(
                            imageVector = JarvisIcons.CloudDownload,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (verification.isDownloadingModel) {
                                val pct = verification.downloadProgress?.let { (it * 100f).toInt() }
                                if (pct != null) "${strings.downloadingModelLabel} ($pct%)" else strings.downloadingModelLabel
                            } else {
                                strings.downloadModelButton
                            },
                            color = AmberWarn
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onDismissMissingResource()
                            onOpenResourceManager()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_missing_go_resource_manager_button")
                    ) {
                        Icon(
                            imageVector = JarvisIcons.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.goToResourceManagerButton)
                    }
                }

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = onOpenEnrollment,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("open_voice_enrollment_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.RecordVoiceOver,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (verification.hasVoiceprint) {
                            strings.manageVoiceprintButton
                        } else {
                            strings.enrollVoiceButton
                        }
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.similarityThresholdLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = String.format(java.util.Locale.US, "%.2f", verification.threshold),
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanPulse
                    )
                }
                Slider(
                    value = verification.threshold,
                    onValueChange = onUpdateSpeakerThreshold,
                    valueRange = 0.35f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = CyanPulse,
                        activeTrackColor = CyanPulse,
                        inactiveTrackColor = SurfaceElevated
                    ),
                    modifier = Modifier.testTag("speaker_threshold_slider")
                )

                // Debug line visible ONLY in Settings for threshold tuning
                val lastScore = verification.lastSimilarityScore
                val debugLine = if (lastScore != null) {
                    val outcome = if (verification.lastAccepted == true) "ACCEPTED" else "IGNORED"
                    String.format(java.util.Locale.US, strings.debugScoreLabel, lastScore, outcome)
                } else {
                    strings.debugScoreEmpty
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = debugLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (verification.lastAccepted) {
                                true -> EmeraldOk
                                false -> RoseAlert
                                null -> TextSecondary
                            },
                            modifier = Modifier.testTag("speaker_debug_score_text")
                        )
                        verification.lastStatusNote?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                if (verification.hasVoiceprint && uiState.lastEnrolledVersionCode < BuildConfig.VERSION_CODE) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberWarn.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.reEnrollUpdateBannerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarn
                            )
                            Text(
                                text = strings.reEnrollUpdateBannerDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.noiseSuppressionTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = strings.noiseSuppressionDesc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.noiseSuppressionEnabled,
                                onCheckedChange = onToggleNoiseSuppression,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgObsidian,
                                    checkedTrackColor = CyanPulse
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("noise_suppression_switch")
                            )
                        }
                        Text(
                            text = strings.noiseSuppressionVoiceNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_barge_in_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_barge_in_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.bargeInEnabled,
                                onCheckedChange = onToggleBargeIn,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgObsidian,
                                    checkedTrackColor = CyanPulse
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("barge_in_switch")
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_crowd_mode_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (uiState.crowdModeEnabled) AmberWarn else TextPrimary
                                )
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_crowd_mode_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.crowdModeEnabled,
                                onCheckedChange = onToggleCrowdMode,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgObsidian,
                                    checkedTrackColor = AmberWarn
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("crowd_mode_switch")
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_weak_internet_clear_voice_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (uiState.weakInternetClearVoiceEnabled) EmeraldOk else TextPrimary
                                )
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_weak_internet_clear_voice_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.weakInternetClearVoiceEnabled,
                                onCheckedChange = onToggleWeakInternetClearVoice,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgObsidian,
                                    checkedTrackColor = EmeraldOk
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("weak_internet_clear_voice_switch")
                            )
                        }
                    }
                }

                if (verification.hasVoiceprint) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = String.format(strings.adaptationCountLabel, verification.adaptationCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyAccent,
                        modifier = Modifier.testTag("settings_adaptation_count_text")
                    )
                    if (verification.isDriftLocked) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.driftLockedWarning,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onResetLearnedVoiceprint,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("settings_reset_learned_voiceprint_button")
                    ) {
                        Text(strings.resetLearnedVoiceprintButton, color = AmberWarn)
                    }
                }
            }
            }

            // 5b-1b. Floating Overlay Orb (v2.23)
            if (showOverlayPermDialog) {
                AlertDialog(
                    onDismissRequest = { showOverlayPermDialog = false },
                    containerColor = SurfaceElevated,
                    title = {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_perm_title),
                            color = TextPrimary
                        )
                    },
                    text = {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_perm_desc),
                            color = TextSecondary
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showOverlayPermDialog = false
                                openOverlaySettings()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            modifier = Modifier.testTag("floating_orb_dialog_grant_button")
                        ) {
                            Text(AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_grant_perm_button))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showOverlayPermDialog = false }) {
                            Text(strings.cancel, color = TextSecondary)
                        }
                    }
                )
            }

                    } // end VOICE

                    if (activeCategory == SettingsCategory.MAYA) {
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_section)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_master_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_toggle_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.floatingOrbEnabled && hasOverlayPermission,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !FloatingOrbBus.canDrawOverlays(context)) {
                                hasOverlayPermission = false
                                showOverlayPermDialog = true
                            } else {
                                onToggleFloatingOrb(wantEnable)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = CyanPulse
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("floating_orb_switch")
                    )
                }

                Spacer(Modifier.height(8.dp))

                Surface(
                    color = if (hasOverlayPermission) {
                        EmeraldOk.copy(alpha = 0.14f)
                    } else {
                        AmberWarn.copy(alpha = 0.14f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (hasOverlayPermission) EmeraldOk.copy(alpha = 0.4f) else AmberWarn.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                if (hasOverlayPermission) {
                                    com.example.R.string.str_floating_orb_perm_granted_badge
                                } else {
                                    com.example.R.string.str_floating_orb_perm_missing_badge
                                }
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasOverlayPermission) EmeraldOk else AmberWarn,
                            modifier = Modifier.weight(1f)
                        )
                        if (!hasOverlayPermission) {
                            OutlinedButton(
                                onClick = { showOverlayPermDialog = true },
                                border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("floating_orb_grant_permission_button")
                            ) {
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_floating_orb_grant_perm_button
                                    ),
                                    color = AmberWarn,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Size slider + live scaled preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_size_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = AppStrings.get(
                            uiState.language,
                            com.example.R.string.str_floating_orb_size_value,
                            uiState.floatingOrbSizeDp.roundToInt()
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanPulse,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("floating_orb_size_value_text")
                    )
                }

                Slider(
                    value = uiState.floatingOrbSizeDp.coerceIn(
                        FloatingOrbState.MIN_SIZE_DP,
                        FloatingOrbState.MAX_SIZE_DP
                    ),
                    onValueChange = onUpdateFloatingOrbSize,
                    valueRange = FloatingOrbState.MIN_SIZE_DP..FloatingOrbState.MAX_SIZE_DP,
                    colors = SliderDefaults.colors(
                        thumbColor = CyanPulse,
                        activeTrackColor = CyanPulse,
                        inactiveTrackColor = BorderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("floating_orb_size_slider")
                )

                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_size_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )

                Spacer(Modifier.height(12.dp))

                // Live visual preview with Cyan Blue (normal) and Red (voice mismatch) legend
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val previewDp = (uiState.floatingOrbSizeDp * 0.55f).coerceIn(24f, 52f).dp
                        Canvas(modifier = Modifier.size(previewDp)) {
                            val r = size.minDimension / 2f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color.White, CyanPulse, SkyAccent.copy(alpha = 0.25f), Color.Transparent)
                                ),
                                radius = r
                            )
                            drawCircle(
                                color = CyanPulse,
                                radius = r * 0.72f,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_color_legend_cyan),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                            lineHeight = 14.sp
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val previewDp = (uiState.floatingOrbSizeDp * 0.55f).coerceIn(24f, 52f).dp
                        Canvas(modifier = Modifier.size(previewDp)) {
                            val r = size.minDimension / 2f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color.White, RoseAlert, RoseAlert.copy(alpha = 0.25f), Color.Transparent)
                                ),
                                radius = r
                            )
                            drawCircle(
                                color = RoseAlert,
                                radius = r * 0.72f,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_color_legend_red),
                            style = MaterialTheme.typography.labelSmall,
                            color = RoseAlert,
                            lineHeight = 14.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_floating_orb_drag_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            // 5b-1b. Maya Persona & Voice (Google TTS default, ElevenLabs optional, animated portrait)
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_maya_section_title)
            ) {
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_section_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))

                // Animated Portrait preview + Change/Reset buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MayaAnimatedPortrait(
                        voiceState = uiState.voiceState,
                        amplitude = uiState.audioAmplitude,
                        customPortraitPath = uiState.mayaConfig.portraitPath,
                        contentDescriptionText = AppStrings.get(uiState.language, com.example.R.string.str_maya_portrait_desc),
                        size = 86.dp,
                        onClick = {
                            try {
                                com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.mayaPortrait", "image")
                                mayaPortraitPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            } catch (t: Throwable) {
                                com.example.music.FilePickAndPermissionLogger.logPickError("Settings.mayaPortrait", t)
                                onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                            }
                        }
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_maya_character_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_maya_character_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    try {
                                        com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.mayaPortrait", "image")
                                        mayaPortraitPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    } catch (t: Throwable) {
                                        com.example.music.FilePickAndPermissionLogger.logPickError("Settings.mayaPortrait", t)
                                        onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanPulse,
                                    contentColor = BgObsidian
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("maya_change_portrait_button")
                            ) {
                                Text(
                                    AppStrings.get(uiState.language, com.example.R.string.str_maya_portrait_change_button),
                                    maxLines = 1
                                )
                            }
                            if (uiState.mayaConfig.portraitPath.isNotBlank()) {
                                OutlinedButton(
                                    onClick = onResetMayaPortrait,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("maya_reset_portrait_button")
                                ) {
                                    Text(
                                        AppStrings.get(uiState.language, com.example.R.string.str_maya_portrait_reset_button),
                                        color = TextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                val activeStyle = uiState.mayaConfig.stylePreset
                val styleLabelRes: (MayaStylePreset) -> Int = { style ->
                    when (style) {
                        MayaStylePreset.WARM_CARING -> com.example.R.string.str_maya_mood_warm
                        MayaStylePreset.WARM_AFFECTIONATE -> com.example.R.string.str_maya_mood_affectionate
                        MayaStylePreset.PLAYFUL_CHEERFUL -> com.example.R.string.str_maya_mood_playful
                        MayaStylePreset.CALM_THOUGHTFUL -> com.example.R.string.str_maya_mood_calm
                        MayaStylePreset.SUPPORTIVE_HONEST -> com.example.R.string.str_maya_mood_supportive
                        MayaStylePreset.CUSTOM -> com.example.R.string.str_maya_mood_custom
                    }
                }
                val styleDescRes: (MayaStylePreset) -> Int = { style ->
                    when (style) {
                        MayaStylePreset.WARM_CARING -> com.example.R.string.str_maya_style_warm_caring_desc
                        MayaStylePreset.WARM_AFFECTIONATE -> com.example.R.string.str_maya_style_warm_affectionate_desc
                        MayaStylePreset.PLAYFUL_CHEERFUL -> com.example.R.string.str_maya_style_playful_cheerful_desc
                        MayaStylePreset.CALM_THOUGHTFUL -> com.example.R.string.str_maya_style_calm_thoughtful_desc
                        MayaStylePreset.SUPPORTIVE_HONEST -> com.example.R.string.str_maya_style_supportive_honest_desc
                        MayaStylePreset.CUSTOM -> com.example.R.string.str_maya_style_custom_desc
                    }
                }
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_style_button_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = { showMayaStyleDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFF8AA6).copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF8AA6).copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("maya_style_picker_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${AppStrings.get(uiState.language, styleLabelRes(activeStyle))} • ${activeStyle.voice.apiVoiceName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color(0xFFFFD6E2)
                            )
                            Text(
                                text = AppStrings.get(uiState.language, styleDescRes(activeStyle)),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Icon(
                            imageVector = JarvisIcons.ChevronRight,
                            contentDescription = AppStrings.get(uiState.language, com.example.R.string.str_maya_style_picker_title),
                            tint = Color(0xFFFFB3C6),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFF8AA6).copy(alpha = 0.10f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF8AA6).copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_voice_engine_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFD6E2),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (showMayaStyleDialog) {
                    AlertDialog(
                        onDismissRequest = { showMayaStyleDialog = false },
                        containerColor = SurfaceElevated,
                        title = {
                            Text(
                                text = AppStrings.get(uiState.language, com.example.R.string.str_maya_style_picker_title),
                                color = TextPrimary
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_style_picker_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                MayaStylePreset.entries.forEach { preset ->
                                    val selected = activeStyle == preset
                                    Surface(
                                        onClick = {
                                            showMayaStyleDialog = false
                                            onSelectMayaStylePreset(preset)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) Color(0xFFFF8AA6).copy(alpha = 0.24f) else SurfaceCard,
                                        border = androidx.compose.foundation.BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) Color(0xFFFF8AA6) else BorderSubtle
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .testTag("maya_style_option_${preset.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = "${AppStrings.get(uiState.language, styleLabelRes(preset))} • ${preset.voice.apiVoiceName}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (selected) Color(0xFFFFD6E2) else TextPrimary
                                                )
                                                Text(
                                                    text = AppStrings.get(uiState.language, styleDescRes(preset)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary
                                                )
                                            }
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = strings.activeBadge,
                                                    tint = Color(0xFFFF8AA6),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            val isPlayingSample = uiState.previewingMayaStyleId == preset.id
                                            OutlinedButton(
                                                onClick = { onPreviewMayaStyle(preset) },
                                                border = androidx.compose.foundation.BorderStroke(
                                                    1.dp,
                                                    if (isPlayingSample) EmeraldOk else Color(0xFFFF8AA6)
                                                ),
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("maya_style_listen_${preset.id}")
                                            ) {
                                                Text(
                                                    text = if (isPlayingSample) {
                                                        AppStrings.get(uiState.language, com.example.R.string.str_maya_style_playing_label)
                                                    } else {
                                                        AppStrings.get(uiState.language, com.example.R.string.str_maya_style_listen_button)
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isPlayingSample) EmeraldOk else Color(0xFFFFD6E2),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showMayaStyleDialog = false }) {
                                Text(strings.cancel, color = TextSecondary)
                            }
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
                val activeMoods = uiState.mayaConfig.effectiveMoods
                val customOnlyActive = uiState.mayaConfig.customMoodEnabled
                val moodLabelRes: (MayaMoodPreset) -> Int = { mood ->
                    when (mood) {
                        MayaMoodPreset.WARM_CARING -> com.example.R.string.str_maya_mood_warm
                        MayaMoodPreset.WARM_AFFECTIONATE -> com.example.R.string.str_maya_mood_affectionate
                        MayaMoodPreset.PLAYFUL_CHEERFUL -> com.example.R.string.str_maya_mood_playful
                        MayaMoodPreset.CALM_THOUGHTFUL -> com.example.R.string.str_maya_mood_calm
                        MayaMoodPreset.SUPPORTIVE_HONEST -> com.example.R.string.str_maya_mood_supportive
                        MayaMoodPreset.CUSTOM -> com.example.R.string.str_maya_mood_custom
                    }
                }
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_mood_blend_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_mood_blend_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                val standardMoodsOn = !customOnlyActive &&
                    activeMoods.count { it != MayaMoodPreset.CUSTOM } >= MayaMoodPreset.standardEntries.size
                OutlinedButton(
                    onClick = onToggleAllMayaMoods,
                    enabled = !customOnlyActive,
                    border = BorderStroke(
                        1.dp,
                        when {
                            customOnlyActive -> BorderSubtle
                            standardMoodsOn -> Color(0xFFFF8AA6)
                            else -> CyanPulse.copy(alpha = 0.7f)
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("maya_mood_blend_toggle_all_button")
                ) {
                    Text(
                        text = AppStrings.get(
                            uiState.language,
                            if (standardMoodsOn) {
                                com.example.R.string.str_maya_mood_blend_disable_all
                            } else {
                                com.example.R.string.str_maya_mood_blend_enable_all
                            }
                        ),
                        color = when {
                            customOnlyActive -> TextSecondary
                            standardMoodsOn -> Color(0xFFFFD6E2)
                            else -> CyanPulse
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(6.dp))
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MayaMoodPreset.entries.forEach { mood ->
                        val isCustomChip = mood == MayaMoodPreset.CUSTOM
                        val enabled = if (isCustomChip) customOnlyActive else (!customOnlyActive && mood in activeMoods)
                        val chipInteractive = isCustomChip || !customOnlyActive
                        FilterChip(
                            selected = enabled,
                            enabled = chipInteractive,
                            onClick = { onToggleMayaMood(mood) },
                            label = {
                                Text(
                                    text = AppStrings.get(uiState.language, moodLabelRes(mood)),
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (isCustomChip) {
                                    CyanPulse.copy(alpha = 0.25f)
                                } else {
                                    Color(0xFFFF8AA6).copy(alpha = 0.25f)
                                },
                                selectedLabelColor = if (isCustomChip) CyanPulse else Color(0xFFFFD6E2),
                                containerColor = SurfaceCard,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = chipInteractive,
                                selected = enabled,
                                borderColor = BorderSubtle,
                                selectedBorderColor = if (isCustomChip) CyanPulse else Color(0xFFFF8AA6)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("maya_mood_blend_chip_${mood.id}")
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                val activeMoodSummary = if (customOnlyActive) {
                    AppStrings.get(uiState.language, com.example.R.string.str_maya_custom_mood_switch_title)
                } else {
                    activeMoods.joinToString(" + ") {
                        AppStrings.get(uiState.language, moodLabelRes(it))
                    }
                }
                Text(
                    text = AppStrings.get(
                        uiState.language,
                        com.example.R.string.str_maya_mood_blend_active_summary,
                        activeMoodSummary
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (customOnlyActive) CyanPulse else Color(0xFFFFB3C6)
                )

                Spacer(Modifier.height(10.dp))
                var customMoodDraft by remember(uiState.mayaConfig.customMoodDescription) {
                    mutableStateOf(uiState.mayaConfig.customMoodDescription)
                }
                var newForbiddenItemDraft by remember { mutableStateOf("") }
                var previewSampleDraft by remember { mutableStateOf("") }
                val customForbiddenItems = uiState.mayaConfig.customForbiddenItems
                val hasForbiddenDraft = remember(customMoodDraft) {
                    com.example.model.CustomMoodSafetyGuard.containsForbiddenBoundary(customMoodDraft)
                }
                val matchedManualForbidden = remember(customMoodDraft, customForbiddenItems) {
                    com.example.model.CustomMoodSafetyGuard.findMatchedCustomItems(
                        description = customMoodDraft,
                        customItems = customForbiddenItems
                    )
                }
                val previewEvaluation = remember(previewSampleDraft, customForbiddenItems) {
                    if (previewSampleDraft.isBlank()) null
                    else com.example.model.CustomMoodSafetyGuard.evaluateBoundaryPreview(
                        sampleText = previewSampleDraft,
                        customItems = customForbiddenItems
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (customOnlyActive) CyanPulse.copy(alpha = 0.12f) else SurfaceCard,
                    border = BorderStroke(
                        1.dp,
                        if (customOnlyActive) CyanPulse.copy(alpha = 0.65f) else BorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_custom_mood_switch_title
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (customOnlyActive) CyanPulse else TextPrimary
                                )
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_custom_mood_switch_desc
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = customOnlyActive,
                                onCheckedChange = onToggleMayaCustomMood,
                                modifier = Modifier.testTag("maya_custom_mood_switch")
                            )
                        }
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_maya_custom_pillars_hint
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldOk
                        )
                        OutlinedTextField(
                            value = customMoodDraft,
                            onValueChange = {
                                if (it.length <= com.example.model.CustomMoodSafetyGuard.MAX_CUSTOM_DESCRIPTION_CHARS) {
                                    customMoodDraft = it
                                }
                            },
                            label = {
                                Text(
                                    AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_custom_mood_field_label
                                    )
                                )
                            },
                            placeholder = {
                                Text(
                                    AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_custom_mood_field_hint
                                    )
                                )
                            },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("maya_custom_mood_input")
                        )
                        // Locked Permanent Safety Limits (5 core boundaries — always ON, non-removable)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldOk.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("maya_permanent_limits_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = EmeraldOk,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_perm_limits_title
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = EmeraldOk
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = EmeraldOk.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_perm_limits_locked_badge
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldOk,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_perm_limits_note
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                                com.example.model.PermanentBoundaryId.entries.forEach { boundary ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("maya_perm_limit_${boundary.id}"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "• " + if (uiState.language == AppLanguage.BENGALI) {
                                                boundary.labelBn
                                            } else {
                                                boundary.labelEn
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_perm_limits_locked_badge
                                            ),
                                            tint = EmeraldOk.copy(alpha = 0.85f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // User-Controlled Custom Forbidden Behaviors List (Add, Toggle ON/OFF, Delete)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("maya_custom_forbidden_list_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_custom_forbidden_list_title
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = newForbiddenItemDraft,
                                        onValueChange = { if (it.length <= 120) newForbiddenItemDraft = it },
                                        placeholder = {
                                            Text(
                                                AppStrings.get(
                                                    uiState.language,
                                                    com.example.R.string.str_maya_custom_forbidden_add_hint
                                                )
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("maya_custom_forbidden_add_input")
                                    )
                                    Button(
                                        onClick = {
                                            val candidate = newForbiddenItemDraft.trim()
                                            if (candidate.length >= 2) {
                                                onAddMayaCustomForbiddenItem(candidate)
                                                newForbiddenItemDraft = ""
                                            }
                                        },
                                        enabled = newForbiddenItemDraft.trim().length >= 2,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CyanPulse,
                                            contentColor = BgObsidian
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("maya_custom_forbidden_add_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_custom_forbidden_add_button
                                            )
                                        )
                                    }
                                }
                                if (customForbiddenItems.isEmpty()) {
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            com.example.R.string.str_maya_custom_forbidden_empty
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                } else {
                                    customForbiddenItems.forEach { item ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = SurfaceCard,
                                            border = BorderStroke(
                                                1.dp,
                                                if (item.enabled) CyanPulse.copy(alpha = 0.45f) else BorderSubtle
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("maya_custom_forbidden_row_${item.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = item.text,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (item.enabled) TextPrimary else TextSecondary,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Switch(
                                                    checked = item.enabled,
                                                    onCheckedChange = { checked ->
                                                        onToggleMayaCustomForbiddenItem(item.id, checked)
                                                    },
                                                    modifier = Modifier.testTag("maya_custom_forbidden_switch_${item.id}")
                                                )
                                                IconButton(
                                                    onClick = { onRemoveMayaCustomForbiddenItem(item.id) },
                                                    modifier = Modifier.testTag("maya_custom_forbidden_delete_${item.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = JarvisIcons.DeleteOutline,
                                                        contentDescription = AppStrings.get(
                                                            uiState.language,
                                                            com.example.R.string.str_maya_custom_forbidden_delete_desc
                                                        ),
                                                        tint = RoseAlert,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Safe Read-Only Boundary Guard Test Preview
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, SkyAccent.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("maya_boundary_preview_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.Shield,
                                        contentDescription = null,
                                        tint = SkyAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            com.example.R.string.str_maya_boundary_preview_title
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = SkyAccent
                                    )
                                }
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_maya_boundary_preview_desc
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                                OutlinedTextField(
                                    value = previewSampleDraft,
                                    onValueChange = { if (it.length <= 240) previewSampleDraft = it },
                                    placeholder = {
                                        Text(
                                            AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_boundary_preview_hint
                                            )
                                        )
                                    },
                                    minLines = 1,
                                    maxLines = 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("maya_boundary_preview_input")
                                )
                                if (previewEvaluation != null) {
                                    if (!previewEvaluation.hadAnyRemoval) {
                                        Text(
                                            text = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_boundary_preview_clean
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldOk,
                                            modifier = Modifier.testTag("maya_boundary_preview_result")
                                        )
                                    } else {
                                        val reasons = buildList {
                                            previewEvaluation.removedPermanentCategories.forEach { cat ->
                                                add(
                                                    if (uiState.language == AppLanguage.BENGALI) cat.labelBn
                                                    else cat.labelEn
                                                )
                                            }
                                            addAll(previewEvaluation.removedCustomEntries)
                                        }
                                        Text(
                                            text = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_boundary_preview_blocked_fmt,
                                                reasons.joinToString(", ")
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoseAlert,
                                            modifier = Modifier.testTag("maya_boundary_preview_result")
                                        )
                                        Text(
                                            text = AppStrings.get(
                                                uiState.language,
                                                com.example.R.string.str_maya_boundary_preview_result_fmt,
                                                previewEvaluation.cleanedText.ifBlank { "—" }
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        if (hasForbiddenDraft) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_maya_custom_mood_forbidden_blocked
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = RoseAlert,
                                modifier = Modifier.testTag("maya_custom_mood_forbidden_warning")
                            )
                        }
                        if (matchedManualForbidden.isNotEmpty()) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_maya_custom_forbidden_match_warning_fmt,
                                    matchedManualForbidden.joinToString(", ")
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = RoseAlert,
                                modifier = Modifier.testTag("maya_custom_manual_forbidden_warning")
                            )
                        }
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_maya_custom_mood_boundary_note
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn
                        )
                        Button(
                            onClick = {
                                onSaveMayaCustomMoodDescription(
                                    customMoodDraft,
                                    uiState.mayaConfig.customForbiddenBehaviors
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("maya_custom_mood_save_button")
                        ) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_maya_custom_mood_save_button
                                ),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_affectionate_soft_boundaries_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_voice_provider_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        MayaTtsProvider.GOOGLE_TTS to com.example.R.string.str_maya_tts_google,
                        MayaTtsProvider.ELEVENLABS to com.example.R.string.str_maya_tts_elevenlabs
                    ).forEach { (provider, labelRes) ->
                        val selected = uiState.mayaConfig.ttsProvider == provider
                        Surface(
                            onClick = { onSelectMayaTtsProvider(provider) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) CyanPulse.copy(alpha = 0.22f) else SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (selected) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("maya_tts_${provider.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) CyanPulse else TextPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_speed_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_slider_value, mayaRateDraft),
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse
                    )
                }
                Slider(
                    value = mayaRateDraft,
                    onValueChange = { mayaRateDraft = it },
                    valueRange = MayaConfig.MIN_SPEECH_RATE..MayaConfig.MAX_SPEECH_RATE,
                    modifier = Modifier.testTag("maya_speed_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_pitch_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_slider_value, mayaPitchDraft),
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse
                    )
                }
                Slider(
                    value = mayaPitchDraft,
                    onValueChange = { mayaPitchDraft = it },
                    valueRange = MayaConfig.MIN_PITCH..MayaConfig.MAX_PITCH,
                    modifier = Modifier.testTag("maya_pitch_slider")
                )

                if (uiState.mayaConfig.ttsProvider == MayaTtsProvider.ELEVENLABS) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_maya_elevenlabs_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = mayaApiKeyDraft,
                        onValueChange = { mayaApiKeyDraft = it },
                        label = { Text(AppStrings.get(uiState.language, com.example.R.string.str_maya_elevenlabs_key_label)) },
                        placeholder = {
                            if (uiState.mayaElevenLabsKeyMask.isNotBlank()) Text(uiState.mayaElevenLabsKeyMask)
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("maya_elevenlabs_key_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = mayaVoiceIdDraft,
                        onValueChange = { mayaVoiceIdDraft = it },
                        label = { Text(AppStrings.get(uiState.language, com.example.R.string.str_maya_elevenlabs_voice_id_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("maya_elevenlabs_voice_id_input")
                    )
                    if (uiState.mayaElevenLabsKeyMask.isNotBlank()) {
                        TextButton(onClick = onRemoveMayaElevenLabsKey) {
                            Text(strings.clearKey, color = RoseAlert)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveMayaVoiceSettings(mayaRateDraft, mayaPitchDraft, mayaVoiceIdDraft, mayaApiKeyDraft)
                            mayaApiKeyDraft = ""
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("maya_save_voice_button")
                    ) {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_maya_save_voice_button), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPreviewMayaVoice,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("maya_preview_voice_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, com.example.R.string.str_maya_preview_button),
                            color = CyanPulse,
                            maxLines = 1
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_boundaries_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldOk
                )
            }

            // "মায়ার আচরণ" / "Maya's Behavior" custom instructions card (max 1000 soft word limit)
            Spacer(Modifier.height(12.dp))
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_maya_behavior_title)
            ) {
                var behaviorDraft by remember(uiState.mayaConfig.behaviorInstructions) {
                    mutableStateOf(uiState.mayaConfig.behaviorInstructions)
                }
                val wordCount = remember(behaviorDraft) {
                    com.example.model.MayaBehaviorConfig.countWords(behaviorDraft)
                }
                val isOverWordLimit = wordCount > com.example.model.MayaBehaviorConfig.MAX_WORDS

                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_maya_behavior_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = behaviorDraft,
                    onValueChange = { behaviorDraft = it }, // Never block typing over 1000 words
                    label = {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_maya_behavior_field_label))
                    },
                    placeholder = {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_maya_behavior_field_hint))
                    },
                    isError = isOverWordLimit,
                    minLines = 5,
                    maxLines = 12,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maya_behavior_input")
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = com.example.model.MayaBehaviorConfig.formatWordCount(
                            wordCount = wordCount,
                            language = uiState.language
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isOverWordLimit) RoseAlert else TextSecondary,
                        modifier = Modifier.testTag("maya_behavior_word_count")
                    )
                    if (isOverWordLimit) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_maya_behavior_max_words_warning
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = RoseAlert,
                            modifier = Modifier.testTag("maya_behavior_limit_warning")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = AppStrings.get(
                        uiState.language,
                        com.example.R.string.str_maya_behavior_privacy_safety_note
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSaveMayaBehaviorInstructions(behaviorDraft) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("maya_behavior_save_button")
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_maya_behavior_save_button
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            behaviorDraft = ""
                            onResetMayaBehaviorInstructions()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("maya_behavior_reset_button")
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_maya_behavior_reset_button
                            ),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            }

                    } // end MAYA

                    if (activeCategory == SettingsCategory.SKILLS) {
                        SkillsSettingsSection(
                            language = uiState.language,
                            catalogEntries = skillCatalogEntries,
                            installedSkills = installedSkills,
                            downloadState = skillDownloadState,
                            unavailableCatalogIds = unavailableSkillCatalogIds,
                            isRefreshingCatalog = isRefreshingSkillCatalog,
                            onRefreshCatalog = onRefreshSkillCatalog,
                            onSearchLogged = onSkillSearchLogged,
                            onDownloadCatalogSkill = onDownloadCatalogSkill,
                            onDownloadCustomSkill = onDownloadCustomSkill,
                            onCancelDownload = onCancelSkillDownload,
                            onToggleSkillEnabled = onToggleSkillEnabled,
                            onDeleteSkill = onDeleteSkill
                        )
                    }

                    if (activeCategory == SettingsCategory.MEMORY) {
            // 5b-1c. Persistent Memory File (memory.json) Export / Import
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_memory_file_section)
            ) {
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_memory_file_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldOk.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_memory_autosave_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_memory_share_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_memory_share_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.sharedMemoryEnabled,
                        onCheckedChange = onToggleSharedMemory,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgObsidian,
                            checkedTrackColor = CyanPulse
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shared_memory_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldOk.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = AppStrings.get(
                            uiState.language,
                            com.example.R.string.str_memory_file_count_badge,
                            uiState.memoryJsonCount
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldOk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            try {
                                com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.exportMemory", "json")
                                exportMemoryLauncher.launch("jarvis-memory.json")
                            } catch (t: Throwable) {
                                com.example.music.FilePickAndPermissionLogger.logPickError("Settings.exportMemory", t)
                                onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_memory_button")
                    ) {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_memory_export_button), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.importMemory", "json")
                                importMemoryLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            } catch (t: Throwable) {
                                com.example.music.FilePickAndPermissionLogger.logPickError("Settings.importMemory", t)
                                onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                            }
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("import_memory_button")
                    ) {
                        Text(
                            AppStrings.get(uiState.language, com.example.R.string.str_memory_import_button),
                            color = CyanPulse,
                            maxLines = 1
                        )
                    }
                }
            }

            // 5b-2. Phone Control (Voice-verified Calls, Timers, Alarms, Calendar, Navigation, Lock & Apps)
                    } // end MEMORY (memory.json)

                    if (activeCategory == SettingsCategory.PHONE_CONTROL) {
            SettingsSectionCard(title = strings.phoneControlTitle) {
                Text(
                    text = strings.phoneControlNavSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onOpenPhoneControl,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_open_phone_control_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.phoneControlTitle)
                }
            }

            // 5c. Chat Cache & Memory (Separate Stores)
                    } // end PHONE_CONTROL

                    if (activeCategory == SettingsCategory.MEMORY) {
            SettingsSectionCard(title = strings.cacheAndMemorySection) {
                Text(
                    text = String.format(strings.chatCacheCountLabel, uiState.chatMessages.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = String.format(strings.memoryCountLabel, uiState.memoryNotes.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldOk
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onClearChatCache,
                    border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert.copy(alpha = 0.75f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_clear_cache_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.DeleteSweep,
                        contentDescription = null,
                        tint = RoseAlert,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.clearCacheButton, color = RoseAlert)
                }
            }

            // 5d. App Resources & Expansion Packs (Keeps APK < 25 MB for GitHub)
            SettingsSectionCard(title = strings.resourcesSectionTitle) {
                val resCenter = uiState.resourceCenter
                Text(
                    text = strings.resourcesSectionDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldOk.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = String.format(
                                java.util.Locale.US,
                                strings.resourcesSummaryLabel,
                                resCenter.installedCount,
                                resCenter.totalInstalledMb
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldOk
                        )
                        Text(
                            text = String.format(
                                java.util.Locale.US,
                                strings.resourceFreeStorageLabel,
                                resCenter.freeStorageGb,
                                resCenter.freeStorageMb
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse
                        )
                        Text(
                            text = strings.resourceProtectedNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = onOpenResourceManager,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("open_resource_manager_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.openResourceManagerButton)
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onSyncResourceCatalog,
                    enabled = !resCenter.isSyncingCatalog,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sync_resource_catalog_button")
                ) {
                    if (resCenter.isSyncingCatalog) {
                        CircularProgressIndicator(
                            color = CyanPulse,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.syncingCatalogLabel, color = CyanPulse)
                    } else {
                        Icon(
                            imageVector = JarvisIcons.Sync,
                            contentDescription = null,
                            tint = CyanPulse,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.syncCatalogButton, color = CyanPulse)
                    }
                }

                resCenter.lastSyncMessage?.let { syncMsg ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = syncMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldOk
                    )
                }
                resCenter.lastSyncError?.let { syncErr ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = syncErr,
                        style = MaterialTheme.typography.labelSmall,
                        color = RoseAlert
                    )
                }

                Spacer(Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    resCenter.packs.forEach { pack ->
                        val packTitle = if (uiState.language == AppLanguage.BENGALI) pack.titleBn else pack.titleEn
                        val packDesc = if (uiState.language == AppLanguage.BENGALI) pack.descriptionBn else pack.descriptionEn
                        val badgeColor = if (pack.isInstalled) EmeraldOk else SkyAccent
                        val badgeText = if (pack.isInstalled) {
                            String.format(
                                java.util.Locale.US,
                                strings.resourceInstalledBadge,
                                pack.installedSizeMb.coerceAtLeast(0.01f)
                            )
                        } else {
                            String.format(
                                java.util.Locale.US,
                                strings.resourceAvailableBadge,
                                pack.approxSizeMb
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (pack.isInstalled) EmeraldOk.copy(alpha = 0.45f) else BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("resource_pack_card_${pack.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = packTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = badgeColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = packDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )

                                if (pack.isDownloading) {
                                    val pct = pack.downloadProgress?.let { (it * 100f).toInt() }
                                    if (pack.downloadProgress != null) {
                                        LinearProgressIndicator(
                                            progress = { pack.downloadProgress },
                                            color = CyanPulse,
                                            trackColor = SurfaceCard,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(50))
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            color = CyanPulse,
                                            trackColor = SurfaceCard,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(50))
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            append(String.format(java.util.Locale.US, "%.1f / %.1f MB", pack.downloadedMb, pack.totalMb))
                                            if (pct != null) append(" ($pct%)")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanPulse
                                    )
                                }

                                pack.error?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RoseAlert
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!pack.isInstalled) {
                                        Button(
                                            onClick = { onDownloadResourcePack(pack.id) },
                                            enabled = !pack.isDownloading,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = CyanPulse,
                                                contentColor = BgObsidian
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .testTag("download_pack_${pack.id}")
                                        ) {
                                            Icon(
                                                imageVector = JarvisIcons.CloudDownload,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(strings.downloadPackButton)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                try {
                                                    pendingImportPackId = pack.id
                                                    com.example.music.FilePickAndPermissionLogger.logPickStart("Settings.resourcePack", "file")
                                                    resourceFilePickerLauncher.launch(arrayOf("*/*"))
                                                } catch (t: Throwable) {
                                                    pendingImportPackId = null
                                                    com.example.music.FilePickAndPermissionLogger.logPickError("Settings.resourcePack", t)
                                                    onShowMessage(AppStrings.get(uiState.language, com.example.R.string.file_pick_error_retry))
                                                }
                                            },
                                            enabled = !pack.isDownloading,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .testTag("import_pack_${pack.id}")
                                        ) {
                                            Icon(
                                                imageVector = JarvisIcons.FolderOpen,
                                                contentDescription = null,
                                                tint = TextPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(strings.importPackButton, color = TextPrimary)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onDeleteResourcePack(pack.id) },
                                            border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert.copy(alpha = 0.7f)),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp)
                                                .testTag("remove_pack_${pack.id}")
                                        ) {
                                            Icon(
                                                imageVector = JarvisIcons.DeleteOutline,
                                                contentDescription = null,
                                                tint = RoseAlert,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(strings.removePackButton, color = RoseAlert)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. App Updates (One-Tap Auto Check & Download)
                    } // end MEMORY (cache & resources)

                    if (activeCategory == SettingsCategory.UPDATES) {
            SettingsSectionCard(title = strings.appUpdatesSection) {
                Text(
                    text = String.format(
                        strings.currentVersionLabel,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.githubRepoHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(12.dp))

                val isChecking = uiState.updateCheckResult is UpdateCheckResult.Checking
                Button(
                    onClick = onCheckForUpdates,
                    enabled = !isChecking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("check_update_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            color = BgObsidian,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.checkingUpdates)
                    } else {
                        Icon(
                            imageVector = JarvisIcons.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.checkForUpdate)
                    }
                }

                when (val updateState = uiState.updateCheckResult) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EmeraldOk.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                EmeraldOk.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = String.format(
                                        strings.updateAvailableTitle,
                                        updateState.latestVersionName
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EmeraldOk
                                )
                                if (updateState.changelogEn.isNotBlank() || updateState.changelogBn.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceElevated.copy(alpha = 0.7f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("update_changelog_box")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = String.format(
                                                    strings.changelogTitle,
                                                    updateState.latestVersionName
                                                ),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = CyanPulse
                                            )
                                            if (updateState.changelogEn.isNotBlank()) {
                                                Text(
                                                    text = "${strings.changelogEnLabel}: ${updateState.changelogEn}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextPrimary
                                                )
                                            }
                                            if (updateState.changelogBn.isNotBlank()) {
                                                Text(
                                                    text = "${strings.changelogBnLabel}: ${updateState.changelogBn}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onStartInAppUpdate(updateState.downloadUrl) },
                                    enabled = apkUpdateState !is ApkUpdateUiState.Downloading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldOk,
                                        contentColor = BgObsidian
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("download_update_button")
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.downloadUpdateApk)
                                }
                                when (apkUpdateState) {
                                    is ApkUpdateUiState.Downloading -> {
                                        val pct = (apkUpdateState.progress * 100).toInt()
                                        val dlMb = apkUpdateState.downloadedBytes / (1024f * 1024f)
                                        val totalMb = apkUpdateState.totalBytes / (1024f * 1024f)
                                        if (apkUpdateState.totalBytes > 0) {
                                            LinearProgressIndicator(
                                                progress = { apkUpdateState.progress },
                                                color = CyanPulse,
                                                trackColor = Color.White.copy(alpha = 0.16f),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                text = String.format(java.util.Locale.US, strings.updateDownloadingLabel, pct, dlMb, totalMb),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextPrimary
                                            )
                                        } else {
                                            LinearProgressIndicator(
                                                color = CyanPulse,
                                                trackColor = Color.White.copy(alpha = 0.16f),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                text = String.format(java.util.Locale.US, strings.updateDownloadingUnknownLabel, dlMb),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextPrimary
                                            )
                                        }
                                    }
                                    is ApkUpdateUiState.ReadyToInstall -> {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = EmeraldOk.copy(alpha = 0.16f),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                EmeraldOk.copy(alpha = 0.7f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_update_ready_card")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = androidx.compose.ui.res.stringResource(com.example.R.string.update_ready_banner),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = EmeraldOk
                                                )
                                                Button(
                                                    onClick = onRetryInAppInstall,
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = EmeraldOk,
                                                        contentColor = BgObsidian
                                                    ),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .testTag("settings_install_update_button")
                                                ) {
                                                    Icon(
                                                        imageVector = JarvisIcons.SystemUpdate,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(strings.updateInstallNowButton)
                                                }
                                            }
                                        }
                                    }
                                    is ApkUpdateUiState.NeedsInstallPermission -> {
                                        Text(
                                            text = "${strings.updateInstallPermissionTitle}: ${strings.updateInstallPermissionDesc}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberWarn
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = onOpenInstallPermissionSettings,
                                                colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = BgObsidian),
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                            ) {
                                                Text(strings.updateGrantPermissionButton)
                                            }
                                            OutlinedButton(
                                                onClick = onRetryInAppInstall,
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                            ) {
                                                Text(strings.updateInstallNowButton, color = CyanPulse)
                                            }
                                        }
                                    }
                                    ApkUpdateUiState.NoInternet -> {
                                        Text(
                                            text = strings.updateNoInternetError,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoseAlert
                                        )
                                    }
                                    is ApkUpdateUiState.Failed -> {
                                        Text(
                                            text = String.format(strings.updateDownloadFailedError, apkUpdateState.detail),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoseAlert
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldOk.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = String.format(
                                    strings.upToDateTitle,
                                    updateState.currentVersionName
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldOk,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = RoseAlert.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = updateState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = RoseAlert,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    else -> Unit
                }

                // Also show inline Download/Ready-to-Install status if user opened Updates right after a completed download
                if (uiState.updateCheckResult !is UpdateCheckResult.UpdateAvailable &&
                    apkUpdateState is ApkUpdateUiState.ReadyToInstall
                ) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmeraldOk.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_standalone_update_ready_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.example.R.string.update_ready_banner),
                                style = MaterialTheme.typography.titleSmall,
                                color = EmeraldOk
                            )
                            Button(
                                onClick = onRetryInAppInstall,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldOk,
                                    contentColor = BgObsidian
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_install_update_button")
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(strings.updateInstallNowButton)
                            }
                        }
                    }
                } else if (uiState.updateCheckResult !is UpdateCheckResult.UpdateAvailable &&
                    apkUpdateState is ApkUpdateUiState.Downloading
                ) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { apkUpdateState.progress },
                        color = CyanPulse,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 7. Battery & Background (MIUI / HyperOS)
                    } // end UPDATES

                    if (activeCategory == SettingsCategory.BATTERY) {
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_battery_section_title)
            ) {
                if (BatteryOptimizationHelper.isMiuiManufacturer()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AmberWarn.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_battery_miui_detected_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_battery_section_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_battery_step_1),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_battery_step_2),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_battery_step_3),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!BatteryOptimizationHelper.openAutostartSettings(context)) {
                                onShowMessage(
                                    AppStrings.get(uiState.language, com.example.R.string.str_battery_settings_unavailable_toast)
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("battery_open_autostart_button")
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_battery_open_autostart_button),
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!BatteryOptimizationHelper.openBatterySaverSettings(context)) {
                                onShowMessage(
                                    AppStrings.get(uiState.language, com.example.R.string.str_battery_settings_unavailable_toast)
                                )
                            }
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("battery_open_saver_button")
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_battery_open_saver_button),
                            color = AmberWarn,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (!BatteryOptimizationHelper.openAppInfoSettings(context)) {
                            onShowMessage(
                                AppStrings.get(uiState.language, com.example.R.string.str_battery_settings_unavailable_toast)
                            )
                        }
                    },
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("battery_open_app_info_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.OpenInNew,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = AppStrings.get(uiState.language, com.example.R.string.str_battery_open_app_info_button),
                        color = TextPrimary
                    )
                }
            }

            // 8. Connection, Crash/ANR & Voice Diagnostics
                    } // end BATTERY

                    if (activeCategory == SettingsCategory.DIAGNOSTICS) {
            SettingsSectionCard(title = strings.diagnosticsSection) {
                Button(
                    onClick = onOpenDiagnostics,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (crashAnrEventCount > 0) RoseAlert else CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("open_diagnostics_page_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppStrings.get(uiState.language, com.example.R.string.str_diagnostics_open_button),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = if (crashAnrEventCount > 0) {
                                    AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_diagnostics_open_summary_count,
                                        crashAnrEventCount
                                    )
                                } else {
                                    AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_diagnostics_open_summary_clean
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Icon(
                            imageVector = JarvisIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (uiState.networkLabel.isNotBlank()) {
                    Text(
                        text = String.format(strings.networkLabelPrefix, uiState.networkLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedButton(
                    onClick = onRunDiagnostics,
                    enabled = !uiState.isRunningDiagnostics,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        CyanPulse.copy(alpha = 0.6f)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("test_connection_button")
                ) {
                    if (uiState.isRunningDiagnostics) {
                        CircularProgressIndicator(
                            color = CyanPulse,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.runningDiagnostics, color = CyanPulse)
                    } else {
                        Text(strings.runDiagnosticsButton, color = CyanPulse)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (uiState.diagnosticLogs.isEmpty()) {
                            Text(
                                text = strings.noDiagnosticsYet,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        } else {
                            uiState.diagnosticLogs.takeLast(8).reversed().forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (line.contains("error", ignoreCase = true) ||
                                        line.contains("fail", ignoreCase = true) ||
                                        line.contains("closed", ignoreCase = true) ||
                                        line.contains("timed out", ignoreCase = true)
                                    ) {
                                        RoseAlert
                                    } else if (line.contains("HTTP 200") ||
                                        line.contains("Live ready")
                                    ) {
                                        EmeraldOk
                                    } else {
                                        TextSecondary
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 9. Link to 3-Step Example Guide
            OutlinedButton(
                onClick = onOpenGuide,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("settings_view_guide_button")
            ) {
                Icon(
                    imageVector = JarvisIcons.HelpOutline,
                    contentDescription = null,
                    tint = CyanPulse
                )
                Spacer(Modifier.width(8.dp))
                Text("${strings.guideTitle} (3)", color = TextPrimary)
            }

                    } // end DIAGNOSTICS

                    if (activeCategory == SettingsCategory.ADVANCED) {
            // Custom Model URL Download Section
            SettingsSectionCard(title = strings.customModelSectionTitle) {
                Text(
                    text = strings.customModelSectionDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = customModelUrlDraft,
                    onValueChange = { customModelUrlDraft = it },
                    label = { Text(strings.customModelUrlLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_custom_model_url_input")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = customModelShaDraft,
                    onValueChange = { customModelShaDraft = it },
                    label = { Text(strings.customModelShaLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_custom_model_sha_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onDownloadCustomModel(customModelUrlDraft, customModelShaDraft) },
                    enabled = customModelDownloadState !is CustomModelDownloadState.Downloading,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_custom_model_download_button")
                ) {
                    Text(strings.customModelDownloadButton)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenResourceManager,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_open_model_manager_button")
                ) {
                    Text(strings.customModelOpenManagerButton, color = CyanPulse)
                }
                when (customModelDownloadState) {
                    is CustomModelDownloadState.Downloading -> {
                        Spacer(Modifier.height(8.dp))
                        val pct = (customModelDownloadState.progress * 100).toInt()
                        val dlMb = customModelDownloadState.downloadedBytes / (1024f * 1024f)
                        val totalMb = customModelDownloadState.totalBytes / (1024f * 1024f)
                        LinearProgressIndicator(
                            progress = { if (customModelDownloadState.totalBytes > 0) customModelDownloadState.progress else 0.2f },
                            color = CyanPulse,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = if (customModelDownloadState.totalBytes > 0) {
                                String.format(java.util.Locale.US, strings.customModelDownloadingStatus, customModelDownloadState.fileName, pct, dlMb, totalMb)
                            } else {
                                String.format(java.util.Locale.US, strings.customModelDownloadingUnknown, customModelDownloadState.fileName, dlMb)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                    is CustomModelDownloadState.Success -> {
                        Spacer(Modifier.height(6.dp))
                        val sizeMb = customModelDownloadState.model.sizeBytes / (1024f * 1024f)
                        val suffix = if (customModelDownloadState.hashVerified) " • ${strings.customModelHashVerified}" else ""
                        Text(
                            text = String.format(java.util.Locale.US, strings.customModelSavedStatus, customModelDownloadState.model.fileName, sizeMb) + suffix,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldOk
                        )
                    }
                    CustomModelDownloadState.HashMismatch -> {
                        Spacer(Modifier.height(6.dp))
                        Text(strings.customModelHashMismatch, style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                    }
                    CustomModelDownloadState.InvalidUrl -> {
                        Spacer(Modifier.height(6.dp))
                        Text(strings.customModelInvalidUrl, style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                    }
                    is CustomModelDownloadState.Failed -> {
                        Spacer(Modifier.height(6.dp))
                        Text(String.format(strings.customModelDownloadFailed, customModelDownloadState.detail), style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                    }
                    CustomModelDownloadState.Idle -> Unit
                }
            }

                    } // end ADVANCED (custom model url)

                    if (activeCategory == SettingsCategory.MEMORY) {
            // v2.22 Online & Offline Search Controls (all OFF by default)
            SettingsSectionCard(
                title = AppStrings.get(uiState.language, com.example.R.string.str_online_search_section)
            ) {
                val statusRes = when {
                    !uiState.isOnline -> com.example.R.string.str_status_offline_using_packs
                    uiState.onlineSearchPastEventsEnabled || uiState.onlineSearchPersonNewsEnabled || uiState.onlineSearchGeneralEnabled ->
                        com.example.R.string.str_status_online_search_enabled
                    else -> com.example.R.string.str_status_online_search_off
                }
                Text(
                    text = AppStrings.get(uiState.language, statusRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPulse
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_past_events_title), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_past_events_desc), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Switch(checked = uiState.onlineSearchPastEventsEnabled, onCheckedChange = onToggleOnlinePastEvents)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_person_news_title), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_person_news_desc), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Switch(checked = uiState.onlineSearchPersonNewsEnabled, onCheckedChange = onToggleOnlinePersonNews)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_general_title), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text(AppStrings.get(uiState.language, com.example.R.string.str_online_search_general_desc), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Switch(checked = uiState.onlineSearchGeneralEnabled, onCheckedChange = onToggleOnlineGeneral)
                }
            }

            // v2.22 Offline Text Resource Packs (Rajbari / Bangladesh / Wikipedia builder / Approved News)
            OfflinePacksSectionCard(
                language = uiState.language,
                packs = offlinePacks,
                wikiBuildState = wikiBuildState,
                onImportPackUri = onImportOfflinePackUri,
                onDownloadPackUrl = onDownloadOfflinePackUrl,
                onDeletePack = onDeleteOfflinePack,
                onBuildWikiPack = onBuildWikipediaPack,
                onCancelWikiBuild = onCancelWikipediaPackBuild,
                onAddApprovedNews = onAddApprovedNewsSummary
            )

                    } // end MEMORY (offline packs)

                    if (activeCategory == SettingsCategory.ADVANCED) {
            // v2.22 Optional External APIs (default OFF, keys encrypted in AndroidKeyStore)
            ExternalApisSectionCard(
                language = uiState.language,
                apis = uiState.externalApis,
                keyMasks = uiState.externalApiKeyMasks,
                onAddOrUpdateApi = onAddExternalApi,
                onToggleApiEnabled = onToggleExternalApiEnabled,
                onDeleteApi = onDeleteExternalApi
            )

                    } // end ADVANCED (external APIs)

            Spacer(Modifier.height(20.dp))
                }
            }
        }
    }

    if (showTop50Dialog) {
        Top50ModelsDialog(
            uiState = uiState,
            strings = strings,
            onSelectModel = { model ->
                onSelectCatalogModel(model)
            },
            onSaveApiKeyForSlot = onSaveApiKeyForSlot,
            onDismiss = { showTop50Dialog = false }
        )
    }

    if (showIssueReportDialog) {
        IssueReportDialog(
            onDismiss = { showIssueReportDialog = false },
            onMessage = onShowMessage
        )
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .refGlassCard(
                shape = RoundedCornerShape(22.dp),
                borderColor = JarvisGlassPalette.CardBorder,
                elevation = 0.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = JarvisGlassPalette.CyanGlow
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

private fun openOfficialKeyPage(
    context: Context,
    provider: AiProvider,
    customBaseUrl: String
) {
    openExternalUrl(context, provider.officialApiKeyUrl(customBaseUrl))
}

private fun openExternalUrl(
    context: Context,
    url: String
) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.bringIntoViewOnKeyboard(): Modifier = composed {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    this
        .bringIntoViewRequester(bringIntoViewRequester)
        .onFocusEvent { focusState ->
            if (focusState.isFocused) {
                coroutineScope.launch {
                    delay(260)
                    bringIntoViewRequester.bringIntoView()
                }
            }
        }
}
