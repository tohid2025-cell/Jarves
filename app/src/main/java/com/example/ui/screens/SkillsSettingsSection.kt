package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.skills.InstalledSkillRecord
import com.example.skills.SkillCatalog
import com.example.skills.SkillCatalogEntry
import com.example.skills.SkillDownloadState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Settings -> Skills page (v2.51):
 * - Search with explicit availability indicator ("Found" / "Skill not found").
 * - Recommended skills showing source-provided rating, review count, author/source, and description
 *   (never an app-authored effectiveness verdict).
 * - Download over HTTPS with Cancel button and progress bar.
 * - Enable/Select toggle & delete for downloaded skill files.
 * - Enabled skill files load ONLY when needed and cannot override Fix 1 / safety rules.
 */
@Composable
fun SkillsSettingsSection(
    language: AppLanguage,
    installedSkills: List<InstalledSkillRecord>,
    downloadState: SkillDownloadState,
    onDownloadCatalogSkill: (SkillCatalogEntry) -> Unit,
    onDownloadCustomSkill: (String, String) -> Unit,
    onCancelDownload: (String?) -> Unit,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onDeleteSkill: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var customUrlDraft by rememberSaveable { mutableStateOf("") }
    var customNameDraft by rememberSaveable { mutableStateOf("") }

    val searchResult = remember(searchQuery) { SkillCatalog.search(searchQuery) }
    val installedById = remember(installedSkills) { installedSkills.associateBy { it.id } }
    val recommendedEntries = remember { SkillCatalog.recommended() }

    SettingsSectionCard(
        title = AppStrings.get(language, R.string.skills_page_title)
    ) {
        Text(
            text = AppStrings.get(language, R.string.skills_page_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = CyanPulse)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = AppStrings.get(language, R.string.str_back_button_desc),
                            tint = TextSecondary
                        )
                    }
                }
            },
            label = { Text(AppStrings.get(language, R.string.skills_search_label)) },
            placeholder = { Text(AppStrings.get(language, R.string.skills_search_hint)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_search_input")
        )
        Spacer(Modifier.height(6.dp))
        if (searchQuery.isNotBlank()) {
            val statusText = if (searchResult.found) {
                AppStrings.get(language, R.string.skills_search_found_fmt, searchResult.matches.size)
            } else {
                AppStrings.get(language, R.string.skills_search_not_found)
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (searchResult.found) EmeraldOk else RoseAlert,
                modifier = Modifier.testTag("skills_search_status")
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = AppStrings.get(language, R.string.skills_source_disclaimer),
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarn
        )
    }

    if (downloadState is SkillDownloadState.Downloading) {
        Spacer(Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceElevated,
            border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_download_progress_card")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.get(
                            language,
                            R.string.skills_downloading_fmt,
                            downloadState.skillId,
                            downloadState.progressPct
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanPulse
                    )
                    OutlinedButton(
                        onClick = { onCancelDownload(downloadState.skillId) },
                        border = BorderStroke(1.dp, RoseAlert),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("skills_cancel_download_button")
                    ) {
                        Text(
                            text = AppStrings.get(language, R.string.skills_cancel_button),
                            color = RoseAlert
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { (downloadState.progressPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else if (downloadState is SkillDownloadState.Failed) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = AppStrings.get(language, R.string.skills_download_failed_fmt, downloadState.reason),
            style = MaterialTheme.typography.labelSmall,
            color = RoseAlert,
            modifier = Modifier.testTag("skills_download_error")
        )
    } else if (downloadState is SkillDownloadState.Cancelled) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = AppStrings.get(language, R.string.skills_download_cancelled),
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarn,
            modifier = Modifier.testTag("skills_download_cancelled")
        )
    }

    // Recommended section (shown when search box is empty)
    if (searchQuery.isBlank()) {
        Spacer(Modifier.height(12.dp))
        SettingsSectionCard(
            title = AppStrings.get(language, R.string.skills_recommended_title)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                recommendedEntries.forEach { entry ->
                    SkillCatalogCard(
                        entry = entry,
                        language = language,
                        installed = installedById[entry.id],
                        isDownloadingThis = downloadState is SkillDownloadState.Downloading &&
                            downloadState.skillId == entry.id,
                        onDownload = { onDownloadCatalogSkill(entry) },
                        onCancel = { onCancelDownload(entry.id) },
                        onToggleEnabled = { enabled -> onToggleSkillEnabled(entry.id, enabled) },
                        onDelete = { onDeleteSkill(entry.id) }
                    )
                }
            }
        }
    }

    // All / Filtered Catalog Results
    Spacer(Modifier.height(12.dp))
    SettingsSectionCard(
        title = AppStrings.get(language, R.string.skills_catalog_title)
    ) {
        if (!searchResult.found) {
            Text(
                text = AppStrings.get(language, R.string.skills_search_not_found),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                searchResult.matches.forEach { entry ->
                    SkillCatalogCard(
                        entry = entry,
                        language = language,
                        installed = installedById[entry.id],
                        isDownloadingThis = downloadState is SkillDownloadState.Downloading &&
                            downloadState.skillId == entry.id,
                        onDownload = { onDownloadCatalogSkill(entry) },
                        onCancel = { onCancelDownload(entry.id) },
                        onToggleEnabled = { enabled -> onToggleSkillEnabled(entry.id, enabled) },
                        onDelete = { onDeleteSkill(entry.id) }
                    )
                }
            }
        }
    }

    // Downloaded Custom Skills (if any are not in catalog)
    val customInstalled = installedSkills.filter { rec -> SkillCatalog.findById(rec.id) == null }
    if (customInstalled.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        SettingsSectionCard(
            title = AppStrings.get(language, R.string.skills_installed_custom_title)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                customInstalled.forEach { rec ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, if (rec.enabled) EmeraldOk.copy(alpha = 0.6f) else BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rec.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(rec.fileName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Switch(
                                checked = rec.enabled,
                                onCheckedChange = { onToggleSkillEnabled(rec.id, it) },
                                modifier = Modifier.testTag("skill_toggle_${rec.id}")
                            )
                            IconButton(
                                onClick = { onDeleteSkill(rec.id) },
                                modifier = Modifier.testTag("skill_delete_${rec.id}")
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = AppStrings.get(language, R.string.skills_delete_button),
                                    tint = RoseAlert
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Optional HTTPS Skill File URL Download
    Spacer(Modifier.height(12.dp))
    SettingsSectionCard(
        title = AppStrings.get(language, R.string.skills_custom_url_title)
    ) {
        OutlinedTextField(
            value = customNameDraft,
            onValueChange = { customNameDraft = it },
            label = { Text(AppStrings.get(language, R.string.skills_custom_name_label)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_custom_name_input")
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = customUrlDraft,
            onValueChange = { customUrlDraft = it },
            label = { Text(AppStrings.get(language, R.string.skills_custom_url_label)) },
            placeholder = { Text("https://.../skill.md") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_custom_url_input")
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (customUrlDraft.isNotBlank()) {
                        onDownloadCustomSkill(customUrlDraft.trim(), customNameDraft.trim())
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPulse,
                    contentColor = BgObsidian
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("skills_custom_download_button")
            ) {
                Text(AppStrings.get(language, R.string.skills_download_button))
            }
            if (downloadState is SkillDownloadState.Downloading) {
                OutlinedButton(
                    onClick = { onCancelDownload(null) },
                    border = BorderStroke(1.dp, RoseAlert),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("skills_custom_cancel_button")
                ) {
                    Text(AppStrings.get(language, R.string.skills_cancel_button), color = RoseAlert)
                }
            }
        }
    }
}

@Composable
private fun SkillCatalogCard(
    entry: SkillCatalogEntry,
    language: AppLanguage,
    installed: InstalledSkillRecord?,
    isDownloadingThis: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val isActive = installed?.enabled == true
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isActive -> EmeraldOk.copy(alpha = 0.7f)
                installed != null -> CyanPulse.copy(alpha = 0.45f)
                else -> BorderSubtle
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("skill_card_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.localizedName(language),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "${entry.sourceAuthor} · ${entry.category}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                }
                if (installed != null) {
                    Switch(
                        checked = installed.enabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("skill_toggle_${entry.id}")
                    )
                }
            }
            Text(
                text = entry.localizedSummary(language),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            // Source metadata ONLY (rating & review count from catalog source — no app effectiveness verdict)
            if (entry.sourceRating != null && entry.sourceReviewCount != null) {
                Text(
                    text = AppStrings.get(
                        language,
                        R.string.skills_source_meta_fmt,
                        entry.sourceLabel,
                        entry.sourceRating,
                        entry.sourceReviewCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isDownloadingThis -> {
                        OutlinedButton(
                            onClick = onCancel,
                            border = BorderStroke(1.dp, RoseAlert),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("skill_cancel_${entry.id}")
                        ) {
                            Text(
                                text = AppStrings.get(language, R.string.skills_cancel_button),
                                color = RoseAlert
                            )
                        }
                    }
                    installed == null -> {
                        Button(
                            onClick = onDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("skill_download_${entry.id}")
                        ) {
                            Text(AppStrings.get(language, R.string.skills_download_button))
                        }
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isActive) EmeraldOk else CyanPulse,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = AppStrings.get(
                                    language,
                                    if (isActive) R.string.skills_status_active else R.string.skills_status_downloaded
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isActive) EmeraldOk else CyanPulse
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("skill_delete_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = AppStrings.get(language, R.string.skills_delete_button),
                                tint = RoseAlert
                            )
                        }
                    }
                }
            }
        }
    }
}
