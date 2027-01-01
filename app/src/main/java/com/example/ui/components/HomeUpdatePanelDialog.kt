package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.BuildConfig
import com.example.R
import com.example.data.network.ApkUpdateUiState
import com.example.data.network.UpdateCheckResult
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.refGlassCard

/**
 * Compact glassmorphic update dialog opened from the Home header Update button (v2.61).
 * Uses ONLY the GitHub repo config/version.json metadata; never auto-installs.
 */
@Composable
fun HomeUpdatePanelDialog(
    language: AppLanguage,
    updateCheckResult: UpdateCheckResult,
    apkUpdateState: ApkUpdateUiState,
    onCheckAgain: () -> Unit,
    onStartDownload: (String) -> Unit,
    onInstallClick: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = language == AppLanguage.BENGALI
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .refGlassCard(
                    shape = RoundedCornerShape(24.dp),
                    borderColor = JarvisGlassPalette.CardBorder,
                    elevation = 0.dp
                )
                .testTag("home_update_panel_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                        Icon(
                            imageVector = JarvisIcons.SystemUpdate,
                            contentDescription = null,
                            tint = JarvisGlassPalette.CyanGlow,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = AppStrings.get(language, R.string.home_update_panel_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_update_panel_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.live_transcript_close),
                            tint = TextSecondary
                        )
                    }
                }

                Text(
                    text = AppStrings.get(language, R.string.home_update_current_version_fmt, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )

                val available = updateCheckResult as? UpdateCheckResult.UpdateAvailable
                if (available != null) {
                    Text(
                        text = AppStrings.get(language, R.string.home_update_new_version_fmt, available.latestVersionName),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = EmeraldOk,
                        modifier = Modifier.testTag("home_update_panel_new_version")
                    )
                    val note = if (isBn) {
                        available.changelogBn.ifBlank { available.changelogEn }
                    } else {
                        available.changelogEn.ifBlank { available.changelogBn }
                    }
                    if (note.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x660B151D),
                            border = BorderStroke(1.dp, JarvisGlassPalette.CardBorderSoft),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                when (apkUpdateState) {
                    is ApkUpdateUiState.Downloading -> {
                        val pct = (apkUpdateState.progress * 100).toInt().coerceIn(0, 100)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_update_panel_progress"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (apkUpdateState.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { apkUpdateState.progress.coerceIn(0f, 1f) },
                                    color = CyanPulse,
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                Text(
                                    text = AppStrings.get(language, R.string.update_downloading_pct_fmt, pct),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanPulse
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = CyanPulse,
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                Text(
                                    text = AppStrings.get(language, R.string.home_update_downloading_voice),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanPulse
                                )
                            }
                        }
                    }

                    is ApkUpdateUiState.ReadyToInstall -> {
                        Text(
                            text = AppStrings.get(language, R.string.update_ready_banner),
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldOk
                        )
                        Button(
                            onClick = onInstallClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldOk,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("home_update_panel_install_button")
                        ) {
                            Icon(
                                imageVector = JarvisIcons.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = AppStrings.get(language, R.string.update_install_button),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    is ApkUpdateUiState.NeedsInstallPermission -> {
                        Text(
                            text = AppStrings.get(language, R.string.update_install_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarn
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenPermissionSettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberWarn,
                                    contentColor = BgObsidian
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = AppStrings.get(language, R.string.perm_grant_button),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onInstallClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("home_update_panel_install_button")
                            ) {
                                Text(
                                    text = AppStrings.get(language, R.string.update_install_button),
                                    color = CyanPulse,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    ApkUpdateUiState.NoInternet -> {
                        Text(
                            text = AppStrings.forLanguage(language).updateNoInternetError,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert
                        )
                    }

                    is ApkUpdateUiState.Failed -> {
                        Text(
                            text = String.format(
                                AppStrings.forLanguage(language).updateDownloadFailedError,
                                apkUpdateState.detail
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert
                        )
                    }

                    ApkUpdateUiState.Idle -> {
                        when (updateCheckResult) {
                            UpdateCheckResult.Checking -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = CyanPulse,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = AppStrings.get(language, R.string.home_update_checking_msg),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary
                                    )
                                }
                            }
                            is UpdateCheckResult.UpToDate -> {
                                Text(
                                    text = AppStrings.get(language, R.string.home_update_up_to_date_msg),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EmeraldOk,
                                    modifier = Modifier.testTag("home_update_panel_up_to_date")
                                )
                            }
                            is UpdateCheckResult.Error -> {
                                Text(
                                    text = updateCheckResult.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RoseAlert
                                )
                            }
                            else -> Unit
                        }
                    }
                }

                // Show Download button when UpdateAvailable and not currently downloading / ready / awaiting permission
                if (available != null &&
                    apkUpdateState !is ApkUpdateUiState.Downloading &&
                    apkUpdateState !is ApkUpdateUiState.ReadyToInstall &&
                    apkUpdateState !is ApkUpdateUiState.NeedsInstallPermission
                ) {
                    Button(
                        onClick = { onStartDownload(available.downloadUrl) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("home_update_panel_download_button")
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = AppStrings.get(language, R.string.home_update_download_short),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else if (updateCheckResult is UpdateCheckResult.Error &&
                    apkUpdateState is ApkUpdateUiState.Idle
                ) {
                    OutlinedButton(
                        onClick = onCheckAgain,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = AppStrings.forLanguage(language).checkForUpdate,
                            color = CyanPulse
                        )
                    }
                }
            }
        }
    }
}
