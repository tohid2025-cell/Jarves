package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.local.ChatMessageEntity
import com.example.data.network.ApkUpdateUiState
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.CatalogModel
import com.example.model.JarvisVoice
import com.example.model.VoiceSessionState
import com.example.ui.JarvisUiState
import com.example.ui.components.JarvisFullScreenHologramBackdrop
import com.example.ui.components.JarvisHologramOrb
import com.example.ui.components.Top50ModelsDialog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanDeep
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import com.example.ui.theme.glassPanel
import com.example.vision.LiveCameraPreview
import com.example.vision.ScreenFrameBus
import com.example.vision.encodeImageUriToJpegBase64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.material.icons.filled.Menu
import com.example.model.AssistantPersona
import com.example.ui.components.MayaAnimatedPortrait

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TalkScreen(
    uiState: JarvisUiState,
    onMicTapped: (hasPermission: Boolean, requestPermission: () -> Unit) -> Unit,
    onPermissionGranted: () -> Unit,
    onPermissionDenied: () -> Unit,
    onStopSpeaking: () -> Unit,
    onStopSpeechOnly: () -> Unit = onStopSpeaking,
    onSendText: (String, String?) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
    onSelectCatalogModel: (CatalogModel) -> Unit,
    onSaveApiKeyForSlot: (String, String) -> Unit,
    onSelectVoice: (JarvisVoice) -> Unit,
    onToggleLiveVoice: (Boolean) -> Unit,
    onToggleWakeWord: (enabled: Boolean, hasPermission: Boolean, requestPermission: () -> Unit) -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onFlipCamera: () -> Unit,
    onCameraPermissionDenied: () -> Unit,
    onScreenShareStarted: () -> Unit,
    onSendLiveVisionFrame: (ByteArray) -> Unit,
    onAddBookmarkNote: (String) -> Unit,
    onPinMessageToMemory: (ChatMessageEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOnlyMyVoiceSettings: () -> Unit = onOpenSettings,
    onOpenGuide: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenResourceManager: () -> Unit = {},
    onDismissMissingResource: () -> Unit = {},
    onResumeEnsureWakeWord: () -> Unit = {},
    onStartInAppUpdate: (String) -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    onRetryInAppInstall: () -> Unit = {},
    apkUpdateState: ApkUpdateUiState = ApkUpdateUiState.Idle,
    onOpenEnrollment: () -> Unit = {},
    onChooseListPicker: (com.example.data.local.PersonalMemoryListType, String) -> Unit = { _, _ -> },
    onDismissListPicker: () -> Unit = {},
    onConfirmFirstTimeListSave: () -> Unit = {},
    onDismissFirstTimeConfirm: () -> Unit = {},
    onAcceptEmotionHint: () -> Unit = {},
    onDismissEmotionHint: () -> Unit = {},
    onConfirmOnlineNewsSearch: () -> Unit = {},
    onDismissOnlineNewsConfirm: () -> Unit = {},
    onSelectPersona: (AssistantPersona) -> Unit = {},
    onConfirmMemorySave: () -> Unit = {},
    onDismissMemoryConfirm: () -> Unit = {},
    onDownloadVoiceModel: () -> Unit = {},
    onRetryVoiceModelDownload: () -> Unit = {},
    onDismissVoiceModelPrompt: () -> Unit = {},
    onToggleSpeakingAlone: (Boolean) -> Unit = {},
    onConfirmSpeakingAloneYes: () -> Unit = {},
    onConfirmSpeakingAloneNo: () -> Unit = {},
    onResumeIncompleteSpeech: () -> Unit = {},
    onDismissBanner: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val strings = AppStrings.forLanguage(uiState.language)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumeEnsureWakeWord()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showTextInput by rememberSaveable { mutableStateOf(false) }
    var showActionMenuSheet by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showTop50Dialog by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var bookmarkDraft by remember { mutableStateOf("") }
    var draftText by rememberSaveable { mutableStateOf("") }
    var attachedImageBase64 by remember { mutableStateOf<String?>(null) }
    val inputFocusRequester = remember { FocusRequester() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onPermissionGranted()
        } else {
            onPermissionDenied()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleCamera(true)
        } else {
            onCameraPermissionDenied()
        }
    }

    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenFrameBus.startSharing(context, result.resultCode, result.data!!)
            onScreenShareStarted()
        }
    }

    val notificationThenScreenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenShareLauncher.launch(mgr.createScreenCaptureIntent())
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val b64 = withContext(Dispatchers.IO) {
                    encodeImageUriToJpegBase64(context, uri)
                }
                if (b64 != null) {
                    attachedImageBase64 = b64
                    showTextInput = true
                }
            }
        }
    }

    LaunchedEffect(showTextInput) {
        if (showTextInput) {
            kotlinx.coroutines.delay(120)
            try {
                inputFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    var hasPromptedStartupPermissions by rememberSaveable { mutableStateOf(false) }

    val startupPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            if (uiState.errorMessage == strings.micPermissionNeeded) {
                onDismissError()
            }
            onResumeEnsureWakeWord()
        }
    }

    LaunchedEffect(Unit) {
        if (hasPromptedStartupPermissions) return@LaunchedEffect
        val missing = buildList {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        hasPromptedStartupPermissions = true
        if (missing.isNotEmpty()) {
            kotlinx.coroutines.delay(250)
            try {
                startupPermissionLauncher.launch(missing.toTypedArray())
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        if (uiState.statusBanner != null) {
            kotlinx.coroutines.delay(3500)
            onDismissBanner()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(BgObsidian, SurfaceNavy.copy(alpha = 0.45f), BgObsidian)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        if (!isImeVisible) {
            JarvisFullScreenHologramBackdrop(
                voiceState = uiState.voiceState,
                audioAmplitude = uiState.audioAmplitude,
                isWakeWordStandby = uiState.isWakeWordStandby,
                isLiveSpeaking = uiState.isLiveSpeaking,
                strangerRejectedSeq = uiState.strangerRejectedSeq,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .padding(horizontal = 16.dp)
        ) {
            // Header (2 clean rows so 360dp phones never wrap version badge or clip model name)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(listOf(CyanPulse, CyanDeep, SurfaceCard))
                                )
                                .border(1.5.dp, CyanPulse.copy(alpha = 0.85f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = JarvisIcons.AutoAwesome,
                                contentDescription = strings.jarvisLogoDesc,
                                tint = BgObsidian,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = strings.appTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CyanPulse.copy(alpha = 0.18f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                CyanPulse.copy(alpha = 0.50f)
                            ),
                            modifier = Modifier
                                .wrapContentWidth()
                                .testTag("header_version_badge")
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = CyanPulse,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        AnimatedVisibility(visible = uiState.crowdModeEnabled) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AmberWarn.copy(alpha = 0.22f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    AmberWarn.copy(alpha = 0.60f)
                                ),
                                modifier = Modifier
                                    .wrapContentWidth()
                                    .testTag("header_crowd_mode_badge")
                            ) {
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        com.example.R.string.str_crowd_mode_badge
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmberWarn,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = {
                                bookmarkDraft = ""
                                showBookmarkDialog = true
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quick_bookmark_button")
                        ) {
                            Box(
                                modifier = Modifier.padding(8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.BookmarkAdd,
                                    contentDescription = strings.quickBookmarkTitle,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                            modifier = Modifier.testTag("home_lang_switch")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                            ) {
                                listOf(
                                    AppLanguage.ENGLISH to strings.langSwitchEn,
                                    AppLanguage.BENGALI to strings.langSwitchBn
                                ).forEach { (lang, label) ->
                                    val selected = uiState.language == lang
                                    Surface(
                                        onClick = { onSelectLanguage(lang) },
                                        shape = RoundedCornerShape(50),
                                        color = if (selected) CyanPulse else Color.Transparent,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("home_lang_${lang.code}")
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) BgObsidian else SkyAccent,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Full provider + model name on its own uncrowded line directly under the title
                Text(
                    text = "${uiState.activeProvider.displayName} • ${uiState.activeModel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPulse,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp)
                        .testTag("header_model_subtitle")
                )
            }

            // v2.29 Home-Top Strip: Active Voice Mode Pill + "Speaking Alone" Button + Persistent 20-Phrase (10+10) Enrollment Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val modeText = when (val mode = uiState.activeVoiceMode) {
                        com.example.voice.ActiveVoiceMode.Live ->
                            AppStrings.get(uiState.language, com.example.R.string.str_voice_mode_live)
                        is com.example.voice.ActiveVoiceMode.LiveRetrying ->
                            AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_voice_mode_retrying,
                                mode.attempt,
                                mode.maxAttempts,
                                mode.timeoutSeconds
                            )
                        com.example.voice.ActiveVoiceMode.VoiceControllerFallback ->
                            AppStrings.get(uiState.language, com.example.R.string.str_voice_mode_vc_fallback)
                        com.example.voice.ActiveVoiceMode.VoiceControllerManual ->
                            AppStrings.get(uiState.language, com.example.R.string.str_voice_mode_vc)
                    }
                    val modeColor = when (uiState.activeVoiceMode) {
                        com.example.voice.ActiveVoiceMode.Live -> EmeraldOk
                        is com.example.voice.ActiveVoiceMode.LiveRetrying -> AmberWarn
                        com.example.voice.ActiveVoiceMode.VoiceControllerFallback -> AmberWarn
                        com.example.voice.ActiveVoiceMode.VoiceControllerManual -> SkyAccent
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = modeColor.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, modeColor.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_voice_mode_badge")
                    ) {
                        Text(
                            text = modeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = modeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Surface(
                        onClick = { onToggleSpeakingAlone(!uiState.speakingAloneEnabled) },
                        shape = RoundedCornerShape(50),
                        color = if (uiState.speakingAloneEnabled) EmeraldOk.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (uiState.speakingAloneEnabled) EmeraldOk.copy(alpha = 0.7f) else JarvisGlass.BorderLight
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_speaking_alone_button")
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                if (uiState.speakingAloneEnabled) {
                                    com.example.R.string.str_speaking_alone_on_chip
                                } else {
                                    com.example.R.string.str_speaking_alone_off_chip
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uiState.speakingAloneEnabled) EmeraldOk else TextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Uncertain voice confirmation tick card — placed ABOVE the X/20 progress bar (v2.32)
                AnimatedVisibility(visible = uiState.pendingUncertainVoicePrompt) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberWarn.copy(alpha = 0.18f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speaking_alone_confirm_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_speaking_alone_confirm_question
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            androidx.compose.material3.TextButton(
                                onClick = onConfirmSpeakingAloneYes,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("speaking_alone_yes_button")
                            ) {
                                Text(
                                    text = "✓ ${AppStrings.get(uiState.language, com.example.R.string.str_yes)}",
                                    color = EmeraldOk,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            androidx.compose.material3.TextButton(
                                onClick = onConfirmSpeakingAloneNo,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("speaking_alone_no_button")
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_no),
                                    color = RoseAlert,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Persistent 2-Stage (10 + 10 = 20) Enrollment Progress Bar at the top of Home
                val enrolledCount = uiState.enrollmentVerifiedCount.coerceIn(0, uiState.enrollmentTotalTarget)
                val enrollFraction = com.example.voice.EnrollmentStagePolicy.progressFraction(enrolledCount)
                val enrollStage = com.example.voice.EnrollmentStagePolicy.currentStage(enrolledCount)
                val animatedHomeEnroll by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = enrollFraction,
                    label = "home_enrollment_progress"
                )
                Surface(
                    onClick = onOpenEnrollment,
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("home_enrollment_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_home_enrollment_stage_label,
                                    enrollStage
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$enrolledCount / ${uiState.enrollmentTotalTarget}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (enrolledCount >= uiState.enrollmentTotalTarget) EmeraldOk else CyanPulse,
                                modifier = Modifier.testTag("home_enrollment_count_text")
                            )
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { animatedHomeEnroll },
                            color = if (enrolledCount >= uiState.enrollmentTotalTarget) EmeraldOk else CyanPulse,
                            trackColor = SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("home_enrollment_progress_bar")
                        )
                        val failureReason = uiState.enrollmentLastFailureReason
                        if (!failureReason.isNullOrBlank() && enrolledCount < uiState.enrollmentTotalTarget) {
                            Text(
                                text = failureReason,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_enrollment_failure_reason")
                            )
                        }
                    }
                }

                // Optional resume chip for incomplete Maya/Jarvis reply (10-min TTL)
                AnimatedVisibility(visible = uiState.incompleteSpeechPending) {
                    Surface(
                        onClick = onResumeIncompleteSpeech,
                        shape = RoundedCornerShape(10.dp),
                        color = VioletAccent.copy(alpha = 0.18f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, VioletAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("incomplete_speech_resume_chip")
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_incomplete_resume_chip
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Compact Jarvis | Maya Persona Switch + Short Active Model Chip + Voice Chip + Provider Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                    modifier = Modifier.testTag("persona_switch_row")
                ) {
                    Row(
                        modifier = Modifier.padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            AssistantPersona.JARVIS to com.example.R.string.str_persona_jarvis,
                            AssistantPersona.MAYA to com.example.R.string.str_persona_maya
                        ).forEach { (persona, labelRes) ->
                            val selected = uiState.activePersona == persona
                            Surface(
                                onClick = { onSelectPersona(persona) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) {
                                    if (persona == AssistantPersona.MAYA) Color(0xFFFF8AA6) else CyanPulse
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("persona_${persona.id}")
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) BgObsidian else TextPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Short active model chip (tapping still opens Top 50 Models dialog)
                val shortActiveModel = remember(uiState.activeModel) {
                    uiState.activeModel
                        .substringAfterLast('/')
                        .removePrefix("models/")
                        .removeSuffix("-preview")
                        .let { if (it.length > 18) it.take(16) + "…" else it }
                }
                Surface(
                    onClick = { showTop50Dialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = CyanPulse.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("quick_50_models_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.AutoAwesome,
                            contentDescription = strings.top50SectionTitle,
                            tint = CyanPulse,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = shortActiveModel,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Slim scrollable voice + provider strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = { showVoicePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceCard.copy(alpha = 0.56f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.40f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quick_voice_picker_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.RecordVoiceOver,
                            contentDescription = strings.voiceStyleLabel,
                            tint = CyanPulse,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = uiState.selectedVoice.apiVoiceName,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                            maxLines = 1
                        )
                    }
                }

                AiProvider.entries.forEach { provider ->
                    val isSelected = provider == uiState.activeProvider
                    val hasKey = if (isSelected) {
                        uiState.hasActiveKey
                    } else {
                        uiState.hasKeyByProvider[provider] == true
                    }
                    Surface(
                        onClick = { onSelectProvider(provider) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) CyanPulse.copy(alpha = 0.16f) else SurfaceCard.copy(alpha = 0.54f),
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.3.dp else 1.dp,
                            color = if (isSelected) CyanPulse else BorderSubtle
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_provider_${provider.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (hasKey) EmeraldOk else TextMuted)
                            )
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) CyanPulse else TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Compact side-by-side Live & Hands-free toggle pills
            AnimatedVisibility(visible = !isImeVisible) {
                val isLiveEffective = uiState.useGeminiLive && uiState.isOnline
                val statusDotColor = when {
                    !uiState.useGeminiLive -> TextMuted
                    uiState.isOnline -> EmeraldOk
                    else -> AmberWarn
                }
                val toggleHandsFreeAction = { enabled: Boolean ->
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    onToggleWakeWord(enabled, granted) {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { onToggleLiveVoice(!uiState.useGeminiLive) },
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .glassPanel(
                                shape = RoundedCornerShape(14.dp),
                                borderColor = if (isLiveEffective) CyanPulse.copy(alpha = 0.65f) else JarvisGlass.BorderLight,
                                tint = if (isLiveEffective) CyanPulse.copy(alpha = 0.14f) else SurfaceCard.copy(alpha = 0.25f),
                                elevation = 4.dp
                            )
                            .heightIn(min = 48.dp)
                            .testTag("talk_live_voice_switch")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                            Text(
                                text = AppStrings.get(uiState.language, com.example.R.string.str_live_short),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (uiState.useGeminiLive) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (uiState.useGeminiLive) "ON" else "OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusDotColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        onClick = { toggleHandsFreeAction(!uiState.wakeWordEnabled) },
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .glassPanel(
                                shape = RoundedCornerShape(14.dp),
                                borderColor = if (uiState.wakeWordEnabled) EmeraldOk.copy(alpha = 0.65f) else JarvisGlass.BorderLight,
                                tint = if (uiState.wakeWordEnabled) EmeraldOk.copy(alpha = 0.14f) else SurfaceCard.copy(alpha = 0.25f),
                                elevation = 4.dp
                            )
                            .heightIn(min = 48.dp)
                            .testTag("talk_wake_word_switch")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            uiState.isWakeWordStandby -> EmeraldOk
                                            uiState.wakeWordEnabled -> CyanPulse
                                            else -> TextMuted
                                        }
                                    )
                            )
                            Text(
                                text = AppStrings.get(uiState.language, com.example.R.string.str_hands_free_short),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (uiState.wakeWordEnabled) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (uiState.wakeWordEnabled) "ON" else "OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.wakeWordEnabled) EmeraldOk else TextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Non-blocking First-Launch Voice Model Download Card (hidden once model is verified on disk)
            val sv = uiState.speakerVerification
            val showModelCard = !sv.isModelPresent && (
                sv.isDownloadingModel ||
                    sv.modelActionError != null ||
                    (!uiState.modelDownloadDeferred &&
                        uiState.startupModelAction != com.example.voice.verification.StartupModelDownloadAction.READY)
                )
            AnimatedVisibility(visible = showModelCard) {
                val accentColor = when {
                    sv.modelActionError != null -> RoseAlert
                    sv.isDownloadingModel -> CyanPulse
                    else -> AmberWarn
                }
                val pct = sv.downloadProgress?.let { (it * 100f).toInt().coerceIn(0, 100) }
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("home_model_download_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_model_download_card_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor
                        )
                        val bodyText = when {
                            sv.isDownloadingModel -> AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_model_download_wifi_auto
                            )
                            sv.modelActionError != null -> AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_model_download_failed_retry
                            )
                            uiState.startupModelAction == com.example.voice.verification.StartupModelDownloadAction.AWAIT_METERED_PERMISSION ->
                                AppStrings.get(
                                    uiState.language,
                                    com.example.R.string.str_model_download_metered_prompt
                                )
                            else -> AppStrings.get(
                                uiState.language,
                                com.example.R.string.str_model_download_offline_notice
                            )
                        }
                        Text(
                            text = bodyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        if (sv.isDownloadingModel) {
                            if (sv.downloadProgress != null) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { sv.downloadProgress.coerceIn(0f, 1f) },
                                    color = CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(
                                    color = CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                            Text(
                                text = buildString {
                                    if (sv.downloadedMb > 0f) {
                                        append(String.format(java.util.Locale.US, "%.1f MB", sv.downloadedMb))
                                        if (sv.totalMb > 0f) {
                                            append(String.format(java.util.Locale.US, " / %.1f MB", sv.totalMb))
                                        }
                                    }
                                    if (pct != null) append(" ($pct%)")
                                    sv.etaSeconds?.takeIf { it > 0L }?.let { eta -> append(" • ETA ${eta}s") }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPulse
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val isRetry = sv.modelActionError != null ||
                                    uiState.startupModelAction == com.example.voice.verification.StartupModelDownloadAction.OFFLINE_MISSING
                                androidx.compose.material3.Button(
                                    onClick = { if (isRetry) onRetryVoiceModelDownload() else onDownloadVoiceModel() },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag(if (isRetry) "home_model_retry_button" else "home_model_download_now_button")
                                ) {
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            if (isRetry) com.example.R.string.str_model_download_retry_button
                                            else com.example.R.string.str_model_download_now_button
                                        )
                                    )
                                }
                                androidx.compose.material3.OutlinedButton(
                                    onClick = onDismissVoiceModelPrompt,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("home_model_download_later_button")
                                ) {
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            com.example.R.string.str_model_download_later_button
                                        ),
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Status / Error Banner (visible in red so mic/model/timeout errors show on-device without Logcat)
            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { err ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RoseAlert.copy(alpha = 0.20f)),
                        border = androidx.compose.foundation.BorderStroke(1.2.dp, RoseAlert.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onDismissError() }
                            .testTag("talk_error_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = strings.errorDismissHint,
                                tint = RoseAlert,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RoseAlert
                                )
                                Text(
                                    text = strings.errorDismissHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoseAlert.copy(alpha = 0.78f)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.missingResourcePrompt != null) {
                uiState.missingResourcePrompt?.let { missingPack ->
                    val missingTitle = if (uiState.language == AppLanguage.BENGALI) {
                        missingPack.titleBn
                    } else {
                        missingPack.titleEn
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.14f)),
                        border = androidx.compose.foundation.BorderStroke(1.2.dp, AmberWarn.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("talk_missing_resource_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = strings.missingResourceTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarn,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = String.format(strings.missingResourcePromptFormat, missingTitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onDismissMissingResource()
                                        onOpenResourceManager()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanPulse,
                                        contentColor = BgObsidian
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("talk_go_resource_manager_button")
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.CloudDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.goToResourceManagerButton)
                                }
                                OutlinedButton(
                                    onClick = onDismissMissingResource,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(strings.cancel, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.statusBanner != null) {
                uiState.statusBanner?.let { info ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EmeraldOk.copy(alpha = 0.14f)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onDismissBanner() }
                    ) {
                        Text(
                            text = info,
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldOk,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // v2.22 Online / Offline status line
            val modeLineRes = when {
                !uiState.isOnline -> com.example.R.string.str_status_offline_using_packs
                uiState.onlineSearchPastEventsEnabled || uiState.onlineSearchPersonNewsEnabled || uiState.onlineSearchGeneralEnabled ->
                    com.example.R.string.str_status_online_search_enabled
                else -> com.example.R.string.str_status_online_search_off
            }
            val modeLineColor = when {
                !uiState.isOnline -> AmberWarn
                uiState.onlineSearchPastEventsEnabled || uiState.onlineSearchPersonNewsEnabled || uiState.onlineSearchGeneralEnabled ->
                    EmeraldOk
                else -> CyanPulse
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = AppStrings.get(uiState.language, modeLineRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = modeLineColor,
                    modifier = Modifier
                        .glassPanel(
                            shape = RoundedCornerShape(50),
                            borderColor = modeLineColor.copy(alpha = 0.45f),
                            tint = modeLineColor.copy(alpha = 0.10f),
                            elevation = 4.dp
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("online_offline_status_line")
                )
            }

            // v2.22 Emotion keyword hint prompt ("এটা কি ধরে রাখবেন?") — never saves without answer
            uiState.pendingEmotionHint?.let { hint ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(16.dp),
                            borderColor = CyanPulse.copy(alpha = 0.65f),
                            tint = CyanPulse.copy(alpha = 0.12f)
                        )
                        .testTag("emotion_hint_prompt_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_emotion_hint_question),
                            style = MaterialTheme.typography.titleSmall,
                            color = CyanPulse
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_emotion_hint_keyword_note, hint.keyword),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onAcceptEmotionHint,
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_emotion_hint_keep_button))
                            }
                            TextButton(
                                onClick = onDismissEmotionHint,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_emotion_hint_no_button), color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // v2.22 Personal memory list picker (4 buttons: Like / Dislike / Knowledge / Learn Mode)
            uiState.pendingListPicker?.let { req ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(16.dp),
                            borderColor = EmeraldOk.copy(alpha = 0.65f),
                            tint = EmeraldOk.copy(alpha = 0.12f)
                        )
                        .testTag("list_picker_prompt_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_list_picker_question),
                            style = MaterialTheme.typography.titleSmall,
                            color = EmeraldOk
                        )
                        Text(
                            text = req.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            maxLines = 2
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onChooseListPicker(com.example.data.local.PersonalMemoryListType.LIKES_DISLIKES, "like") },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = BgObsidian),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_list_like_only), maxLines = 1)
                            }
                            Button(
                                onClick = { onChooseListPicker(com.example.data.local.PersonalMemoryListType.LIKES_DISLIKES, "dislike") },
                                colors = ButtonDefaults.buttonColors(containerColor = RoseAlert, contentColor = BgObsidian),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_list_dislike_only), maxLines = 1)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onChooseListPicker(com.example.data.local.PersonalMemoryListType.KNOWLEDGE, "") },
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_list_knowledge), maxLines = 1)
                            }
                            Button(
                                onClick = { onChooseListPicker(com.example.data.local.PersonalMemoryListType.LEARN_MODE, "") },
                                colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = BgObsidian),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_list_learn_mode), maxLines = 1)
                            }
                        }
                        TextButton(onClick = onDismissListPicker, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(AppStrings.get(uiState.language, com.example.R.string.str_dismiss_button), color = TextSecondary)
                        }
                    }
                }
            }

            // v2.22 First-time category confirmation prompt
            uiState.pendingFirstTimeConfirm?.let { req ->
                val catName = when (req.listType) {
                    com.example.data.local.PersonalMemoryListType.LIKES_DISLIKES -> when (req.polarity) {
                        "like" -> AppStrings.get(uiState.language, com.example.R.string.str_list_like_only)
                        "dislike" -> AppStrings.get(uiState.language, com.example.R.string.str_list_dislike_only)
                        else -> AppStrings.get(uiState.language, com.example.R.string.str_list_likes_dislikes)
                    }
                    com.example.data.local.PersonalMemoryListType.LEARN_MODE -> AppStrings.get(uiState.language, com.example.R.string.str_list_learn_mode)
                    else -> AppStrings.get(uiState.language, com.example.R.string.str_list_knowledge)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(16.dp),
                            borderColor = AmberWarn.copy(alpha = 0.65f),
                            tint = AmberWarn.copy(alpha = 0.14f)
                        )
                        .testTag("first_time_confirm_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_list_first_time_confirm_title, catName),
                            style = MaterialTheme.typography.titleSmall,
                            color = AmberWarn
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_list_first_time_confirm_desc, req.text, catName),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onConfirmFirstTimeListSave,
                                colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = BgObsidian),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_confirm_save_button))
                            }
                            TextButton(onClick = onDismissFirstTimeConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(strings.cancel, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // v2.22 Ask before online person-news search when no saved entry exists
            uiState.pendingOnlineNewsConfirm?.let { query ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(16.dp),
                            borderColor = CyanPulse.copy(alpha = 0.65f),
                            tint = CyanPulse.copy(alpha = 0.12f)
                        )
                        .testTag("online_news_confirm_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_news_ask_online_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = CyanPulse
                        )
                        Text(
                            text = AppStrings.get(uiState.language, com.example.R.string.str_news_ask_online_desc, query),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onConfirmOnlineNewsSearch,
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(AppStrings.get(uiState.language, com.example.R.string.str_news_allow_online_button))
                            }
                            TextButton(onClick = onDismissOnlineNewsConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(strings.cancel, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // Re-enrollment prompt banner after v2.21 update (old voiceprint stays active until new one is saved)
            val needsReEnrollAfterUpdate = uiState.speakerVerification.hasVoiceprint &&
                uiState.lastEnrolledVersionCode < BuildConfig.VERSION_CODE
            AnimatedVisibility(visible = needsReEnrollAfterUpdate && !isImeVisible) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(16.dp),
                            borderColor = AmberWarn.copy(alpha = 0.65f),
                            tint = AmberWarn.copy(alpha = 0.14f),
                            elevation = 8.dp
                        )
                        .testTag("re_enroll_update_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.reEnrollUpdateBannerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AmberWarn
                            )
                            Text(
                                text = strings.reEnrollUpdateBannerDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                        Button(
                            onClick = onOpenEnrollment,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberWarn,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("home_re_enroll_button")
                        ) {
                            Text(strings.reEnrollNowButton, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            val availableUpdate = uiState.updateCheckResult as? UpdateCheckResult.UpdateAvailable
            AnimatedVisibility(visible = availableUpdate != null) {
                availableUpdate?.let { update ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                        border = null,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .glassPanel(
                                shape = RoundedCornerShape(16.dp),
                                borderColor = CyanPulse.copy(alpha = 0.65f),
                                tint = CyanPulse.copy(alpha = 0.12f),
                                elevation = 8.dp
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = String.format(strings.updateAvailableTitle, update.latestVersionName),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyanPulse,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onStartInAppUpdate(update.downloadUrl) },
                                    enabled = apkUpdateState !is ApkUpdateUiState.Downloading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanPulse,
                                        contentColor = BgObsidian
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("home_update_button")
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.updateActionShort)
                                }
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
                                is ApkUpdateUiState.NeedsInstallPermission -> {
                                    Text(
                                        text = "${strings.updateInstallPermissionTitle}: ${strings.updateInstallPermissionDesc}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarn
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onOpenInstallPermissionSettings,
                                            colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = BgObsidian),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(strings.updateGrantPermissionButton)
                                        }
                                        OutlinedButton(
                                            onClick = onRetryInAppInstall,
                                            modifier = Modifier.heightIn(min = 48.dp)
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
            }

            // Live Screen Share Active Banner
            AnimatedVisibility(visible = uiState.isScreenSharing) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CyanPulse.copy(alpha = 0.16f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.ScreenShare,
                                contentDescription = null,
                                tint = CyanPulse,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.liveScreenActiveBanner,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPulse
                            )
                        }
                        OutlinedButton(
                            onClick = { ScreenFrameBus.stopSharing(context) },
                            border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("stop_screen_share_button")
                        ) {
                            Text(strings.stopSharing, color = RoseAlert)
                        }
                    }
                }
            }

            // Live Camera Viewfinder (Gemini Live Video Vision)
            AnimatedVisibility(visible = uiState.isCameraLiveActive && !isImeVisible) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, CyanPulse.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(185.dp)
                        .padding(vertical = 6.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiveCameraPreview(
                            useFrontCamera = uiState.useFrontCamera,
                            onFrameCaptured = onSendLiveVisionFrame
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = BgObsidian.copy(alpha = 0.72f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(RoseAlert)
                                )
                                Text(
                                    text = "LIVE VISION",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = onFlipCamera,
                                shape = CircleShape,
                                color = BgObsidian.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("flip_camera_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = JarvisIcons.Cameraswitch,
                                        contentDescription = "Switch camera",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { onToggleCamera(false) },
                                shape = CircleShape,
                                color = BgObsidian.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("close_camera_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = strings.stopSharing,
                                        tint = RoseAlert,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Missing API key setup prompt (hidden while typing so keyboard never covers input)
            if (!uiState.hasActiveKey && !isImeVisible) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.64f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.Key,
                                contentDescription = null,
                                tint = CyanPulse
                            )
                            Text(
                                text = strings.noKeyTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = strings.noKeySubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onOpenSettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanPulse,
                                    contentColor = BgObsidian
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("open_settings_cta")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(strings.openSettings)
                            }
                            OutlinedButton(
                                onClick = {
                                    val url = uiState.activePlatform.apiKeyUrl
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                    }
                                },
                                border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("talk_get_api_key_cta")
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.OpenInNew,
                                    contentDescription = null,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = String.format(
                                        strings.getOfficialApiKey,
                                        uiState.activePlatform.websiteName
                                    ),
                                    color = CyanPulse,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Active state indicator (no conversation transcript shown)
            val statusLabel = when {
                uiState.voiceState == VoiceSessionState.IDLE && uiState.isWakeWordStandby ->
                    strings.wakeStandbyStatus
                uiState.voiceState == VoiceSessionState.IDLE -> strings.tapToSpeak
                uiState.voiceState == VoiceSessionState.LISTENING -> strings.tapToStop
                uiState.voiceState == VoiceSessionState.LIVE_CONNECTING -> strings.connectingLive
                uiState.voiceState == VoiceSessionState.LIVE_ACTIVE -> strings.tapToEndLive
                uiState.voiceState == VoiceSessionState.THINKING -> "${strings.appTitle}: ${strings.thinking}"
                else -> strings.speaking
            }

            // Hidden-chat Private Voice Stage + Live Voice Recognition Monitor + Centerpiece Jarvis Orb
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Live Voice Recognition & Pipeline Status Card (tappable -> jumps to Only My Voice in Settings)
                    val sv = uiState.speakerVerification
                    val scoreVal = sv.lastSimilarityScore
                    val verdictColor = when {
                        uiState.isStrangerRejected -> RoseAlert
                        !sv.enabled -> SkyAccent
                        !sv.isModelPresent -> RoseAlert
                        sv.lastAccepted == true && scoreVal != null -> EmeraldOk
                        sv.lastAccepted == false && scoreVal != null -> RoseAlert
                        else -> CyanPulse
                    }
                    val verdictText = when {
                        !sv.enabled -> strings.recognitionGateOffLabel
                        !sv.isModelPresent -> strings.recognitionModelMissingLabel
                        sv.lastAccepted == true && scoreVal != null ->
                            String.format(java.util.Locale.US, strings.recognitionMatchedLabel, scoreVal, sv.threshold)
                        sv.lastAccepted == false && scoreVal != null ->
                            String.format(java.util.Locale.US, strings.recognitionRejectedLabel, scoreVal, sv.threshold)
                        else ->
                            String.format(java.util.Locale.US, strings.recognitionWaitingLabel, sv.threshold)
                    }
                    val rawEventText = uiState.lastRecognitionEvent.ifBlank { uiState.liveStatusDetail }
                    val eventText = if (rawEventText == strings.wakeStandbyStatus &&
                        !uiState.isStrangerRejected &&
                        uiState.errorMessage == null
                    ) {
                        ""
                    } else {
                        rawEventText
                    }
                    val eventColor = when {
                        eventText.contains("error", ignoreCase = true) ||
                            eventText.contains("ignored", ignoreCase = true) ||
                            eventText.contains("rejected", ignoreCase = true) ||
                            eventText.contains("fail", ignoreCase = true) ||
                            eventText.contains("unavailable", ignoreCase = true) ||
                            eventText.contains("blocked", ignoreCase = true) ||
                            eventText.contains("চিনতে পারেনি") ||
                            eventText.contains("মেলেনি") ||
                            eventText.contains("আপনার না") ||
                            eventText.contains("এরর") -> RoseAlert
                        eventText.contains("matched", ignoreCase = true) ||
                            eventText.contains("ready", ignoreCase = true) ||
                            eventText.contains("Wake word", ignoreCase = true) ||
                            eventText.contains("চিনতে পেরেছে") ||
                            eventText.contains("শোনা গেছে") ||
                            eventText.contains("অপেক্ষা") -> EmeraldOk
                        else -> TextSecondary
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent,
                        border = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                shape = RoundedCornerShape(16.dp),
                                borderColor = verdictColor.copy(alpha = 0.56f),
                                tint = verdictColor.copy(alpha = 0.08f),
                                elevation = 6.dp
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenOnlyMyVoiceSettings)
                            .testTag("voice_recognition_monitor_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_voice_status_short),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sv.enabled) EmeraldOk.copy(alpha = 0.16f) else SurfaceElevated
                                    ) {
                                        Text(
                                            text = if (sv.enabled) strings.voiceLockOnChip else strings.voiceLockOffChip,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (sv.enabled) EmeraldOk else TextSecondary,
                                            modifier = Modifier
                                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                                .testTag("talk_voice_lock_badge")
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = verdictColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = uiState.voiceState.name.replace('_', ' '),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = verdictColor,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = JarvisIcons.ChevronRight,
                                        contentDescription = strings.openOnlyMyVoiceSettingsHint,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Speaker Verification Match/Reject Banner + Heard Phrase + Stranger Warning
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = verdictColor.copy(alpha = 0.14f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    verdictColor.copy(alpha = 0.40f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(verdictColor)
                                        )
                                        Text(
                                            text = verdictText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = verdictColor,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.testTag("talk_speaker_verdict_text")
                                        )
                                    }

                                    val displayScore = uiState.lastHeardScore ?: scoreVal
                                    val isRejectedState = uiState.isStrangerRejected ||
                                        (sv.enabled && sv.lastAccepted == false && scoreVal != null) ||
                                        (displayScore != null && displayScore < 0.35f && sv.enabled)
                                    val isMatchedState = !isRejectedState &&
                                        (uiState.lastHeardMatched == true ||
                                            (displayScore != null && displayScore >= 0.35f && sv.lastAccepted != false))

                                    // Steady high-contrast red box when voice does NOT match (no flashing, stays visible until next valid voice)
                                    if (isRejectedState) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = RoseAlert.copy(alpha = 0.24f),
                                            border = androidx.compose.foundation.BorderStroke(1.5.dp, RoseAlert),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("talk_stranger_rejected_box")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = strings.voiceMismatchHeader,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = Color(0xFFFFB3C1),
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("talk_stranger_rejected_text")
                                                    )
                                                    if (displayScore != null) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = RoseAlert.copy(alpha = 0.32f)
                                                        ) {
                                                            Text(
                                                                text = String.format(java.util.Locale.US, strings.voiceScoreBadge, displayScore),
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = FontWeight.Bold,
                                                                color = TextPrimary,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                if (uiState.lastHeardPhrase.isNotBlank()) {
                                                    Text(
                                                        text = String.format(strings.heardPrefix, uiState.lastHeardPhrase),
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.testTag("talk_heard_mismatch_phrase")
                                                    )
                                                }
                                                Text(
                                                    text = strings.strangerRejectedWarning,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color(0xFFFFD6DE)
                                                )
                                            }
                                        }
                                    } else if (uiState.lastHeardPhrase.isNotBlank()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = String.format(strings.heardPrefix, uiState.lastHeardPhrase),
                                                style = if (isMatchedState) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isMatchedState) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isMatchedState) EmeraldOk else CyanPulse,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("talk_heard_matched_phrase")
                                            )
                                            if (displayScore != null) {
                                                Spacer(Modifier.width(8.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = (if (isMatchedState) EmeraldOk else CyanPulse).copy(alpha = 0.22f)
                                                ) {
                                                    Text(
                                                        text = String.format(java.util.Locale.US, strings.voiceScoreBadge, displayScore),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isMatchedState) EmeraldOk else CyanPulse,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (sv.enabled && !sv.isModelPresent) {
                                Button(
                                    onClick = onOpenResourceManager,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanPulse,
                                        contentColor = BgObsidian
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("monitor_go_resource_manager_button")
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.CloudDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.goToResourceManagerButton)
                                }
                            }

                            // Live Mic Signal Meter
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = strings.recognitionSignalLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(SurfaceElevated)
                                ) {
                                    val safeAmp = if (uiState.audioAmplitude.isFinite()) {
                                        uiState.audioAmplitude.coerceIn(0.03f, 1f)
                                    } else {
                                        0.03f
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(safeAmp)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (safeAmp > 0.08f) EmeraldOk else CyanPulse.copy(alpha = 0.45f)
                                            )
                                    )
                                }
                            }

                            if (eventText.isNotBlank()) {
                                Text(
                                    text = eventText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = eventColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("talk_recognition_event_text")
                                )
                            }
                        }
                    }

                    // Pending "Should I remember this?" confirmation card
                    uiState.pendingMemoryConfirm?.let { pending ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassPanel(
                                    shape = RoundedCornerShape(16.dp),
                                    borderColor = AmberWarn.copy(alpha = 0.60f),
                                    tint = AmberWarn.copy(alpha = 0.12f),
                                    elevation = 6.dp
                                )
                                .testTag("pending_memory_confirm_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_memory_confirm_question),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmberWarn
                                )
                                Text(
                                    text = "“${pending.text}”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = onConfirmMemorySave,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EmeraldOk,
                                            contentColor = BgObsidian
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("confirm_memory_save_button")
                                    ) {
                                        Text(AppStrings.get(uiState.language, com.example.R.string.str_memory_confirm_save))
                                    }
                                    OutlinedButton(
                                        onClick = onDismissMemoryConfirm,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("dismiss_memory_save_button")
                                    ) {
                                        Text(
                                            AppStrings.get(uiState.language, com.example.R.string.str_memory_confirm_skip),
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Centerpiece: Jarvis Hologram Orb OR Animated Maya Portrait
                    AnimatedVisibility(visible = !isImeVisible) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            val orbTapAction = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                onMicTapped(granted) {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            if (uiState.activePersona == AssistantPersona.MAYA) {
                                MayaAnimatedPortrait(
                                    voiceState = uiState.voiceState,
                                    amplitude = uiState.audioAmplitude,
                                    customPortraitPath = uiState.mayaConfig.portraitPath,
                                    contentDescriptionText = AppStrings.get(uiState.language, com.example.R.string.str_maya_portrait_desc),
                                    isStrangerRejected = uiState.isStrangerRejected,
                                    onClick = orbTapAction
                                )
                            } else {
                                JarvisHologramOrb(
                                    voiceState = uiState.voiceState,
                                    audioAmplitude = uiState.audioAmplitude,
                                    isWakeWordStandby = uiState.isWakeWordStandby,
                                    isLiveSpeaking = uiState.isLiveSpeaking,
                                    strangerRejectedSeq = uiState.strangerRejectedSeq,
                                    contentDescription = statusLabel,
                                    onClick = orbTapAction
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .glassPanel(
                                        shape = RoundedCornerShape(50),
                                        borderColor = when {
                                            uiState.isStrangerRejected -> RoseAlert.copy(alpha = 0.65f)
                                            uiState.voiceState == VoiceSessionState.IDLE && uiState.isWakeWordStandby -> EmeraldOk.copy(alpha = 0.50f)
                                            else -> JarvisGlass.BorderLight
                                        },
                                        tint = when {
                                            uiState.isStrangerRejected -> RoseAlert.copy(alpha = 0.24f)
                                            uiState.voiceState == VoiceSessionState.IDLE && uiState.isWakeWordStandby -> EmeraldOk.copy(alpha = 0.14f)
                                            else -> CyanPulse.copy(alpha = 0.08f)
                                        },
                                        elevation = 6.dp
                                    )
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = when {
                                        uiState.isStrangerRejected -> RoseAlert
                                        uiState.voiceState == VoiceSessionState.IDLE && uiState.isWakeWordStandby -> EmeraldOk
                                        uiState.voiceState == VoiceSessionState.IDLE -> TextPrimary
                                        else -> CyanPulse
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (uiState.voiceState == VoiceSessionState.LIVE_CONNECTING &&
                                uiState.liveStatusDetail.isNotBlank()
                            ) {
                                Text(
                                    text = uiState.liveStatusDetail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (uiState.voiceState == VoiceSessionState.IDLE && !isImeVisible) {
                        Text(
                            text = strings.starterTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = TextSecondary
                        )
                        listOf(
                            strings.starterPrompt1,
                            strings.starterPrompt2,
                            strings.starterPrompt3
                        ).forEachIndexed { idx, prompt ->
                            Surface(
                                onClick = {
                                    if (uiState.hasActiveKey) {
                                        onSendText(prompt, null)
                                    } else {
                                        onOpenSettings()
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceCard.copy(alpha = 0.56f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("starter_prompt_$idx")
                            ) {
                                Text(
                                    text = "“$prompt”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                // Optional quick text input bar
                AnimatedVisibility(visible = showTextInput) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (attachedImageBase64 != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CyanPulse.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = strings.photoAttachedBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanPulse
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = strings.cancel,
                                        tint = RoseAlert,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { attachedImageBase64 = null }
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                placeholder = {
                                    Text(
                                        text = strings.typeMessageHint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyanPulse,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedContainerColor = SurfaceCard,
                                    unfocusedContainerColor = SurfaceCard,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (draftText.isNotBlank() || attachedImageBase64 != null) {
                                            onSendText(draftText, attachedImageBase64)
                                            draftText = ""
                                            attachedImageBase64 = null
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(inputFocusRequester)
                                    .testTag("chat_text_input")
                            )
                            Surface(
                                onClick = {
                                    if (draftText.isNotBlank() || attachedImageBase64 != null) {
                                        onSendText(draftText, attachedImageBase64)
                                        draftText = ""
                                        attachedImageBase64 = null
                                    }
                                },
                                shape = CircleShape,
                                color = CyanPulse,
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("send_text_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = strings.send,
                                        tint = BgObsidian
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom grouped Menu button + Stop Speaking controls
                AnimatedVisibility(visible = !isImeVisible) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                    ) {
                        // Single frosted-glass "Menu / মেনু" button opening ModalBottomSheet
                        Surface(
                            onClick = { showActionMenuSheet = true },
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .glassPanel(
                                    shape = RoundedCornerShape(24.dp),
                                    borderColor = JarvisGlass.BorderLight,
                                    tint = Color.White.copy(alpha = 0.14f),
                                    elevation = 8.dp
                                )
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("home_menu_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = AppStrings.get(uiState.language, com.example.R.string.str_menu_button),
                                    tint = CyanPulse,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = AppStrings.get(uiState.language, com.example.R.string.str_menu_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }

                        // Stop Speaking (mute/stop) + clear "থামো" / "Stop" button (stops speech only)
                        if (uiState.voiceState == VoiceSessionState.SPEAKING || uiState.isLiveSpeaking) {
                            Surface(
                                onClick = onStopSpeechOnly,
                                shape = RoundedCornerShape(24.dp),
                                color = AmberWarn.copy(alpha = 0.22f),
                                border = androidx.compose.foundation.BorderStroke(1.2.dp, AmberWarn),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("stop_speech_only_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            com.example.R.string.str_stop_speech_button
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = AmberWarn,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                onClick = onStopSpeaking,
                                shape = CircleShape,
                                color = RoseAlert.copy(alpha = 0.2f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("stop_speaking_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = JarvisIcons.VolumeOff,
                                        contentDescription = strings.stopSpeaking,
                                        tint = RoseAlert
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBookmarkDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarkDialog = false },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = strings.quickBookmarkTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = bookmarkDraft,
                        onValueChange = { bookmarkDraft = it },
                        placeholder = { Text(strings.quickBookmarkHint) },
                        minLines = 3,
                        maxLines = 5,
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
                            .testTag("quick_bookmark_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (bookmarkDraft.isNotBlank()) {
                            onAddBookmarkNote(bookmarkDraft)
                            showBookmarkDialog = false
                        }
                    },
                    enabled = bookmarkDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("save_quick_bookmark_button")
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showBookmarkDialog = false },
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(strings.cancel, color = TextPrimary)
                }
            }
        )
    }

    if (showVoicePicker) {
        AlertDialog(
            onDismissRequest = { showVoicePicker = false },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = strings.chooseVoiceTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    JarvisVoice.entries.forEach { voice ->
                        val selected = uiState.activeVoice == voice
                        Surface(
                            onClick = {
                                onSelectVoice(voice)
                                showVoicePicker = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) CyanPulse.copy(alpha = 0.2f) else SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_voice_${voice.apiVoiceName}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = voice.displayLabel(uiState.language),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) CyanPulse else TextPrimary
                                )
                                if (selected) {
                                    Text(
                                        text = "✓",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CyanPulse
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showVoicePicker = false },
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(strings.cancel, color = TextPrimary)
                }
            }
        )
    }

    if (showActionMenuSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showActionMenuSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceNavy.copy(alpha = 0.94f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = AppStrings.get(uiState.language, com.example.R.string.str_menu_sheet_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                val menuItems = listOf(
                    Triple(
                        AppStrings.get(uiState.language, com.example.R.string.str_menu_camera),
                        if (uiState.isCameraLiveActive) JarvisIcons.VideocamOff else JarvisIcons.Videocam,
                        "menu_action_camera"
                    ) to {
                        showActionMenuSheet = false
                        if (uiState.isCameraLiveActive) {
                            onToggleCamera(false)
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) onToggleCamera(true)
                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    Triple(
                        AppStrings.get(uiState.language, com.example.R.string.str_menu_screen),
                        if (uiState.isScreenSharing) JarvisIcons.StopScreenShare else JarvisIcons.ScreenShare,
                        "menu_action_screen"
                    ) to {
                        showActionMenuSheet = false
                        if (uiState.isScreenSharing) {
                            ScreenFrameBus.stopSharing(context)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationThenScreenLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                                as MediaProjectionManager
                            screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                        }
                    },
                    Triple(
                        AppStrings.get(uiState.language, com.example.R.string.str_menu_photo),
                        JarvisIcons.AddPhotoAlternate,
                        "menu_action_photo"
                    ) to {
                        showActionMenuSheet = false
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    Triple(
                        AppStrings.get(uiState.language, com.example.R.string.str_menu_keyboard),
                        JarvisIcons.Keyboard,
                        "menu_action_keyboard"
                    ) to {
                        showActionMenuSheet = false
                        showTextInput = !showTextInput
                    },
                    Triple(
                        AppStrings.get(uiState.language, com.example.R.string.str_menu_settings),
                        Icons.Filled.Settings,
                        "menu_action_settings"
                    ) to {
                        showActionMenuSheet = false
                        onOpenSettings()
                    }
                )

                menuItems.forEach { (meta, action) ->
                    Surface(
                        onClick = action,
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                shape = RoundedCornerShape(16.dp),
                                borderColor = JarvisGlass.BorderLight,
                                tint = Color.White.copy(alpha = 0.12f),
                                elevation = 4.dp
                            )
                            .heightIn(min = 52.dp)
                            .testTag(meta.third)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = meta.second,
                                contentDescription = meta.first,
                                tint = CyanPulse,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = meta.first,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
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
}

