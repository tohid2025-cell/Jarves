package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.diagnostics.ActiveFeatureTracker
import com.example.diagnostics.AppExitHistoryItem
import com.example.diagnostics.DiagnosticEvent
import com.example.diagnostics.DiagnosticEventType
import com.example.diagnostics.DiagnosticsCodec
import com.example.diagnostics.DiagnosticsStore
import com.example.i18n.AppStrings
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiagnosticsScreen(
    uiState: JarvisUiState,
    onRunConnectionDiagnostics: () -> Unit,
    onShowMessage: (String) -> Unit,
    onLogsChanged: (Int) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val lang = uiState.language
    val store = remember(context) { DiagnosticsStore(context.applicationContext) }

    var isLoading by remember { mutableStateOf(true) }
    var events by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }
    var exitHistory by remember { mutableStateOf<List<AppExitHistoryItem>>(emptyList()) }
    var showClearConfirm by remember { mutableStateOf(false) }

    suspend fun reload() {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            val evs = store.loadEvents()
            val exits = store.readCombinedExitHistory(evs)
            evs to exits
        }
        events = loaded.first
        exitHistory = loaded.second
        onLogsChanged(loaded.first.size)
        isLoading = false
    }

    LaunchedEffect(Unit) {
        ActiveFeatureTracker.set("Diagnostics")
        reload()
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = SurfaceElevated,
            title = {
                Text(
                    AppStrings.get(lang, R.string.str_diagnostics_clear_confirm_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    AppStrings.get(lang, R.string.str_diagnostics_clear_confirm_desc),
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            withContext(Dispatchers.IO) { store.clearEvents() }
                            reload()
                            onShowMessage(AppStrings.get(lang, R.string.str_diagnostics_cleared_toast))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAlert, contentColor = BgObsidian),
                    modifier = Modifier.testTag("diagnostics_confirm_clear_button")
                ) {
                    Text(AppStrings.get(lang, R.string.str_diagnostics_clear_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(AppStrings.forLanguage(lang).cancel, color = TextSecondary)
                }
            }
        )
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
                .widthIn(max = 700.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("diagnostics_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = AppStrings.get(lang, R.string.str_back_button_desc),
                        tint = CyanPulse
                    )
                }
                Text(
                    text = AppStrings.get(lang, R.string.str_diagnostics_page_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            // Primary actions: Copy & Clear Logs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val report = DiagnosticsCodec.formatShareableReport(
                            appVersionName = BuildConfig.VERSION_NAME,
                            appVersionCode = BuildConfig.VERSION_CODE,
                            deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
                            androidRelease = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                            events = events,
                            exitHistory = exitHistory
                        )
                        clipboard.setText(AnnotatedString(report))
                        onShowMessage(AppStrings.get(lang, R.string.str_diagnostics_copied_toast))
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("diagnostics_copy_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(AppStrings.get(lang, R.string.str_diagnostics_copy_button))
                }

                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = events.isNotEmpty(),
                    border = BorderStroke(
                        1.dp,
                        if (events.isNotEmpty()) RoseAlert.copy(alpha = 0.7f) else BorderSubtle
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("diagnostics_clear_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.DeleteOutline,
                        contentDescription = null,
                        tint = if (events.isNotEmpty()) RoseAlert else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        AppStrings.get(lang, R.string.str_diagnostics_clear_button),
                        color = if (events.isNotEmpty()) RoseAlert else TextSecondary
                    )
                }
            }

            if (isLoading) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = CyanPulse,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            AppStrings.get(lang, R.string.str_diagnostics_loading),
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                // Last Crash / ANR Card (never treat INFO logs as crashes/ANRs)
                val latest = events.firstOrNull { it.type != DiagnosticEventType.INFO }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    border = BorderStroke(
                        1.dp,
                        when (latest?.type) {
                            DiagnosticEventType.CRASH -> RoseAlert.copy(alpha = 0.65f)
                            DiagnosticEventType.ANR -> AmberWarn.copy(alpha = 0.65f)
                            DiagnosticEventType.INFO -> CyanPulse.copy(alpha = 0.55f)
                            null -> EmeraldOk.copy(alpha = 0.45f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get(lang, R.string.str_diagnostics_last_event_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        if (latest == null) {
                            Text(
                                text = AppStrings.get(lang, R.string.str_diagnostics_no_crash_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = EmeraldOk
                            )
                            Text(
                                text = AppStrings.get(lang, R.string.str_diagnostics_no_crash_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            val badgeColor = when (latest.type) {
                                DiagnosticEventType.ANR -> AmberWarn
                                DiagnosticEventType.INFO -> CyanPulse
                                DiagnosticEventType.CRASH -> RoseAlert
                            }
                            val badgeLabel = AppStrings.get(
                                lang,
                                when (latest.type) {
                                    DiagnosticEventType.ANR -> R.string.str_diagnostics_type_anr
                                    DiagnosticEventType.INFO -> R.string.str_diagnostics_type_info
                                    DiagnosticEventType.CRASH -> R.string.str_diagnostics_type_crash
                                }
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = badgeColor.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = AppStrings.get(
                                        lang,
                                        R.string.str_diagnostics_time_label,
                                        DiagnosticsCodec.formatTimestamp(maxOf(latest.lastOccurrenceMillis, latest.timestampMillis))
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                            }
                            if (latest.repeatCount > 1) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = AmberWarn.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.55f)),
                                    modifier = Modifier.testTag("diagnostics_repeat_count_badge")
                                ) {
                                    Text(
                                        text = AppStrings.get(
                                            lang,
                                            R.string.str_diagnostics_repeat_count_label,
                                            latest.repeatCount,
                                            DiagnosticsCodec.formatTimestamp(latest.lastOccurrenceMillis)
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmberWarn,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = AppStrings.get(
                                    lang,
                                    R.string.str_diagnostics_thread_label,
                                    latest.threadName
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPulse
                            )
                            Text(
                                text = AppStrings.get(
                                    lang,
                                    R.string.str_diagnostics_feature_label,
                                    latest.activeFeature
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                            if (latest.summary.isNotBlank()) {
                                Text(
                                    text = latest.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = badgeColor
                                )
                            }
                            Text(
                                text = AppStrings.get(lang, R.string.str_diagnostics_stack_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgObsidian,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = latest.stackTrace,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = TextPrimary,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                }

                // App Exit History Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get(lang, R.string.str_diagnostics_exit_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        if (exitHistory.isEmpty()) {
                            Text(
                                text = AppStrings.get(lang, R.string.str_diagnostics_exit_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            exitHistory.forEach { item ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (item.isError) RoseAlert.copy(alpha = 0.4f) else BorderSubtle
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.displayType(lang),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (item.isError) RoseAlert else EmeraldOk
                                            )
                                            Text(
                                                text = if (item.source == "App") {
                                                    AppStrings.get(lang, R.string.str_diagnostics_source_app)
                                                } else {
                                                    AppStrings.get(lang, R.string.str_diagnostics_source_os)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CyanPulse
                                            )
                                        }
                                        Text(
                                            text = if (item.repeatCount > 1) {
                                                AppStrings.get(
                                                    lang,
                                                    R.string.str_diagnostics_exit_time_repeated,
                                                    DiagnosticsCodec.formatTimestamp(item.timestampMillis),
                                                    item.repeatCount
                                                )
                                            } else {
                                                DiagnosticsCodec.formatTimestamp(item.timestampMillis)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                        if (item.reasonSummary.isNotBlank()) {
                                            Text(
                                                text = item.reasonSummary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Connection & Voice Check trigger
            OutlinedButton(
                onClick = onRunConnectionDiagnostics,
                enabled = !uiState.isRunningDiagnostics,
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_run_connection_button")
            ) {
                Text(
                    text = if (uiState.isRunningDiagnostics) {
                        AppStrings.forLanguage(lang).runningDiagnostics
                    } else {
                        AppStrings.forLanguage(lang).runDiagnosticsButton
                    },
                    color = CyanPulse
                )
            }
            if (uiState.diagnosticLogs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        uiState.diagnosticLogs.takeLast(8).reversed().forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (line.contains("error", true) || line.contains("fail", true)) {
                                    RoseAlert
                                } else {
                                    TextSecondary
                                }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
