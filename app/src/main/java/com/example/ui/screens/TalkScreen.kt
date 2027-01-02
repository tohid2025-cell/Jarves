package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.network.ApkUpdateUiState
import com.example.diagnostics.JarvisTerminalLog
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AssistantPersona
import com.example.model.VoiceSessionState
import com.example.ui.JarvisUiState
import com.example.data.network.UpdateCheckResult
import com.example.ui.components.HomeMiniMusicPlayer
import com.example.ui.components.HomeUpdatePanelDialog
import com.example.ui.components.JarvisAppIconBadge
import com.example.ui.components.JarvisFullScreenHologramBackdrop
import com.example.ui.components.LiveStatusSoundBar
import com.example.ui.components.LiveTranscriptPanel
import com.example.ui.components.MayaAvatarBubble
import com.example.ui.components.PersonaSwipeSwitch
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.JarvisMotion
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.ui.theme.refGlassCard
import com.example.ui.theme.refGlassPill
import com.example.ui.theme.springPressScale
import com.example.vision.LiveCameraPreview
import com.example.voice.EnrollmentStagePolicy
import com.example.voice.LiveTranscriptReducer
import com.example.voice.LiveVoiceController

@Composable
fun TalkScreen(
    uiState: JarvisUiState,
    onMicTapped: (hasPermission: Boolean, requestPermission: () -> Unit) -> Unit,
    onPermissionGranted: () -> Unit,
    onPermissionDenied: () -> Unit,
    onSendText: (String, String?) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onSelectPersona: (AssistantPersona) -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onFlipCamera: () -> Unit,
    onSendLiveVisionFrame: (ByteArray) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenEnrollment: () -> Unit,
    onToggleSpeakingAlone: (Boolean) -> Unit,
    onBubbleSizeChanged: (Float) -> Unit,
    onResumeEnsureWakeWord: () -> Unit,
    onDismissError: () -> Unit,
    onStopSpeechOnly: () -> Unit = {},
    onClearLiveTranscript: () -> Unit = {},
    onSetLiveTranscriptOpen: (Boolean) -> Unit = {},
    onOpenTerminal: () -> Unit = {},
    hasLastCrashNotice: Boolean = false,
    onDismissCrashNotice: () -> Unit = {},
    onToggleOfflineMode: (Boolean) -> Unit = {},
    activeSkillNames: List<String> = emptyList(),
    apkUpdateState: ApkUpdateUiState = ApkUpdateUiState.Idle,
    hasUpdateAvailable: Boolean = false,
    homeUpdatePanelOpen: Boolean = false,
    onOpenUpdates: () -> Unit = onOpenSettings,
    onUpdateButtonClick: () -> Unit = onOpenUpdates,
    onDismissUpdatePanel: () -> Unit = {},
    onStartUpdateDownload: (String) -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {},
    onInstallUpdateClick: () -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    openTextInputTrigger: Int = 0,
    onConsumeOpenTextInput: () -> Unit = {},
    onReopenSetup: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val strings = AppStrings.forLanguage(uiState.language)

    val isLiveSessionActive = uiState.voiceState != VoiceSessionState.IDLE || uiState.isLiveSpeaking
    val liveStatusKind = LiveTranscriptReducer.resolveStatus(
        voiceState = uiState.voiceState,
        isLiveSpeaking = uiState.isLiveSpeaking,
        isSilenced = uiState.isSilenced
    )

    var showTextInput by rememberSaveable { mutableStateOf(false) }
    var draftText by rememberSaveable { mutableStateOf("") }
    var hasPromptedStartupPermissions by rememberSaveable { mutableStateOf(false) }
    var showLiveOptionsPanel by rememberSaveable { mutableStateOf(false) }
    val inputFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isLiveSessionActive) {
        if (!isLiveSessionActive) {
            showLiveOptionsPanel = false
        }
    }

    BackHandler(enabled = isLiveSessionActive && (showLiveOptionsPanel || uiState.liveTranscriptOpen)) {
        JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.UI,
            stage = "LIVE_BACK_PRESSED",
            component = "TalkScreen",
            message = "LIVE_BACK_PRESSED minimized_panel_live_kept_active"
        )
        JarvisTerminalLog.recordOk(
            category = com.example.diagnostics.TerminalCategory.UI,
            stage = "BACK_TO_APP_HOME",
            component = "TalkScreen",
            message = "BACK_TO_APP_HOME from=TalkLivePanel live=true"
        )
        if (showLiveOptionsPanel) {
            showLiveOptionsPanel = false
        } else {
            onSetLiveTranscriptOpen(false)
        }
        com.example.overlay.FloatingOrbBus.setLiveOrWakeState(context, true)
    }

    LaunchedEffect(openTextInputTrigger) {
        if (openTextInputTrigger > 0) {
            showTextInput = true
            onConsumeOpenTextInput()
            kotlinx.coroutines.delay(120)
            try {
                inputFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumeEnsureWakeWord()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onPermissionGranted() else onPermissionDenied()
    }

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

    val mayaTapAction = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        onMicTapped(granted) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val liveModelName = LiveVoiceController.DEFAULT_LIVE_MODEL
    val enrolledCount = uiState.enrollmentVerifiedCount.coerceIn(0, uiState.enrollmentTotalTarget)
    val enrollFraction by animateFloatAsState(
        targetValue = EnrollmentStagePolicy.progressFraction(enrolledCount),
        label = "home_enrollment_progress"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(BgObsidian, SurfaceNavy.copy(alpha = 0.48f), BgObsidian)
                )
            )
    ) {
        val maxDragX = with(density) { (maxWidth / 2f).toPx() }
        val maxDragY = with(density) { (maxHeight / 2f).toPx() }

        // Ambient animated backdrop stays clean and subtle
        JarvisFullScreenHologramBackdrop(
            voiceState = uiState.voiceState,
            audioAmplitude = uiState.audioAmplitude,
            isWakeWordStandby = uiState.isWakeWordStandby,
            isLiveSpeaking = uiState.isLiveSpeaking,
            strangerRejectedSeq = uiState.strangerRejectedSeq,
            modifier = Modifier.fillMaxSize()
        )

        // All home screen UI hides completely while a live voice session is active (PART 3)
        AnimatedVisibility(
            visible = !isLiveSessionActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 700.dp)
                        .padding(horizontal = 20.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                // 1. Header: Large "Jarvis" title + changeable App Icon on left, Settings Gear on top-right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        JarvisAppIconBadge(
                            choice = uiState.appIconChoice,
                            contentDescription = strings.jarvisLogoDesc,
                            size = 40.dp,
                            modifier = Modifier.testTag("home_app_icon_badge")
                        )
                        Text(
                            text = strings.appTitle,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("home_jarvis_title")
                        )
                        Icon(
                            imageVector = JarvisIcons.AutoAwesome,
                            contentDescription = null,
                            tint = JarvisGlassPalette.CyanGlow.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val settingsInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier
                                .size(48.dp)
                                .springPressScale(settingsInteraction, 0.90f)
                                .refGlassPill(
                                    shape = CircleShape,
                                    borderColor = JarvisGlassPalette.PillBorder,
                                    elevation = 0.dp
                                )
                        ) {
                            IconButton(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "SETTINGS_OPEN",
                                        screen = "Home",
                                        source = "Home > Top-right Settings Gear"
                                    )
                                    onOpenSettings()
                                },
                                interactionSource = settingsInteraction,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_settings_gear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = strings.navSettings,
                                    tint = Color(0xFFBDE6F2),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // v2.61 FIX 1: Dedicated Update button between Settings gear and Terminal icon
                        val updateInteraction = remember { MutableInteractionSource() }
                        val isCheckingUpdate = uiState.updateCheckResult is UpdateCheckResult.Checking
                        val badgeColor = if (apkUpdateState is ApkUpdateUiState.ReadyToInstall) {
                            EmeraldOk
                        } else {
                            RoseAlert
                        }
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Transparent,
                                modifier = Modifier
                                    .size(48.dp)
                                    .springPressScale(updateInteraction, 0.90f)
                                    .refGlassPill(
                                        shape = CircleShape,
                                        borderColor = if (hasUpdateAvailable) {
                                            badgeColor.copy(alpha = 0.85f)
                                        } else {
                                            JarvisGlassPalette.PillBorder
                                        },
                                        elevation = 0.dp
                                    )
                            ) {
                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "UPDATE_BUTTON_TAP",
                                            screen = "Home",
                                            source = "Home > Top-right Update Button"
                                        )
                                        onUpdateButtonClick()
                                    },
                                    interactionSource = updateInteraction,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("home_update_button")
                                ) {
                                    if (isCheckingUpdate) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            color = JarvisGlassPalette.CyanGlow,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = JarvisIcons.SystemUpdate,
                                            contentDescription = stringResource(R.string.home_update_button_desc),
                                            tint = if (hasUpdateAvailable) badgeColor else Color(0xFFBDE6F2),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                            if (hasUpdateAvailable) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 5.dp, end = 5.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(BgObsidian)
                                        .padding(1.5.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                        .testTag("home_update_indicator_dot")
                                )
                            }
                        }

                        // Reserve space for the always-visible pinned Terminal button overlay
                        Spacer(Modifier.width(48.dp))
                    }
                }

                // One-line crash recovery notice (survives restart via last_crash.json)
                if (hasLastCrashNotice) {
                    Surface(
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "TERMINAL_OPEN",
                                screen = "Home",
                                source = "Home > Crash Notice Banner"
                            )
                            onDismissCrashNotice()
                            onOpenTerminal()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = RoseAlert.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .heightIn(min = 48.dp)
                            .testTag("home_crash_notice_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.Terminal,
                                contentDescription = null,
                                tint = RoseAlert,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.crash_notice_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Active skill pill: single line with strict ellipsis (...) so long names never break layout
                if (activeSkillNames.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .refGlassPill(
                                shape = RoundedCornerShape(999.dp),
                                borderColor = JarvisGlassPalette.PillBorder,
                                elevation = 0.dp
                            )
                            .testTag("home_active_skill_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldOk)
                            )
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    R.string.skills_active_banner_fmt,
                                    activeSkillNames.joinToString(", ")
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary.copy(alpha = 0.90f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Honest persistent notice when no API key is saved (e.g., user tapped "পরে দেব")
                if (!uiState.hasSavedGeminiKey && !uiState.offlineModeEnabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = JarvisGlassPalette.CardTop,
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onReopenSetup)
                            .testTag("persistent_no_key_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.Key,
                                contentDescription = null,
                                tint = AmberWarn,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = AppStrings.get(uiState.language, R.string.setup_persistent_no_key_banner),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // v2.56 FIX 5: Show Update Download / Install button right on Home (never auto-installs)
                when (val upd = apkUpdateState) {
                    is ApkUpdateUiState.Downloading -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CyanPulse.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("home_update_downloading_banner")
                        ) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    R.string.update_downloading_pct_fmt,
                                    (upd.progress * 100).toInt().coerceIn(0, 100)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPulse,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    is ApkUpdateUiState.ReadyToInstall -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldOk.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("home_update_install_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, R.string.update_ready_banner),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldOk,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = onInstallUpdateClick,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldOk,
                                        contentColor = BgObsidian
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("home_install_update_button")
                                ) {
                                    Text(AppStrings.get(uiState.language, R.string.update_install_button))
                                }
                            }
                        }
                    }
                    is ApkUpdateUiState.NeedsInstallPermission -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmberWarn.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("home_update_permission_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = AppStrings.get(uiState.language, R.string.update_install_permission_needed),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberWarn,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = onOpenInstallPermissionSettings,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberWarn,
                                        contentColor = BgObsidian
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("home_install_perm_button")
                                ) {
                                    Text(AppStrings.get(uiState.language, R.string.perm_grant_button))
                                }
                            }
                        }
                    }
                    else -> Unit
                }

                // v2.46 PART 3: Frosted-glass mini music player between header and Maya switch on normal Home
                HomeMiniMusicPlayer(
                    screenLabel = "Home",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                )

                // 3. Big central Jarvis / Maya swipe switch
                PersonaSwipeSwitch(
                    activePersona = uiState.activePersona,
                    jarvisLabel = AppStrings.get(uiState.language, R.string.str_persona_jarvis),
                    mayaLabel = AppStrings.get(uiState.language, R.string.str_persona_maya),
                    accessibilityDesc = stringResource(R.string.persona_swipe_switch_desc),
                    onSelectPersona = { persona ->
                        JarvisTerminalLog.recordUiTap(
                            action = "PERSONA_SWITCH",
                            screen = "Home",
                            source = "Home > Persona Switch",
                            detail = "target=${persona.id}"
                        )
                        onSelectPersona(persona)
                    },
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .widthIn(max = 340.dp)
                )

                Spacer(Modifier.height(10.dp))

                // 5. Single "Gemini" provider chip directly under the Jarvis / Maya switch (Ref 4 frosted pill)
                val geminiChipInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "PROVIDER_CHIP_TAP",
                            screen = "Home",
                            source = "Home > Gemini Provider Chip"
                        )
                        onSelectProvider(AiProvider.GEMINI)
                    },
                    interactionSource = geminiChipInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .springPressScale(geminiChipInteraction, 0.94f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = JarvisGlassPalette.PillBorder,
                            elevation = 0.dp
                        )
                        .testTag("home_gemini_provider_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.hasKeyByProvider[AiProvider.GEMINI] == true || uiState.hasActiveKey) {
                                        EmeraldOk
                                    } else {
                                        JarvisGlassPalette.CyanGlow
                                    }
                                )
                        )
                        Text(
                            text = stringResource(R.string.home_gemini_chip_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = JarvisGlassPalette.CyanGlow,
                            maxLines = 1
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 4. Live model line: ONLY the live model name (monospace matching Ref 4)
                Text(
                    text = liveModelName,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.2.sp
                    ),
                    color = TextSecondary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testTag("home_live_model_name")
                )

                Spacer(Modifier.height(8.dp))

                // 6. Voice enrollment: glowing cyan progress bar with thumb dot matching Ref 4
                val enrollBarColor = if (enrolledCount >= uiState.enrollmentTotalTarget) EmeraldOk else JarvisGlassPalette.CyanGlow
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            JarvisTerminalLog.recordUiTap(
                                action = "ENROLLMENT_BAR_TAP",
                                screen = "Home",
                                source = "Home > Enrollment Progress Bar"
                            )
                            onOpenEnrollment()
                        }
                        .padding(vertical = 10.dp)
                        .testTag("home_enrollment_progress_bar_touch"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .testTag("home_enrollment_progress_bar")
                    ) {
                        val trackHeight = 6.dp.toPx()
                        val trackY = (size.height - trackHeight) / 2f
                        val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                        // Subtle translucent track
                        drawRoundRect(
                            color = Color(0x55213744),
                            topLeft = Offset(0f, trackY),
                            size = Size(size.width, trackHeight),
                            cornerRadius = radius
                        )
                        val clamped = enrollFraction.coerceIn(0f, 1f)
                        val fillWidth = (size.width * clamped).coerceAtLeast(trackHeight)
                        // Soft outer glow behind filled bar
                        drawRoundRect(
                            color = enrollBarColor.copy(alpha = 0.28f),
                            topLeft = Offset(0f, trackY - 2.dp.toPx()),
                            size = Size(fillWidth, trackHeight + 4.dp.toPx()),
                            cornerRadius = CornerRadius(trackHeight, trackHeight)
                        )
                        // Active cyan track
                        drawRoundRect(
                            color = enrollBarColor,
                            topLeft = Offset(0f, trackY),
                            size = Size(fillWidth, trackHeight),
                            cornerRadius = radius
                        )
                        // Glowing thumb dot at progress tip (matching Ref 4)
                        val thumbX = (size.width * clamped).coerceIn(8.dp.toPx(), size.width - 8.dp.toPx())
                        val thumbCenter = Offset(thumbX, size.height / 2f)
                        drawCircle(
                            color = enrollBarColor.copy(alpha = 0.32f),
                            radius = 11.dp.toPx(),
                            center = thumbCenter
                        )
                        drawCircle(
                            color = enrollBarColor,
                            radius = 7.dp.toPx(),
                            center = thumbCenter
                        )
                        drawCircle(
                            color = Color(0xFFD8FAFF),
                            radius = 3.2.dp.toPx(),
                            center = thumbCenter
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // 7. Single "একা কথা বলছি" (Talking alone) frosted glass pill (Ref 4)
                val speakingAloneInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        val next = !uiState.speakingAloneEnabled
                        JarvisTerminalLog.recordUiTap(
                            action = "SPEAKING_ALONE_TOGGLE",
                            screen = "Home",
                            source = "Home > Talking Alone Chip",
                            detail = "next=$next"
                        )
                        onToggleSpeakingAlone(next)
                    },
                    interactionSource = speakingAloneInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .springPressScale(speakingAloneInteraction, 0.94f)
                        .let { base ->
                            if (uiState.speakingAloneEnabled) {
                                base
                                    .shadow(2.dp, RoundedCornerShape(999.dp), spotColor = EmeraldOk.copy(alpha = 0.25f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(EmeraldOk.copy(alpha = 0.22f))
                                    .border(BorderStroke(1.2.dp, EmeraldOk.copy(alpha = 0.80f)), RoundedCornerShape(999.dp))
                            } else {
                                base.refGlassPill(
                                    shape = RoundedCornerShape(999.dp),
                                    borderColor = JarvisGlassPalette.PillBorder,
                                    elevation = 0.dp
                                )
                            }
                        }
                        .testTag("home_speaking_alone_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.speakingAloneEnabled) EmeraldOk else Color(0xFFB5CBD4)
                                )
                        )
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                if (uiState.speakingAloneEnabled) {
                                    R.string.str_speaking_alone_on_chip
                                } else {
                                    R.string.str_speaking_alone_off_chip
                                }
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uiState.speakingAloneEnabled) EmeraldOk else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Live camera preview ONLY when user toggled Live Camera from Memory Hub (idle only)
                AnimatedVisibility(visible = uiState.isCameraLiveActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.5.dp, CyanPulse.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(124.dp)
                            .padding(top = 10.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LiveCameraPreview(
                                useFrontCamera = uiState.useFrontCamera,
                                onFrameCaptured = onSendLiveVisionFrame
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "CAMERA_FLIP_TAP",
                                        screen = "Home",
                                        source = "Home > Live Camera Preview"
                                    )
                                    onFlipCamera()
                                }) {
                                    Icon(
                                        imageVector = JarvisIcons.Cameraswitch,
                                        contentDescription = "Flip camera",
                                        tint = TextPrimary
                                    )
                                }
                                IconButton(onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "CAMERA_CLOSE_TAP",
                                        screen = "Home",
                                        source = "Home > Live Camera Preview"
                                    )
                                    onToggleCamera(false)
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = strings.stopSharing,
                                        tint = RoseAlert
                                    )
                                }
                            }
                        }
                    }
                }

                // Flexible open space where the floating Maya bubble naturally sits
                Spacer(modifier = Modifier.weight(1f))

                // Optional inline text input (shown only when launched from Memory Hub > Type Message)
                AnimatedVisibility(visible = showTextInput) {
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
                                    JarvisTerminalLog.recordUiTap(
                                        action = "SEND_TEXT_TAP",
                                        screen = "Home",
                                        source = "Home > Text Input IME Send"
                                    )
                                    if (draftText.isNotBlank()) {
                                        onSendText(draftText, null)
                                        draftText = ""
                                    } else {
                                        JarvisTerminalLog.recordUiBlocked(
                                            action = "SEND_TEXT_TAP",
                                            screen = "Home",
                                            source = "Home > Text Input IME Send",
                                            condition = "draft_text_blank"
                                        )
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
                                JarvisTerminalLog.recordUiTap(
                                    action = "SEND_TEXT_TAP",
                                    screen = "Home",
                                    source = "Home > Text Send Button"
                                )
                                if (draftText.isNotBlank()) {
                                    onSendText(draftText, null)
                                    draftText = ""
                                } else {
                                    JarvisTerminalLog.recordUiBlocked(
                                        action = "SEND_TEXT_TAP",
                                        screen = "Home",
                                        source = "Home > Text Send Button",
                                        condition = "draft_text_blank"
                                    )
                                }
                            },
                            shape = CircleShape,
                            color = CyanPulse,
                            modifier = Modifier
                                .size(48.dp)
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
                        IconButton(
                            onClick = { showTextInput = false },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = strings.cancel,
                                tint = TextSecondary
                            )
                        }
                    }
                }

                // v2.48: Sound-bar active status and compact Online/Offline switch sit cleanly ABOVE the Memory button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .testTag("home_status_and_mode_row")
                ) {
                    LiveStatusSoundBar(
                        status = liveStatusKind,
                        amplitude = uiState.audioAmplitude,
                        isOfflineMode = uiState.offlineModeEnabled
                    )
                    val modeSwitchInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            val nextOffline = !uiState.offlineModeEnabled
                            JarvisTerminalLog.recordUiTap(
                                action = "MODE_SWITCH_TAP",
                                screen = "Home",
                                source = "Home > Online/Offline Pill",
                                detail = "to=${if (nextOffline) "offline" else "online"}"
                            )
                            onToggleOfflineMode(nextOffline)
                        },
                        interactionSource = modeSwitchInteraction,
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .springPressScale(modeSwitchInteraction, 0.93f)
                            .refGlassPill(
                                shape = RoundedCornerShape(999.dp),
                                borderColor = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.85f) else JarvisGlassPalette.ActiveCyanBorder,
                                borderWidth = 1.2.dp,
                                elevation = 0.dp
                            )
                            .testTag("home_mode_switch_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (uiState.offlineModeEnabled) R.string.voice_mode_offline else R.string.voice_mode_online
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.offlineModeEnabled) AmberWarn else JarvisGlassPalette.CyanGlow,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 9. Bottom: single frosted-glass "মেমোরি" (Memory) pill button opening the Memory Hub (Ref 4)
                val memoryBtnInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "MEMORY_HUB_OPEN",
                            screen = "Home",
                            source = "Home > Bottom Memory Button"
                        )
                        onOpenMemory()
                    },
                    interactionSource = memoryBtnInteraction,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .padding(bottom = 14.dp)
                        .springPressScale(memoryBtnInteraction, 0.95f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = JarvisGlassPalette.CardBorder,
                            borderWidth = 1.dp,
                            elevation = 0.dp
                        )
                        .heightIn(min = 48.dp)
                        .widthIn(min = 188.dp)
                        .testTag("home_bottom_memory_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.Psychology,
                        contentDescription = null,
                        tint = JarvisGlassPalette.CyanGlow,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.home_bottom_memory_button),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            }
        }

        // v2.46 PART 7: Tapping outside an open panel during live voice closes that panel.
        if (isLiveSessionActive && (showLiveOptionsPanel || uiState.liveTranscriptOpen)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (showLiveOptionsPanel) {
                                showLiveOptionsPanel = false
                            } else if (uiState.liveTranscriptOpen) {
                                onSetLiveTranscriptOpen(false)
                            }
                        }
                    )
                    .testTag("live_options_outside_dismiss")
            )
        }

        val showJarvisLiveAvatar = isLiveSessionActive && uiState.activePersona == AssistantPersona.JARVIS
        val avatarContentDesc = if (showJarvisLiveAvatar) {
            stringResource(R.string.live_jarvis_avatar_content_desc)
        } else {
            stringResource(R.string.maya_bubble_content_desc)
        }

        // Floating avatar bubble — draggable to any edge (springs back on release), pinch-resizable.
        // Generous breathing space between Maya orb and bottom controls (Ref Image 1)
        val isAnyLivePanelOpen = isLiveSessionActive && (uiState.liveTranscriptOpen || showLiveOptionsPanel)
        val idleAvatarBottomPad = if (maxHeight < 760.dp) 136.dp else 156.dp
        MayaAvatarBubble(
            voiceState = uiState.voiceState,
            amplitude = uiState.audioAmplitude,
            customPortraitPath = uiState.mayaConfig.portraitPath,
            bubbleSizeDp = uiState.mayaBubbleSizeDp,
            contentDescriptionText = avatarContentDesc,
            isStrangerRejected = uiState.isStrangerRejected,
            isSpeaking = uiState.isLiveSpeaking,
            showSideSoundWaves = !isLiveSessionActive,
            onTap = {
                JarvisTerminalLog.recordUiTap(
                    action = "AVATAR_TAP",
                    screen = "Home",
                    source = if (isLiveSessionActive) "Home > Live Avatar Bubble" else "Home > Idle Avatar Bubble",
                    detail = "live=$isLiveSessionActive persona=${uiState.activePersona.id}"
                )
                if (isLiveSessionActive) {
                    val willOpen = !(showLiveOptionsPanel || uiState.liveTranscriptOpen)
                    if (willOpen) {
                        onSetLiveTranscriptOpen(true)
                        showLiveOptionsPanel = true
                    } else if (showLiveOptionsPanel) {
                        showLiveOptionsPanel = false
                    } else {
                        onSetLiveTranscriptOpen(false)
                        showLiveOptionsPanel = false
                    }
                } else {
                    mayaTapAction()
                }
            },
            onBubbleSizeChanged = onBubbleSizeChanged,
            maxDragXFractionPx = maxDragX,
            maxDragYFractionPx = maxDragY,
            modifier = Modifier
                .align(
                    when {
                        isAnyLivePanelOpen -> Alignment.TopCenter
                        isLiveSessionActive -> Alignment.Center
                        else -> Alignment.BottomCenter
                    }
                )
                .padding(
                    top = if (isAnyLivePanelOpen) 72.dp else 0.dp,
                    bottom = if (!isLiveSessionActive) idleAvatarBottomPad else 0.dp
                ),
            avatarContent = if (showJarvisLiveAvatar) {
                { sizeDp ->
                    val pulseScale = 1f + uiState.audioAmplitude.coerceIn(0f, 1f) * 0.08f
                    val ringColor = if (uiState.isStrangerRejected) RoseAlert else CyanPulse
                    Box(
                        modifier = Modifier
                            .size((sizeDp * pulseScale).dp)
                            .clip(CircleShape)
                            .border(3.dp, ringColor.copy(alpha = 0.85f), CircleShape)
                            .background(SurfaceCard.copy(alpha = 0.85f))
                            .testTag("jarvis_live_avatar_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        JarvisAppIconBadge(
                            choice = uiState.appIconChoice,
                            contentDescription = avatarContentDesc,
                            size = (sizeDp * 0.84f).dp
                        )
                    }
                }
            } else {
                null
            }
        )

        // v2.46 PART 7: Single stacked bottom column during live voice so transcript, options panel,
        // mini player, and sound-bar status can NEVER overlap on any screen size (including 360x740dp).
        if (isLiveSessionActive) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLiveSessionActive && !uiState.liveTranscriptOpen && !showLiveOptionsPanel) {
                    Surface(
                        onClick = { onSetLiveTranscriptOpen(true) },
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xCC12222C),
                        border = BorderStroke(1.dp, JarvisGlassPalette.PillBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_transcript_reopen_pill")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.live_panel_reopen_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = JarvisGlassPalette.CyanGlow,
                                maxLines = 1
                            )
                        }
                    }
                }
                // Live transcript panel with interruptible spring slide + scale transition (Ref 2)
                AnimatedVisibility(
                    visible = uiState.liveTranscriptOpen && !showLiveOptionsPanel,
                    enter = slideInVertically(
                        animationSpec = JarvisMotion.PanelSpringOffset,
                        initialOffsetY = { it / 2 }
                    ) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = JarvisMotion.PanelSpringFloat
                    ) + fadeIn(tween(150)),
                    exit = slideOutVertically(
                        animationSpec = JarvisMotion.PanelSpringOffset,
                        targetOffsetY = { it / 2 }
                    ) + scaleOut(
                        targetScale = 0.94f,
                        animationSpec = JarvisMotion.PanelSpringFloat
                    ) + fadeOut(tween(130))
                ) {
                    LiveTranscriptPanel(
                        messages = uiState.liveTranscriptMessages,
                        transcriptMissing = uiState.liveTranscriptMissing,
                        isMayaPersona = uiState.activePersona == AssistantPersona.MAYA,
                        onClear = onClearLiveTranscript,
                        onClose = { onSetLiveTranscriptOpen(false) },
                        isLiveSpeaking = uiState.isLiveSpeaking,
                        audioAmplitude = uiState.audioAmplitude,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {} // Consume taps inside panel so outside dismiss won't trigger
                        )
                    )
                }

                // Live options panel with interruptible spring slide + scale transition (Ref 3)
                AnimatedVisibility(
                    visible = showLiveOptionsPanel,
                    enter = slideInVertically(
                        animationSpec = JarvisMotion.PanelSpringOffset,
                        initialOffsetY = { it / 2 }
                    ) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = JarvisMotion.PanelSpringFloat
                    ) + fadeIn(tween(150)),
                    exit = slideOutVertically(
                        animationSpec = JarvisMotion.PanelSpringOffset,
                        targetOffsetY = { it / 2 }
                    ) + scaleOut(
                        targetScale = 0.94f,
                        animationSpec = JarvisMotion.PanelSpringFloat
                    ) + fadeOut(tween(130))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .refGlassCard(
                                shape = RoundedCornerShape(26.dp),
                                borderColor = JarvisGlassPalette.CardBorder,
                                elevation = 0.dp
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .testTag("live_options_panel")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(EmeraldOk)
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.live_options_title_fmt,
                                            AppStrings.get(
                                                uiState.language,
                                                if (uiState.activePersona == AssistantPersona.MAYA) {
                                                    R.string.str_persona_maya
                                                } else {
                                                    R.string.str_persona_jarvis
                                                }
                                            )
                                        ),
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "LIVE_OPTIONS_CLOSE",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("live_close_options_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.live_options_hide),
                                        tint = TextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val stopInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "STOP_SPEECH_TAP",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        onStopSpeechOnly()
                                    },
                                    interactionSource = stopInteraction,
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .springPressScale(stopInteraction, 0.94f)
                                        .refGlassPill(
                                            shape = RoundedCornerShape(999.dp),
                                            borderColor = JarvisGlassPalette.PillBorder,
                                            elevation = 0.dp
                                        )
                                        .testTag("live_stop_speech_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.PauseCircleOutline,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.live_options_stop_speech),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                val endVoiceInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "END_VOICE_TAP",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        mayaTapAction()
                                    },
                                    interactionSource = endVoiceInteraction,
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .springPressScale(endVoiceInteraction, 0.94f)
                                        .shadow(
                                            elevation = 3.dp,
                                            shape = RoundedCornerShape(999.dp),
                                            spotColor = JarvisGlassPalette.ShadowCoralSpot
                                        )
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(JarvisGlassPalette.endVoiceGradient())
                                        .border(
                                            BorderStroke(1.dp, Color(0x66FFC4CF)),
                                            RoundedCornerShape(999.dp)
                                        )
                                        .testTag("end_live_voice_button")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(R.string.live_options_end_voice),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val memoryOptInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "MEMORY_HUB_OPEN",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        onOpenMemory()
                                    },
                                    interactionSource = memoryOptInteraction,
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .springPressScale(memoryOptInteraction, 0.94f)
                                        .refGlassPill(
                                            shape = RoundedCornerShape(999.dp),
                                            borderColor = JarvisGlassPalette.PillBorder,
                                            elevation = 0.dp
                                        )
                                        .testTag("live_open_memory_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.Psychology,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.home_bottom_memory_button),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                val settingsOptInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "SETTINGS_OPEN",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        onOpenSettings()
                                    },
                                    interactionSource = settingsOptInteraction,
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .springPressScale(settingsOptInteraction, 0.94f)
                                        .refGlassPill(
                                            shape = RoundedCornerShape(999.dp),
                                            borderColor = JarvisGlassPalette.PillBorder,
                                            elevation = 0.dp
                                        )
                                        .testTag("live_open_settings_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Settings,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = strings.navSettings,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            val toggleTranscriptInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "LIVE_TRANSCRIPT_TOGGLE",
                                        screen = "Home",
                                        source = "Home > Live Options Panel",
                                        detail = "open=${!uiState.liveTranscriptOpen}"
                                    )
                                    onSetLiveTranscriptOpen(!uiState.liveTranscriptOpen)
                                    showLiveOptionsPanel = false
                                },
                                interactionSource = toggleTranscriptInteraction,
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .springPressScale(toggleTranscriptInteraction, 0.95f)
                                    .refGlassPill(
                                        shape = RoundedCornerShape(999.dp),
                                        borderColor = JarvisGlassPalette.PillBorder,
                                        elevation = 0.dp
                                    )
                                    .testTag("live_toggle_transcript_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (uiState.liveTranscriptOpen) {
                                                R.string.live_transcript_hide_option
                                            } else {
                                                R.string.live_transcript_show_option
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Live state shows ONLY Orb, Terminal icon, Transcript panel, and bottom Status pills (Ref Image 2)

                // Sound-bar status + compact Online/Offline switch cleanly at bottom of live voice screen
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.testTag("live_status_and_mode_row")
                ) {
                    LiveStatusSoundBar(
                        status = liveStatusKind,
                        amplitude = uiState.audioAmplitude,
                        isOfflineMode = uiState.offlineModeEnabled
                    )
                    val liveModeSwitchInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            val nextOffline = !uiState.offlineModeEnabled
                            JarvisTerminalLog.recordUiTap(
                                action = "MODE_SWITCH_TAP",
                                screen = "LiveVoice",
                                source = "LiveVoice > Online/Offline Pill",
                                detail = "to=${if (nextOffline) "offline" else "online"}"
                            )
                            onToggleOfflineMode(nextOffline)
                        },
                        interactionSource = liveModeSwitchInteraction,
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .springPressScale(liveModeSwitchInteraction, 0.93f)
                            .refGlassPill(
                                shape = RoundedCornerShape(999.dp),
                                borderColor = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.85f) else JarvisGlassPalette.ActiveCyanBorder,
                                borderWidth = 1.2.dp,
                                elevation = 0.dp
                            )
                            .testTag("live_mode_switch_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (uiState.offlineModeEnabled) R.string.voice_mode_offline else R.string.voice_mode_online
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.offlineModeEnabled) AmberWarn else JarvisGlassPalette.CyanGlow,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Always-visible Terminal button in top-right corner (rounded-square cyan glass matching Refs 2, 3, 4)
        val terminalInteraction = remember { MutableInteractionSource() }
        val terminalShape = RoundedCornerShape(14.dp)
        Surface(
            shape = terminalShape,
            color = Color.Transparent,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 20.dp)
                .minimumInteractiveComponentSize()
                .springPressScale(terminalInteraction, 0.90f)
                .refGlassPill(
                    shape = terminalShape,
                    borderColor = if (hasLastCrashNotice) RoseAlert.copy(alpha = 0.88f) else JarvisGlassPalette.ActiveCyanBorder,
                    borderWidth = 1.2.dp,
                    elevation = 0.dp
                )
                .testTag("home_terminal_button_container")
        ) {
            IconButton(
                onClick = {
                    JarvisTerminalLog.recordUiTap(
                        action = "TERMINAL_OPEN",
                        screen = "Home",
                        source = if (isLiveSessionActive) "Home > Pinned Terminal Button (Live)" else "Home > Pinned Terminal Button"
                    )
                    onDismissCrashNotice()
                    onOpenTerminal()
                },
                interactionSource = terminalInteraction,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("home_terminal_button")
            ) {
                Icon(
                    imageVector = JarvisIcons.Terminal,
                    contentDescription = stringResource(R.string.home_terminal_button_desc),
                    tint = if (hasLastCrashNotice) RoseAlert else JarvisGlassPalette.CyanGlow,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (homeUpdatePanelOpen) {
            HomeUpdatePanelDialog(
                language = uiState.language,
                updateCheckResult = uiState.updateCheckResult,
                apkUpdateState = apkUpdateState,
                onCheckAgain = onCheckUpdatesNow,
                onStartDownload = onStartUpdateDownload,
                onInstallClick = onInstallUpdateClick,
                onOpenPermissionSettings = onOpenInstallPermissionSettings,
                onDismiss = onDismissUpdatePanel
            )
        }
    }
}
