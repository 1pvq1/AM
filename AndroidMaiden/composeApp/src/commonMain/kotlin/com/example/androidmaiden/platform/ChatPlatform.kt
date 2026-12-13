package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

import com.example.androidmaiden.domain.service.AttachmentInput
import androidx.compose.ui.Modifier

@Composable
internal expect fun rememberAttachmentPicker(onFiles: (List<AttachmentInput>) -> Unit): () -> Unit

@Composable
internal expect fun Modifier.composerDrop(onHover: (Boolean) -> Unit, onFiles: (List<AttachmentInput>) -> Unit): Modifier

@Composable
internal expect fun rememberChatHardware(): Flow<ChatHardwareSample>

internal data class ChatHardwareSample(
    val residentMemoryMiB: Long? = null,
    val proportionalMemoryMiB: Int? = null,
    val processCpuPercent: Int? = null,
    val batteryPercent: Int? = null,
    val thermalStatus: String? = null
)

