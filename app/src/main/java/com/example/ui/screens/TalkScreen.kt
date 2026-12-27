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
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AssistantPersona
import com.example.model.VoiceSessionState
import com.example.ui.JarvisUiState
import com.example.ui.components.JarvisAppIconBadge
import com.example.ui.components.JarvisFullScreenHologramBackdrop
import com.example.ui.components.MayaAvatarBubble
import com.example.ui.components.PersonaSwipeSwitch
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
    openTextInputTrigger: Int = 0,
    onConsumeOpenTextInput: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val strings = AppStrings.forLanguage(uiState.language)

    val isLiveSessionActive = uiState.voiceState != VoiceSessionState.IDLE || uiState.isLiveSpeaking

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

    BackHandler(enabled = isLiveSessionActive && showLiveOptionsPanel) {
        showLiveOptionsPanel = false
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

                    IconButton(
                        onClick = onOpenSettings,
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
                }

                // 3. Big central Jarvis / Maya swipe switch
                PersonaSwipeSwitch(
                    activePersona = uiState.activePersona,
                    jarvisLabel = AppStrings.get(uiState.language, R.string.str_persona_jarvis),
                    mayaLabel = AppStrings.get(uiState.language, R.string.str_persona_maya),
                    accessibilityDesc = stringResource(R.string.persona_swipe_switch_desc),
                    onSelectPersona = onSelectPersona,
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .widthIn(max = 340.dp)
                )

                Spacer(Modifier.height(14.dp))

                // 5. Single "Gemini" provider chip directly under the Jarvis / Maya switch
                Surface(
                    onClick = { onSelectProvider(AiProvider.GEMINI) },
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
                        .clickable(onClick = onOpenEnrollment)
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
                    onClick = { onToggleSpeakingAlone(!uiState.speakingAloneEnabled) },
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
                                IconButton(onClick = onFlipCamera) {
                                    Icon(
                                        imageVector = JarvisIcons.Cameraswitch,
                                        contentDescription = "Flip camera",
                                        tint = TextPrimary
                                    )
                                }
                                IconButton(onClick = { onToggleCamera(false) }) {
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
                                    if (draftText.isNotBlank()) {
                                        onSendText(draftText, null)
                                        draftText = ""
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
                                if (draftText.isNotBlank()) {
                                    onSendText(draftText, null)
                                    draftText = ""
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

                // 9. Bottom: single "মেমোরি" (Memory) button opening the Memory Hub
                Button(
                    onClick = onOpenMemory,
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .padding(bottom = 18.dp)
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

        // PART 2 (v2.38): Only attach empty-area outside dismiss layer while options panel is visible.
        // When hidden, tapping empty space outside the avatar does NOT show options.
        if (isLiveSessionActive && showLiveOptionsPanel) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showLiveOptionsPanel = false }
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
        // During live voice, tapping toggles the options panel instead of stopping the session directly.
        MayaAvatarBubble(
            voiceState = uiState.voiceState,
            amplitude = uiState.audioAmplitude,
            customPortraitPath = uiState.mayaConfig.portraitPath,
            bubbleSizeDp = uiState.mayaBubbleSizeDp,
            contentDescriptionText = avatarContentDesc,
            isStrangerRejected = uiState.isStrangerRejected,
            onTap = {
                if (isLiveSessionActive) {
                    showLiveOptionsPanel = !showLiveOptionsPanel
                } else {
                    mayaTapAction()
                }
            },
            onBubbleSizeChanged = onBubbleSizeChanged,
            maxDragXFractionPx = maxDragX,
            maxDragYFractionPx = maxDragY,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = if (isLiveSessionActive) 0.dp else 188.dp),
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

        // PART 2 (v2.38): Options panel toggled strictly by tapping the avatar during live voice.
        AnimatedVisibility(
            visible = isLiveSessionActive && showLiveOptionsPanel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp)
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
                        onClick = {} // Consume taps inside panel so they don't hit outside dismiss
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
                            onClick = { showLiveOptionsPanel = false },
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
                            onClick = onStopSpeechOnly,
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
                }
            }
        }
    }
}
