@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package com.example.androidmaiden.presentation.ui.assistant

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.domain.model.ThinkingPreference
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ThinkingControl
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ChatMessageBubble
import com.example.androidmaiden.domain.service.InferencePhase
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.presentation.privacy.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.interaction.components.AudioSegmentProgress
import com.example.androidmaiden.presentation.ui.screens.music.*
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricLibraryButton
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricReader
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.player.rememberMusicPicker
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

internal val LocalAssistantFolder = staticCompositionLocalOf<MutableState<String?>?> { null }

@Composable
internal fun AssistantHost(screen: Screen, music: MusicViewModel, content: @Composable () -> Unit) {
    val model = koinInject<AssistantViewModel>()
    val folder = remember(screen) { mutableStateOf<String?>(null) }
    CompositionLocalProvider(LocalAssistantFolder provides folder, content = content)
    val protected = LocalPrivacy.current.active
    var open by remember(screen, protected) { mutableStateOf(false) }
    LaunchedEffect(protected) { if (protected) model.stop() }
    if (screen == Screen.CharacterInteraction) return
    val current = if (screen == Screen.MusicAnnouncer) remember(music) {
        music.uiState.map { it.current to it.tags.lyrics }.distinctUntilChanged()
    }.collectAsState(null).value else null
    val selected = current?.first
    val identity = selected?.identity
    var chosenFolder by remember(screen, protected, folder.value) { mutableStateOf<String?>(null) }
    val path = chosenFolder ?: folder.value
    val session = remember(screen, protected, path) { Uuid.random().toString() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        var offset by remember(maxWidth, maxHeight) { mutableStateOf(IntOffset.Zero) }
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        Surface(Modifier.align(Alignment.CenterEnd).padding(AppSpacing.small).offset { offset }
            .pointerInput(width, height) {
                detectDragGestures { event, delta ->
                    event.consume()
                    offset = IntOffset((offset.x + delta.x.toInt()).coerceIn(minOf(0, size.width - width), 0),
                        (offset.y + delta.y.toInt()).coerceIn(minOf(0, (size.height - height) / 2), maxOf(0, (height - size.height) / 2)))
                }
            }, shape = MaterialTheme.shapes.extraLarge, shadowElevation = AppSpacing.tiny,
            color = MaterialTheme.colorScheme.primaryContainer) {
            AdaptiveActionButton(Icons.Default.AutoAwesome, stringResource("assistant_title"), onClick = { open = true })
        }
    }
    var include by remember(session, identity) { mutableStateOf(true) }
    val destination by model.provider.collectAsState("")
    val boundary = remember(session, identity, include, destination, open) { Uuid.random().toString() }
    if (!open) return
    val folderName = path?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    val context = AssistantContext(screen, boundary, folderName.takeIf { include }, selected.takeIf { include },
        current?.second.takeIf { include })
    Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(AppSpacing.medium).widthIn(max = 640.dp).fillMaxWidth()
            .heightIn(max = 760.dp).fillMaxHeight(.9f).imePadding(),
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource("assistant_title"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    val nav = LocalNavigation.current
                    val sessions by model.sessions.collectAsState(emptyList())
                    val prior = screen.project().latest(sessions)
                    AdaptiveActionButton(Icons.Default.Forum, stringResource("chat_regular_title"), tooltip = stringResource("assistant_chat"), onClick = {
                        open = false
                        nav?.requestedChat = prior.takeUnless { protected }
                        nav?.navigateTo(Screen.CharacterInteraction)
                    }, enabled = model.uiState.collectAsState().value.pending == null)
                    AdaptiveActionButton(Icons.Default.Close, stringResource("catalog_close"), onClick = { open = false })
                }
                if (protected) ProtectionHint() else {
                    LaunchedEffect(model) { model.restore() }
                    AssistantPanel(context, model, music, include, { include = !include }) {
                        FolderChoice(folder.value) { chosenFolder = it; include = true }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.AssistantPanel(context: AssistantContext, model: AssistantViewModel, music: MusicViewModel,
                                       include: Boolean, toggle: () -> Unit, folders: @Composable () -> Unit) {
    val state by model.uiState.collectAsState()
    val destination by model.provider.collectAsState("")
    val preferred by model.language.collectAsState("")
    var target by remember(preferred) { mutableStateOf(preferred) }
    var quote by remember(context.boundary) { mutableStateOf<AssistantExchange?>(null) }
    var task by remember(context.boundary) { mutableStateOf(Task.Ask) }
    var draft by remember(context.boundary) { mutableStateOf("") }
    val busy = state.pending != null
    var expanded by remember { mutableStateOf(false) }
    val sessions by model.sessions.collectAsState(null)
    val previous = sessions?.let(context.screen.project()::latest)
    val currentId = state.history.lastOrNull { it.boundary == context.boundary }?.sessionId
    val current = sessions?.find { it.id == currentId && !it.archived }
    val history = remember(state.history, sessions) {
        val visible = sessions.orEmpty().filterNot { it.archived }.map { it.id }.toSet()
        state.history.filter { it.sessionId == null || it.sessionId in visible }
    }
    var confirm by remember(context.boundary, previous?.id) { mutableStateOf(false) }
    val active = model.activeModel.collectAsState(null).value
    var thinkingChange by remember(context.boundary, destination, active?.id) {
        mutableStateOf<Pair<String, ThinkingPreference?>?>(null)
    }
    fun submit(id: String?) {
        model.send(context, draft, task, target, destination, quote, id, thinkingChange)
        thinkingChange = null
        draft = ""
        task = Task.Ask
        quote = null
        confirm = false
        expanded = false
    }
    if (confirm && previous != null) {
        val prior = requireNotNull(previous)
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text(stringResource("assistant_resume")) },
            text = { Text(prior.title) },
            confirmButton = { TextButton({ submit(prior.id) }) { Text(stringResource("assistant_continue")) } },
            dismissButton = { TextButton({ submit(null) }) { Text(stringResource("new_chat")) } })
    }
    val player = context.screen == Screen.MusicAnnouncer
    val picker = rememberMusicPicker { result ->
        music.picked(result, QueueAction.Add)
        result.getOrNull()?.firstOrNull()?.let(music::playNow)
    }
    val folderScreen = context.screen in listOf(Screen.Files, Screen.FileAnalysis, Screen.FileClean, Screen.FileClassify,
        Screen.FileOrganize) || context.screen is Screen.AnalyzeFolder
    val suggestion = stringResource(when {
        folderScreen -> "assistant_folder"
        player -> "assistant_music"
        context.screen == Screen.CharacterInteraction -> "assistant_prompt"
        else -> "assistant_help"
    })
    val transcribe = stringResource("assistant_transcribe")
    val translate = stringResource("assistant_translate")
    val list = rememberLazyListState()
    val count = history.size + if (busy) 1 else 0
    LaunchedEffect(count, state.ready) { if (count > 0) list.scrollToItem(count - 1) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(listOfNotNull(context.screen.title, context.folder, context.track?.name, destination).joinToString(" · "),
            Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary)
        if (folderScreen) folders()
        if (player || folderScreen) AdaptiveActionButton(if (include) Icons.Default.LinkOff else Icons.Default.Link,
            stringResource(if (include) "assistant_detach" else "assistant_attach"), onClick = toggle)
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        if (count == 0) item { Text(suggestion, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        itemsIndexed(history, key = { _, it -> it.id }) { index, turn ->
            if (history.getOrNull(index - 1)?.boundary != turn.boundary) {
                Text(turn.screen, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            AssistantTurn(turn, music, quote = { quote = turn }, reuse = { draft = turn.question; task = Task.Ask })
        }
        state.pending?.let { turn ->
            item(key = turn.id) {
                ChatMessageBubble(ChatMessage(turn.question, Sender.USER), compact = true)
                val audio = state.audio
                if (audio != null) AudioSegmentProgress(audio, limitVoiceMotion())
                else if (turn.answer.isNotBlank()) ChatMessageBubble(ChatMessage(turn.answer, Sender.CHARACTER), isStreaming = true, compact = true)
                else {
                    Text(stringResource(when (state.phase) {
                        InferencePhase.LOADING -> "assistant_loading"
                        InferencePhase.THINKING -> "thinking_mode"
                        else -> "turn_process"
                    }))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
    state.failure?.let {
        Text(stringResource(it), color = MaterialTheme.colorScheme.error)
        if (!state.ready) AdaptiveActionButton(Icons.Default.Refresh, stringResource("chat_voice_retry"), onClick = model::restore)
    }
    Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState())) {
        quote?.let {
            InputChip(true, { quote = null }, label = { Text(it.question, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Default.Close, null) })
        }
        if (expanded) FlowRow {
            if (active != null && destination in setOf("on_device", "local_file")) {
                val caps by produceState<com.example.androidmaiden.domain.service.LlmModelCapabilities?>(
                    null, active.id, destination
                ) { value = model.capabilities(active.id) }
                caps?.thinking?.let { default ->
                    val previousChoice = current?.let {
                        remember(it.id) { model.preferences(it.id) }.collectAsState(emptyMap()).value[active.id]
                    }
                    ThinkingControl(active.name, if (thinkingChange == null) previousChoice else thinkingChange?.second,
                        default, caps?.replyLimit ?: 0, !busy) { thinkingChange = active.id to it }
                }
            }
            AdaptiveActionButton(Icons.Default.Lightbulb, stringResource("assistant_suggest"),
                onClick = { draft = suggestion; task = Task.Ask })
            if (player) {
                AdaptiveActionButton(Icons.Default.LibraryMusic, stringResource("music_pick"),
                    onClick = { music.pick(picker) })
                if (context.track != null) {
                    LyricLibraryButton(context.track, music)
                    AdaptiveActionButton(Icons.Default.GraphicEq, stringResource("media_transcribe"), onClick = {
                        draft = transcribe; task = Task.Transcribe; quote = null
                    }, prominent = task == Task.Transcribe)
                    AdaptiveActionButton(Icons.Default.Translate, stringResource("media_translate"), onClick = {
                        draft = translate; task = Task.Translate; quote = null
                    }, enabled = !context.source.isNullOrBlank(), prominent = task == Task.Translate)
                }
            }
            if (task != Task.Ask) AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"),
                onClick = { task = Task.Ask; draft = "" })
        }
        if (player) {
            val playback by music.uiState.collectAsState()
            if (playback.selection == MusicSelection.Failed) Text(stringResource("music_failed"), color = MaterialTheme.colorScheme.error)
            music.error.collectAsState().value?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        }
        if (task == Task.Translate) OutlinedTextField(target, { target = it }, singleLine = true,
            label = { Text(stringResource("assistant_language")) })
        if (task != Task.Ask) Text(stringResource(if (task == Task.Translate) "assistant_share_lyrics" else "assistant_local"),
            style = MaterialTheme.typography.labelMedium)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AdaptiveActionButton(if (expanded) Icons.Default.ExpandLess else Icons.Default.MoreHoriz,
            stringResource(if (expanded) "chat_action_collapse" else "assistant_more"), onClick = { expanded = !expanded })
        OutlinedTextField(draft, { draft = it }, modifier = Modifier.weight(1f), singleLine = !expanded, maxLines = if (expanded) 3 else 1,
            placeholder = { Text(stringResource("assistant_ask")) })
        if (busy) AdaptiveActionButton(Icons.Default.Stop, stringResource("chat_stop_reply"), onClick = model::stop)
        else AdaptiveActionButton(Icons.AutoMirrored.Filled.Send, stringResource("assistant_send"), onClick = {
            if (current == null && previous != null) confirm = true else submit(current?.id)
        }, enabled = sessions != null && state.ready && destination.isNotBlank() && draft.isNotBlank() && (task != Task.Translate || target.isNotBlank()),
            prominent = true)
    }
}

@Composable
internal fun AssistantTurn(turn: AssistantExchange, music: MusicViewModel, quote: () -> Unit, reuse: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        ChatMessageBubble(ChatMessage(turn.question, Sender.USER), compact = true)
        val edition = turn.edition
        val key = turn.track
        if (edition != null) {
            val playback by music.uiState.collectAsState()
            val identity = playback.current?.identity
            val matches = remember(identity, key) { identity != null && trackKey(identity) == key }
            val source = playback.takeIf { matches }
            LyricReader(
                remember(edition) { MusicLyrics(edition.original, edition.translation) },
                position = source?.positionMs,
                seek = if (matches) music::seek else null,
                duration = source?.durationMs ?: 0
            )
        } else if (turn.answer.isNotBlank()) {
            ChatMessageBubble(ChatMessage(turn.answer, Sender.CHARACTER), compact = true)
        }
        if (!turn.complete) Text(stringResource("assistant_interrupted"), color = MaterialTheme.colorScheme.error)
        FlowRow {
            if (edition != null && key != null) {
                val revision = music.documents?.revision?.collectAsState()?.value
                val selected by produceState(false, key, revision) {
                    value = runCatching { music.documents?.lyrics(key)?.choice == edition.id }.getOrDefault(false)
                }
                AdaptiveActionButton(if (selected) Icons.Default.Check else Icons.Default.LibraryAdd, stringResource("lyrics_load"),
                    onClick = { music.selectLyrics(key, edition) }, enabled = !selected)
            }
            if (turn.complete) AdaptiveActionButton(Icons.Default.FormatQuote, stringResource("assistant_quote"), onClick = quote)
            AdaptiveActionButton(Icons.Default.Edit, stringResource("assistant_reuse"), onClick = reuse)
        }
    }
}

@Composable
private fun FolderChoice(directory: String?, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AdaptiveActionButton(Icons.Default.FolderOpen, stringResource("analyze"), onClick = { open = true })
        if (open) {
            val repository = koinInject<FileRepository>()
            val children by remember(directory) {
                repository.getFilesByParent(directory ?: repository.getScannedPath())
                    .map { items -> items.filter { it.isDirectory }.sortedBy { it.name } }
                    .catch { emit(emptyList()) }
            }.collectAsState(emptyList())
            DropdownMenu(true, onDismissRequest = { open = false }) {
                if (children.isEmpty()) {
                    val nav = LocalNavigation.current
                    DropdownMenuItem(text = { Text(stringResource("analyze")) }, onClick = {
                        open = false
                        nav?.openLinked(Screen.FileAnalysis)
                    })
                }
                for (child in children) {
                    DropdownMenuItem(text = { Text(child.name) }, onClick = { open = false; select(child.path) })
                }
            }
        }
    }
}
