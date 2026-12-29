package com.example.jarvis.offline

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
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
 * Settings UI card for "Offline mode" toggle and "Offline models" manager (ASR, LLM, TTS).
 * Kept inside `com.example.jarvis.offline` to minimize edits to SettingsScreen.kt.
 */
@Composable
fun OfflineModelsSettingsCard(
    offlineModeEnabled: Boolean,
    offlineWifiOnly: Boolean,
    isBengali: Boolean,
    modelStates: Map<OfflineComponentType, OfflineModelRuntimeState>,
    customUrls: Map<OfflineComponentType, String>,
    customSha256s: Map<OfflineComponentType, String>,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onDownloadModel: (OfflineComponentType, String, String) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (OfflineComponentType) -> Unit,
    onImportModel: (OfflineComponentType, Uri, String) -> Unit,
    onSaveCustomSource: (OfflineComponentType, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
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

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCard.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_models_settings_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.offline_mode_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.offline_mode_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = offlineModeEnabled,
                    onCheckedChange = onToggleOfflineMode,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BgObsidian,
                        checkedTrackColor = CyanPulse
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_offline_mode")
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.offline_models_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.offline_models_wifi_only_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = offlineWifiOnly,
                    onCheckedChange = onToggleWifiOnly,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BgObsidian,
                        checkedTrackColor = EmeraldOk
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_offline_wifi_only")
                )
            }

            Spacer(Modifier.height(12.dp))

            OfflineModelConfig.defaultSpecs.forEach { spec ->
                val state = modelStates[spec.type] ?: OfflineModelRuntimeState(
                    type = spec.type,
                    status = OfflineModelStatus.NOT_INSTALLED,
                    totalBytes = spec.approxSizeBytes
                )
                val statusLabel = when (state.status) {
                    OfflineModelStatus.NOT_INSTALLED -> stringResource(R.string.offline_model_status_not_installed)
                    OfflineModelStatus.DOWNLOADING -> stringResource(R.string.offline_model_status_downloading)
                    OfflineModelStatus.INSTALLED -> stringResource(R.string.offline_model_status_installed)
                    OfflineModelStatus.FAILED -> stringResource(R.string.offline_model_status_failed)
                }
                val statusColor = when (state.status) {
                    OfflineModelStatus.INSTALLED -> EmeraldOk
                    OfflineModelStatus.DOWNLOADING -> CyanPulse
                    OfflineModelStatus.FAILED -> RoseAlert
                    OfflineModelStatus.NOT_INSTALLED -> TextMuted
                }
                val displayName = if (isBengali) spec.displayNameBn else spec.displayNameEn
                val sourceNote = if (isBengali) spec.sourceNoteBn else spec.sourceNoteEn
                val effectiveUrl = customUrls[spec.type].orEmpty().ifBlank { spec.downloadUrl }
                val effectiveSha = customSha256s[spec.type].orEmpty().ifBlank { spec.expectedSha256 }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgObsidian.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, BorderSubtle.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .testTag("offline_model_row_${spec.type.id}")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${spec.sizeLabel} · ${spec.fileName}",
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
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (spec.requiresUserSource && effectiveUrl.isBlank() && state.status != OfflineModelStatus.INSTALLED) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = sourceNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn
                            )
                        }

                        if (!state.errorMessage.isNullOrBlank() && state.status == OfflineModelStatus.FAILED) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = RoseAlert
                            )
                        }

                        if (state.status == OfflineModelStatus.DOWNLOADING) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${state.progressPercent}% (${OfflineModelConfig.formatBytes(state.downloadedBytes)} / ${OfflineModelConfig.formatBytes(state.totalBytes)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPulse,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.status == OfflineModelStatus.DOWNLOADING) {
                                OutlinedButton(
                                    onClick = onCancelDownload,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("offline_model_cancel_${spec.type.id}")
                                ) {
                                    Text(stringResource(R.string.offline_model_cancel))
                                }
                            } else if (state.status != OfflineModelStatus.INSTALLED) {
                                Button(
                                    onClick = { onDownloadModel(spec.type, effectiveUrl, effectiveSha) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("offline_model_download_${spec.type.id}")
                                ) {
                                    Text(stringResource(R.string.offline_model_download))
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingImportType = spec.type
                                        filePicker.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("offline_model_import_${spec.type.id}")
                                ) {
                                    Text(stringResource(R.string.offline_model_import))
                                }
                            }

                            if (spec.requiresUserSource && state.status != OfflineModelStatus.DOWNLOADING) {
                                TextButton(
                                    onClick = { editingSourceType = spec.type },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("offline_model_source_${spec.type.id}")
                                ) {
                                    Text(stringResource(R.string.offline_model_set_url))
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            if (state.status == OfflineModelStatus.INSTALLED || state.status == OfflineModelStatus.FAILED) {
                                IconButton(
                                    onClick = { onDeleteModel(spec.type) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("offline_model_delete_${spec.type.id}")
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
