package com.example.androidmaiden.presentation.ui.screens.interaction.components

import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
internal fun DropNotice() {
    Surface(Modifier.fillMaxWidth().padding(ChatSpacing.small), color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(ChatSpacing.large), horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small, Alignment.CenterHorizontally)) {
            Icon(Icons.Default.FileDownload, null)
            Text(stringResource("media_drop"))
        }
    }
}

@Composable
internal fun AudioActions(selected: String?, enabled: Boolean, select: (AudioIntent) -> Unit) {
    AdaptiveActionButton(Icons.Default.Subtitles, stringResource("media_transcribe") + " · " + stringResource("lyrics_auto"),
        onClick = { select(AudioIntent.TRANSCRIBE) }, enabled = enabled, prominent = selected == AudioIntent.TRANSCRIBE.name)
    AdaptiveActionButton(Icons.Default.MusicNote, stringResource("lyrics_song"),
        onClick = { select(AudioIntent.LYRICS) }, enabled = enabled, prominent = selected == AudioIntent.LYRICS.name)
    AdaptiveActionButton(Icons.Default.RecordVoiceOver, stringResource("lyrics_speech"),
        onClick = { select(AudioIntent.SPEECH) }, enabled = enabled, prominent = selected == AudioIntent.SPEECH.name)
    AdaptiveActionButton(Icons.Default.Translate, stringResource("media_translate"),
        onClick = { select(AudioIntent.TRANSLATE) }, enabled = enabled, prominent = selected == AudioIntent.TRANSLATE.name)
    AdaptiveActionButton(Icons.Default.Forum, stringResource("media_ask"),
        onClick = { select(AudioIntent.ASK) }, enabled = enabled, prominent = selected == AudioIntent.ASK.name)
}

