package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Add
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DhakaTimeAndUsageTracker
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Modular v2.63 Settings panel covering:
 * - Xiaomi battery optimization tip for reliable wake-word listening
 * - Custom wake word list editor (add/remove/reset)
 * - Active spinning indicator dot toggle ("চালু সূচক")
 * - Bangladesh time (Asia/Dhaka) & local-only 7-day usage counter + Clear button
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WakeAndIndicatorSettingsSection(
    language: AppLanguage,
    customWakeWords: List<String>,
    activeIndicatorEnabled: Boolean,
    todayUsageCount: Int,
    recentUsageDays: Map<String, Int>,
    onAddWakeWord: (String) -> Unit,
    onRemoveWakeWord: (String) -> Unit,
    onResetWakeWords: () -> Unit,
    onToggleActiveIndicator: (Boolean) -> Unit,
    onClearLocalUsage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draftWord by remember { mutableStateOf("") }
    val dhakaTime = remember { DhakaTimeAndUsageTracker.formatTimeLabel(System.currentTimeMillis()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Xiaomi Battery Optimization Guide
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = JarvisGlassPalette.CardTop,
            border = BorderStroke(1.dp, JarvisGlassPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("xiaomi_battery_guide_card")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.WarningAmber,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = AppStrings.get(language, R.string.xiaomi_battery_guide_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Text(
                    text = AppStrings.get(language, R.string.xiaomi_battery_guide_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            } else {
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            }
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    },
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("xiaomi_battery_open_settings_button")
                ) {
                    Text(
                        text = AppStrings.get(language, R.string.xiaomi_battery_open_settings),
                        color = CyanPulse
                    )
                }
            }
        }

        // 2. Custom Wake Words Editor
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = JarvisGlassPalette.CardTop,
            border = BorderStroke(1.dp, JarvisGlassPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wake_words_editor_card")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.get(language, R.string.wake_words_list_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onResetWakeWords,
                        modifier = Modifier.testTag("wake_words_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = AppStrings.get(language, R.string.wake_words_reset_desc),
                            tint = TextSecondary
                        )
                    }
                }
                Text(
                    text = AppStrings.get(language, R.string.wake_words_list_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    customWakeWords.forEach { word ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = JarvisGlassPalette.PillTop,
                            border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                            ) {
                                Text(
                                    text = word,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                IconButton(
                                    onClick = { onRemoveWakeWord(word) },
                                    modifier = Modifier.testTag("wake_word_remove_${word.hashCode()}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = AppStrings.get(language, R.string.wake_word_remove_desc),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draftWord,
                        onValueChange = { draftWord = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = AppStrings.get(language, R.string.wake_word_input_hint),
                                color = TextSecondary
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = JarvisGlassPalette.CardBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wake_word_input")
                    )
                    OutlinedButton(
                        onClick = {
                            val trimmed = draftWord.trim()
                            if (trimmed.isNotEmpty()) {
                                onAddWakeWord(trimmed)
                                draftWord = ""
                            }
                        },
                        enabled = draftWord.trim().isNotEmpty(),
                        border = BorderStroke(1.dp, CyanPulse),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("wake_word_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(AppStrings.get(language, R.string.wake_word_add_button))
                    }
                }
            }
        }

        // 3. Active Spinning Indicator Toggle ("চালু সূচক")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = AppStrings.get(language, R.string.active_indicator_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = AppStrings.get(language, R.string.active_indicator_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Switch(
                checked = activeIndicatorEnabled,
                onCheckedChange = onToggleActiveIndicator,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgObsidian,
                    checkedTrackColor = EmeraldOk
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_active_indicator")
            )
        }

        // 4. Local-Only Bangladesh Time & Daily Usage Counter
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = JarvisGlassPalette.CardTop,
            border = BorderStroke(1.dp, JarvisGlassPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("local_usage_card")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.Public,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = AppStrings.get(language, R.string.local_usage_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Text(
                    text = AppStrings.get(language, R.string.local_usage_dhaka_time_fmt, dhakaTime),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyanPulse,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = AppStrings.get(language, R.string.local_usage_today_fmt, todayUsageCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                val totalRecent = recentUsageDays.values.sum()
                Text(
                    text = AppStrings.get(language, R.string.local_usage_recent_desc_fmt, totalRecent, recentUsageDays.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = onClearLocalUsage,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseAlert),
                    border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("clear_local_usage_button")
                ) {
                    Icon(JarvisIcons.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(AppStrings.get(language, R.string.local_usage_clear_button))
                }
            }
        }
    }
}
