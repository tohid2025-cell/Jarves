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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
 * Preserves the v2.49 layout while adding:
 * - Hugging Face OAuth 2.0 PKCE sign-in button + 3-state status guide panel beside it
 * - License- & storage-gated Gemma 3 1B INT4 download
 * - Phone built-in (experimental) STT & TTS checks (no Sarvam)
 * - Runtime linkage notice ("Offline runtime not included in this build")
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineSetupScreen(
    isBengali: Boolean,
    offlineWifiOnly: Boolean,
    isWifiConnected: Boolean,
    freeStorageBytes: Long,
    modelStates: Map<OfflineComponentType, OfflineModelRuntimeState>,
    hfOAuthState: HfOAuthRuntimeState,
    phoneEngineState: PhoneEngineCheckResult,
    hfClientId: String = HuggingFaceOAuthConfig.HF_OAUTH_CLIENT_ID,
    blockingBannerMessage: String? = null,
    onRefresh: () -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onHfSignInClick: () -> Unit,
    onHfCheckAgainClick: () -> Unit,
    onDownloadLlm: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteLlm: () -> Unit,
    onImportLlm: (Uri, String) -> Unit,
    onStartOffline: () -> Unit,
    onSwitchToOnline: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val llmSpec = remember { OfflineModelConfig.specFor(OfflineComponentType.LLM) }
    val llmState = modelStates[OfflineComponentType.LLM] ?: OfflineModelRuntimeState(
        type = OfflineComponentType.LLM,
        status = OfflineModelStatus.NOT_INSTALLED,
        totalBytes = llmSpec.approxSizeBytes
    )
    val isGemmaReady = llmState.status == OfflineModelStatus.INSTALLED
    val hasEnoughForLlm = remember(freeStorageBytes) {
        OfflineModelConfig.checkFreeStorage(freeStorageBytes, llmSpec.approxSizeBytes).ok
    }
    val canDownloadLlm = hfOAuthState.licenseState == HfLicenseState.ACCEPTED && hasEnoughForLlm
    val clientIdConfigured = remember(hfClientId) { HuggingFaceOAuthConfig.isConfigured(hfClientId) }

    val canStart = PhoneBuiltInSpeechChecker.canStartOfflineV250(
        isGemmaModelReady = isGemmaReady,
        sttAvailable = phoneEngineState.sttAvailable,
        ttsAvailable = phoneEngineState.ttsAvailable
    )
    val readyCount = (if (isGemmaReady) 1 else 0) +
        (if (phoneEngineState.sttAvailable) 1 else 0) +
        (if (phoneEngineState.ttsAvailable) 1 else 0)

    val blockingItemName = when {
        !isGemmaReady -> if (isBengali) llmSpec.displayNameBn else llmSpec.displayNameEn
        !phoneEngineState.sttAvailable -> "${stringResource(R.string.phone_builtin_stt_title)} (${stringResource(R.string.phone_builtin_label)})"
        !phoneEngineState.ttsAvailable -> "${stringResource(R.string.phone_builtin_tts_title)} (${stringResource(R.string.phone_builtin_label)})"
        else -> null
    }

    var pendingImportLlm by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val importing = pendingImportLlm
        pendingImportLlm = false
        if (importing && uri != null) {
            onImportLlm(uri, llmSpec.expectedSha256)
        }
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
            val statusMessage = when {
                !blockingBannerMessage.isNullOrBlank() -> blockingBannerMessage
                !canStart && blockingItemName != null ->
                    stringResource(R.string.offline_setup_blocking_fmt, blockingItemName)
                !phoneEngineState.runtimeLinked ->
                    stringResource(R.string.offline_runtime_not_included)
                else -> stringResource(R.string.offline_setup_all_ready)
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
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            canStart && phoneEngineState.runtimeLinked -> EmeraldOk
                            !phoneEngineState.runtimeLinked && canStart -> AmberWarn
                            else -> AmberWarn
                        },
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
                                if (canStart) {
                                    JarvisTerminalLog.recordUiTap(
                                        action = "OFFLINE_START_TAP",
                                        screen = "OfflineSetup",
                                        source = "StartOffline"
                                    )
                                    onStartOffline()
                                }
                            },
                            enabled = canStart,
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
                    isWifiConnected = isWifiConnected,
                    freeBytes = freeStorageBytes,
                    requiredFreeBytes = if (isGemmaReady) 0L else llmSpec.requiredFreeBytes,
                    hasEnoughStorage = isGemmaReady || hasEnoughForLlm,
                    readyCount = readyCount,
                    totalCount = 3,
                    offlineWifiOnly = offlineWifiOnly,
                    onToggleWifiOnly = onToggleWifiOnly
                )
            }

            // Hugging Face Sign-In + Status Guide Panel side-by-side
            item {
                HuggingFaceSignInAndStatusCard(
                    clientIdConfigured = clientIdConfigured,
                    oauthState = hfOAuthState,
                    onSignInClick = onHfSignInClick,
                    onCheckAgainClick = onHfCheckAgainClick,
                    onOpenModelPage = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure { err ->
                            JarvisTerminalLog.recordFailure(
                                category = TerminalCategory.UI,
                                stage = "OPEN_LINK_FAILED",
                                component = "OfflineSetupScreen",
                                message = "Could not open $url: ${err.message}"
                            )
                        }
                    }
                )
            }

            // Row 1: Phone built-in STT (experimental)
            item {
                PhoneBuiltInEngineRow(
                    testTagPrefix = "stt",
                    title = stringResource(R.string.phone_builtin_stt_title),
                    available = phoneEngineState.sttAvailable,
                    bnPackReady = phoneEngineState.sttBengaliPackReady,
                    noteText = if (isBengali) {
                        phoneEngineState.sttStatusNoteBn.ifBlank { stringResource(R.string.offline_status_not_installed_short) }
                    } else {
                        phoneEngineState.sttStatusNoteEn.ifBlank { stringResource(R.string.offline_status_not_installed_short) }
                    }
                )
            }

            // Row 2: Gemma 3 1B INT4 (Language Model)
            item {
                GemmaLlmSetupRow(
                    spec = llmSpec,
                    state = llmState,
                    isBengali = isBengali,
                    canDownload = canDownloadLlm,
                    hasEnoughStorage = hasEnoughForLlm,
                    licenseState = hfOAuthState.licenseState,
                    runtimeLinked = phoneEngineState.runtimeLinked,
                    onDownload = onDownloadLlm,
                    onCancel = onCancelDownload,
                    onImportFile = {
                        pendingImportLlm = true
                        filePicker.launch(arrayOf("*/*"))
                    },
                    onDelete = onDeleteLlm,
                    onOpenOfficialLink = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                )
            }

            // Row 3: Phone built-in TTS (experimental)
            item {
                PhoneBuiltInEngineRow(
                    testTagPrefix = "tts",
                    title = stringResource(R.string.phone_builtin_tts_title),
                    available = phoneEngineState.ttsAvailable,
                    bnPackReady = phoneEngineState.ttsBengaliPackReady,
                    noteText = if (isBengali) {
                        phoneEngineState.ttsStatusNoteBn.ifBlank { stringResource(R.string.offline_status_not_installed_short) }
                    } else {
                        phoneEngineState.ttsStatusNoteEn.ifBlank { stringResource(R.string.offline_status_not_installed_short) }
                    }
                )
            }

            item {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HuggingFaceSignInAndStatusCard(
    clientIdConfigured: Boolean,
    oauthState: HfOAuthRuntimeState,
    onSignInClick: () -> Unit,
    onCheckAgainClick: () -> Unit,
    onOpenModelPage: (String) -> Unit
) {
    val statusText = when (oauthState.licenseState) {
        HfLicenseState.NOT_SIGNED_IN -> stringResource(R.string.hf_license_not_signed_in)
        HfLicenseState.NOT_ACCEPTED -> stringResource(R.string.hf_license_not_accepted)
        HfLicenseState.ACCEPTED -> stringResource(R.string.hf_license_accepted)
    }
    val statusColor = when (oauthState.licenseState) {
        HfLicenseState.NOT_SIGNED_IN -> TextMuted
        HfLicenseState.NOT_ACCEPTED -> AmberWarn
        HfLicenseState.ACCEPTED -> EmeraldOk
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hf_oauth_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left: Sign-in button + dev setup / return failure messages
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onSignInClick,
                        enabled = clientIdConfigured && !oauthState.isExchangingToken,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian,
                            disabledContainerColor = BgObsidian,
                            disabledContentColor = TextMuted
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("hf_signin_button")
                    ) {
                        Text(
                            text = stringResource(R.string.hf_signin_button),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    if (!clientIdConfigured) {
                        Text(
                            text = stringResource(R.string.hf_dev_setup_needed),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            modifier = Modifier.testTag("hf_dev_setup_message")
                        )
                    }

                    if (oauthState.returnFailed) {
                        Text(
                            text = stringResource(R.string.hf_return_failed),
                            style = MaterialTheme.typography.labelSmall,
                            color = RoseAlert,
                            modifier = Modifier.testTag("hf_return_failed_message")
                        )
                        OutlinedButton(
                            onClick = onSignInClick,
                            enabled = clientIdConfigured,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hf_retry_signin_button")
                        ) {
                            Text(
                                text = stringResource(R.string.hf_retry_button),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                // Right: Status Guide Panel with 3 states + model name/link + Check again
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgObsidian.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("hf_status_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.hf_status_panel_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor,
                            modifier = Modifier.testTag("hf_status_panel_text")
                        )
                        Text(
                            text = HuggingFaceOAuthConfig.GEMMA_MODEL_REPO_NAME,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = HuggingFaceOAuthConfig.GEMMA_MODEL_PAGE_URL,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                textDecoration = TextDecoration.Underline,
                                fontSize = 10.sp
                            ),
                            color = CyanPulse,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenModelPage(HuggingFaceOAuthConfig.GEMMA_MODEL_PAGE_URL) }
                                .padding(vertical = 2.dp)
                                .testTag("hf_status_model_link")
                        )
                        TextButton(
                            onClick = onCheckAgainClick,
                            enabled = oauthState.isSignedIn && !oauthState.isCheckingLicense,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hf_check_again_button")
                        ) {
                            Text(
                                text = stringResource(R.string.hf_check_again_button),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineChecklistCard(
    isWifiConnected: Boolean,
    freeBytes: Long,
    requiredFreeBytes: Long,
    hasEnoughStorage: Boolean,
    readyCount: Int,
    totalCount: Int,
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
                icon = if (isWifiConnected) Icons.Filled.CheckCircle else Icons.Filled.Info,
                iconTint = if (isWifiConnected) EmeraldOk else AmberWarn,
                title = stringResource(R.string.offline_setup_check_wifi_optional),
                subtitle = if (isWifiConnected) {
                    stringResource(R.string.offline_setup_check_wifi_yes)
                } else {
                    stringResource(R.string.offline_setup_check_wifi_no)
                }
            )

            ChecklistRow(
                icon = if (hasEnoughStorage) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                iconTint = if (hasEnoughStorage) EmeraldOk else RoseAlert,
                title = stringResource(R.string.offline_setup_check_storage),
                subtitle = if (hasEnoughStorage) {
                    stringResource(
                        R.string.offline_setup_check_storage_ok_fmt,
                        OfflineModelConfig.formatBytes(freeBytes),
                        OfflineModelConfig.formatBytes(requiredFreeBytes)
                    )
                } else {
                    stringResource(
                        R.string.offline_setup_check_storage_low_fmt,
                        OfflineModelConfig.formatBytes(freeBytes),
                        OfflineModelConfig.formatBytes(requiredFreeBytes)
                    )
                }
            )

            ChecklistRow(
                icon = if (readyCount == totalCount) Icons.Filled.CheckCircle else Icons.Filled.Info,
                iconTint = if (readyCount == totalCount) EmeraldOk else AmberWarn,
                title = stringResource(
                    R.string.offline_setup_check_components_fmt,
                    readyCount,
                    totalCount
                ),
                subtitle = if (readyCount == totalCount) {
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
private fun PhoneBuiltInEngineRow(
    testTagPrefix: String,
    title: String,
    available: Boolean,
    bnPackReady: Boolean,
    noteText: String
) {
    val badgeText = if (available) {
        stringResource(R.string.offline_status_ready_short)
    } else {
        stringResource(R.string.offline_status_not_installed_short)
    }
    val badgeColor = if (available) EmeraldOk else RoseAlert

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (available) EmeraldOk.copy(alpha = 0.45f) else BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_setup_row_$testTagPrefix")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.phone_builtin_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("offline_setup_status_$testTagPrefix")
                    )
                }
            }

            Text(
                text = noteText,
                style = MaterialTheme.typography.bodySmall,
                color = if (available) TextSecondary else RoseAlert
            )

            if (!bnPackReady) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgObsidian.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.phone_builtin_bn_pack_missing),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.phone_builtin_settings_path),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GemmaLlmSetupRow(
    spec: OfflineModelSpec,
    state: OfflineModelRuntimeState,
    isBengali: Boolean,
    canDownload: Boolean,
    hasEnoughStorage: Boolean,
    licenseState: HfLicenseState,
    runtimeLinked: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onImportFile: () -> Unit,
    onDelete: () -> Unit,
    onOpenOfficialLink: (String) -> Unit
) {
    val displayName = if (isBengali) spec.displayNameBn else spec.displayNameEn
    val licenseNote = if (isBengali) spec.licenseNoteBn else spec.licenseNoteEn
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
        OfflineModelStatus.NOT_INSTALLED -> if (!canDownload) {
            stringResource(R.string.hf_download_locked_hint)
        } else {
            stringResource(R.string.offline_status_reason_missing_downloadable)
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
            .testTag("offline_setup_row_llm")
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
                            .testTag("offline_setup_status_llm")
                    )
                }
            }

            if (!runtimeLinked) {
                Text(
                    text = stringResource(R.string.offline_runtime_not_included),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("offline_runtime_notice")
                )
            }

            Text(
                text = reasonText,
                style = MaterialTheme.typography.bodySmall,
                color = when (state.status) {
                    OfflineModelStatus.INSTALLED -> EmeraldOk
                    OfflineModelStatus.FAILED -> RoseAlert
                    OfflineModelStatus.DOWNLOADING -> CyanPulse
                    OfflineModelStatus.NOT_INSTALLED -> if (canDownload) TextSecondary else AmberWarn
                }
            )

            if (state.status == OfflineModelStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    color = CyanPulse,
                    trackColor = BgObsidian,
                    modifier = Modifier.fillMaxWidth()
                )
            }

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
                        text = "${stringResource(R.string.offline_source_label)}: ${spec.officialPageName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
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
                            .testTag("offline_setup_link_llm")
                    )
                    Text(
                        text = "${stringResource(R.string.offline_license_label)}: $licenseNote",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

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
                            .testTag("offline_setup_cancel_llm")
                    ) {
                        Text(stringResource(R.string.offline_model_cancel))
                    }
                } else {
                    if (state.status != OfflineModelStatus.INSTALLED) {
                        Button(
                            onClick = onDownload,
                            enabled = canDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian,
                                disabledContainerColor = BgObsidian,
                                disabledContentColor = TextMuted
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("offline_setup_download_llm")
                        ) {
                            Text(stringResource(R.string.offline_model_download))
                        }
                    }

                    OutlinedButton(
                        onClick = onImportFile,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_import_llm")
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

                if (state.status == OfflineModelStatus.INSTALLED || state.status == OfflineModelStatus.FAILED) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_setup_delete_llm")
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
