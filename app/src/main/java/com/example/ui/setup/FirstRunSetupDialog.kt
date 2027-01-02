package com.example.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.diagnostics.BatteryOptimizationHelper
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.setup.FirstRunSetupPolicy.SetupAiChoice
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * First-Run Setup popup shown on fresh installs or whenever no Gemini API key is saved.
 * - Top section: Main prerequisites (AI selection + API key) — required to enable voice.
 * - AI picker: Google Gemini (active now), Claude & OpenAI (Coming soon, disabled).
 * - Key input with Android Keystore security note and "Verify" button.
 * - Lower section: Sub prerequisites (Mic, Notification, Battery optimization) with clear warning.
 * - "Later" button dismisses popup while keeping voice blocked and showing persistent banner.
 */
@Composable
fun FirstRunSetupDialog(
    language: AppLanguage,
    selectedAi: SetupAiChoice?,
    hasSavedApiKey: Boolean,
    isBatteryUnrestricted: Boolean,
    isVerifying: Boolean,
    errorMessage: String?,
    onDialogShown: () -> Unit,
    onSelectAi: (SetupAiChoice) -> Unit,
    onVerifyAndSaveKey: (String) -> Unit,
    onDeferLater: () -> Unit,
    onRefreshPermissions: () -> Unit
) {
    val context = LocalContext.current
    var keyDraft by rememberSaveable { mutableStateOf("") }
    var showKeyPlain by remember { mutableStateOf(false) }

    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notifGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        onRefreshPermissions()
    }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
        onRefreshPermissions()
    }

    LaunchedEffect(Unit) {
        onDialogShown()
        onRefreshPermissions()
    }

    Dialog(
        onDismissRequest = { /* Mandatory choice: verify key or tap Later */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0C1622),
            border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .testTag("first_run_setup_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = AppStrings.get(language, R.string.setup_popup_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // 1. MAIN PREREQUISITES (Top — blocks voice until satisfied)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = JarvisGlassPalette.CardTop,
                    border = BorderStroke(1.dp, JarvisGlassPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get(language, R.string.setup_main_prereq_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = CyanPulse,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = AppStrings.get(language, R.string.setup_main_prereq_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        PrerequisiteStatusRow(
                            label = AppStrings.get(language, R.string.setup_prereq_ai),
                            granted = selectedAi == SetupAiChoice.GEMINI,
                            language = language
                        )
                        PrerequisiteStatusRow(
                            label = AppStrings.get(language, R.string.setup_prereq_api_key),
                            granted = hasSavedApiKey,
                            language = language
                        )
                    }
                }

                // 2. AI Service Selection
                Text(
                    text = AppStrings.get(language, R.string.setup_ai_question),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )

                AiChoiceRow(
                    title = AppStrings.get(language, R.string.setup_ai_gemini),
                    badge = AppStrings.get(language, R.string.setup_ai_active_badge),
                    selected = selectedAi == SetupAiChoice.GEMINI,
                    enabled = true,
                    onClick = { onSelectAi(SetupAiChoice.GEMINI) },
                    testTag = "setup_ai_gemini"
                )
                AiChoiceRow(
                    title = AppStrings.get(language, R.string.setup_ai_claude),
                    badge = AppStrings.get(language, R.string.setup_ai_coming_soon),
                    selected = false,
                    enabled = false,
                    onClick = {},
                    testTag = "setup_ai_claude"
                )
                AiChoiceRow(
                    title = AppStrings.get(language, R.string.setup_ai_openai),
                    badge = AppStrings.get(language, R.string.setup_ai_coming_soon),
                    selected = false,
                    enabled = false,
                    onClick = {},
                    testTag = "setup_ai_openai"
                )

                // 3. Gemini API Key Input + Verify (shown once Gemini selected)
                if (selectedAi == SetupAiChoice.GEMINI) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            singleLine = true,
                            visualTransformation = if (showKeyPlain) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            placeholder = {
                                Text(
                                    text = AppStrings.get(language, R.string.setup_api_key_hint),
                                    color = TextSecondary
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showKeyPlain = !showKeyPlain },
                                    modifier = Modifier.testTag("setup_toggle_key_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (showKeyPlain) {
                                            JarvisIcons.VisibilityOff
                                        } else {
                                            JarvisIcons.Visibility
                                        },
                                        contentDescription = null,
                                        tint = TextSecondary
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanPulse,
                                unfocusedBorderColor = JarvisGlassPalette.CardBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setup_api_key_input")
                        )

                        // Key security note (Android Keystore)
                        Text(
                            text = AppStrings.get(language, R.string.setup_key_security_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldOk.copy(alpha = 0.90f)
                        )

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = RoseAlert,
                                modifier = Modifier.testTag("setup_error_text")
                            )
                        }

                        Button(
                            onClick = { onVerifyAndSaveKey(keyDraft) },
                            enabled = !isVerifying,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("setup_verify_key_button")
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    color = BgObsidian,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(AppStrings.get(language, R.string.setup_verifying_label))
                            } else {
                                Text(
                                    text = AppStrings.get(language, R.string.setup_verify_button),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = JarvisGlassPalette.CardBorder)

                // 4. SUB PREREQUISITES (Below — optional with clear warning)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = JarvisGlassPalette.CardTop,
                    border = BorderStroke(1.dp, JarvisGlassPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get(language, R.string.setup_sub_prereq_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberWarn,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = AppStrings.get(language, R.string.setup_sub_prereq_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        PrerequisiteStatusRow(
                            label = AppStrings.get(language, R.string.setup_prereq_mic),
                            granted = micGranted,
                            language = language,
                            actionLabel = if (!micGranted) AppStrings.get(language, R.string.setup_grant_action) else null,
                            onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        )
                        PrerequisiteStatusRow(
                            label = AppStrings.get(language, R.string.setup_prereq_notification),
                            granted = notifGranted,
                            language = language,
                            actionLabel = if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                AppStrings.get(language, R.string.setup_grant_action)
                            } else null,
                            onAction = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                        PrerequisiteStatusRow(
                            label = AppStrings.get(language, R.string.setup_prereq_battery),
                            granted = isBatteryUnrestricted,
                            language = language,
                            actionLabel = if (!isBatteryUnrestricted) {
                                AppStrings.get(language, R.string.setup_open_battery_action)
                            } else null,
                            onAction = {
                                BatteryOptimizationHelper.openBatterySaverSettings(context)
                                onRefreshPermissions()
                            }
                        )
                    }
                }

                // 5. "Later" action
                TextButton(
                    onClick = onDeferLater,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("setup_later_button")
                ) {
                    Text(
                        text = AppStrings.get(language, R.string.setup_later_button),
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChoiceRow(
    title: String,
    badge: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val borderColor = when {
        selected -> CyanPulse
        enabled -> JarvisGlassPalette.CardBorder
        else -> JarvisGlassPalette.CardBorder.copy(alpha = 0.4f)
    }
    val bgColor = when {
        selected -> CyanPulse.copy(alpha = 0.14f)
        enabled -> JarvisGlassPalette.CardTop
        else -> Color(0xFF0A121C)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.6f),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        color = if (enabled) EmeraldOk.copy(alpha = 0.16f) else Color(0x22FFFFFF),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) EmeraldOk else TextSecondary.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun PrerequisiteStatusRow(
    label: String,
    granted: Boolean,
    language: AppLanguage,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val statusText = AppStrings.get(
        language,
        if (granted) R.string.setup_status_granted else R.string.setup_status_missing
    )
    val statusColor = if (granted) EmeraldOk else RoseAlert
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
                fontWeight = FontWeight.Medium
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                OutlinedButton(
                    onClick = onAction,
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                }
            }
        }
    }
}
