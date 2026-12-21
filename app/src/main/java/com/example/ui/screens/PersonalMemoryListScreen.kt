package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PersonalMemoryEntity
import com.example.data.local.PersonalMemoryListType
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PersonalMemoryListScreen(
    listType: PersonalMemoryListType,
    language: AppLanguage,
    items: List<PersonalMemoryEntity>,
    onAddItem: (text: String, listType: PersonalMemoryListType, polarity: String, link: String) -> Unit,
    onUpdateItem: (item: PersonalMemoryEntity, newText: String, newPolarity: String, newLink: String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(language)
    val listTitle = when (listType) {
        PersonalMemoryListType.LIKES_DISLIKES -> AppStrings.get(language, R.string.str_list_likes_dislikes)
        PersonalMemoryListType.KNOWLEDGE -> AppStrings.get(language, R.string.str_list_knowledge)
        PersonalMemoryListType.LEARN_MODE -> AppStrings.get(language, R.string.str_list_learn_mode)
    }
    val listDesc = when (listType) {
        PersonalMemoryListType.LIKES_DISLIKES -> AppStrings.get(language, R.string.str_list_likes_dislikes_desc)
        PersonalMemoryListType.KNOWLEDGE -> AppStrings.get(language, R.string.str_list_knowledge_desc)
        PersonalMemoryListType.LEARN_MODE -> AppStrings.get(language, R.string.str_list_learn_mode_desc)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PersonalMemoryEntity?>(null) }
    var draftText by remember { mutableStateOf("") }
    var draftLink by remember { mutableStateOf("") }
    var draftPolarity by remember { mutableStateOf("like") }
    var pendingDelete by remember { mutableStateOf<PersonalMemoryEntity?>(null) }

    val filteredItems = remember(items, listType, searchQuery) {
        val byList = items.filter { it.listName == listType.storageKey }
        if (searchQuery.isBlank()) byList
        else {
            val q = searchQuery.trim()
            byList.filter {
                it.text.contains(q, ignoreCase = true) ||
                    it.optionalLink.contains(q, ignoreCase = true)
            }
        }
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
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("personal_list_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = AppStrings.get(language, R.string.str_back_button_desc),
                        tint = TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = listTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = listDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(AppStrings.get(language, R.string.str_list_search_hint)) },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = JarvisGlass.BorderLight,
                        focusedContainerColor = Color.White.copy(alpha = 0.08f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("personal_list_search_input")
                )
                Button(
                    onClick = {
                        editingItem = null
                        draftText = ""
                        draftLink = ""
                        draftPolarity = if (listType == PersonalMemoryListType.LIKES_DISLIKES) "like" else ""
                        showEditor = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("personal_list_add_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(strings.addNote)
                }
            }

            Spacer(Modifier.height(12.dp))

            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .glassPanel(shape = RoundedCornerShape(20.dp))
                            .padding(24.dp)
                    ) {
                        Text(
                            text = AppStrings.get(language, R.string.str_list_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = AppStrings.get(language, R.string.str_list_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        PersonalMemoryItemCard(
                            item = item,
                            language = language,
                            onEdit = {
                                editingItem = item
                                draftText = item.text
                                draftLink = item.optionalLink
                                draftPolarity = item.polarity
                                showEditor = true
                            },
                            onRequestDelete = { pendingDelete = item }
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        val isEditing = editingItem != null
        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    text = AppStrings.get(
                        language,
                        if (isEditing) R.string.str_list_edit_entry else R.string.str_list_add_entry
                    ),
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (listType == PersonalMemoryListType.LIKES_DISLIKES) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = draftPolarity != "dislike",
                                onClick = { draftPolarity = "like" },
                                label = { Text(AppStrings.get(language, R.string.str_list_like_only)) }
                            )
                            FilterChip(
                                selected = draftPolarity == "dislike",
                                onClick = { draftPolarity = "dislike" },
                                label = { Text(AppStrings.get(language, R.string.str_list_dislike_only)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        placeholder = { Text(strings.notePlaceholder) },
                        minLines = 3,
                        maxLines = 6,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceCard,
                            unfocusedContainerColor = SurfaceCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("personal_list_text_input")
                    )
                    OutlinedTextField(
                        value = draftLink,
                        onValueChange = { draftLink = it },
                        label = { Text(AppStrings.get(language, R.string.str_list_optional_link_label)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceCard,
                            unfocusedContainerColor = SurfaceCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("personal_list_link_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val existing = editingItem
                        val pol = if (listType == PersonalMemoryListType.LIKES_DISLIKES) {
                            draftPolarity.ifBlank { "like" }
                        } else ""
                        if (existing != null) {
                            onUpdateItem(existing, draftText, pol, draftLink)
                        } else {
                            onAddItem(draftText, listType, pol, draftLink)
                        }
                        showEditor = false
                    },
                    enabled = draftText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("personal_list_save_button")
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    AppStrings.get(language, R.string.str_list_delete_confirm_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    AppStrings.get(language, R.string.str_list_delete_confirm_desc),
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseAlert,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("personal_list_confirm_delete_button")
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PersonalMemoryItemCard(
    item: PersonalMemoryEntity,
    language: AppLanguage,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val dateText = remember(item.dateAdded) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(item.dateAdded))
    }
    val sourceLabel = if (item.source == "spoken") {
        AppStrings.get(language, R.string.str_list_source_spoken)
    } else {
        AppStrings.get(language, R.string.str_list_source_typed)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(18.dp))
            .testTag("personal_item_card_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                if (item.optionalLink.isNotBlank()) {
                    Text(
                        text = item.optionalLink,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse,
                        maxLines = 1
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.polarity == "like" || item.polarity == "dislike") {
                        val isLike = item.polarity == "like"
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = (if (isLike) EmeraldOk else RoseAlert).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = AppStrings.get(
                                    language,
                                    if (isLike) R.string.str_list_like_only else R.string.str_list_dislike_only
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLike) EmeraldOk else RoseAlert,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CyanPulse.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$sourceLabel • ${item.language.uppercase(Locale.US)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = CyanPulse)
            }
            IconButton(onClick = onRequestDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = RoseAlert)
            }
        }
    }
}
