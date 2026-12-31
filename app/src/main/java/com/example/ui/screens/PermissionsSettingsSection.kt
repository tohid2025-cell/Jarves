package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.music.FilePickAndPermissionLogger
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Computes current runtime/SAF permission snapshot safely without throwing on any API level.
 */
data class AppPermissionStatus(
    val microphoneGranted: Boolean,
    val musicFilesGranted: Boolean,
    val notificationsGranted: Boolean
) {
    val missingCount: Int
        get() = listOf(microphoneGranted, musicFilesGranted, notificationsGranted).count { !it }
}

fun readAppPermissionStatus(context: Context, savedMusicFolderUri: String): AppPermissionStatus {
    val mic = runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    val music = runCatching {
        if (savedMusicFolderUri.isBlank()) {
            false
        } else {
            val targetUri = Uri.parse(savedMusicFolderUri)
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == targetUri && perm.isReadPermission
            }
        }
    }.getOrDefault(false)

    val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    } else {
        true
    }

    return AppPermissionStatus(
        microphoneGranted = mic,
        musicFilesGranted = music,
        notificationsGranted = notif
    )
}

/**
 * Unified Settings -> Permissions ("অনুমতি") section (v2.53).
 * Shows Microphone, Music Files (SAF folder grant), and Notifications status in one place,
 * with a direct "অনুমতি দিন" / "Grant" button beside any missing permission.
 */
@Composable
fun PermissionsSettingsSection(
    language: AppLanguage,
    savedMusicFolderUri: String,
    onPickMusicFolderUri: (Uri) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember(savedMusicFolderUri) {
        mutableStateOf(readAppPermissionStatus(context, savedMusicFolderUri))
    }

    DisposableEffect(lifecycleOwner, context, savedMusicFolderUri) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readAppPermissionStatus(context, savedMusicFolderUri)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            FilePickAndPermissionLogger.logPermissionMissing("mic", "PermissionsSettingsSection")
        }
        status = readAppPermissionStatus(context, savedMusicFolderUri)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            FilePickAndPermissionLogger.logPermissionMissing("notification", "PermissionsSettingsSection")
        }
        status = readAppPermissionStatus(context, savedMusicFolderUri)
    }

    val musicFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        try {
            val ext = FilePickAndPermissionLogger.extractSafeExtension(context, uri, isTree = true)
            FilePickAndPermissionLogger.logPickResult("PermissionsSettingsSection.musicFolder", if (uri != null) 1 else 0, ext)
            if (uri != null) {
                onPickMusicFolderUri(uri)
            }
            status = readAppPermissionStatus(context, if (uri != null) uri.toString() else savedMusicFolderUri)
        } catch (t: Throwable) {
            FilePickAndPermissionLogger.logPickError("PermissionsSettingsSection.musicFolder", t)
            onShowMessage(AppStrings.get(language, R.string.file_pick_error_retry))
        }
    }

    SettingsSectionCard(
        title = AppStrings.get(language, R.string.permissions_page_title)
    ) {
        Text(
            text = AppStrings.get(language, R.string.permissions_page_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PermissionStatusRow(
                title = AppStrings.get(language, R.string.perm_row_mic),
                granted = status.microphoneGranted,
                language = language,
                testTagPrefix = "perm_mic",
                onGrantClick = {
                    try {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } catch (t: Throwable) {
                        FilePickAndPermissionLogger.logPermissionMissing("mic", "PermissionsSettingsSection")
                        onShowMessage(AppStrings.get(language, R.string.file_pick_error_retry))
                    }
                }
            )
            PermissionStatusRow(
                title = AppStrings.get(language, R.string.perm_row_music_files),
                granted = status.musicFilesGranted,
                language = language,
                testTagPrefix = "perm_music_files",
                onGrantClick = {
                    try {
                        FilePickAndPermissionLogger.logPickStart("PermissionsSettingsSection.musicFolder", "folder")
                        musicFolderLauncher.launch(null)
                    } catch (t: Throwable) {
                        FilePickAndPermissionLogger.logPickError("PermissionsSettingsSection.musicFolder", t)
                        onShowMessage(AppStrings.get(language, R.string.file_pick_error_retry))
                    }
                }
            )
            PermissionStatusRow(
                title = AppStrings.get(language, R.string.perm_row_notifications),
                granted = status.notificationsGranted,
                language = language,
                testTagPrefix = "perm_notifications",
                onGrantClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        try {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } catch (t: Throwable) {
                            FilePickAndPermissionLogger.logPermissionMissing("notification", "PermissionsSettingsSection")
                            onShowMessage(AppStrings.get(language, R.string.file_pick_error_retry))
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    language: AppLanguage,
    testTagPrefix: String,
    onGrantClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (granted) EmeraldOk.copy(alpha = 0.55f) else BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = AppStrings.get(
                        language,
                        if (granted) R.string.perm_status_granted else R.string.perm_status_not_granted
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) EmeraldOk else RoseAlert,
                    modifier = Modifier.testTag("${testTagPrefix}_status")
                )
            }
            if (!granted) {
                Button(
                    onClick = onGrantClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_grant_button")
                ) {
                    Text(AppStrings.get(language, R.string.perm_grant_button))
                }
            }
        }
    }
}
