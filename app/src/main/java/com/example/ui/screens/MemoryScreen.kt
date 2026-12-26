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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryNoteEntity
import com.example.i18n.AppStrings
import com.example.model.AiProvider
import com.example.ui.JarvisUiState
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import com.example.R
import com.example.data.local.PersonalMemoryListType
import com.example.data.local.RecurringRequestItem
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.glassPanel
import androidx.compose.ui.graphics.Color

@Composable
fun MemoryScreen(
    uiState: JarvisUiState,
    onAddNote: (String) -> Unit,
    onUpdateNote: (MemoryNoteEntity, String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onClearChatHistory: () -> Unit,
    onOpenPersonalList: (PersonalMemoryListType) -> Unit = {},
    onDeleteRecurringRequest: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(uiState.language)
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Notes, 1 = Chat History
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var editingNote by remember { mutableStateOf<MemoryNoteEntity?>(null) }
    var noteToDelete by remember { mutableStateOf<MemoryNoteEntity?>(null) }
    var recurringToDelete by remember { mutableStateOf<RecurringRequestItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }

    val visibleNotes = remember(uiState.memoryNotes, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.memoryNotes.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val visiblePersonalItems = remember(uiState.personalMemoryItems, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.personalMemoryItems.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val visibleRecurring = remember(uiState.recurringRequests, uiState.activePersona, uiState.sharedMemoryEnabled) {
        uiState.recurringRequests.filter {
            com.example.model.MemoryScopeFilter.isVisible(
                it.ownerPersona,
                uiState.activePersona,
                uiState.sharedMemoryEnabled
            )
        }
    }
    val filteredNotes = remember(visibleNotes, searchQuery) {
        if (searchQuery.isBlank()) {
            visibleNotes
        } else {
            visibleNotes.filter {
                it.content.contains(searchQuery.trim(), ignoreCase = true)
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
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.memoryPageTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = EmeraldOk.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("memory_json_count_badge")
                ) {
                    Text(
                        text = AppStrings.get(
                            uiState.language,
                            R.string.str_memory_file_count_badge,
                            uiState.memoryJsonCount
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldOk,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            if (!uiState.sharedMemoryEnabled) {
                Spacer(Modifier.height(6.dp))
                val scopeLabelRes = if (uiState.activePersona == com.example.model.AssistantPersona.MAYA) {
                    R.string.str_memory_scope_maya_badge
                } else {
                    R.string.str_memory_scope_jarvis_badge
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AmberWarn.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("memory_scope_badge")
                ) {
                    Text(
                        text = "${AppStrings.get(uiState.language, R.string.str_memory_share_title)}: ${AppStrings.get(uiState.language, scopeLabelRes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            // Live activity & error log Terminal (first section inside Memory page)
            TerminalPanel(
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            // Cross-provider continuity banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VioletAccent.copy(alpha = 0.12f),
                border = androidx.compose.foundation.BorderStroke(1.dp, VioletAccent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.Sync,
                        contentDescription = null,
                        tint = VioletAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = strings.contextCarryoverBanner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // v2.22 Personal Memory Lists quick launcher cards
            val likesCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.LIKES_DISLIKES.storageKey }
            }
            val knowledgeCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.KNOWLEDGE.storageKey }
            }
            val learnCount = remember(visiblePersonalItems) {
                visiblePersonalItems.count { it.listName == PersonalMemoryListType.LEARN_MODE.storageKey }
            }
            Text(
                text = AppStrings.get(uiState.language, R.string.str_personal_lists_section),
                style = MaterialTheme.typography.labelLarge,
                color = CyanPulse
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(PersonalMemoryListType.LIKES_DISLIKES, R.string.str_list_likes_dislikes, likesCount to EmeraldOk),
                    Triple(PersonalMemoryListType.KNOWLEDGE, R.string.str_list_knowledge, knowledgeCount to CyanPulse),
                    Triple(PersonalMemoryListType.LEARN_MODE, R.string.str_list_learn_mode, learnCount to AmberWarn)
                ).forEach { (type, titleRes, countColor) ->
                    Surface(
                        onClick = { onOpenPersonalList(type) },
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .glassPanel(
                                shape = RoundedCornerShape(14.dp),
                                borderColor = countColor.second.copy(alpha = 0.45f),
                                tint = countColor.second.copy(alpha = 0.10f),
                                elevation = 6.dp
                            )
                            .testTag("open_list_${type.storageKey}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = AppStrings.get(uiState.language, titleRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "${countColor.first}",
                                style = MaterialTheme.typography.titleMedium,
                                color = countColor.second
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Sub-tab segmented row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { selectedSubTab = 0 },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selectedSubTab == 0) CyanPulse else SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (selectedSubTab == 0) CyanPulse else BorderSubtle
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tab_saved_notes")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${strings.savedNotesTab} (${visibleNotes.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selectedSubTab == 0) BgObsidian else TextPrimary
                        )
                    }
                }

                Surface(
                    onClick = { selectedSubTab = 1 },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selectedSubTab == 1) CyanPulse else SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (selectedSubTab == 1) CyanPulse else BorderSubtle
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tab_chat_history")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${strings.chatHistoryTab} (${uiState.chatMessages.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selectedSubTab == 1) BgObsidian else TextPrimary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (selectedSubTab == 0) {
                // Search + Add Note row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(strings.searchNotesHint) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceCard,
                            unfocusedContainerColor = SurfaceCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_notes_input")
                    )

                    Button(
                        onClick = {
                            noteDraft = ""
                            showCreateDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("add_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = strings.addNote
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(strings.addNote)
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (filteredNotes.isEmpty()) {
                    EmptyPlaceholderCard(
                        icon = JarvisIcons.Psychology,
                        title = strings.emptyNotesTitle,
                        subtitle = strings.emptyNotesSubtitle,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredNotes, key = { it.id }) { note ->
                            MemoryNoteCard(
                                note = note,
                                editDescription = strings.editNote,
                                deleteDescription = strings.delete,
                                onEdit = {
                                    editingNote = note
                                    noteDraft = note.content
                                },
                                onDelete = { noteToDelete = note }
                            )
                        }
                        if (visibleRecurring.isNotEmpty()) {
                            item(key = "recurring_header") {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = AppStrings.get(uiState.language, R.string.str_memory_recurring_section),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AmberWarn
                                )
                            }
                            items(visibleRecurring, key = { "rec_${it.id}" }) { req ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .glassPanel(
                                            shape = RoundedCornerShape(14.dp),
                                            borderColor = AmberWarn.copy(alpha = 0.42f),
                                            tint = AmberWarn.copy(alpha = 0.08f),
                                            elevation = 4.dp
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = req.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary
                                            )
                                            if (req.scheduleHint.isNotBlank()) {
                                                Text(
                                                    text = req.scheduleHint,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberWarn
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { recurringToDelete = req },
                                            modifier = Modifier.testTag("delete_recurring_${req.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = strings.delete,
                                                tint = RoseAlert
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Full Chat History Sub-Tab
                if (uiState.chatMessages.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.testTag("clear_history_button")
                        ) {
                            Icon(
                                imageVector = JarvisIcons.DeleteSweep,
                                contentDescription = null,
                                tint = RoseAlert
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.clearHistory, color = RoseAlert)
                        }
                    }
                }

                if (uiState.chatMessages.isEmpty()) {
                    EmptyPlaceholderCard(
                        icon = JarvisIcons.Forum,
                        title = strings.emptyHistoryTitle,
                        subtitle = strings.emptyHistorySubtitle,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(uiState.chatMessages.reversed(), key = { it.id }) { msg ->
                            HistoryMessageCard(message = msg)
                        }
                    }
                }
            }
        }
    }

    // Delete confirmation dialogs for memory notes and recurring requests
    noteToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            containerColor = SurfaceNavy,
            title = { Text(strings.delete, color = TextPrimary) },
            text = { Text(target.content, color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteNote(target.id)
                        noteToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_note_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, R.string.str_memory_delete_confirm_button),
                        color = RoseAlert
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    recurringToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { recurringToDelete = null },
            containerColor = SurfaceNavy,
            title = { Text(strings.delete, color = TextPrimary) },
            text = { Text(target.text, color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRecurringRequest(target.id)
                        recurringToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_recurring_button")
                ) {
                    Text(
                        AppStrings.get(uiState.language, R.string.str_memory_delete_confirm_button),
                        color = RoseAlert
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { recurringToDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    // Add or Edit Note Dialog
    if (showCreateDialog || editingNote != null) {
        val isEditing = editingNote != null
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                editingNote = null
            },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    text = if (isEditing) strings.editNote else strings.addNote,
                    color = TextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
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
                        .testTag("note_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = editingNote
                        if (target != null) {
                            onUpdateNote(target, noteDraft)
                        } else {
                            onAddNote(noteDraft)
                        }
                        showCreateDialog = false
                        editingNote = null
                    },
                    enabled = noteDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    modifier = Modifier.testTag("note_dialog_save")
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        editingNote = null
                    }
                ) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = SurfaceNavy,
            title = { Text(strings.clearHistory, color = TextPrimary) },
            text = { Text(strings.emptyHistorySubtitle, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearChatHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseAlert,
                        contentColor = BgObsidian
                    )
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MemoryNoteCard(
    note: MemoryNoteEntity,
    editDescription: String,
    deleteDescription: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(note.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(note.updatedAt))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_note_card_${note.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CyanPulse.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = note.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = editDescription,
                    tint = CyanPulse
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = deleteDescription,
                    tint = RoseAlert
                )
            }
        }
    }
}

@Composable
private fun HistoryMessageCard(message: ChatMessageEntity) {
    val dateText = remember(message.createdAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(message.createdAt))
    }
    val isUser = message.role == "user"
    val provider = AiProvider.fromId(message.providerId)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUser) SurfaceElevated else SurfaceCard
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) "You -> Jarvis" else "Jarvis (${message.modelName})",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isUser) CyanPulse else VioletAccent
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun EmptyPlaceholderCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CyanPulse.copy(alpha = 0.7f),
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}
