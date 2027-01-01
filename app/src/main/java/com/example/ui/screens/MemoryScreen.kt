package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.example.ui.theme.JarvisIcons
import com.example.vision.ScreenFrameBus
import com.example.vision.encodeImageUriToJpegBase64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryNoteEntity
import com.example.diagnostics.JarvisTerminalLog
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.ui.JarvisUiState
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import com.example.R
import com.example.data.local.PersonalMemoryListType
import com.example.data.local.RecurringRequestItem
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.glassPanel
import com.example.ui.theme.refGlassCard
import com.example.ui.theme.refGlassPill
import com.example.ui.theme.springPressScale
import androidx.compose.ui.graphics.Color

@Composable
fun MemoryScreen(
    uiState: JarvisUiState,
    onAddNote: (String) -> Unit,
    onUpdateNote: (MemoryNoteEntity, String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onClearChatHistory: () -> Unit,
    onOpenPersonalList: (PersonalMemoryListType) -> Unit = {},
    onDeleteRecurringRequest: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenEnrollment: () -> Unit = {},
    onOpenResourceManager: () -> Unit = {},
    onOpenPhoneControl: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onToggleCamera: (Boolean) -> Unit = {},
    onCameraPermissionDenied: () -> Unit = {},
    onScreenShareStarted: () -> Unit = {},
    onSendPhotoBase64: (String) -> Unit = {},
    onOpenTextInput: () -> Unit = {},
    onPlayLocalTrack: (com.example.music.LocalAudioTrack) -> Unit = {},
    onStopAllMusic: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val strings = AppStrings.forLanguage(uiState.language)
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Notes, 1 = Chat History
    var showTerminal by rememberSaveable { mutableStateOf(true) }
    var showMusicPanel by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var editingNote by remember { mutableStateOf<MemoryNoteEntity?>(null) }
    var noteToDelete by remember { mutableStateOf<MemoryNoteEntity?>(null) }
    var recurringToDelete by remember { mutableStateOf<RecurringRequestItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(showMusicPanel, uiState.localMusicTracks.size) {
        JarvisTerminalLog.recordDebug(
            component = "MemoryScreen",
            function = "wiring",
            message = "PlayButton wired: MemoryHub.OfflineMusic panelOpen=$showMusicPanel tracks=${uiState.localMusicTracks.size}",
            stage = "WIRING",
            screen = "MemoryHub",
            source = "Memory Hub"
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleCamera(true) else onCameraPermissionDenied()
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
                    onSendPhotoBase64(b64)
                }
            }
        }
    }

    val visibleNotes = remember(uiState.memoryNotes, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.memoryNotes.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val visiblePersonalItems = remember(uiState.personalMemoryItems, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.personalMemoryItems.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val visibleRecurring = remember(uiState.recurringRequests, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.recurringRequests.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val filteredNotes = remember(visibleNotes, searchQuery) {
        if (searchQuery.isBlank()) {
            visibleNotes
        } else {
            visibleNotes.filter {
                it.content.contains(searchQuery.trim(), ignoreCase = true)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .padding(horizontal = 16.dp)
                .testTag("memory_hub_list")
        ) {
            item(key = "hub_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val backInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                JarvisTerminalLog.recordUiTap(
                                    action = "MEMORY_BACK",
                                    screen = "MemoryHub",
                                    source = "Memory Hub > Header"
                                )
                                onBack()
                            },
                            interactionSource = backInteraction,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .springPressScale(backInteraction, 0.90f)
                                .testTag("memory_hub_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.memory_hub_back_home),
                                tint = TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.memory_hub_title),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .refGlassPill(
                                shape = RoundedCornerShape(999.dp),
                                borderColor = EmeraldOk.copy(alpha = 0.55f),
                                elevation = 0.dp
                            )
                            .testTag("memory_json_count_badge")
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
                                    .background(EmeraldOk)
                            )
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    R.string.str_memory_file_count_badge,
                                    uiState.memoryJsonCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = EmeraldOk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (!uiState.sharedMemoryEnabled) {
                item(key = "scope_badge") {
                    val scopeLabelRes = if (uiState.activePersona == com.example.model.AssistantPersona.MAYA) {
                        R.string.str_memory_scope_maya_badge
                    } else {
                        R.string.str_memory_scope_jarvis_badge
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = AmberWarn.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("memory_scope_badge")
                    ) {
                        Text(
                            text = "${AppStrings.get(uiState.language, R.string.str_memory_share_title)}: ${AppStrings.get(uiState.language, scopeLabelRes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Unified Menu & Tools grouped obsidian glass card (exact 13-item order)
            item(key = "hub_quick_menu") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .refGlassCard(
                            shape = RoundedCornerShape(22.dp),
                            borderColor = JarvisGlassPalette.CardBorder,
                            elevation = 0.dp
                        )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.memory_hub_quick_menu),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = JarvisGlassPalette.CyanGlow,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                        )
                        val rowTintCyan = Color(0xFF33D4FF)
                        val rowTintTeal = Color(0xFF2CE3B5)
                        val rowTintBlue = Color(0xFF42A5F5)
                        val rowTintAmber = Color(0xFFFFB74D)
                        val rowTintCoral = Color(0xFFFF7A99)
                        val rowTintViolet = Color(0xFFB39DDB)

                        MemoryHubMenuRow(
                            icon = JarvisIcons.Psychology,
                            iconTint = rowTintTeal,
                            label = stringResource(R.string.memory_hub_memory_item),
                            badge = "${visibleNotes.size}",
                            testTag = "hub_item_memory",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("MEMORY_TAB_NOTES", "MemoryHub", "Memory Hub > Quick Menu")
                                selectedSubTab = 0
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.HelpOutline,
                            iconTint = rowTintCyan,
                            label = stringResource(R.string.memory_hub_guide_item),
                            testTag = "hub_item_guide",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("GUIDE_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenGuide()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.Terminal,
                            iconTint = rowTintCyan,
                            label = stringResource(R.string.memory_hub_terminal_item),
                            badge = stringResource(
                                if (showTerminal) R.string.memory_hub_terminal_hide
                                else R.string.memory_hub_terminal_show
                            ),
                            testTag = "hub_item_terminal",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("TERMINAL_TOGGLE", "MemoryHub", "Memory Hub > Quick Menu", "next=${!showTerminal}")
                                showTerminal = !showTerminal
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = Icons.Filled.PlayArrow,
                            iconTint = Color(0xFF5CE1E6),
                            label = stringResource(R.string.memory_hub_music_title),
                            badge = if (uiState.localMusicTracks.isNotEmpty()) "${uiState.localMusicTracks.size}" else null,
                            testTag = "hub_item_music",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("MUSIC_PANEL_TOGGLE", "MemoryHub", "Memory Hub > Quick Menu", "next=${!showMusicPanel}")
                                showMusicPanel = !showMusicPanel
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = if (uiState.isCameraLiveActive) JarvisIcons.VideocamOff else JarvisIcons.Videocam,
                            iconTint = rowTintBlue,
                            label = stringResource(R.string.memory_hub_camera_item),
                            testTag = "hub_item_camera",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("CAMERA_TOGGLE_TAP", "MemoryHub", "Memory Hub > Quick Menu", "active=${uiState.isCameraLiveActive}")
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
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = if (uiState.isScreenSharing) JarvisIcons.StopScreenShare else JarvisIcons.ScreenShare,
                            iconTint = rowTintViolet,
                            label = stringResource(R.string.memory_hub_screen_item),
                            testTag = "hub_item_screen",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("SCREEN_SHARE_TAP", "MemoryHub", "Memory Hub > Quick Menu", "active=${uiState.isScreenSharing}")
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
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.AddPhotoAlternate,
                            iconTint = Color(0xFF4DD0E1),
                            label = stringResource(R.string.memory_hub_photo_item),
                            testTag = "hub_item_photo",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("PHOTO_PICK_TAP", "MemoryHub", "Memory Hub > Quick Menu")
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.Forum,
                            iconTint = rowTintTeal,
                            label = stringResource(R.string.memory_hub_keyboard_item),
                            testTag = "hub_item_keyboard",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("TEXT_INPUT_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenTextInput()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.Mic,
                            iconTint = rowTintCoral,
                            label = stringResource(R.string.memory_hub_enrollment_item),
                            testTag = "hub_item_enrollment",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("ENROLLMENT_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenEnrollment()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.CloudDownload,
                            iconTint = rowTintBlue,
                            label = stringResource(R.string.memory_hub_resources_item),
                            testTag = "hub_item_resources",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("RESOURCES_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenResourceManager()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.Sync,
                            iconTint = rowTintCyan,
                            label = stringResource(R.string.memory_hub_phone_ctrl_item),
                            testTag = "hub_item_phone_control",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("PHONE_CONTROL_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenPhoneControl()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = JarvisIcons.AutoAwesome,
                            iconTint = rowTintAmber,
                            label = stringResource(R.string.memory_hub_diagnostics_item),
                            testTag = "hub_item_diagnostics",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("DIAGNOSTICS_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenDiagnostics()
                            }
                        )
                        MemoryHubRowDivider()
                        MemoryHubMenuRow(
                            icon = Icons.Filled.Settings,
                            iconTint = Color(0xFF90CAF9),
                            label = stringResource(R.string.memory_hub_settings_item),
                            testTag = "hub_item_settings",
                            onClick = {
                                JarvisTerminalLog.recordUiTap("SETTINGS_OPEN", "MemoryHub", "Memory Hub > Quick Menu")
                                onOpenSettings()
                            }
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            if (showTerminal) {
                item(key = "hub_terminal") {
                    TerminalPanel(modifier = Modifier.fillMaxWidth())
                }
            }

            if (showMusicPanel) {
                item(key = "hub_offline_music") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refGlassCard(
                                shape = RoundedCornerShape(22.dp),
                                borderColor = JarvisGlassPalette.CardBorder,
                                elevation = 0.dp
                            )
                            .testTag("hub_offline_music_panel")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.memory_hub_music_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = CyanPulse
                            )
                            if (!uiState.localMusicError.isNullOrBlank()) {
                                val skippedNotice = stringResource(R.string.music_file_unplayable_skipped)
                                val displayError = if (uiState.localMusicError == skippedNotice) {
                                    skippedNotice
                                } else {
                                    stringResource(R.string.music_local_error_prefix, uiState.localMusicError)
                                }
                                Text(
                                    text = displayError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RoseAlert
                                )
                            }
                            if ((uiState.isLocalMusicPlaying || uiState.isLocalMusicPaused) && !uiState.activeTrackTitle.isNullOrBlank()) {
                                Text(
                                    text = uiState.activeTrackTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            JarvisTerminalLog.recordUiTap("PREV_TAP", "MemoryHub", "Memory Hub > Offline Music")
                                            com.example.music.MediaPlaybackBus.playPrevious(context)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("hub_music_prev_button")
                                    ) {
                                        Text(stringResource(R.string.music_local_previous_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (uiState.isLocalMusicPlaying) {
                                                JarvisTerminalLog.recordUiTap("PAUSE_TAP", "MemoryHub", "Memory Hub > Offline Music")
                                                com.example.music.MediaPlaybackBus.pause(context)
                                            } else {
                                                JarvisTerminalLog.recordUiTap("RESUME_TAP", "MemoryHub", "Memory Hub > Offline Music")
                                                com.example.music.MediaPlaybackBus.resume(context)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("hub_music_play_pause_button")
                                    ) {
                                        Text(
                                            stringResource(
                                                if (uiState.isLocalMusicPlaying) R.string.music_local_pause_button
                                                else R.string.music_local_resume_button
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            JarvisTerminalLog.recordUiTap("NEXT_TAP", "MemoryHub", "Memory Hub > Offline Music")
                                            com.example.music.MediaPlaybackBus.playNext(context)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("hub_music_next_button")
                                    ) {
                                        Text(stringResource(R.string.music_local_next_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            JarvisTerminalLog.recordUiTap("STOP_TAP", "MemoryHub", "Memory Hub > Offline Music")
                                            onStopAllMusic()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("hub_music_stop_button")
                                    ) {
                                        Text(stringResource(R.string.music_local_stop_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (uiState.localMusicTracks.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.memory_hub_music_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            } else {
                                uiState.localMusicTracks.forEachIndexed { idx, track ->
                                    val isActiveTrack = uiState.activeTrackTitle == track.title &&
                                        (uiState.isLocalMusicPlaying || uiState.isLocalMusicPaused)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isActiveTrack) CyanPulse.copy(alpha = 0.14f)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                JarvisTerminalLog.recordUiTap(
                                                    action = "PLAY_TAP",
                                                    screen = "MemoryHub",
                                                    source = "Memory Hub > Offline Music",
                                                    detail = "idx=$idx title=${track.title}"
                                                )
                                                val isLiveActive = uiState.voiceState != com.example.model.VoiceSessionState.IDLE || uiState.isLiveSpeaking
                                                val isSpeaking = uiState.voiceState == com.example.model.VoiceSessionState.SPEAKING || uiState.isLiveSpeaking
                                                val isListLoading = uiState.musicFolderUri.isNotBlank() &&
                                                    uiState.localMusicTracks.isEmpty() &&
                                                    uiState.localMusicError.isNullOrBlank()
                                                com.example.music.MediaPlaybackBus.logPlayTap(
                                                    track = track,
                                                    source = "MemoryHub",
                                                    isLiveVoiceActive = isLiveActive,
                                                    isVoiceSpeaking = isSpeaking,
                                                    isMusicListLoading = isListLoading
                                                )
                                                onPlayLocalTrack(track)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                            .testTag("hub_music_track_row_$idx"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.music_notif_action_play),
                                            tint = if (isActiveTrack) EmeraldOk else CyanPulse,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isActiveTrack) FontWeight.SemiBold else FontWeight.Normal,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val metaLabel = listOfNotNull(
                                            track.formatBadge().takeIf { it.isNotBlank() },
                                            com.example.music.LocalMusicFileFilter.formatFileSize(track.sizeBytes)
                                        ).joinToString(" • ")
                                        if (metaLabel.isNotBlank()) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = metaLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "hub_carryover_banner") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VioletAccent.copy(alpha = 0.12f),
                border = androidx.compose.foundation.BorderStroke(1.dp, VioletAccent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.Sync,
                        contentDescription = null,
                        tint = VioletAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = strings.contextCarryoverBanner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
            }

            item(key = "hub_personal_lists") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {

            // v2.22 Personal Memory Lists quick launcher cards
            val likesCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.LIKES_DISLIKES.storageKey }
            }
            val knowledgeCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.KNOWLEDGE.storageKey }
            }
            val learnCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.LEARN_MODE.storageKey }
            }
            Text(
                text = AppStrings.get(uiState.language, R.string.str_personal_lists_section),
                style = MaterialTheme.typography.labelLarge,
                color = CyanPulse
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(PersonalMemoryListType.LIKES_DISLIKES, R.string.str_list_likes_dislikes, likesCount to EmeraldOk),
                    Triple(PersonalMemoryListType.KNOWLEDGE, R.string.str_list_knowledge, knowledgeCount to CyanPulse),
                    Triple(PersonalMemoryListType.LEARN_MODE, R.string.str_list_learn_mode, learnCount to AmberWarn)
                ).forEach { (type, titleRes, countColor) ->
                    Surface(
                        onClick = {
                            JarvisTerminalLog.recordUiTap("PERSONAL_LIST_OPEN", "MemoryHub", "Memory Hub > Personal Lists", "list=${type.storageKey}")
                            onOpenPersonalList(type)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .glassPanel(
                                shape = RoundedCornerShape(14.dp),
                                borderColor = countColor.second.copy(alpha = 0.45f),
                                tint = countColor.second.copy(alpha = 0.10f),
                                elevation = 6.dp
                            )
                            .testTag("open_list_${type.storageKey}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = AppStrings.get(uiState.language, titleRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "${countColor.first}",
                                style = MaterialTheme.typography.titleMedium,
                                color = countColor.second
                            )
                        }
                    }
                }
            }
            }
            }

            item(key = "hub_subtabs") {
                // Sub-tab segmented row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = {
                            JarvisTerminalLog.recordUiTap("MEMORY_TAB_NOTES", "MemoryHub", "Memory Hub > Sub-tabs")
                            selectedSubTab = 0
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selectedSubTab == 0) CyanPulse else SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (selectedSubTab == 0) CyanPulse else BorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("tab_saved_notes")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${strings.savedNotesTab} (${visibleNotes.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedSubTab == 0) BgObsidian else TextPrimary
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            JarvisTerminalLog.recordUiTap("MEMORY_TAB_HISTORY", "MemoryHub", "Memory Hub > Sub-tabs")
                            selectedSubTab = 1
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selectedSubTab == 1) CyanPulse else SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (selectedSubTab == 1) CyanPulse else BorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("tab_chat_history")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${strings.chatHistoryTab} (${uiState.chatMessages.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedSubTab == 1) BgObsidian else TextPrimary
                            )
                        }
                    }
                }
            }

            if (selectedSubTab == 0) {
                item(key = "hub_search_add") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.searchNotesHint) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = TextSecondary
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanPulse,
                                unfocusedBorderColor = BorderSubtle,
                                focusedContainerColor = SurfaceCard,
                                unfocusedContainerColor = SurfaceCard,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_notes_input")
                        )

                        Button(
                            onClick = {
                                JarvisTerminalLog.recordUiTap("MEMORY_ADD_NOTE_OPEN", "MemoryHub", "Memory Hub > Notes")
                                noteDraft = ""
                                showCreateDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("add_note_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = strings.addNote
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(strings.addNote)
                        }
                    }
                }

                if (filteredNotes.isEmpty()) {
                    item(key = "hub_empty_notes") {
                        EmptyPlaceholderCard(
                            icon = JarvisIcons.Psychology,
                            title = strings.emptyNotesTitle,
                            subtitle = strings.emptyNotesSubtitle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    items(filteredNotes, key = { it.id }) { note ->
                        MemoryNoteCard(
                            note = note,
                            editDescription = strings.editNote,
                            deleteDescription = strings.delete,
                            onEdit = {
                                editingNote = note
                                noteDraft = note.content
                            },
                            onDelete = { noteToDelete = note }
                        )
                    }
                }
                if (visibleRecurring.isNotEmpty()) {
                    item(key = "recurring_header") {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = AppStrings.get(uiState.language, R.string.str_memory_recurring_section),
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberWarn
                        )
                    }
                    items(visibleRecurring, key = { "rec_${it.id}" }) { req ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassPanel(
                                    shape = RoundedCornerShape(14.dp),
                                    borderColor = AmberWarn.copy(alpha = 0.42f),
                                    tint = AmberWarn.copy(alpha = 0.08f),
                                    elevation = 4.dp
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = req.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary
                                    )
                                    if (req.scheduleHint.isNotBlank()) {
                                        Text(
                                            text = req.scheduleHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberWarn
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { recurringToDelete = req },
                                    modifier = Modifier.testTag("delete_recurring_${req.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = strings.delete,
                                        tint = RoseAlert
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (uiState.chatMessages.isNotEmpty()) {
                    item(key = "hub_clear_history") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap("MEMORY_CLEAR_HISTORY_OPEN", "MemoryHub", "Memory Hub > Chat History")
                                    showClearConfirm = true
                                },
                                modifier = Modifier.testTag("clear_history_button")
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.DeleteSweep,
                                    contentDescription = null,
                                    tint = RoseAlert
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(strings.clearHistory, color = RoseAlert)
                            }
                        }
                    }
                }

                if (uiState.chatMessages.isEmpty()) {
                    item(key = "hub_empty_history") {
                        EmptyPlaceholderCard(
                            icon = JarvisIcons.Forum,
                            title = strings.emptyHistoryTitle,
                            subtitle = strings.emptyHistorySubtitle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    items(uiState.chatMessages.reversed(), key = { "msg_${it.id}" }) { msg ->
                        HistoryMessageCard(message = msg)
                    }
                }
            }
        }
    }

    // Delete confirmation dialogs for memory notes and recurring requests
    noteToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            containerColor = SurfaceNavy,
            title = { Text(strings.delete, color = TextPrimary) },
            text = { Text(target.content, color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteNote(target.id)
                        noteToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_note_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, R.string.str_memory_delete_confirm_button),
                        color = RoseAlert
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    recurringToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { recurringToDelete = null },
            containerColor = SurfaceNavy,
            title = { Text(strings.delete, color = TextPrimary) },
            text = { Text(target.text, color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRecurringRequest(target.id)
                        recurringToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_recurring_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, R.string.str_memory_delete_confirm_button),
                        color = RoseAlert
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { recurringToDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    // Add or Edit Note Dialog
    if (showCreateDialog || editingNote != null) {
        val isEditing = editingNote != null
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                editingNote = null
            },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    text = if (isEditing) strings.editNote else strings.addNote,
                    color = TextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text(strings.notePlaceholder) },
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = editingNote
                        if (target != null) {
                            onUpdateNote(target, noteDraft)
                        } else {
                            onAddNote(noteDraft)
                        }
                        showCreateDialog = false
                        editingNote = null
                    },
                    enabled = noteDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("note_dialog_save")
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        editingNote = null
                    }
                ) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = SurfaceNavy,
            title = { Text(strings.clearHistory, color = TextPrimary) },
            text = { Text(strings.emptyHistorySubtitle, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearChatHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseAlert,
                        contentColor = BgObsidian
                    )
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MemoryNoteCard(
    note: MemoryNoteEntity,
    editDescription: String,
    deleteDescription: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(note.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(note.updatedAt))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_note_card_${note.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CyanPulse.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = note.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = editDescription,
                    tint = CyanPulse
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = deleteDescription,
                    tint = RoseAlert
                )
            }
        }
    }
}

@Composable
private fun HistoryMessageCard(message: ChatMessageEntity) {
    val dateText = remember(message.createdAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(message.createdAt))
    }
    val isUser = message.role == "user"
    val provider = AiProvider.fromId(message.providerId)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUser) SurfaceElevated else SurfaceCard
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) "You -> Jarvis" else "Jarvis (${message.modelName})",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isUser) CyanPulse else VioletAccent
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun EmptyPlaceholderCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CyanPulse.copy(alpha = 0.7f),
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun MemoryHubRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
        thickness = 0.8.dp,
        color = JarvisGlassPalette.DividerSubtle
    )
}

@Composable
private fun MemoryHubMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color = JarvisGlassPalette.CyanGlow,
    label: String,
    badge: String? = null,
    testTag: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .springPressScale(interaction, 0.975f)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = JarvisGlassPalette.CyanGlow.copy(alpha = 0.22f)),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .heightIn(min = 24.dp)
                    .clip(CircleShape)
                    .background(JarvisGlassPalette.BadgePillFill)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = JarvisGlassPalette.CyanGlow,
                    maxLines = 1
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
    }
}
