package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.data.local.ChatFolder
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Composable for the chat history drawer content.
 */
@Composable
fun ChatHistoryDrawerContent(
    allSessions: List<ChatSession>,
    selectedSessionId: String? = null,
    onSessionSelect: (ChatSession) -> Unit,
    onCreateNewSession: () -> Unit,
    onDeleteSession: (ChatSession) -> Unit,
    onRenameSession: (ChatSession) -> Unit = {},
    onPinSession: (ChatSession) -> Unit = {},
    onClose: (() -> Unit)? = null,
    closeButtonModifier: Modifier = Modifier
) {
    val workspace = LocalChatWorkspace.current
    val folders = workspace?.folders?.collectAsState()?.value.orEmpty().map {
        if (it.id.startsWith("project:")) it.copy(name = stringResource(it.name)) else it
    }
    var filter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var moveMenu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<ChatSession?>(null) }
    var delete by remember { mutableStateOf<ChatSession?>(null) }
    var folderEditor by remember { mutableStateOf<ChatFolder?>(null) }
    var folderToDelete by remember { mutableStateOf<ChatFolder?>(null) }
    val folder = folders.firstOrNull { it.id == filter }
    LaunchedEffect(folders, filter) {
        if (folder == null && filter !in listOf("all", "uncategorized", "archived")) filter = "uncategorized"
    }
    val visible = allSessions.filter { session ->
        session.title.contains(query.trim(), ignoreCase = true) && when (filter) {
            "all" -> !session.archived
            "archived" -> session.archived
            "uncategorized" -> !session.archived && session.folderId == null
            else -> !session.archived && session.folderId == filter
        }
    }

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(ChatSpacing.medium)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = ChatSpacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = "chat_open_history"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            AdaptiveActionButton(
                Icons.Default.Add, stringResource("new_chat"), onClick = onCreateNewSession, prominent = true
            )
            if (onClose != null) {
                AdaptiveActionButton(
                    Icons.Default.Close, stringResource(id = "chat_action_close"), onClick = onClose,
                    tooltip = stringResource(id = "chat_close_history"), modifier = closeButtonModifier
                )
            }
        }

        if (workspace != null) {
            OutlinedTextField(
                query, { query = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource("chat_history_search")) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                textStyle = MaterialTheme.typography.bodyMedium,
                singleLine = true,
                shape = MaterialTheme.shapes.medium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                AdaptiveActionButton(Icons.Default.CreateNewFolder, "New folder",
                    onClick = { folderEditor = ChatFolder("", "") })
                if (folder != null && !folder.id.startsWith("project:")) {
                    Box {
                        var managing by remember(folder.id) { mutableStateOf(false) }
                        AdaptiveActionButton(Icons.Default.MoreVert, "Manage", tooltip = folder.name,
                            onClick = { managing = true })
                        DropdownMenu(managing, onDismissRequest = { managing = false }) {
                            DropdownMenuItem(text = { Text("Rename folder") }, onClick = {
                                managing = false
                                folderEditor = folder
                            })
                            DropdownMenuItem(text = { Text(stringResource("chat_delete_folder")) }, onClick = {
                                managing = false
                                folderToDelete = folder
                            })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                AdaptiveActionButton(
                    if (selecting) Icons.Default.Check else Icons.Default.Checklist,
                    stringResource(id = if (selecting) "chat_action_done" else "chat_action_select"),
                    tooltip = stringResource(id = if (selecting) "chat_stop_selecting" else "chat_select_chats"),
                    onClick = { selecting = !selecting; selected = emptySet() }
                )
            }
            if (selected.isNotEmpty()) {
                Row {
                    Box {
                        AdaptiveActionButton(
                            Icons.AutoMirrored.Filled.DriveFileMove, stringResource(id = "chat_action_move"),
                            tooltip = stringResource(id = "chat_move_chats"), onClick = { moveMenu = true }
                        )
                        DropdownMenu(moveMenu, onDismissRequest = { moveMenu = false }) {
                            listOf(ChatFolder("", stringResource("chat_history_uncategorized"))).plus(folders).forEach {
                                DropdownMenuItem(text = { Text(it.name) }, onClick = {
                                    workspace.moveChats(selected.toList(), it.id.ifBlank { null })
                                    selected = emptySet()
                                    moveMenu = false
                                })
                            }
                        }
                    }
                    val restoring = filter == "archived"
                    AdaptiveActionButton(
                        if (restoring) Icons.Default.Unarchive else Icons.Default.Archive,
                        stringResource(id = if (restoring) "chat_action_restore" else "chat_action_archive"),
                        tooltip = stringResource(id = if (restoring) "chat_restore_chats" else "chat_archive_chats"),
                        onClick = { workspace.archiveChats(selected.toList(), !restoring); selected = emptySet() }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(ChatSpacing.small))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ChatSpacing.tiny)) {
            if (workspace != null) {
                item {
                    HistoryFolders(folders, filter) {
                        filter = it
                        selected = emptySet()
                    }
                }
            }
            if (visible.isEmpty()) {
                item {
                    Text(stringResource("no_sessions"), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = ChatSpacing.tiny))
                }
            } else {
                items(visible, key = { it.id }) { session ->
                    val toggle = {
                        selected = if (session.id in selected) selected - session.id else selected + session.id
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) Checkbox(session.id in selected, onCheckedChange = { toggle() })
                        Box(Modifier.weight(1f)) {
                            SessionItem(
                                session = session,
                                isSelected = session.id == selectedSessionId,
                                onSelect = { if (selecting) toggle() else onSessionSelect(session) },
                                onDelete = { delete = session },
                                onRename = { if (workspace == null) onRenameSession(session) else rename = session },
                                onPin = { onPinSession(session) },
                                onSummarize = workspace?.let { { it.resummarize(session.id) } },
                                canSummarize = workspace?.let {
                                    it.providerIssue == null && !it.isSending && it.summarizingSession == null &&
                                        session.activeMessageId != null
                                } == true,
                                onArchive = workspace?.let { { it.archiveChats(listOf(session.id), !session.archived) } }
                            )
                        }
                    }
                }
            }
        }
    }
    rename?.let { chat ->
        ChatNameDialog("Rename chat", chat.title, { rename = null }) { workspace?.renameSession(chat, it) }
    }
    delete?.let { chat ->
        AlertDialog(
            onDismissRequest = { delete = null }, title = { Text("Delete chat?") },
            text = { Text("This removes the conversation and its saved versions.") },
            confirmButton = { AdaptiveActionButton(Icons.Default.DeleteOutline, stringResource("delete_session"), onClick = {
                delete = null
                onDeleteSession(chat)
            }) },
            dismissButton = { AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"), onClick = { delete = null }) }
        )
    }
    folderEditor?.let { entry ->
        ChatNameDialog(if (entry.id.isBlank()) "New folder" else "Rename folder", entry.name, { folderEditor = null }) {
            workspace?.saveFolder(entry.id.ifBlank { null }, it)
        }
    }
    folderToDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { folderToDelete = null }, title = { Text("Delete folder?") },
            text = { Text("Its chats will move to Uncategorized.") },
            confirmButton = {
                AdaptiveActionButton(Icons.Default.DeleteOutline, stringResource("chat_delete_folder"), onClick = {
                    workspace?.deleteFolder(entry.id)
                    folderToDelete = null
                })
            },
            dismissButton = { AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"), onClick = { folderToDelete = null }) }
        )
    }
}

