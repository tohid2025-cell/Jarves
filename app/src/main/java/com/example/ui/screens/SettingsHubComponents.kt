package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.domain.CapabilityItem
import com.example.domain.CapabilityStatus
import com.example.music.LocalAudioTrack
import com.example.music.MusicUrlPolicy
import com.example.music.MusicWebLink
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.springPressScale

/**
 * Modular Settings Hub categories (v2.31).
 * First page of Settings displays only lightweight cards for these categories;
 * heavy sections (model download, offline packs, diagnostics logs) load lazily when opened.
 */
enum class SettingsCategory(
    val titleRes: Int,
    val descRes: Int,
    val testTag: String
) {
    LANGUAGE(R.string.settings_cat_language, R.string.settings_cat_language_desc, "settings_cat_language"),
    VOICE(R.string.settings_cat_voice, R.string.settings_cat_voice_desc, "settings_cat_voice"),
    MAYA(R.string.settings_cat_maya, R.string.settings_cat_maya_desc, "settings_cat_maya"),
    SKILLS(R.string.settings_cat_skills, R.string.settings_cat_skills_desc, "settings_cat_skills"),
    MEMORY(R.string.settings_cat_memory, R.string.settings_cat_memory_desc, "settings_cat_memory"),
    MUSIC(R.string.settings_cat_music, R.string.settings_cat_music_desc, "settings_cat_music"),
    PHONE_CONTROL(R.string.settings_cat_phone_control, R.string.settings_cat_phone_control_desc, "settings_cat_phone_control"),
    CAPABILITIES(R.string.settings_cat_capabilities, R.string.settings_cat_capabilities_desc, "settings_cat_capabilities"),
    PERMISSIONS(R.string.settings_cat_permissions, R.string.settings_cat_permissions_desc, "settings_cat_permissions"),
    DIAGNOSTICS(R.string.settings_cat_diagnostics, R.string.settings_cat_diagnostics_desc, "settings_cat_diagnostics"),
    UPDATES(R.string.settings_cat_updates, R.string.settings_cat_updates_desc, "settings_cat_updates"),
    BATTERY(R.string.settings_cat_battery, R.string.settings_cat_battery_desc, "settings_cat_battery"),
    ADVANCED(R.string.settings_cat_advanced, R.string.settings_cat_advanced_desc, "settings_cat_advanced")
}

fun SettingsCategory.icon(): ImageVector = when (this) {
    SettingsCategory.LANGUAGE -> Icons.Default.Info
    SettingsCategory.VOICE -> Icons.Default.PlayArrow
    SettingsCategory.MAYA -> Icons.Default.Face
    SettingsCategory.SKILLS -> Icons.Default.Build
    SettingsCategory.MEMORY -> Icons.Default.CheckCircle
    SettingsCategory.MUSIC -> Icons.Default.PlayArrow
    SettingsCategory.PHONE_CONTROL -> Icons.Default.Call
    SettingsCategory.CAPABILITIES -> Icons.Default.CheckCircle
    SettingsCategory.PERMISSIONS -> Icons.Default.CheckCircle
    SettingsCategory.DIAGNOSTICS -> Icons.Default.Warning
    SettingsCategory.UPDATES -> Icons.Default.Refresh
    SettingsCategory.BATTERY -> Icons.Default.Settings
    SettingsCategory.ADVANCED -> Icons.Default.Build
}

/**
 * Lightweight translucent frosted-glass card used only on small Settings Hub cards
 * (avoids expensive full-screen RenderEffect blurs on mid-range phones).
 */
