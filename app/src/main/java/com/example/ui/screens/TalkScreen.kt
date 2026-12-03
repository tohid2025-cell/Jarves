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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.example.BuildConfig
import com.example.data.local.ChatMessageEntity
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.model.CatalogModel
import com.example.model.JarvisVoice
import com.example.model.VoiceSessionState
import com.example.ui.JarvisUiState
import com.example.ui.components.Top50ModelsDialog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanDeep
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import com.example.vision.LiveCameraPreview
import com.example.vision.ScreenFrameBus
import com.example.vision.encodeImageUriToJpegBase64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TalkScreen(
    uiState: JarvisUiState,
    onMicTapped: (hasPermission: Boolean, requestPermission: () -> Unit) -> Unit,
    onPermissionGranted: () -> Unit,
    onPermissionDenied: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendText: (String, String?) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onSelectCatalogModel: (CatalogModel) -> Unit,
    onSaveApiKeyForSlot: (String, String) -> Unit,
    onSelectVoice: (JarvisVoice) -> Unit,
    onToggleLiveVoice: (Boolean) -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onFlipCamera: () -> Unit,
    onCameraPermissionDenied: () -> Unit,
    onScreenShareStarted: () -> Unit,
    onSendLiveVisionFrame: (ByteArray) -> Unit,
    onAddBookmarkNote: (String) -> Unit,
    onPinMessageToMemory: (ChatMessageEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenMemory: () -> Unit,
    onDismissBanner: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val strings = AppStrings.forLanguage(uiState.language)
    var showTextInput by rememberSaveable { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showTop50Dialog by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var bookmarkDraft by remember { mutableStateOf("") }
    var draftText by rememberSaveable { mutableStateOf("") }
    var attachedImageBase64 by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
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

    LaunchedEffect(uiState.chatMessages.size, uiState.streamingReply, isImeVisible) {
        if (uiState.chatMessages.isNotEmpty() || uiState.streamingReply.isNotBlank()) {
            val targetIdx = (uiState.chatMessages.size +
                if (uiState.streamingReply.isNotBlank()) 1 else 0) - 1
            if (targetIdx >= 0) {
                listState.animateScrollToItem(targetIdx)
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
                    colors = listOf(BgObsidian, SurfaceNavy.copy(alpha = 0.7f), BgObsidian)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .padding(horizontal = 16.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(listOf(CyanPulse, CyanDeep, SurfaceCard))
                            )
                            .border(1.5.dp, CyanPulse.copy(alpha = 0.8f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Jarvis logo",
                            tint = BgObsidian,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.appTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CyanPulse.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    CyanPulse.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.testTag("header_version_badge")
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPulse,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${uiState.activeProvider.displayName} • ${uiState.activeModel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = {
                            bookmarkDraft = ""
                            showBookmarkDialog = true
                        },
                        shape = RoundedCornerShape(50),
                        color = CyanPulse.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_bookmark_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = strings.quickBookmarkTitle,
                                tint = CyanPulse,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenMemory,
                        shape = RoundedCornerShape(50),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("memory_count_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = strings.navMemory,
                                tint = VioletAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${uiState.memoryNotes.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenSettings)
                    ) {
                        Text(
                            text = if (uiState.language == AppLanguage.BENGALI) "বাং" else "EN",
                            style = MaterialTheme.typography.labelMedium,
                            color = SkyAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Quick Provider, Top 50 Models & Voice Switcher Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { showTop50Dialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = CyanPulse.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quick_50_models_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = strings.top50SectionTitle,
                            tint = CyanPulse,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "50 Models",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanPulse
                        )
                    }
                }

                Surface(
                    onClick = { showVoicePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quick_voice_picker_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = strings.voiceStyleLabel,
                            tint = CyanPulse,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = uiState.selectedVoice.apiVoiceName,
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanPulse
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
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) CyanPulse.copy(alpha = 0.18f) else SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) CyanPulse else BorderSubtle
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_provider_${provider.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (hasKey) EmeraldOk else TextMuted)
                            )
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) CyanPulse else TextPrimary
                            )
                        }
                    }
                }
            }

            // Live / Offline Voice Mode Switch (LiveVoiceController when online, VoiceController fallback)
            AnimatedVisibility(visible = !isImeVisible) {
                val isLiveEffective = uiState.useGeminiLive && uiState.isOnline
                val statusDotColor = when {
                    !uiState.useGeminiLive -> TextMuted
                    uiState.isOnline -> EmeraldOk
                    else -> AmberWarn
                }
                val modeBadgeText = when {
                    !uiState.useGeminiLive -> strings.switchOffFallbackBadge
                    uiState.isOnline -> strings.liveModeOnlineBadge
                    else -> strings.offlineFallbackBadge
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isLiveEffective) CyanPulse.copy(alpha = 0.10f) else SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isLiveEffective) CyanPulse.copy(alpha = 0.45f) else BorderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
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
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                            Text(
                                text = strings.liveModeSwitchLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = statusDotColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = modeBadgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusDotColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Switch(
                            checked = uiState.useGeminiLive,
                            onCheckedChange = onToggleLiveVoice,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = BgObsidian,
                                checkedTrackColor = CyanPulse
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("talk_live_voice_switch")
                        )
                    }
                }
            }

            // Status / Error Banner
            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { err ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RoseAlert.copy(alpha = 0.16f)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onDismissError() }
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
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

            val availableUpdate = uiState.updateCheckResult as? UpdateCheckResult.UpdateAvailable
            AnimatedVisibility(visible = availableUpdate != null) {
                availableUpdate?.let { update ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CyanPulse.copy(alpha = 0.14f)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(strings.updateAvailableTitle, update.latestVersionName),
                                style = MaterialTheme.typography.titleMedium,
                                color = CyanPulse,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(update.downloadUrl)
                                    ).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanPulse,
                                    contentColor = BgObsidian
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("home_update_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Update")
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
                                imageVector = Icons.Filled.ScreenShare,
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
                                        imageVector = Icons.Filled.Cameraswitch,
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
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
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
                                imageVector = Icons.Filled.Key,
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
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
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

            // Chat timeline or starter prompts
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (uiState.chatMessages.isEmpty() && uiState.streamingReply.isBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = strings.starterTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(14.dp))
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
                                shape = RoundedCornerShape(16.dp),
                                color = SurfaceCard,
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .testTag("starter_prompt_$idx")
                            ) {
                                Text(
                                    text = "“$prompt”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(uiState.chatMessages, key = { it.id }) { msg ->
                            ChatBubbleItem(
                                message = msg,
                                assistantTitle = strings.appTitle,
                                pinContentDescription = strings.pinToMemory,
                                onPinClick = { onPinMessageToMemory(msg) }
                            )
                        }
                        if (uiState.streamingReply.isNotBlank()) {
                            item(key = "streaming_reply_bubble") {
                                ChatBubbleItem(
                                    message = ChatMessageEntity(
                                        id = -1L,
                                        role = "assistant",
                                        content = uiState.streamingReply,
                                        providerId = uiState.activeProvider.id,
                                        modelName = uiState.activeModel,
                                        languageCode = uiState.language.code
                                    ),
                                    assistantTitle = strings.appTitle,
                                    pinContentDescription = strings.pinToMemory,
                                    onPinClick = {
                                        onAddBookmarkNote(uiState.streamingReply)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Live partial transcript or active state indicator
            val statusLabel = when (uiState.voiceState) {
                VoiceSessionState.IDLE -> strings.tapToSpeak
                VoiceSessionState.LISTENING -> uiState.partialTranscript.ifBlank { strings.tapToStop }
                VoiceSessionState.LIVE_CONNECTING -> strings.connectingLive
                VoiceSessionState.LIVE_ACTIVE -> uiState.partialTranscript.ifBlank { strings.tapToEndLive }
                VoiceSessionState.THINKING -> "${strings.appTitle}: ${strings.thinking}"
                VoiceSessionState.SPEAKING -> strings.speaking
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (uiState.voiceState == VoiceSessionState.IDLE) TextSecondary else CyanPulse,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (uiState.voiceState == VoiceSessionState.LIVE_CONNECTING &&
                    uiState.liveStatusDetail.isNotBlank()
                ) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = uiState.liveStatusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Gemini-style Live Vision Dock (Camera, Screen Share, Screenshot/Photo)
                AnimatedVisibility(visible = !isImeVisible) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                if (uiState.isCameraLiveActive) {
                                    onToggleCamera(false)
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        onToggleCamera(true)
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (uiState.isCameraLiveActive) CyanPulse.copy(alpha = 0.22f) else SurfaceCard,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (uiState.isCameraLiveActive) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("live_camera_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (uiState.isCameraLiveActive) {
                                        Icons.Filled.VideocamOff
                                    } else {
                                        Icons.Filled.Videocam
                                    },
                                    contentDescription = strings.liveCameraLabel,
                                    tint = if (uiState.isCameraLiveActive) CyanPulse else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = strings.liveCameraLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (uiState.isCameraLiveActive) CyanPulse else TextPrimary
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Surface(
                            onClick = {
                                if (uiState.isScreenSharing) {
                                    ScreenFrameBus.stopSharing(context)
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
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
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (uiState.isScreenSharing) CyanPulse.copy(alpha = 0.22f) else SurfaceCard,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (uiState.isScreenSharing) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("live_screen_share_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (uiState.isScreenSharing) {
                                        Icons.Filled.StopScreenShare
                                    } else {
                                        Icons.Filled.ScreenShare
                                    },
                                    contentDescription = strings.liveScreenLabel,
                                    tint = if (uiState.isScreenSharing) CyanPulse else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = strings.liveScreenLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (uiState.isScreenSharing) CyanPulse else TextPrimary
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Surface(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = CircleShape,
                            color = if (attachedImageBase64 != null) CyanPulse.copy(alpha = 0.22f) else SurfaceCard,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (attachedImageBase64 != null) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("attach_photo_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = strings.attachPhotoDesc,
                                    tint = if (attachedImageBase64 != null) CyanPulse else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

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

                // Big Mic Orb Row (collapses while keyboard is open so input sits directly above keyboard)
                AnimatedVisibility(visible = !isImeVisible) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Keyboard toggle button
                        Surface(
                            onClick = { showTextInput = !showTextInput },
                            shape = CircleShape,
                            color = if (showTextInput) CyanPulse.copy(alpha = 0.2f) else SurfaceCard,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (showTextInput) CyanPulse else BorderSubtle
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("toggle_keyboard_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Keyboard,
                                    contentDescription = strings.typeMessageHint,
                                    tint = if (showTextInput) CyanPulse else TextSecondary
                                )
                            }
                        }

                        // Giant Glowing Microphone Button
                        BigVoiceMicOrb(
                            voiceState = uiState.voiceState,
                            amplitude = uiState.audioAmplitude,
                            contentDescription = statusLabel,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                onMicTapped(granted) {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        )

                        // Stop Speaking or Quick Settings button
                        if (uiState.voiceState == VoiceSessionState.SPEAKING) {
                            Surface(
                                onClick = onStopSpeaking,
                                shape = CircleShape,
                                color = RoseAlert.copy(alpha = 0.2f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("stop_speaking_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.VolumeOff,
                                        contentDescription = strings.stopSpeaking,
                                        tint = RoseAlert
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = onOpenSettings,
                                shape = CircleShape,
                                color = SurfaceCard,
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("quick_settings_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = strings.navSettings,
                                        tint = TextSecondary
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
        val lastMsg = uiState.chatMessages.lastOrNull()?.content.orEmpty()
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
                    if (lastMsg.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onAddBookmarkNote(lastMsg)
                                showBookmarkDialog = false
                            },
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bookmark_last_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = null,
                                tint = CyanPulse,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.bookmarkLastReply,
                                color = CyanPulse,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
                        val selected = uiState.selectedVoice == voice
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

@Composable
private fun BigVoiceMicOrb(
    voiceState: VoiceSessionState,
    amplitude: Float,
    contentDescription: String,
    onClick: () -> Unit
) {
    val isActive = voiceState == VoiceSessionState.LISTENING ||
        voiceState == VoiceSessionState.LIVE_ACTIVE ||
        voiceState == VoiceSessionState.SPEAKING

    val infiniteTransition = rememberInfiniteTransition(label = "micPulse")
    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val dynamicScale by animateFloatAsState(
        targetValue = if (isActive) 1.08f + (amplitude * 0.28f) else idleBreath,
        animationSpec = spring(stiffness = 300f),
        label = "ampScale"
    )

    val orbColor = when (voiceState) {
        VoiceSessionState.LISTENING,
        VoiceSessionState.LIVE_ACTIVE -> RoseAlert
        VoiceSessionState.LIVE_CONNECTING,
        VoiceSessionState.THINKING -> VioletAccent
        VoiceSessionState.SPEAKING -> EmeraldOk
        VoiceSessionState.IDLE -> CyanPulse
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(124.dp)
    ) {
        // Outer glow ring
        Box(
            modifier = Modifier
                .size(116.dp)
                .scale(dynamicScale)
                .clip(CircleShape)
                .background(orbColor.copy(alpha = if (isActive) 0.22f else 0.10f))
                .border(1.dp, orbColor.copy(alpha = 0.35f), CircleShape)
        )

        // Primary 92dp touch target button
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = orbColor,
            shadowElevation = 12.dp,
            modifier = Modifier
                .size(90.dp)
                .testTag("mic_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                when (voiceState) {
                    VoiceSessionState.THINKING,
                    VoiceSessionState.LIVE_CONNECTING -> {
                        CircularProgressIndicator(
                            color = BgObsidian,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    VoiceSessionState.LISTENING,
                    VoiceSessionState.LIVE_ACTIVE -> {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = contentDescription,
                            tint = BgObsidian,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    VoiceSessionState.SPEAKING -> {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = contentDescription,
                            tint = BgObsidian,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    VoiceSessionState.IDLE -> {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = contentDescription,
                            tint = BgObsidian,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: ChatMessageEntity,
    assistantTitle: String,
    pinContentDescription: String,
    onPinClick: () -> Unit
) {
    val isUser = message.role == "user"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = if (isUser) CyanDeep.copy(alpha = 0.28f) else SurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (isUser) CyanPulse.copy(alpha = 0.45f) else BorderSubtle
            ),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isUser) "You" else "$assistantTitle • ${message.modelName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isUser) CyanPulse else VioletAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    IconButton(
                        onClick = onPinClick,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkAdd,
                            contentDescription = pinContentDescription,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
            }
        }
    }
}
