package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.network.EthernetAwareHttpFactory
import com.example.data.network.EthernetAwareHttpFactory.NetworkTransportType
import com.example.data.resources.ResourceDownloadStatus
import com.example.data.resources.ResourcePackUiItem
import com.example.data.resources.ResumableFileDownloader
import com.example.i18n.AppStrings
import com.example.i18n.JarvisStrings
import com.example.model.AppLanguage
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextField
import com.example.data.resources.CustomModelDownloadState
import com.example.data.resources.SavedCustomModel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import java.util.Locale

@Composable
fun ResourceManagerScreen(
    uiState: JarvisUiState,
    onRefreshResources: () -> Unit,
    onSyncCatalog: () -> Unit,
    onDownloadPack: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onImportPack: (String, Uri) -> Unit,
    onDeletePack: (String) -> Unit,
    onDownloadCustomModel: (String, String) -> Unit = { _, _ -> },
    onDeleteCustomModel: (String) -> Unit = {},
    customModelDownloadState: CustomModelDownloadState = CustomModelDownloadState.Idle,
    savedCustomModels: List<SavedCustomModel> = emptyList(),
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val strings = AppStrings.forLanguage(uiState.language)
    val resCenter = uiState.resourceCenter

    var pendingImportPackId by remember { mutableStateOf<String?>(null) }
    var pendingConfirmPack by remember { mutableStateOf<ResourcePackUiItem?>(null) }
    var pendingTransportWarning by remember { mutableStateOf<String?>(null) }
    var preflightError by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val packId = pendingImportPackId
        pendingImportPackId = null
        if (uri != null && packId != null) {
            preflightError = null
            onImportPack(packId, uri)
        }
    }

    LaunchedEffect(Unit) {
        onRefreshResources()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar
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
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("resource_manager_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.cancel,
                            tint = TextPrimary
                        )
                    }
                    Text(
                        text = strings.resourceManagerTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                IconButton(
                    onClick = {
                        preflightError = null
                        onSyncCatalog()
                    },
                    enabled = !resCenter.isSyncingCatalog,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("resource_manager_top_sync_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.Sync,
                        contentDescription = strings.syncCatalogButton,
                        tint = CyanPulse
                    )
                }
            }

            // Free Phone Storage & Network Status Card
            val networkDesc = remember(uiState.networkLabel, uiState.isOnline) {
                EthernetAwareHttpFactory.describeActiveNetwork(context)
            }
            val transportType = remember(uiState.networkLabel, uiState.isOnline) {
                EthernetAwareHttpFactory.classifyNetworkTransport(context)
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = null,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(18.dp),
                        borderColor = JarvisGlass.BorderLight,
                        tint = SurfaceCard.copy(alpha = 0.25f),
                        elevation = 10.dp
                    )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            strings.resourceFreeStorageLabel,
                            resCenter.freeStorageGb,
                            resCenter.freeStorageMb
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (resCenter.freeStorageMb < 50f) RoseAlert else CyanPulse,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("resource_free_storage_text")
                    )
                    Text(
                        text = String.format(strings.networkLabelPrefix, networkDesc),
                        style = MaterialTheme.typography.labelLarge,
                        color = when (transportType) {
                            NetworkTransportType.OFFLINE -> RoseAlert
                            NetworkTransportType.CELLULAR -> AmberWarn
                            else -> EmeraldOk
                        }
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            strings.resourcesSummaryLabel,
                            resCenter.installedCount,
                            resCenter.totalInstalledMb
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldOk
                    )
                    Text(
                        text = strings.resourceProtectedNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // Custom Voice Model URL Downloader (Permanent filesDir storage — safe from Clear Cache)
            var urlDraft by remember(uiState.customModelUrl) { mutableStateOf(uiState.customModelUrl) }
            var shaDraft by remember(uiState.customModelSha256) { mutableStateOf(uiState.customModelSha256) }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = null,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(18.dp),
                        borderColor = CyanPulse.copy(alpha = 0.45f),
                        tint = CyanPulse.copy(alpha = 0.08f),
                        elevation = 10.dp
                    )
                    .testTag("resource_custom_url_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.customModelSectionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanPulse,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = strings.customModelSectionDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text(strings.customModelUrlLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("resource_custom_url_input")
                    )
                    OutlinedTextField(
                        value = shaDraft,
                        onValueChange = { shaDraft = it },
                        label = { Text(strings.customModelShaLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("resource_custom_sha_input")
                    )
                    Button(
                        onClick = { onDownloadCustomModel(urlDraft, shaDraft) },
                        enabled = customModelDownloadState !is CustomModelDownloadState.Downloading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("resource_custom_download_button")
                    ) {
                        Icon(
                            imageVector = JarvisIcons.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.customModelDownloadButton)
                    }

                    when (customModelDownloadState) {
                        is CustomModelDownloadState.Downloading -> {
                            val pct = (customModelDownloadState.progress * 100).toInt()
                            val dlMb = customModelDownloadState.downloadedBytes / (1024f * 1024f)
                            val totalMb = customModelDownloadState.totalBytes / (1024f * 1024f)
                            if (customModelDownloadState.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { customModelDownloadState.progress },
                                    color = CyanPulse,
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = String.format(Locale.US, strings.customModelDownloadingStatus, customModelDownloadState.fileName, pct, dlMb, totalMb),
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
                                    text = String.format(Locale.US, strings.customModelDownloadingUnknown, customModelDownloadState.fileName, dlMb),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary
                                )
                            }
                        }
                        is CustomModelDownloadState.Success -> {
                            val sizeMb = customModelDownloadState.model.sizeBytes / (1024f * 1024f)
                            val suffix = if (customModelDownloadState.hashVerified) " • ${strings.customModelHashVerified}" else ""
                            Text(
                                text = String.format(Locale.US, strings.customModelSavedStatus, customModelDownloadState.model.fileName, sizeMb) + suffix,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldOk
                            )
                        }
                        CustomModelDownloadState.HashMismatch -> {
                            Text(strings.customModelHashMismatch, style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                        }
                        CustomModelDownloadState.InvalidUrl -> {
                            Text(strings.customModelInvalidUrl, style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                        }
                        is CustomModelDownloadState.Failed -> {
                            Text(String.format(strings.customModelDownloadFailed, customModelDownloadState.detail), style = MaterialTheme.typography.labelSmall, color = RoseAlert)
                        }
                        CustomModelDownloadState.Idle -> Unit
                    }

                    if (savedCustomModels.isNotEmpty()) {
                        Text(
                            text = strings.customModelInstalledListTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldOk
                        )
                        savedCustomModels.forEach { saved ->
                            val sizeMb = saved.sizeBytes / (1024f * 1024f)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, JarvisGlass.BorderLight),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = saved.fileName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.2f MB", sizeMb),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onDeleteCustomModel(saved.fileName) },
                                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.6f))
                                    ) {
                                        Text(strings.customModelDeleteButton, color = RoseAlert)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sync Catalog Button
            OutlinedButton(
                onClick = {
                    preflightError = null
                    onSyncCatalog()
                },
                enabled = !resCenter.isSyncingCatalog,
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("resource_manager_sync_button")
            ) {
                if (resCenter.isSyncingCatalog) {
                    CircularProgressIndicator(
                        color = CyanPulse,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.syncingCatalogLabel, color = CyanPulse)
                } else {
                    Icon(
                        imageVector = JarvisIcons.Sync,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.syncCatalogButton, color = CyanPulse)
                }
            }

            resCenter.lastSyncMessage?.let { syncMsg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmeraldOk.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncMsg,
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldOk,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            resCenter.lastSyncError?.let { syncErr ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RoseAlert.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.WarningAmber,
                            contentDescription = null,
                            tint = RoseAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = syncErr,
                            style = MaterialTheme.typography.labelMedium,
                            color = RoseAlert,
                            modifier = Modifier.testTag("resource_sync_error_text")
                        )
                    }
                }
            }

            preflightError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RoseAlert.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.WarningAmber,
                            contentDescription = null,
                            tint = RoseAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert,
                            modifier = Modifier.testTag("resource_preflight_error_text")
                        )
                    }
                }
            }

            // Manifest Items List
            resCenter.packs.forEach { pack ->
                val isBn = uiState.language == AppLanguage.BENGALI
                val title = if (isBn) pack.titleBn else pack.titleEn
                val purpose = (if (isBn) pack.purposeBn else pack.purposeEn)
                    .ifBlank { if (isBn) pack.descriptionBn else pack.descriptionEn }

                val statusLabel = when (pack.status) {
                    ResourceDownloadStatus.NOT_DOWNLOADED -> strings.resourceStatusNotDownloaded
                    ResourceDownloadStatus.DOWNLOADING -> strings.resourceStatusDownloading
                    ResourceDownloadStatus.DOWNLOADED -> strings.resourceStatusDownloaded
                }
                val statusColor = when (pack.status) {
                    ResourceDownloadStatus.NOT_DOWNLOADED -> AmberWarn
                    ResourceDownloadStatus.DOWNLOADING -> CyanPulse
                    ResourceDownloadStatus.DOWNLOADED -> EmeraldOk
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = BorderStroke(
                        1.dp,
                        when {
                            pack.error != null -> RoseAlert.copy(alpha = 0.6f)
                            pack.isInstalled -> EmeraldOk.copy(alpha = 0.45f)
                            pack.isDownloading -> CyanPulse.copy(alpha = 0.6f)
                            else -> BorderSubtle
                        }
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rm_pack_card_${pack.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Header Row: Name + 3-state Status Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = statusColor.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (pack.status == ResourceDownloadStatus.DOWNLOADED) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = EmeraldOk,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("rm_status_${pack.id}")
                                    )
                                }
                            }
                        }

                        // Purpose
                        Text(
                            text = purpose,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        // Size MB & SHA-256 pill row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SurfaceElevated
                            ) {
                                val sizeText = if (pack.isInstalled) {
                                    String.format(Locale.US, "%.2f MB (%s)", pack.installedSizeMb.coerceAtLeast(0.01f), pack.fileName)
                                } else {
                                    String.format(Locale.US, "%.2f MB (%s)", pack.approxSizeMb, pack.fileName)
                                }
                                Text(
                                    text = sizeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SkyAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (!pack.sha256.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = EmeraldOk.copy(alpha = 0.12f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.Shield,
                                            contentDescription = null,
                                            tint = EmeraldOk,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = strings.resourceChecksumVerifiedBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldOk
                                        )
                                    }
                                }
                            }
                        }

                        // Partial download notice
                        if (pack.hasPartialDownload) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AmberWarn.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        strings.resourceStatusPartialResume,
                                        pack.partialMb,
                                        pack.approxSizeMb
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        // Progress bar + remaining time (ETA)
                        if (pack.isDownloading) {
                            val pct = pack.downloadProgress?.let { (it * 100f).toInt().coerceIn(0, 100) }
                            if (pack.downloadProgress != null) {
                                LinearProgressIndicator(
                                    progress = { pack.downloadProgress },
                                    color = CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = buildString {
                                        append(String.format(Locale.US, "%.2f / %.2f MB", pack.downloadedMb, pack.totalMb))
                                        if (pct != null) append(" ($pct%)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPulse
                                )
                                formatEtaText(pack.etaSeconds, strings)?.let { etaLabel ->
                                    Text(
                                        text = etaLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }

                        // Inline Red Error on Pack
                        pack.error?.let { errText ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = RoseAlert.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoseAlert,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .testTag("rm_error_${pack.id}")
                                )
                            }
                        }

                        // Action Buttons Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                pack.isDownloading -> {
                                    OutlinedButton(
                                        onClick = { onPauseDownload(pack.id) },
                                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.75f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("rm_pause_${pack.id}")
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.Stop,
                                            contentDescription = null,
                                            tint = AmberWarn,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.resourcePauseButton, color = AmberWarn)
                                    }
                                }
                                !pack.isInstalled -> {
                                    Button(
                                        onClick = {
                                            preflightError = null
                                            if (!EthernetAwareHttpFactory.isInternetAvailable(context)) {
                                                preflightError = strings.resourceOfflineError
                                                return@Button
                                            }
                                            val approxBytes = (pack.approxSizeMb * 1024f * 1024f).toLong().coerceAtLeast(4096L)
                                            val availBytes = ResumableFileDownloader.getAvailableBytes(context.filesDir)
                                            if (!ResumableFileDownloader.hasEnoughStorage(availBytes, approxBytes, pack.partialBytes)) {
                                                val safetyMarginMb = 16f
                                                val needMb = ((approxBytes - pack.partialBytes).coerceAtLeast(0L) / (1024f * 1024f)) + safetyMarginMb
                                                val freeMb = availBytes / (1024f * 1024f)
                                                preflightError = String.format(
                                                    Locale.US,
                                                    strings.resourceLowStorageError,
                                                    needMb,
                                                    freeMb
                                                )
                                                return@Button
                                            }

                                            val currentTransport = EthernetAwareHttpFactory.classifyNetworkTransport(context)
                                            val freeMb = availBytes / (1024f * 1024f)
                                            val needsNetworkNotice = pack.approxSizeMb >= 1.0f ||
                                                currentTransport == NetworkTransportType.CELLULAR ||
                                                currentTransport == NetworkTransportType.ETHERNET ||
                                                EthernetAwareHttpFactory.isMeteredConnection(context)

                                            if (needsNetworkNotice) {
                                                pendingTransportWarning = when (currentTransport) {
                                                    NetworkTransportType.CELLULAR -> String.format(
                                                        Locale.US,
                                                        strings.resourceDataWarningCellular,
                                                        title,
                                                        pack.approxSizeMb,
                                                        freeMb
                                                    )
                                                    NetworkTransportType.ETHERNET -> String.format(
                                                        Locale.US,
                                                        strings.resourceDataWarningEthernet,
                                                        title,
                                                        pack.approxSizeMb,
                                                        freeMb
                                                    )
                                                    else -> String.format(
                                                        Locale.US,
                                                        strings.resourceDataWarningWifi,
                                                        title,
                                                        pack.approxSizeMb,
                                                        freeMb
                                                    )
                                                }
                                                pendingConfirmPack = pack
                                            } else {
                                                onDownloadPack(pack.id)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CyanPulse,
                                            contentColor = BgObsidian
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("rm_download_${pack.id}")
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (pack.hasPartialDownload) {
                                                strings.resourceResumeButton
                                            } else {
                                                strings.downloadPackButton
                                            }
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            pendingImportPackId = pack.id
                                            filePickerLauncher.launch(arrayOf("*/*"))
                                        },
                                        border = BorderStroke(1.dp, BorderSubtle),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("rm_import_${pack.id}")
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.FolderOpen,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.importPackButton, color = TextPrimary)
                                    }
                                }
                                else -> {
                                    OutlinedButton(
                                        onClick = { onDeletePack(pack.id) },
                                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.75f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("rm_delete_${pack.id}")
                                    ) {
                                        Icon(
                                            imageVector = JarvisIcons.DeleteOutline,
                                            contentDescription = null,
                                            tint = RoseAlert,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.resourceDeleteButton, color = RoseAlert)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    val confirmPack = pendingConfirmPack
    val warningBody = pendingTransportWarning
    if (confirmPack != null && warningBody != null) {
        AlertDialog(
            onDismissRequest = {
                pendingConfirmPack = null
                pendingTransportWarning = null
            },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = strings.resourceDataWarningTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = warningBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = confirmPack.id
                        pendingConfirmPack = null
                        pendingTransportWarning = null
                        onDownloadPack(id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("rm_confirm_download_button")
                ) {
                    Text(strings.resourceDataWarningContinue)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingConfirmPack = null
                        pendingTransportWarning = null
                    },
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(strings.cancel, color = TextPrimary)
                }
            }
        )
    }
}

private fun formatEtaText(etaSeconds: Long?, strings: JarvisStrings): String? {
    if (etaSeconds == null || etaSeconds <= 0L) return null
    return if (etaSeconds < 60L) {
        String.format(Locale.US, strings.resourceEtaSeconds, etaSeconds)
    } else {
        val mins = etaSeconds / 60L
        val secs = etaSeconds % 60L
        String.format(Locale.US, strings.resourceEtaMinutes, mins, secs)
    }
}
