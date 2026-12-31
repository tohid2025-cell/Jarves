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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay

/**
 * Settings -> Skills page (v2.52):
 * - Loaded strictly from verified `skills_catalog.json` (no 404 placeholder URLs).
 * - Shows empty-catalog notice if 0 verified skills exist.
 * - Local search logs `SKILL_SEARCH` count; displays source name & link (no effectiveness verdict).
 * - Shows prominent "Active skill: <name>" banner when any verified skill is ON.
 * - Shows "This skill file could not be found" on 404/403 and removes it from catalog.
 * - Custom HTTPS `.md` URL download rejects `http://`.
 */
@Composable
fun SkillsSettingsSection(
    language: AppLanguage,
    catalogEntries: List<SkillCatalogEntry>,
    installedSkills: List<InstalledSkillRecord>,
    downloadState: SkillDownloadState,
    unavailableCatalogIds: Set<String> = emptySet(),
    isRefreshingCatalog: Boolean = false,
    onRefreshCatalog: () -> Unit = {},
    onSearchLogged: (String, Int) -> Unit,
    onDownloadCatalogSkill: (SkillCatalogEntry) -> Unit,
    onDownloadCustomSkill: (String, String) -> Unit,
    onCancelDownload: (String?) -> Unit,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onDeleteSkill: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var customUrlDraft by rememberSaveable { mutableStateOf("") }
    var customNameDraft by rememberSaveable { mutableStateOf("") }
    var customUrlError by rememberSaveable { mutableStateOf<String?>(null) }

    // FIX 1: Auto-refresh catalog HTTP HEAD statuses every 10 seconds while Skills page is open
    LaunchedEffect(Unit) {
        while (true) {
            onRefreshCatalog()
            delay(10_000L)
        }
    }

    val searchResult = remember(catalogEntries, searchQuery) {
        SkillCatalog.search(catalogEntries, searchQuery)
    }
    LaunchedEffect(searchQuery, searchResult.matches.size) {
        if (searchQuery.isNotBlank()) {
            onSearchLogged(searchQuery, searchResult.matches.size)
        }
    }
    val installedById = remember(installedSkills) { installedSkills.associateBy { it.id } }
    val activeSkills = remember(installedSkills) { installedSkills.filter { it.enabled && it.verified } }
    val recommendedEntries = remember(catalogEntries) { catalogEntries.filter { it.recommended } }

    // Active skill banner(s) — Fix 3.4
    if (activeSkills.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = EmeraldOk.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_active_banner")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                activeSkills.forEach { rec ->
                    Text(
                        text = AppStrings.get(language, R.string.skills_active_banner_fmt, rec.name),
                        style = MaterialTheme.typography.labelLarge,
                        color = EmeraldOk
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }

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
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = AppStrings.get(language, R.string.skills_source_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarn,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onRefreshCatalog,
                enabled = !isRefreshingCatalog,
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.65f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(start = 8.dp)
                    .testTag("skills_refresh_button")
            ) {
                if (isRefreshingCatalog) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = CyanPulse,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    text = AppStrings.get(language, R.string.skills_refresh_button),
                    color = CyanPulse,
                    maxLines = 1
                )
            }
        }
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
        val errorText = if (downloadState.isNotFound) {
            AppStrings.get(language, R.string.skills_file_not_found)
        } else {
            AppStrings.get(language, R.string.skills_download_failed_fmt, downloadState.reason)
        }
        Text(
            text = errorText,
            style = MaterialTheme.typography.labelMedium,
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

    // Empty catalog notice (Fix 1.4)
    if (catalogEntries.isEmpty()) {
        Spacer(Modifier.height(12.dp))
        SettingsSectionCard(
            title = AppStrings.get(language, R.string.skills_catalog_title)
        ) {
            Text(
                text = AppStrings.get(language, R.string.skills_empty_catalog_notice),
                style = MaterialTheme.typography.bodySmall,
                color = AmberWarn,
                modifier = Modifier.testTag("skills_empty_catalog_notice")
            )
        }
    } else {
        if (searchQuery.isBlank() && recommendedEntries.isNotEmpty()) {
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
                            isUnavailable = entry.id in unavailableCatalogIds,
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
                            isUnavailable = entry.id in unavailableCatalogIds,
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
    }

    // Downloaded Custom Skills (if any are not in catalog)
    val customInstalled = installedSkills.filter { rec ->
        SkillCatalog.findById(catalogEntries, rec.id) == null
    }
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
                        border = BorderStroke(
                            1.dp,
                            if (rec.enabled) EmeraldOk.copy(alpha = 0.6f) else BorderSubtle
                        ),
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
                                Text(
                                    text = "${rec.fileName} · ${if (rec.verified) AppStrings.get(language, R.string.skills_status_ready) else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (rec.enabled) EmeraldOk else TextSecondary
                                )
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

    // Custom HTTPS Skill File URL Download (rejects http://)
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
            onValueChange = {
                customUrlDraft = it
                customUrlError = null
            },
            label = { Text(AppStrings.get(language, R.string.skills_custom_url_label)) },
            placeholder = { Text("https://.../SKILL.md") },
            isError = customUrlError != null,
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("skills_custom_url_input")
        )
        if (customUrlError != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = customUrlError.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = RoseAlert,
                modifier = Modifier.testTag("skills_custom_url_error")
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val trimmed = customUrlDraft.trim()
                    if (trimmed.startsWith("http://", ignoreCase = true) ||
                        !trimmed.startsWith("https://", ignoreCase = true)
                    ) {
                        customUrlError = AppStrings.get(language, R.string.skills_https_only_error)
                    } else {
                        customUrlError = null
                        onDownloadCustomSkill(trimmed, customNameDraft.trim())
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
    isUnavailable: Boolean,
    isDownloadingThis: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val isActive = installed?.enabled == true && installed.verified
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isActive -> EmeraldOk.copy(alpha = 0.7f)
                installed?.verified == true -> CyanPulse.copy(alpha = 0.45f)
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
                        text = "${entry.sourceName} · ${entry.category}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                }
                if (installed?.verified == true) {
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
            // Plain-text source URL + verified file size/SHA badge (no fake ratings or app verdict)
            Text(
                text = AppStrings.get(
                    language,
                    R.string.skills_verified_source_meta_fmt,
                    entry.sizeBytes / 1024.0,
                    entry.sourceUrl
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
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
                    isUnavailable && (installed == null || !installed.verified) -> {
                        Text(
                            text = AppStrings.get(language, R.string.skills_unavailable),
                            style = MaterialTheme.typography.labelMedium,
                            color = RoseAlert,
                            modifier = Modifier.testTag("skill_unavailable_${entry.id}")
                        )
                    }
                    installed == null || !installed.verified -> {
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
                                    if (isActive) R.string.skills_status_active else R.string.skills_status_ready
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