@Composable
internal fun AttachmentTray(
    attachments: List<PreparedAttachment>,
    compatible: Boolean,
    enabled: Boolean,
    remove: (AttachmentMember) -> Unit,
    retry: () -> Unit,
    selectIntent: (PreparedAttachment, AudioIntent) -> Unit,
    chooseModel: () -> Unit,
    selectedIntent: String?,
    insertText: (String) -> Unit
) {
    val privacy = LocalPrivacy.current
    var preview by remember(privacy.active) { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(ChatSpacing.small)) {
        FlowRow(
            Modifier.fillMaxWidth().heightIn(max = 128.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
            verticalArrangement = Arrangement.spacedBy(ChatSpacing.tiny)
        ) {
            attachments.forEach { item ->
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                    FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.clickable(enabled = !privacy.active) { preview = item.member.key }.padding(ChatSpacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                            val image = item.part as? ChatContentPart.Image
                            val wave = item.waveform
                            when {
                                item.problem != null -> Icon(Icons.Default.ErrorOutline, null, tint = colors.error)
                                image != null && !privacy.hideMedia -> AsyncImage(image.value.bytes, null, Modifier.size(44.dp))
                                wave != null && !privacy.hideMedia -> AudioVisualizer(rememberUpdatedState(wave), VoiceWaveformStyle.BARS,
                                    false, Modifier.size(64.dp, 36.dp))
                                else -> Icon(Icons.Default.Description, null, tint = colors.primary)
                            }
                            Column(Modifier.widthIn(max = 160.dp)) {
                                Text(privacy.name(item.member.key, item.member.name), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge)
                                Text(if (item.preparing) stringResource("media_processing") else if (privacy.active) formatWorkspaceSize(item.member.size) else item.problem ?: item.details, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = if (item.problem == null) colors.onSurfaceVariant else colors.error,
                                    style = MaterialTheme.typography.labelSmall.withTabularFigures())
                            }
                        }
                        if (item.problem != null) AdaptiveActionButton(Icons.Default.Refresh,
                            stringResource("chat_voice_retry"), retry, enabled = enabled)
                        AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_remove"),
                            onClick = { remove(item.member) }, enabled = enabled)
                    }
                }
            }
        }
        if (!compatible && attachments.none { it.problem != null }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource("media_mismatch"),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                AdaptiveActionButton(Icons.Default.SwapHoriz, stringResource("media_switch"), onClick = chooseModel)
            }
        }
    }
    if (!privacy.active) attachments.firstOrNull { it.member.key == preview }?.let { item ->
        Dialog(onDismissRequest = { preview = null }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(ChatSpacing.medium), verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                    Text(privacy.name(item.member.key, item.member.name), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.problem ?: item.details, style = MaterialTheme.typography.labelMedium)
                    val document = (item.part as? ChatContentPart.Text)?.value
                    val pages = remember(document) { document?.let(::textPages).orEmpty() }
                    var page by remember(document) { mutableIntStateOf(0) }
                    var excerpt by remember(document, page) { mutableStateOf(TextFieldValue(pages.getOrNull(page).orEmpty())) }
                    when (val part = item.part) {
                        is ChatContentPart.Image -> {
                            var scale by remember { mutableFloatStateOf(1f) }
                            var offset by remember { mutableStateOf(Offset.Zero) }
                            val transform = rememberTransformableState { zoom, pan, _ ->
                                scale = (scale * zoom).coerceIn(1f, 6f)
                                offset = if (scale == 1f) Offset.Zero else offset + pan
                            }
                            Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).clipToBounds().transformable(transform)) {
                                AsyncImage(part.value.bytes, item.member.name, Modifier.fillMaxWidth().height(300.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    })
                            }
                        }
                        is ChatContentPart.Text -> {
                            OutlinedTextField(excerpt, { excerpt = it }, readOnly = true,
                                modifier = Modifier.fillMaxWidth(), maxLines = 8)
                            if (pages.size > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                                AdaptiveActionButton(Icons.Default.ChevronLeft, stringResource("media_previous"),
                                    onClick = { page-- }, enabled = page > 0)
                                Text("${page + 1} / ${pages.size}", style = MaterialTheme.typography.labelMedium.withTabularFigures())
                                AdaptiveActionButton(Icons.Default.ChevronRight, stringResource("media_next"),
                                    onClick = { page++ }, enabled = page < pages.lastIndex)
                            }
                            Text(stringResource("media_excerpt"), style = MaterialTheme.typography.bodySmall)
                        }
                        else -> item.waveform?.let {
                            AudioVisualizer(rememberUpdatedState(it), VoiceWaveformStyle.RIBBON, false,
                                Modifier.fillMaxWidth().height(64.dp))
                        }
                    }
                    if (item.kind == ChatAttachmentKind.AUDIO && item.problem == null) {
                        Text(stringResource("audio_hint"), style = MaterialTheme.typography.bodySmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        if (document != null) {
                            val range = excerpt.selection
                            val chosen = if (range.collapsed) excerpt.text else excerpt.text.substring(range.min, range.max)
                            AdaptiveActionButton(Icons.Default.TextFields, stringResource("media_insert"),
                                onClick = {
                                    preview = null
                                    insertText(chosen)
                                    remove(item.member)
                                }, enabled = enabled && chosen.isNotBlank())
                        }
                        if (item.kind == ChatAttachmentKind.AUDIO && item.problem == null) {
                            AudioActions(selectedIntent, enabled && !item.preparing) {
                                preview = null
                                selectIntent(item, it)
                            }
                        }
                        AdaptiveActionButton(Icons.Default.Close, stringResource("chat_voice_dismiss"), onClick = { preview = null })
                    }
                }
            }
        }
    }
}

internal fun textPages(text: String): List<String> = buildList {
    var start = 0
    while (start < text.length) {
        var end = minOf(start + 2048, text.length)
        if (end < text.length && text[end - 1].isHighSurrogate()) end--
        add(text.substring(start, end))
        start = end
    }
}