@Composable
fun SettingsCategoryRow(
    category: SettingsCategory,
    badgeText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val iconColor = when (category) {
        SettingsCategory.LANGUAGE -> Color(0xFF33D4FF)
        SettingsCategory.VOICE -> Color(0xFF33D4FF)
        SettingsCategory.MAYA -> Color(0xFF3BE3C8)
        SettingsCategory.SKILLS -> Color(0xFF42A5F5)
        SettingsCategory.MEMORY -> Color(0xFF2CE3B5)
        SettingsCategory.MUSIC -> Color(0xFF5CE1E6)
        SettingsCategory.PHONE_CONTROL -> Color(0xFF4DD0E1)
        SettingsCategory.CAPABILITIES -> Color(0xFF2CE3B5)
        SettingsCategory.PERMISSIONS -> Color(0xFFFFB74D)
        SettingsCategory.DIAGNOSTICS -> Color(0xFFFF7A99)
        SettingsCategory.UPDATES -> Color(0xFF33E2FF)
        SettingsCategory.BATTERY -> Color(0xFF81C784)
        SettingsCategory.ADVANCED -> Color(0xFF90CAF9)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .springPressScale(interaction, 0.975f)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = JarvisGlassPalette.CyanGlow.copy(alpha = 0.22f)),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(category.testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = category.icon(),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(category.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(category.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = 26.dp)
                    .clip(CircleShape)
                    .background(JarvisGlassPalette.BadgePillFill)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = JarvisGlassPalette.CyanGlow,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.72f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SettingsCategoryCard(
    category: SettingsCategory,
    badgeText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(category.testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, JarvisGlass.BorderLight)
    ) {
        SettingsCategoryRow(
            category = category,
            badgeText = badgeText,
            onClick = onClick
        )
    }
}

@Composable
fun SettingsMusicPage(
    uiState: JarvisUiState,
    onPickMusicFolder: () -> Unit,
    onClearMusicFolder: () -> Unit,
    onPlayLocalTrack: (LocalAudioTrack) -> Unit,
    onStopAllMusic: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onRefreshNotificationAccess: () -> Unit,
    onPauseSecondsChange: (Int) -> Unit,
    onMuteMicDuringAdsChange: (Boolean) -> Unit,
    onAddMusicUrl: (rawUrl: String, label: String) -> Boolean,
    onRemoveMusicUrl: (id: String) -> Unit,
    onOpenMusicUrl: (MusicWebLink) -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.localMusicTracks.size) {
        JarvisTerminalLog.recordDebug(
            component = "SettingsMusicPage",
            function = "wiring",
            message = "PlayButton wired: Settings.LocalMusic tracks=${uiState.localMusicTracks.size}",
            stage = "WIRING",
            screen = "Settings",
            source = "Settings > Local music list"
        )
    }
    LaunchedEffect(Unit) {
        JarvisTerminalLog.recordUiBlocked(
            action = "MUTE_ADS_SWITCH",
            screen = "Settings",
            source = "Settings > Mute mic during ads",
            condition = "zero_dom_policy_disabled"
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. YouTube Policy Notice (EN/BN)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("music_policy_notice_card")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.music_policy_youtube_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // 2. Local Music Folder (SAF OpenDocumentTree — zero copy, no broad permission)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.music_local_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (uiState.musicFolderUri.isBlank()) {
                        stringResource(R.string.music_local_empty)
                    } else {
                        stringResource(R.string.music_folder_loaded_fmt, uiState.localMusicTracks.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_PICK_FOLDER_TAP",
                                screen = "Settings",
                                source = "Settings > Local music folder"
                            )
                            onPickMusicFolder()
                        },
                        modifier = Modifier.testTag("music_pick_folder_button")
                    ) {
                        Text(
                            stringResource(
                                if (uiState.musicFolderUri.isBlank()) R.string.music_local_pick_folder
                                else R.string.music_local_change_folder
                            )
                        )
                    }
                    if (uiState.musicFolderUri.isNotBlank()) {
                        OutlinedButton(onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_CLEAR_FOLDER_TAP",
                                screen = "Settings",
                                source = "Settings > Local music folder"
                            )
                            onClearMusicFolder()
                        }) {
                            Text(stringResource(R.string.music_local_clear_folder))
                        }
                    }
                }
                val localContext = LocalContext.current
                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    JarvisTerminalLog.recordDebug(
                        component = "SettingsMusicPage",
                        function = "notifPermissionResult",
                        message = "POST_NOTIFICATIONS granted=$granted",
                        screen = "Settings"
                    )
                }
                if (!uiState.localMusicError.isNullOrBlank()) {
                    val skippedNotice = stringResource(R.string.music_file_unplayable_skipped)
                    val displayError = if (uiState.localMusicError == skippedNotice) {
                        skippedNotice
                    } else {
                        stringResource(R.string.music_local_error_prefix, uiState.localMusicError)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = RoseAlert.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_local_error_banner")
                    ) {
                        Text(
                            text = displayError,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if ((uiState.isLocalMusicPlaying || uiState.isLocalMusicPaused) && !uiState.activeTrackTitle.isNullOrBlank()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = uiState.activeTrackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "PREV_TAP",
                                        screen = "Settings",
                                        source = "Settings > Local music controls"
                                    )
                                    com.example.music.MediaPlaybackBus.playPrevious(localContext)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("music_local_prev_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.music_local_previous_button),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (uiState.isLocalMusicPlaying) {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "PAUSE_TAP",
                                            screen = "Settings",
                                            source = "Settings > Local music controls"
                                        )
                                        com.example.music.MediaPlaybackBus.pause(localContext)
                                    } else {
                                        JarvisTerminalLog.recordUiTap(
                                            action = "RESUME_TAP",
                                            screen = "Settings",
                                            source = "Settings > Local music controls"
                                        )
                                        com.example.music.MediaPlaybackBus.resume(localContext)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("music_local_play_pause_button")
                            ) {
                                Text(
                                    text = stringResource(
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
                                    JarvisTerminalLog.recordUiTap(
                                        action = "NEXT_TAP",
                                        screen = "Settings",
                                        source = "Settings > Local music controls"
                                    )
                                    com.example.music.MediaPlaybackBus.playNext(localContext)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("music_local_next_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.music_local_next_button),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "STOP_TAP",
                                        screen = "Settings",
                                        source = "Settings > Local music controls"
                                    )
                                    onStopAllMusic()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("music_local_stop_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.music_local_stop_button),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                uiState.localMusicTracks.forEachIndexed { idx, track ->
                    val isActiveTrack = uiState.activeTrackTitle == track.title &&
                        (uiState.isLocalMusicPlaying || uiState.isLocalMusicPaused)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isActiveTrack) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else Color.Transparent
                            )
                            .clickable {
                                JarvisTerminalLog.recordUiTap(
                                    action = "PLAY_TAP",
                                    screen = "Settings",
                                    source = "Settings > Local music list",
                                    detail = "idx=$idx title=${track.title}"
                                )
                                val isLiveActive = uiState.voiceState != com.example.model.VoiceSessionState.IDLE || uiState.isLiveSpeaking
                                val isSpeaking = uiState.voiceState == com.example.model.VoiceSessionState.SPEAKING || uiState.isLiveSpeaking
                                val isListLoading = uiState.musicFolderUri.isNotBlank() &&
                                    uiState.localMusicTracks.isEmpty() &&
                                    uiState.localMusicError.isNullOrBlank()
                                com.example.music.MediaPlaybackBus.logPlayTap(
                                    track = track,
                                    source = "SettingsMusicPage",
                                    isLiveVoiceActive = isLiveActive,
                                    isVoiceSpeaking = isSpeaking,
                                    isMusicListLoading = isListLoading
                                )
                                onPlayLocalTrack(track)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        localContext,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                            .testTag("music_local_track_row_$idx"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.music_notif_action_play),
                            modifier = Modifier.size(20.dp),
                            tint = if (isActiveTrack) EmeraldOk else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isActiveTrack) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val metaLabel = listOfNotNull(
                            track.formatBadge().takeIf { it.isNotBlank() },
                            com.example.music.LocalMusicFileFilter.formatFileSize(track.sizeBytes)
                        ).joinToString(" • ")
                        if (metaLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = metaLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. YouTube Music / Spotify Notification Access Controls
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.music_notif_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(
                        if (uiState.notificationAccessGranted) R.string.music_notif_granted
                        else R.string.music_notif_needed
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (uiState.notificationAccessGranted) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_NOTIF_SETTINGS_OPEN",
                                screen = "Settings",
                                source = "Settings > Notification Access"
                            )
                            onOpenNotificationAccess()
                        },
                        modifier = Modifier.testTag("music_open_notif_settings_button")
                    ) {
                        Text(stringResource(R.string.music_notif_open_settings))
                    }
                    TextButton(onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "MUSIC_NOTIF_REFRESH",
                            screen = "Settings",
                            source = "Settings > Notification Access"
                        )
                        onRefreshNotificationAccess()
                    }) {
                        Text(stringResource(R.string.cap_refresh_button))
                    }
                }
            }
        }

        // 4. Pause timer (5s default / 10s option) + Mute Mic During Ads toggle (default OFF)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.music_pause_timer_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.music_pause_timer_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.musicPauseSeconds == MusicUrlPolicy.DEFAULT_PAUSE_SECONDS,
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_PAUSE_TIMER_CHIP",
                                screen = "Settings",
                                source = "Settings > Pause timer",
                                detail = "sec=5"
                            )
                            onPauseSecondsChange(MusicUrlPolicy.DEFAULT_PAUSE_SECONDS)
                        },
                        label = { Text("5s") },
                        modifier = Modifier.testTag("music_pause_5s_chip")
                    )
                    FilterChip(
                        selected = uiState.musicPauseSeconds == MusicUrlPolicy.ALT_PAUSE_SECONDS,
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_PAUSE_TIMER_CHIP",
                                screen = "Settings",
                                source = "Settings > Pause timer",
                                detail = "sec=10"
                            )
                            onPauseSecondsChange(MusicUrlPolicy.ALT_PAUSE_SECONDS)
                        },
                        label = { Text("10s") },
                        modifier = Modifier.testTag("music_pause_10s_chip")
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.music_mute_ads_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.music_mute_ads_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.musicMuteMicDuringAds,
                        onCheckedChange = onMuteMicDuringAdsChange,
                        enabled = false,
                        modifier = Modifier.testTag("music_mute_ads_toggle")
                    )
                }
                Text(
                    text = stringResource(R.string.music_mute_ads_zero_dom_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn,
                    modifier = Modifier.testTag("music_mute_ads_zero_dom_note")
                )
            }
        }

        // 5. Saved Corner Audio-Only Music Links
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.music_saved_links_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it },
                    label = { Text(stringResource(R.string.music_url_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        urlError = false
                    },
                    label = { Text(stringResource(R.string.music_url_input_hint)) },
                    isError = urlError,
                    supportingText = if (urlError) {
                        { Text(stringResource(R.string.music_url_invalid)) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("music_url_input")
                )
                Button(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "MUSIC_URL_ADD_TAP",
                            screen = "Settings",
                            source = "Settings > Saved music URLs"
                        )
                        val ok = onAddMusicUrl(urlInput, labelInput)
                        if (ok) {
                            urlInput = ""
                            labelInput = ""
                            urlError = false
                        } else {
                            urlError = true
                            JarvisTerminalLog.recordUiBlocked(
                                action = "MUSIC_URL_ADD_TAP",
                                screen = "Settings",
                                source = "Settings > Saved music URLs",
                                condition = "invalid_url"
                            )
                        }
                    },
                    modifier = Modifier.testTag("music_url_save_button")
                ) {
                    Text(stringResource(R.string.music_url_add_button))
                }

                uiState.musicSavedUrls.forEach { link ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = link.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (link.isYouTubePlaylist) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = CyanPulse.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.6f)),
                                        modifier = Modifier.testTag("music_url_playlist_badge_${link.id}")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.music_playlist_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanPulse,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = link.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = {
                                JarvisTerminalLog.recordUiTap(
                                    action = "MUSIC_URL_OPEN_TAP",
                                    screen = "Settings",
                                    source = "Settings > Saved music URLs",
                                    detail = "id=${link.id}"
                                )
                                onOpenMusicUrl(link)
                            },
                            modifier = Modifier.testTag("music_url_open_${link.id}")
                        ) {
                            Text(stringResource(R.string.music_url_open_button))
                        }
                        IconButton(onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "MUSIC_URL_REMOVE_TAP",
                                screen = "Settings",
                                source = "Settings > Saved music URLs",
                                detail = "id=${link.id}"
                            )
                            onRemoveMusicUrl(link.id)
                        }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.music_url_remove_desc),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsCapabilitiesPage(
    capabilities: List<CapabilityItem>,
    isBangla: Boolean,
    onRefresh: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceCard.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, JarvisGlass.BorderLight),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.cap_intro_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                TextButton(onClick = onRefresh) {
                    Text(stringResource(R.string.cap_refresh_button))
                }
            }
        }

        capabilities.forEach { item ->
            val statusColor: Color
            val statusLabelRes: Int
            when (item.status) {
                CapabilityStatus.ENABLED -> {
                    statusColor = EmeraldOk
                    statusLabelRes = R.string.cap_status_enabled
                }
                CapabilityStatus.PERMISSION_NEEDED -> {
                    statusColor = MaterialTheme.colorScheme.tertiary
                    statusLabelRes = R.string.cap_status_permission
                }
                CapabilityStatus.NOT_AVAILABLE -> {
                    statusColor = MaterialTheme.colorScheme.error
                    statusLabelRes = R.string.cap_status_unavailable
                }
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard.copy(alpha = 0.88f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cap_item_${item.id.name.lowercase()}")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.title(isBangla),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = stringResource(statusLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.reason(isBangla),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