@Composable
private fun ChatNameDialog(label: String, initial: String, close: () -> Unit, save: (String) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = close, title = { Text(label) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = {
            AdaptiveActionButton(Icons.Default.Check, stringResource("chat_save_name"), enabled = name.isNotBlank(), prominent = true,
                onClick = { save(name.trim()); close() })
        },
        dismissButton = { AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"), onClick = close) }
    )
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionItem(
    session: ChatSession,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onSummarize: (() -> Unit)? = null,
    canSummarize: Boolean = true,
    onArchive: (() -> Unit)? = null
) {
    var showActions by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .semantics { selected = isSelected }
            .combinedClickable(
                onClick = onSelect,
                onLongClick = { showActions = true }
            ),
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) colors.primaryContainer.copy(alpha = ChatOpacity.selected) else Color.Transparent,
        contentColor = colors.onSurface,
        border = if (isSelected) BorderStroke(ChatSpacing.hairline, colors.chatOutline) else null
    ) {
        Column(modifier = Modifier.padding(start = ChatSpacing.medium, end = ChatSpacing.tiny)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.ChatBubbleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(ChatLayout.iconSize),
                    tint = if (isSelected) colors.primary else colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(ChatSpacing.small))
                Text(
                    text = session.title.ifBlank { stringResource(id = "new_chat") },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (session.titleLocked) {
                    Icon(Icons.Default.Lock, contentDescription = stringResource("chat_history_title_locked"),
                        modifier = Modifier.size(ChatSpacing.large), tint = colors.onSurfaceVariant)
                }
                if (session.isPinned) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = "Pinned",
                        modifier = Modifier.size(ChatLayout.iconSize).padding(horizontal = ChatSpacing.tiny),
                        tint = colors.primary
                    )
                }

                if (isSelected || onArchive != null) {
                    Box {
                        AdaptiveActionButton(
                            Icons.Default.MoreVert, stringResource(id = "chat_action_options"),
                            tooltip = stringResource(id = "chat_session_actions"),
                            onClick = { showActions = true }
                        )
                        DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = { showActions = false; onRename() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (session.isPinned) "Unpin" else "Pin") },
                                leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                onClick = { showActions = false; onPin() }
                            )
                            if (onSummarize != null) DropdownMenuItem(
                                text = { Text("Re-summarize title") },
                                leadingIcon = { Icon(Icons.Default.Summarize, contentDescription = null) },
                                enabled = canSummarize,
                                onClick = { showActions = false; onSummarize() }
                            )
                            if (onArchive != null) DropdownMenuItem(
                                text = { Text(stringResource(id = if (session.archived) "chat_action_restore" else "chat_action_archive")) },
                                leadingIcon = {
                                    Icon(if (session.archived) Icons.Default.Unarchive else Icons.Default.Archive, contentDescription = null)
                                },
                                onClick = { showActions = false; onArchive() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(id = "delete_session")) },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                                onClick = { showActions = false; onDelete() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview
@Composable
fun ChatHistoryDrawerContentPreview() {
    val sampleSessions = listOf(
        ChatSession("1", "Project Discussion", 1717750000000L, isPinned = true),
        ChatSession("2", "Shopping List", 1717751000000L),
        ChatSession("3", "Vacation Planning", 1717752000000L)
    )
    AppTheme {
        Surface {
            ChatHistoryDrawerContent(
                allSessions = sampleSessions,
                selectedSessionId = "2",
                onSessionSelect = {},
                onCreateNewSession = {},
                onDeleteSession = {}
            )
        }
    }
}

@Composable
internal fun HistoryFolders(folders: List<ChatFolder>, active: String, select: (String) -> Unit) {
    val destinations = listOf(ChatFolder("all", stringResource("chat_history_all"))) + folders + listOf(
        ChatFolder("uncategorized", stringResource("chat_history_uncategorized")),
        ChatFolder("archived", stringResource("chat_history_archived"))
    )
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        destinations.forEach { destination ->
            FilterChip(
                selected = active == destination.id,
                onClick = { select(destination.id) },
                label = { Text(destination.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                leadingIcon = when (destination.id) {
                    "all", "uncategorized" -> null
                    "archived" -> { { Icon(Icons.Default.Archive, null) } }
                    else -> { { Icon(Icons.Default.Folder, null) } }
                }
            )
        }
    }
}
