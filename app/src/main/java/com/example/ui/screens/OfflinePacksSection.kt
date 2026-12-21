package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.resources.OfflineTextPack
import com.example.data.resources.OfflineTextPackManager
import com.example.data.resources.WikiPackBuildState
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflinePacksSectionCard(
    language: AppLanguage,
    packs: List<OfflineTextPack>,
    wikiBuildState: WikiPackBuildState,
    onImportPackUri: (Uri, String) -> Unit,
    onDownloadPackUrl: (String) -> Unit,
    onDeletePack: (String) -> Unit,
    onBuildWikiPack: (packName: String, pages: List<String>, wikiLang: String) -> Unit,
    onCancelWikiBuild: () -> Unit,
    onAddApprovedNews: (title: String, date: String, source: String, link: String, summary: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(language)
    var urlInput by remember { mutableStateOf("") }
    var showWikiDialog by remember { mutableStateOf(false) }
    var showNewsDialog by remember { mutableStateOf(false) }
    var pendingDeletePack by remember { mutableStateOf<OfflineTextPack?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "imported-pack.json"
            onImportPackUri(uri, name)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = AppStrings.get(language, R.string.str_offline_packs_section),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Text(
            text = AppStrings.get(language, R.string.str_offline_packs_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { showWikiDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian),
                modifier = Modifier.testTag("build_wiki_pack_button")
            ) {
                Text(AppStrings.get(language, R.string.str_pack_build_wiki_button))
            }
            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.testTag("import_pack_file_button")
            ) {
                Text(AppStrings.get(language, R.string.str_pack_import_phone_button), color = TextPrimary)
            }
            OutlinedButton(
                onClick = { showNewsDialog = true },
                modifier = Modifier.testTag("add_approved_news_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanPulse)
                Spacer(Modifier.width(4.dp))
                Text(AppStrings.get(language, R.string.str_pack_add_news_button), color = TextPrimary)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text(AppStrings.get(language, R.string.str_pack_import_url_label)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanPulse,
                    unfocusedBorderColor = JarvisGlass.BorderLight,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (urlInput.isNotBlank()) {
                        onDownloadPackUrl(urlInput)
                        urlInput = ""
                    }
                },
                enabled = urlInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian)
            ) {
                Text(AppStrings.get(language, R.string.str_pack_import_url_button))
            }
        }

        when (wikiBuildState) {
            is WikiPackBuildState.Running -> {
                val pct = if (wikiBuildState.total > 0) wikiBuildState.current.toFloat() / wikiBuildState.total else 0f
                LinearProgressIndicator(
                    progress = { pct },
                    color = CyanPulse,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.get(
                            language,
                            R.string.str_wiki_progress_format,
                            wikiBuildState.current,
                            wikiBuildState.total,
                            wikiBuildState.pageTitle
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCancelWikiBuild) {
                        Text(strings.cancel, color = RoseAlert)
                    }
                }
            }
            is WikiPackBuildState.Done -> {
                Text(
                    text = AppStrings.get(
                        language,
                        R.string.str_wiki_build_done,
                        wikiBuildState.fileName,
                        wikiBuildState.pageCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldOk
                )
            }
            is WikiPackBuildState.Cancelled -> {
                Text(
                    text = AppStrings.get(language, R.string.str_wiki_build_cancelled),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            is WikiPackBuildState.Failed -> {
                Text(
                    text = AppStrings.get(language, R.string.str_pack_import_failed, wikiBuildState.reason),
                    style = MaterialTheme.typography.labelSmall,
                    color = RoseAlert
                )
            }
            WikiPackBuildState.Idle -> Unit
        }

        if (packs.isEmpty()) {
            Text(
                text = AppStrings.get(language, R.string.str_pack_empty_label),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        } else {
            packs.forEach { pack ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard.copy(alpha = 0.55f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pack.fileName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Text(
                                text = AppStrings.get(
                                    language,
                                    R.string.str_pack_meta_format,
                                    pack.items.size,
                                    pack.packDate,
                                    pack.license
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { pendingDeletePack = pack },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = strings.delete, tint = RoseAlert)
                        }
                    }
                }
            }
        }
    }

    if (showWikiDialog) {
        var wikiLang by remember { mutableStateOf(if (language == AppLanguage.BENGALI) "bn" else "en") }
        var packName by remember { mutableStateOf("rajbari-bd-pack") }
        var customPage by remember { mutableStateOf("") }
        val suggested = if (wikiLang == "bn") {
            OfflineTextPackManager.SUGGESTED_WIKI_PAGES_BN
        } else {
            OfflineTextPackManager.SUGGESTED_WIKI_PAGES_EN
        }
        val selectedPages = remember(wikiLang) {
            mutableStateListOf<String>().apply { addAll(suggested.take(2)) }
        }

        AlertDialog(
            onDismissRequest = { showWikiDialog = false },
            containerColor = SurfaceNavy,
            title = { Text(AppStrings.get(language, R.string.str_wiki_dialog_title), color = TextPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(AppStrings.get(language, R.string.str_wiki_dialog_desc), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = wikiLang == "bn", onClick = { wikiLang = "bn" }, label = { Text("বাংলা (bn)") })
                        FilterChip(selected = wikiLang == "en", onClick = { wikiLang = "en" }, label = { Text("English (en)") })
                    }
                    OutlinedTextField(
                        value = packName,
                        onValueChange = { packName = it },
                        label = { Text(AppStrings.get(language, R.string.str_wiki_pack_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (suggested + selectedPages).distinct().forEach { title ->
                            val isSelected = selectedPages.contains(title)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) selectedPages.remove(title) else selectedPages.add(title)
                                },
                                label = { Text(title) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customPage,
                            onValueChange = { customPage = it },
                            label = { Text(AppStrings.get(language, R.string.str_wiki_custom_page_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val clean = customPage.trim()
                            if (clean.isNotEmpty() && !selectedPages.contains(clean)) {
                                selectedPages.add(clean)
                            }
                            customPage = ""
                        }) {
                            Text(AppStrings.get(language, R.string.str_wiki_add_page_button), color = CyanPulse)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBuildWikiPack(packName, selectedPages.toList(), wikiLang)
                        showWikiDialog = false
                    },
                    enabled = selectedPages.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian)
                ) {
                    Text(AppStrings.get(language, R.string.str_wiki_start_build_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWikiDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showNewsDialog) {
        var title by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(OfflineTextPackManager.todayIso()) }
        var sourceName by remember { mutableStateOf("") }
        var link by remember { mutableStateOf("") }
        var summary by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showNewsDialog = false },
            containerColor = SurfaceNavy,
            title = { Text(AppStrings.get(language, R.string.str_news_dialog_title), color = TextPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(AppStrings.get(language, R.string.str_news_dialog_desc), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(AppStrings.get(language, R.string.str_news_title_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text(AppStrings.get(language, R.string.str_news_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = sourceName, onValueChange = { sourceName = it }, label = { Text(AppStrings.get(language, R.string.str_news_source_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = link, onValueChange = { link = it }, label = { Text(AppStrings.get(language, R.string.str_news_link_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text(AppStrings.get(language, R.string.str_news_summary_label)) }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddApprovedNews(title, date, sourceName, link, summary)
                        showNewsDialog = false
                    },
                    enabled = title.isNotBlank() && summary.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian)
                ) {
                    Text(AppStrings.get(language, R.string.str_news_approve_save_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewsDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    pendingDeletePack?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeletePack = null },
            containerColor = SurfaceNavy,
            title = { Text(AppStrings.get(language, R.string.str_list_delete_confirm_title), color = TextPrimary) },
            text = { Text(target.fileName, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePack(target.fileName)
                        pendingDeletePack = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAlert, contentColor = BgObsidian)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePack = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}
