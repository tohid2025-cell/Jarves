package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Lock
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.i18n.AppStrings
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class RationaleKind {
    CALLS,
    CONTACTS,
    CALENDAR,
    ACCESSIBILITY
}

@Composable
fun PhoneControlScreen(
    uiState: JarvisUiState,
    onToggleCalls: (Boolean) -> Unit,
    onToggleContacts: (Boolean) -> Unit,
    onToggleAlarms: (Boolean) -> Unit,
    onToggleCalendar: (Boolean) -> Unit,
    onToggleNavigation: (Boolean) -> Unit,
    onToggleLockScreen: (Boolean) -> Unit,
    onToggleOpenApps: (Boolean) -> Unit,
    onRefreshAccessibilityStatus: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = AppStrings.forLanguage(uiState.language)
    val pc = uiState.phoneControl

    var activeRationale by remember { mutableStateOf<RationaleKind?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshAccessibilityStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val callsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.CALL_PHONE] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        onToggleCalls(granted)
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleContacts(granted)
    }

    val calendarPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.READ_CALENDAR] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        onToggleCalendar(granted)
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("phone_control_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.cancel,
                        tint = TextPrimary
                    )
                }
                Text(
                    text = strings.phoneControlTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }

            // Voiceprint Security Banner
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.Shield,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.phoneControlSecurityBanner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            // Accessibility Status Banner for Screen Lock
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (uiState.isAccessibilityLockEnabled) EmeraldOk.copy(alpha = 0.5f) else AmberWarn.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (uiState.isAccessibilityLockEnabled) EmeraldOk else AmberWarn,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.phoneToggleLockTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = (if (uiState.isAccessibilityLockEnabled) EmeraldOk else AmberWarn).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (uiState.isAccessibilityLockEnabled) {
                                    strings.phoneAccessibilityActiveBadge
                                } else {
                                    strings.phoneAccessibilityInactiveBadge
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isAccessibilityLockEnabled) EmeraldOk else AmberWarn,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!uiState.isAccessibilityLockEnabled) {
                        OutlinedButton(
                            onClick = { activeRationale = RationaleKind.ACCESSIBILITY },
                            border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.75f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("phone_accessibility_setup_button")
                        ) {
                            Text(strings.phoneAccessibilitySetupButton, color = AmberWarn)
                        }
                    }
                }
            }

            // 7 Independent Feature Switches
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PhoneControlToggleRow(
                        title = strings.phoneToggleCallsTitle,
                        description = strings.phoneToggleCallsDesc,
                        checked = pc.callsEnabled,
                        testTag = "phone_toggle_calls",
                        onCheckedChange = { enable ->
                            if (!enable) {
                                onToggleCalls(false)
                            } else {
                                val callOk = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CALL_PHONE
                                ) == PackageManager.PERMISSION_GRANTED
                                val stateOk = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_PHONE_STATE
                                ) == PackageManager.PERMISSION_GRANTED
                                if (callOk && stateOk) {
                                    onToggleCalls(true)
                                } else {
                                    activeRationale = RationaleKind.CALLS
                                }
                            }
                        }
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleContactsTitle,
                        description = strings.phoneToggleContactsDesc,
                        checked = pc.contactsEnabled,
                        testTag = "phone_toggle_contacts",
                        onCheckedChange = { enable ->
                            if (!enable) {
                                onToggleContacts(false)
                            } else {
                                val ok = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (ok) {
                                    onToggleContacts(true)
                                } else {
                                    activeRationale = RationaleKind.CONTACTS
                                }
                            }
                        }
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleAlarmsTitle,
                        description = strings.phoneToggleAlarmsDesc,
                        checked = pc.alarmsEnabled,
                        testTag = "phone_toggle_alarms",
                        onCheckedChange = onToggleAlarms
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleCalendarTitle,
                        description = strings.phoneToggleCalendarDesc,
                        checked = pc.calendarEnabled,
                        testTag = "phone_toggle_calendar",
                        onCheckedChange = { enable ->
                            if (!enable) {
                                onToggleCalendar(false)
                            } else {
                                val readOk = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CALENDAR
                                ) == PackageManager.PERMISSION_GRANTED
                                val writeOk = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.WRITE_CALENDAR
                                ) == PackageManager.PERMISSION_GRANTED
                                if (readOk && writeOk) {
                                    onToggleCalendar(true)
                                } else {
                                    activeRationale = RationaleKind.CALENDAR
                                }
                            }
                        }
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleNavigationTitle,
                        description = strings.phoneToggleNavigationDesc,
                        checked = pc.navigationEnabled,
                        testTag = "phone_toggle_navigation",
                        onCheckedChange = onToggleNavigation
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleLockTitle,
                        description = strings.phoneToggleLockDesc,
                        checked = pc.lockScreenEnabled,
                        testTag = "phone_toggle_lock",
                        onCheckedChange = { enable ->
                            onToggleLockScreen(enable)
                            if (enable && !uiState.isAccessibilityLockEnabled) {
                                activeRationale = RationaleKind.ACCESSIBILITY
                            }
                        }
                    )

                    PhoneControlToggleRow(
                        title = strings.phoneToggleOpenAppsTitle,
                        description = strings.phoneToggleOpenAppsDesc,
                        checked = pc.openAppsEnabled,
                        testTag = "phone_toggle_open_apps",
                        onCheckedChange = onToggleOpenApps
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    activeRationale?.let { kind ->
        val rationaleMsg = when (kind) {
            RationaleKind.CALLS -> strings.permRationaleCalls
            RationaleKind.CONTACTS -> strings.permRationaleContacts
            RationaleKind.CALENDAR -> strings.permRationaleCalendar
            RationaleKind.ACCESSIBILITY -> strings.permRationaleAccessibility
        }
        AlertDialog(
            onDismissRequest = { activeRationale = null },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = strings.permRationaleTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = rationaleMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        activeRationale = null
                        when (kind) {
                            RationaleKind.CALLS -> {
                                val perms = buildList {
                                    add(Manifest.permission.CALL_PHONE)
                                    add(Manifest.permission.READ_PHONE_STATE)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        add(Manifest.permission.ANSWER_PHONE_CALLS)
                                    }
                                }.toTypedArray()
                                callsPermLauncher.launch(perms)
                            }
                            RationaleKind.CONTACTS -> {
                                contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                            RationaleKind.CALENDAR -> {
                                calendarPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_CALENDAR,
                                        Manifest.permission.WRITE_CALENDAR
                                    )
                                )
                            }
                            RationaleKind.ACCESSIBILITY -> {
                                onOpenAccessibilitySettings()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("phone_rationale_continue_button")
                ) {
                    Text(strings.permRationaleContinue)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { activeRationale = null },
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(strings.cancel, color = TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun PhoneControlToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgObsidian,
                checkedTrackColor = CyanPulse
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}
