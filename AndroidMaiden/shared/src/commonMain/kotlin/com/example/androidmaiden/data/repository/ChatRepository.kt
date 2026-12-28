package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock

class ChatRepository(private val dao: ChatDao, private val clock: TimeProvider, val files: AttachmentStore? = null) {
    fun thinking(sessionId: String) = dao.thinking(sessionId).map { rows ->
        rows.associate { it.modelId to ThinkingPreference(ThinkingMode.valueOf(it.mode), it.budget) }
    }

    suspend fun setThinking(sessionId: String, modelId: String, value: ThinkingPreference?) {
        if (value == null) dao.clearThinking(sessionId, modelId)
        else dao.setThinking(ChatThinking(sessionId, modelId, value.mode.name, value.customTokens), clock.nowMillis())
    }

    fun getAllSessions() = dao.getAllSessions().distinctUntilChanged()
    fun observeFolders() = dao.observeFolders().distinctUntilChanged()
    fun observeMessages(sessionId: String, limit: Int) = dao.observePath(sessionId, null, limit)
        .map { rows -> rows.asReversed().map(ChatMessageEntity::toDomain) }.distinctUntilChanged()

    suspend fun olderMessages(sessionId: String, firstId: Long, limit: Int): List<ChatMessage> =
        dao.readPath(sessionId, firstId, limit).asReversed().map(ChatMessageEntity::toDomain)

    suspend fun session(id: String) = dao.getSessionById(id)
    suspend fun draft(id: String) = dao.getDraft(id)
    suspend fun saveDraft(draft: ChatDraft, image: ChatImage? = null): ChatDraft {
        val attachment = image?.let { ChatAttachment(sessionId = draft.sessionId, name = it.name, mimeType = it.mimeType, bytes = it.bytes) }
        return dao.saveDraft(draft, clock.nowMillis(), attachment)
    }

    suspend fun members(session: String, id: Long?) = id?.let { dao.members(session, it) }.orEmpty()

    suspend fun replaceMembers(draft: ChatDraft, items: List<AttachmentMember>) =
        dao.replaceMembers(draft, clock.nowMillis(), items)

    // Follow-ups use the saved reply. Only the originating turn should decode audio.
    suspend fun parts(row: ChatMessageEntity) = members(row.sessionId, row.attachmentId)
        .filterNot { it.kind == ChatAttachmentKind.AUDIO }.map {
            val prepared = checkNotNull(files).prepare(it)
            checkNotNull(prepared.part) { prepared.problem ?: "Could not prepare attachment." }
        }

    suspend fun segments(reply: Long) = dao.segments(reply).map {
        AudioSegment(it.attachmentKey, it.position, it.startMillis, it.endMillis,
            if (it.complete) SegmentStatus.DONE else SegmentStatus.INTERRUPTED, it.text)
    }

    suspend fun saveSegment(reply: Long, item: AudioSegment) = dao.saveSegment(
        SavedAudioSegment(reply, item.index, item.key, item.startMillis, item.endMillis, item.text,
            item.status == SegmentStatus.DONE)
    )

    suspend fun message(session: String, id: Long) = dao.getMessage(session, id)

    suspend fun startProjectTurn(id: String, project: ChatFolder, question: String, continuing: Boolean) =
        dao.startProjectTurn(id, project, question, shortChatTitle(question), clock.nowMillis(), continuing)

    suspend fun startAttempt(draft: ChatDraft, editId: Long? = null, replyTo: Long? = null,
        retainedDraft: ChatDraft? = null) =
        dao.startAttempt(
            draft.sessionId, draft.text, shortChatTitle(draft.text), clock.nowMillis(),
            draft.revision.takeIf { editId == null && replyTo == null }, editId, replyTo,
            draft.attachmentId.takeIf { editId == null && replyTo == null },
            draft.audioIntent, retainedDraft
        )

    /** Reads the prompt ancestry excluding the prompt itself. */
    suspend fun contextBefore(prompt: ChatMessageEntity) = contextThrough(prompt.sessionId, prompt.parentMessageId)

