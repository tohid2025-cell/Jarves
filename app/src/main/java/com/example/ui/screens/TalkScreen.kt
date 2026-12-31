package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.components.HomeMiniMusicPlayer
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
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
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
    onInstallUpdateClick: () -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    openTextInputTrigger: Int = 0,
    onConsumeOpenTextInput: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val strings = AppStrings.forLanguage(uiState.language)

    val isLiveSessionActive = uiState.voiceState != VoiceSessionState.IDLE || uiState.isLiveSpeaking
    val liveStatusKind = LiveTranscriptReducer.resolveStatus(
        voiceState = uiState.voiceState,
        isLiveSpeaking = uiState.isLiveSpeaking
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
        if (showLiveOptionsPanel) {
            showLiveOptionsPanel = false
        } else {
            onSetLiveTranscriptOpen(false)
        }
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
                        .padding(top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        JarvisAppIconBadge(
                            choice = uiState.appIconChoice,
                            contentDescription = strings.jarvisLogoDesc,
                            size = 42.dp,
                            modifier = Modifier.testTag("home_app_icon_badge")
                        )
                        Text(
                            text = strings.appTitle,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("home_jarvis_title")
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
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
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_settings_gear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = strings.navSettings,
                                tint = CyanPulse,
                                modifier = Modifier.size(28.dp)
                            )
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

                // v2.54 FIX 2: Show active skill banner when any verified skill is enabled
                if (activeSkillNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldOk.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .testTag("home_active_skill_banner")
                    ) {
                        Text(
                            text = AppStrings.get(
                                uiState.language,
                                R.string.skills_active_banner_fmt,
                                activeSkillNames.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldOk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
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

                Spacer(Modifier.height(14.dp))

                // 5. Single "Gemini" provider chip directly under the Jarvis / Maya switch
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "PROVIDER_CHIP_TAP",
                            screen = "Home",
                            source = "Home > Gemini Provider Chip"
                        )
                        onSelectProvider(AiProvider.GEMINI)
                    },
                    shape = RoundedCornerShape(50),
                    color = CyanPulse.copy(alpha = 0.16f),
                    border = BorderStroke(1.2.dp, CyanPulse.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_gemini_provider_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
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
                                        CyanPulse
                                    }
                                )
                        )
                        Text(
                            text = stringResource(R.string.home_gemini_chip_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CyanPulse,
                            maxLines = 1
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 4. Live model line: ONLY the live model name (no "Gemini", no "Mode", no dropdown)
                Text(
                    text = liveModelName,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("home_live_model_name")
                )

                Spacer(Modifier.height(14.dp))

                // 6. Voice enrollment: ONLY the progress bar (no step text, no 4/20 counter, no yellow banner)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .minimumInteractiveComponentSize()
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
                    LinearProgressIndicator(
                        progress = { enrollFraction },
                        color = if (enrolledCount >= uiState.enrollmentTotalTarget) EmeraldOk else CyanPulse,
                        trackColor = SurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .testTag("home_enrollment_progress_bar")
                    )
                }

                Spacer(Modifier.height(8.dp))

                // 7. Single "একা কথা বলছি" (Talking alone) button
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
                    shape = RoundedCornerShape(50),
                    color = if (uiState.speakingAloneEnabled) {
                        EmeraldOk.copy(alpha = 0.20f)
                    } else {
                        SurfaceCard.copy(alpha = 0.72f)
                    },
                    border = BorderStroke(
                        width = 1.2.dp,
                        color = if (uiState.speakingAloneEnabled) {
                            EmeraldOk.copy(alpha = 0.78f)
                        } else {
                            JarvisGlass.BorderLight
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("home_speaking_alone_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (uiState.speakingAloneEnabled) EmeraldOk else TextSecondary)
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
                            maxLines = 1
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
                        .padding(bottom = 10.dp)
                        .testTag("home_status_and_mode_row")
                ) {
                    LiveStatusSoundBar(
                        status = liveStatusKind,
                        amplitude = uiState.audioAmplitude,
                        isOfflineMode = uiState.offlineModeEnabled
                    )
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
                        shape = RoundedCornerShape(999.dp),
                        color = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.22f) else CyanPulse.copy(alpha = 0.16f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.72f) else CyanPulse.copy(alpha = 0.62f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .testTag("home_mode_switch_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (uiState.offlineModeEnabled) R.string.voice_mode_offline else R.string.voice_mode_online
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.offlineModeEnabled) AmberWarn else CyanPulse,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 9. Bottom: single "মেমোরি" (Memory) button opening the Memory Hub
                Button(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "MEMORY_HUB_OPEN",
                            screen = "Home",
                            source = "Home > Bottom Memory Button"
                        )
                        onOpenMemory()
                    },
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .padding(bottom = 16.dp)
                        .glassPanel(
                            shape = RoundedCornerShape(28.dp),
                            borderColor = CyanPulse.copy(alpha = 0.62f),
                            tint = SurfaceCard.copy(alpha = 0.72f),
                            elevation = 10.dp
                        )
                        .heightIn(min = 54.dp)
                        .widthIn(min = 190.dp)
                        .testTag("home_bottom_memory_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.Psychology,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.home_bottom_memory_button),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1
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
        // Positioned dynamically above bottom controls on normal Home so it never overlaps Memory or sound bar.
        val isAnyLivePanelOpen = isLiveSessionActive && (uiState.liveTranscriptOpen || showLiveOptionsPanel)
        val idleAvatarBottomPad = if (maxHeight < 760.dp) 132.dp else 148.dp
        MayaAvatarBubble(
            voiceState = uiState.voiceState,
            amplitude = uiState.audioAmplitude,
            customPortraitPath = uiState.mayaConfig.portraitPath,
            bubbleSizeDp = uiState.mayaBubbleSizeDp,
            contentDescriptionText = avatarContentDesc,
            isStrangerRejected = uiState.isStrangerRejected,
            isSpeaking = uiState.isLiveSpeaking,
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
                    top = if (isAnyLivePanelOpen) 56.dp else 0.dp,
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
                // Live transcript panel (Claude-style: User RIGHT bubble, Maya LEFT plain text)
                AnimatedVisibility(
                    visible = uiState.liveTranscriptOpen && !showLiveOptionsPanel,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    LiveTranscriptPanel(
                        messages = uiState.liveTranscriptMessages,
                        transcriptMissing = uiState.liveTranscriptMissing,
                        isMayaPersona = uiState.activePersona == AssistantPersona.MAYA,
                        onClear = onClearLiveTranscript,
                        onClose = { onSetLiveTranscriptOpen(false) },
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {} // Consume taps inside panel so outside dismiss won't trigger
                        )
                    )
                }

                // Live options panel toggled by tapping the avatar during live voice
                AnimatedVisibility(
                    visible = showLiveOptionsPanel,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = SurfaceCard.copy(alpha = 0.94f),
                        border = BorderStroke(1.2.dp, CyanPulse.copy(alpha = 0.6f)),
                        shadowElevation = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .testTag("live_options_panel")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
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
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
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
                                OutlinedButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "STOP_SPEECH_TAP",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        onStopSpeechOnly()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_stop_speech_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_options_stop_speech),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "END_VOICE_TAP",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        mayaTapAction()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RoseAlert,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("end_live_voice_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_options_end_voice),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "MEMORY_HUB_OPEN",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        onOpenMemory()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_open_memory_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_bottom_memory_button),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "SETTINGS_OPEN",
                                            screen = "Home",
                                            source = "Home > Live Options Panel"
                                        )
                                        showLiveOptionsPanel = false
                                        onOpenSettings()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_open_settings_button")
                                ) {
                                    Text(
                                        text = strings.navSettings,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("live_toggle_transcript_button")
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (uiState.liveTranscriptOpen) {
                                                R.string.live_transcript_hide_option
                                            } else {
                                                R.string.live_transcript_show_option
                                            }
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Mini player sits just above the sound bar during live voice
                HomeMiniMusicPlayer(
                    screenLabel = "LiveVoice",
                    modifier = Modifier.fillMaxWidth()
                )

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
                        shape = RoundedCornerShape(999.dp),
                        color = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.22f) else CyanPulse.copy(alpha = 0.16f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (uiState.offlineModeEnabled) AmberWarn.copy(alpha = 0.72f) else CyanPulse.copy(alpha = 0.62f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .testTag("live_mode_switch_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (uiState.offlineModeEnabled) R.string.voice_mode_offline else R.string.voice_mode_online
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.offlineModeEnabled) AmberWarn else CyanPulse,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Always-visible Terminal button in top-right corner (PART 3: visible even during live voice).
        Surface(
            shape = CircleShape,
            color = SurfaceCard.copy(alpha = if (isLiveSessionActive) 0.78f else 0.56f),
            border = BorderStroke(
                1.dp,
                if (hasLastCrashNotice) RoseAlert.copy(alpha = 0.85f) else CyanPulse.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 20.dp)
                .minimumInteractiveComponentSize()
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
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("home_terminal_button")
            ) {
                Icon(
                    imageVector = JarvisIcons.Terminal,
                    contentDescription = stringResource(R.string.home_terminal_button_desc),
                    tint = if (hasLastCrashNotice) RoseAlert else CyanPulse,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
