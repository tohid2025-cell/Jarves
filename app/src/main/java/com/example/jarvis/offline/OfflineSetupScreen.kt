package com.example.jarvis.offline

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Full-page Offline setup screen ("Offline setup" / "অফলাইন সেটআপ").
 *
 * Shows transparent requirements, honest official sources & licence notes,
 * verified download status, SHA-256-checked SAF file import, checklist,
 * and a strictly gated "Start offline" button. Never silently falls back to Online.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineSetupScreen(
    isBengali: Boolean,
    offlineWifiOnly: Boolean,
    isWifiConnected: Boolean,
    freeStorageBytes: Long,
    modelStates: Map<OfflineComponentType, OfflineModelRuntimeState>,
    customUrls: Map<OfflineComponentType, String>,
    customSha256s: Map<OfflineComponentType, String>,
    blockingBannerMessage: String? = null,
    onRefresh: () -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onDownloadModel: (OfflineComponentType, String, String) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (OfflineComponentType) -> Unit,
    onImportModel: (OfflineComponentType, Uri, String) -> Unit,
    onSaveCustomSource: (OfflineComponentType, String, String) -> Unit,
    onStartOffline: () -> Unit,
    onSwitchToOnline: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var pendingImportType by remember { mutableStateOf<OfflineComponentType?>(null) }
    var editingSourceType by remember { mutableStateOf<OfflineComponentType?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val type = pendingImportType
        pendingImportType = null
        if (uri != null && type != null) {
            val expectedSha = customSha256s[type].orEmpty()
                .ifBlank { OfflineModelConfig.specFor(type).expectedSha256 }
            onImportModel(type, uri, expectedSha)
        }
    }

    val checklist = remember(modelStates, freeStorageBytes, isWifiConnected) {
        OfflineModelConfig.evaluateSetupChecklist(
            modelStates = modelStates,
            freeBytes = freeStorageBytes,
            isWifiConnected = isWifiConnected
        )
    }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    BackHandler { onBack() }

    Scaffold(
        containerColor = BgObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.offline_setup_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("offline_setup_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.str_back_button_desc),
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("offline_setup_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.offline_setup_refresh),
                            tint = CyanPulse
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgObsidian)
            )
        },
        bottomBar = {
            val missingNames = checklist.missingComponents.joinToString(", ") { type ->
                val spec = OfflineModelConfig.specFor(type)
                if (isBengali) spec.displayNameBn else spec.displayNameEn
            }
            val blockingReasonText = if (!checklist.allReady) {
                stringResource(R.string.offline_setup_blocking_fmt, missingNames)
            } else {
                stringResource(R.string.offline_setup_all_ready)
            }

            Surface(
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = blockingBannerMessage?.takeIf { it.isNotBlank() && !checklist.allReady }
                            ?: blockingReasonText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (checklist.allReady) EmeraldOk else AmberWarn,
                        modifier = Modifier.testTag("offline_setup_blocking_reason")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                JarvisTerminalLog.recordUiTap(
                                    action = "SWITCH_TO_ONLINE_TAP",
                                    screen = "OfflineSetup",
                                    source = "SwitchToOnline"
                                )
                                onSwitchToOnline()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("offline_setup_switch_online_button")
                        ) {
                            Text(
                                text = stringResource(R.string.offline_switch_to_online),
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = {
                                if (checklist.startButtonEnabled) {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "OFFLINE_START_TAP",
                                        screen = "OfflineSetup",
                                        source = "StartOffline"
                                    )
                                    onStartOffline()
                                }
                            },
                            enabled = checklist.startButtonEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldOk,
                                contentColor = BgObsidian,
                                disabledContainerColor = SurfaceCard,
                                disabledContentColor = TextMuted
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("offline_setup_start_button")
                        ) {
                            Text(
                                text = stringResource(R.string.offline_start_button),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(BgObsidian)
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.offline_setup_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            item {
                OfflineChecklistCard(
                    checklist = checklist,
                    offlineWifiOnly = offlineWifiOnly,
                    onToggleWifiOnly = onToggleWifiOnly
                )
            }

            items(OfflineModelConfig.defaultSpecs, key = { it.id }) { spec ->
                val state = modelStates[spec.type] ?: OfflineModelRuntimeState(
                    type = spec.type,
                    status = OfflineModelStatus.NOT_INSTALLED,
                    totalBytes = spec.approxSizeBytes
                )
                val effectiveUrl = spec.effectiveDownloadUrl(customUrls[spec.type].orEmpty())
                val effectiveSha = customSha256s[spec.type].orEmpty().ifBlank { spec.expectedSha256 }

                OfflineComponentSetupRow(
                    spec = spec,
                    state = state,
                    isBengali = isBengali,
                    effectiveUrl = effectiveUrl,
                    onDownload = { onDownloadModel(spec.type, effectiveUrl, effectiveSha) },
                    onCancel = onCancelDownload,
                    onImportFile = {
                        pendingImportType = spec.type
                        filePicker.launch(arrayOf("*/*"))
                    },
                    onDelete = { onDeleteModel(spec.type) },
                    onOpenOfficialLink = { url ->
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            context.startActivity(intent)
                        }.onFailure { err ->
                            JarvisTerminalLog.recordFailure(
                                category = TerminalCategory.UI,
                                stage = "OPEN_LINK_FAILED",
                                component = "OfflineSetupScreen",
                                message = "Could not open $url: ${err.message}"
                            )
                        }
                    },
                    onEditCustomSource = { editingSourceType = spec.type }
                )
            }

            item {
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    val editingType = editingSourceType
    if (editingType != null) {
        var urlDraft by remember(editingType) { mutableStateOf(customUrls[editingType].orEmpty()) }
        var shaDraft by remember(editingType) { mutableStateOf(customSha256s[editingType].orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingSourceType = null },
            title = { Text(stringResource(R.string.offline_model_set_url)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("HTTPS URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = shaDraft,
                        onValueChange = { shaDraft = it },
                        label = { Text("SHA-256 (64 hex)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveCustomSource(editingType, urlDraft.trim(), shaDraft.trim())
                        editingSourceType = null
                    }
                ) {
                    Text(stringResource(R.string.offline_model_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSourceType = null }) {
                    Text(stringResource(R.string.offline_model_cancel))
                }
            }
        )
    }
}

@Composable
private fun OfflineChecklistCard(
    checklist: OfflineSetupChecklistResult,
    offlineWifiOnly: Boolean,
    onToggleWifiOnly: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_setup_checklist_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.offline_setup_checklist_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )

            ChecklistRow(
                icon = if (checklist.isWifiConnected) Icons.Filled.CheckCircle else Icons.Filled.Info,
                iconTint = if (checklist.isWifiConnected) EmeraldOk else AmberWarn,
                title = stringResource(R.string.offline_setup_check_wifi_optional),
                subtitle = if (checklist.isWifiConnected) {
                    stringResource(R.string.offline_setup_check_wifi_yes)
                } else {
                    stringResource(R.string.offline_setup_check_wifi_no)
                }
            )

            ChecklistRow(
                icon = if (checklist.hasEnoughStorage) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                iconTint = if (checklist.hasEnoughStorage) EmeraldOk else RoseAlert,
                title = stringResource(R.string.offline_setup_check_storage),
                subtitle = if (checklist.hasEnoughStorage) {
                    stringResource(
                        R.string.offline_setup_check_storage_ok_fmt,
                        OfflineModelConfig.formatBytes(checklist.freeBytes),
                        OfflineModelConfig.formatBytes(checklist.requiredFreeBytesForMissing)
                    )
                } else {
                    stringResource(
                        R.string.offline_setup_check_storage_low_fmt,
                        OfflineModelConfig.formatBytes(checklist.freeBytes),
                        OfflineModelConfig.formatBytes(checklist.requiredFreeBytesForMissing)
                    )
                }
            )

            ChecklistRow(
                icon = if (checklist.allReady) Icons.Filled.CheckCircle else Icons.Filled.Info,
                iconTint = if (checklist.allReady) EmeraldOk else AmberWarn,
                title = stringResource(
                    R.string.offline_setup_check_components_fmt,
                    checklist.readyCount,
                    checklist.totalCount
                ),
                subtitle = if (checklist.allReady) {
                    stringResource(R.string.offline_setup_all_ready)
                } else {
                    stringResource(R.string.offline_setup_subtitle)
                }
            )

            ChecklistRow(
                icon = Icons.Filled.Lock,
                iconTint = CyanPulse,
                title = stringResource(R.string.offline_setup_check_internet_off),
                subtitle = stringResource(R.string.offline_setup_check_internet_off_desc)
            )

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.offline_models_wifi_only_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                Switch(
                    checked = offlineWifiOnly,
                    onCheckedChange = onToggleWifiOnly,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BgObsidian,
                        checkedTrackColor = EmeraldOk
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("offline_setup_wifi_only_switch")
                )
            }
        }
    }
}

@Composable
private fun ChecklistRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun OfflineComponentSetupRow(
    spec: OfflineModelSpec,
    state: OfflineModelRuntimeState,
    isBengali: Boolean,
    effectiveUrl: String,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onImportFile: () -> Unit,
    onDelete: () -> Unit,
    onOpenOfficialLink: (String) -> Unit,
    onEditCustomSource: () -> Unit
) {
    val displayName = if (isBengali) spec.displayNameBn else spec.displayNameEn
    val licenseNote = if (isBengali) spec.licenseNoteBn else spec.licenseNoteEn
    val sourceNote = if (isBengali) spec.sourceNoteBn else spec.sourceNoteEn
    val hasDownloadLink = effectiveUrl.startsWith("https://", ignoreCase = true)

    val (statusLabel, statusColor) = when (state.status) {
        OfflineModelStatus.NOT_INSTALLED -> stringResource(R.string.offline_status_not_installed_short) to TextMuted
        OfflineModelStatus.DOWNLOADING -> stringResource(R.string.offline_status_downloading_short) to CyanPulse
        OfflineModelStatus.INSTALLED -> stringResource(R.string.offline_status_ready_short) to EmeraldOk
        OfflineModelStatus.FAILED -> stringResource(R.string.offline_status_failed_short) to RoseAlert
    }

    val reasonText = when (state.status) {
        OfflineModelStatus.INSTALLED -> stringResource(R.string.offline_status_reason_ready)
        OfflineModelStatus.DOWNLOADING -> "${state.progressPercent}% (${OfflineModelConfig.formatBytes(state.downloadedBytes)} / ${OfflineModelConfig.formatBytes(state.totalBytes)})"
        OfflineModelStatus.FAILED -> state.errorMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.offline_status_failed_short)
        OfflineModelStatus.NOT_INSTALLED -> if (hasDownloadLink) {
            stringResource(R.string.offline_status_reason_missing_downloadable)
        } else {
            stringResource(R.string.offline_status_reason_missing_no_link)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (state.status == OfflineModelStatus.INSTALLED) EmeraldOk.copy(alpha = 0.45f) else BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_setup_row_${spec.type.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(
                            R.string.offline_size_and_required_fmt,
                            spec.sizeLabel,
                            spec.requiredFreeLabel
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("offline_setup_status_${spec.type.id}")
                    )
                }
            }

            Row(verticalAlignment = Alignment.Top) {
                if (state.status == OfflineModelStatus.FAILED) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = statusLabel,
                        tint = RoseAlert,
                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = reasonText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (state.status) {
                        OfflineModelStatus.INSTALLED -> EmeraldOk
                        OfflineModelStatus.FAILED -> RoseAlert
                        OfflineModelStatus.DOWNLOADING -> CyanPulse
                        OfflineModelStatus.NOT_INSTALLED -> TextSecondary
                    }
                )
            }

            if (state.status == OfflineModelStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    color = CyanPulse,
                    trackColor = BgObsidian,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Honest source box
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgObsidian.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, BorderSubtle.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${stringResource(R.string.offline_source_label)}: ${spec.officialPageName.ifBlank { spec.fileName }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    if (spec.officialPageUrl.isNotBlank()) {
                        Text(
                            text = spec.officialPageUrl,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                textDecoration = TextDecoration.Underline,
                                fontSize = 11.sp
                            ),
                            color = CyanPulse,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenOfficialLink(spec.officialPageUrl) }
                                .padding(vertical = 4.dp)
                                .testTag("offline_setup_link_${spec.type.id}")
                        )
                        Text(
                            text = stringResource(R.string.offline_tap_to_open_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    if (!hasDownloadLink) {
                        Text(
                            text = stringResource(R.string.offline_no_verified_link),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        Text(
                            text = sourceNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    if (licenseNote.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.offline_license_label)}: $licenseNote",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Actions row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.status == OfflineModelStatus.DOWNLOADING) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_cancel_${spec.type.id}")
                    ) {
                        Text(stringResource(R.string.offline_model_cancel))
                    }
                } else {
                    if (hasDownloadLink && state.status != OfflineModelStatus.INSTALLED) {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("offline_setup_download_${spec.type.id}")
                        ) {
                            Text(stringResource(R.string.offline_model_download))
                        }
                    }

                    OutlinedButton(
                        onClick = onImportFile,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_import_${spec.type.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.offline_import_file))
                    }
                }

                Spacer(Modifier.weight(1f))

                if (spec.requiresUserSource && state.status != OfflineModelStatus.DOWNLOADING) {
                    TextButton(
                        onClick = onEditCustomSource,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_set_url_${spec.type.id}")
                    ) {
                        Text(stringResource(R.string.offline_model_set_url))
                    }
                }

                if (state.status == OfflineModelStatus.INSTALLED || state.status == OfflineModelStatus.FAILED) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_delete_${spec.type.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.offline_model_delete),
                            tint = RoseAlert
                        )
                    }
                }
            }
        }
    }
}