    /** Reads the same branch before a draft is committed, including its current leaf. */
    suspend fun contextThrough(sessionId: String, parent: Long?): List<ChatMessageEntity> {
        if (parent == null) return emptyList()
        return dao.readPath(sessionId, parent, Int.MAX_VALUE, stopAtBoundary = true)
            .takeWhile { it.sender != Sender.CONTEXT_BOUNDARY.name }
            .filter { !it.loopStopped && (it.message.isNotBlank() || it.attachmentId != null) }
            .asReversed()
    }

    suspend fun image(row: ChatMessageEntity) = row.attachmentId?.let { attachment(row.sessionId, it) }
    suspend fun attachment(sessionId: String, id: Long) =
        dao.getAttachment(sessionId, id)?.let { ChatImage(it.name, it.mimeType, it.bytes) }

    suspend fun finish(sessionId: String, id: Long, text: String, status: ReplyStatus,
                       model: String? = null, loop: Boolean = false) =
        dao.finishAttempt(sessionId, id, text, status.name, model, loop)

    private val recovery = kotlinx.coroutines.sync.Mutex()
    private var cleaned = false
    suspend fun recover() {
        recovery.lock()
        try {
            if (!cleaned) {
                dao.interruptUnfinishedAttempts()
                files?.collectOrphans(dao.referencedFiles().toSet())
                cleaned = true
            }
        } finally {
            recovery.unlock()
        }
    }
    private var prepared = false

    // The original overlay stored a single journal. Import each screen visit atomically.
    // Stable IDs let a retry link a committed thread after an interrupted journal write.
    suspend fun prepareProjectHistory(folder: ChatFolder, projects: Map<String, String>) = recovery.withLock {
        if (prepared) return@withLock
        dao.consolidateProjects(folder)
        val journal = files?.companionFiles ?: return@withLock
        val groups = journal.history().filter { it.sessionId == null }
            .groupBy { it.screen.substringBefore(" · ") to it.boundary }
        val links = mutableMapOf<String, String>()
        // Legacy entries have no timestamp. Preserve journal order at import time.
        var time = clock.nowMillis() - groups.size
        for ((origin, turns) in groups) {
            val prefix = projects[origin.first] ?: continue
            val id = prefix + "legacy:" + trackKey(origin.second)
            dao.importProjectThread(id, folder, shortChatTitle(turns.first().question), ++time, turns)
            turns.forEach { links[it.id] = id }
        }
        if (links.isNotEmpty()) journal.linkSessions(links)
        prepared = true
    }

    suspend fun deleteSession(id: String) {
        dao.deleteSession(id)
        if (id.startsWith("assistant:")) files?.companionFiles?.removeSession(id)
    }
    suspend fun renameSession(id: String, title: String) = dao.renameChat(id, title)
    suspend fun togglePinSession(id: String) = dao.togglePin(id)
    suspend fun saveFolder(folder: ChatFolder) = dao.saveFolder(folder)
    suspend fun deleteFolder(id: String) = dao.deleteFolder(id)
    suspend fun moveChats(ids: List<String>, folder: String?) = dao.moveChats(ids, folder)
    suspend fun archiveChats(ids: List<String>, archived: Boolean) = dao.archiveChats(ids, archived)
    suspend fun startContext(id: String) = dao.startContext(id, clock.nowMillis())

    suspend fun versions(sessionId: String, message: ChatMessage) =
        dao.getVersions(sessionId, message.parentId, message.sender.name).map(ChatMessageEntity::toDomain)

    suspend fun chooseVersion(id: String, messageId: Long) = dao.chooseVersion(id, messageId)

    suspend fun recentTitleContext(session: ChatSession): String =
        session.activeMessageId?.let { leaf ->
            dao.readPath(session.id, leaf, 6).asReversed()
                .joinToString("\n") { it.message.take(500) }.trim()
        }.orEmpty()

    suspend fun applySummary(session: ChatSession, title: String) {
        session.activeMessageId?.let { dao.applySummary(session.id, title, session.titleRevision, it) }
    }
}

fun shortChatTitle(text: String): String {
    val words = text.trim().trim('"', '\'', '“', '”').split(Regex("\\s+")).take(6).joinToString(" ")
    val limit = if (words.any { it in '\u3400'..'\u9fff' || it in '\u3040'..'\u30ff' }) 16 else 60
    return words.take(limit).trimEnd { it.isHighSurrogate() || it.isWhitespace() || it in ".,!?，。！？\"”" }
}
