package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.presentation.ui.markdown.components.MarkdownCell
import com.example.androidmaiden.presentation.ui.markdown.parser.MatureMarkdownEngine
import com.example.androidmaiden.presentation.ui.markdown.parser.ToyMarkdownEngine
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Offscreen desktop replay. Set AM_CHAT_REPLAY=1 to collect comparative timings and allocations. */
@OptIn(ExperimentalComposeUiApi::class)
class ChatReplayBenchmarkTest {
    @Test
    fun replayAThousandMessageTranscript() {
        if (System.getenv("AM_CHAT_REPLAY") != "1") return
        val history = List(1_000) { ChatMessage("Saved message $it", Sender.USER, id = it.toLong() + 1) }
        val chunks = List(500) { index ->
            if (index % 20 == 0) "\n\n**Section $index**\n\n" else "The reply continues. "
        }
        replay(history, chunks.take(60), batched = false)
        replay(history, chunks.take(60), batched = true)
        println("Chat replay per chunk    ${replay(history, chunks, batched = false)}")
        println("Chat replay batched      ${replay(history, chunks, batched = true)}")
    }

    private fun replay(history: List<ChatMessage>, chunks: List<String>, batched: Boolean): Measurements {
        val transcript = mutableStateOf(
            if (batched) history.takeLast(50) else history + ChatMessage("", Sender.CHARACTER, id = 1001)
        )
        val reply = mutableStateOf("")
        var composedReply = ""
        val scene = ImageComposeScene(width = 720, height = 640, content = {
            MaterialTheme {
                val rows = transcript.value
                Column(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.weight(1f), reverseLayout = true) {
                        items(if (batched) rows.asReversed() else rows.dropLast(1).asReversed(), key = { it.id }) {
                            Text(it.message)
                        }
                    }
                    Box(Modifier.weight(2f)) {
                        ReplayReply(if (batched) reply.value else rows.last().message, batched) { composedReply = it }
                    }
                }
            }
        })
        try {
            scene.render().close()
            val thread = ManagementFactory.getThreadMXBean() as? ThreadMXBean
            val startBytes = thread?.getCurrentThreadAllocatedBytes()?.takeIf { it >= 0 }
            val renderTimes = mutableListOf<Long>()
            val output = StringBuilder()
            var chunksRead = 0
            var lastPublication = -50L
            var time = 0L
            while (chunksRead < chunks.size) {
                val frameStart = System.nanoTime()
                while (chunksRead < chunks.size && chunksRead * 5L <= time) {
                    output.append(chunks[chunksRead++])
                    if (!batched) transcript.value = history + ChatMessage(output.toString(), Sender.CHARACTER, id = 1001)
                }
                if (batched && (time - lastPublication >= 50 || chunksRead == chunks.size)) {
                    reply.value = output.toString()
                    lastPublication = time
                }
                Snapshot.sendApplyNotifications()
                scene.render(time * 1_000_000).close()
                if (time == 0L) assertEquals(chunks.first(), composedReply)
                renderTimes += System.nanoTime() - frameStart
                time += 17
            }
            val final = if (batched) reply.value else transcript.value.last().message
            assertEquals(chunks.joinToString(""), final)
            assertEquals(final, composedReply)
            val bytes = startBytes?.let { thread.getCurrentThreadAllocatedBytes() - it }
            val p95 = renderTimes.sorted()[((renderTimes.size - 1) * 0.95).toInt()]
            return Measurements(renderTimes.first() / 1e6, p95 / 1e6, bytes?.div(1_048_576.0))
        } finally {
            scene.close()
        }
    }

    private data class Measurements(val firstTextMs: Double, val p95FrameWorkMs: Double, val javaAllocationMiB: Double?)
}

@androidx.compose.runtime.Composable
private fun ReplayReply(text: String, batched: Boolean, onComposed: (String) -> Unit) {
    SideEffect { onComposed(text) }
    val parser = remember(batched) { if (batched) ToyMarkdownEngine() else MatureMarkdownEngine() }
    val nodes = remember(text) { parser.parse(text, isStreaming = true) }
    Column { nodes.forEach { MarkdownCell(it, isMature = !batched) } }
}

