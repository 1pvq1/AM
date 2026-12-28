package com.example.androidmaiden.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.androidmaiden.domain.model.ReplyStatus
import com.example.androidmaiden.domain.model.Sender
import kotlinx.coroutines.flow.Flow

private const val ACTIVE_PATH = """
    WITH RECURSIVE path(id, parentId, sender, depth) AS (
        SELECT id, parentMessageId, sender, 0 FROM ChatMessageEntity
        WHERE sessionId = :sessionId AND id = COALESCE(
            :fromId, (SELECT activeMessageId FROM ChatSession WHERE id = :sessionId)
        )
        UNION ALL
        SELECT m.id, m.parentMessageId, m.sender, path.depth + 1 FROM ChatMessageEntity m JOIN path ON m.id = path.parentId
        WHERE m.sessionId = :sessionId AND (:stopAtBoundary = 0 OR path.sender <> 'CONTEXT_BOUNDARY')
        LIMIT :limit
    )
    SELECT m.* FROM path JOIN ChatMessageEntity m USING(id) ORDER BY path.depth
"""

data class ChatAttempt(val prompt: ChatMessageEntity, val replyId: Long)

@Dao
interface ChatDao {
    @Query("SELECT * FROM ChatThinking WHERE sessionId = :sessionId")
    fun thinking(sessionId: String): Flow<List<ChatThinking>>

    @Upsert
    suspend fun putThinking(value: ChatThinking)

    @Query("DELETE FROM ChatThinking WHERE sessionId = :sessionId AND modelId = :modelId")
    suspend fun clearThinking(sessionId: String, modelId: String)

    @Transaction
    suspend fun setThinking(value: ChatThinking, now: Long) {
        if (getSessionById(value.sessionId) == null) upsertSession(ChatSession(value.sessionId, "", now))
        putThinking(value)
    }

    @Query("SELECT * FROM ChatSession ORDER BY isPinned DESC, lastMessageAt DESC, id")
    fun getAllSessions(): Flow<List<ChatSession>>

    @Query("SELECT * FROM ChatSession WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: String): ChatSession?

    @Upsert
    suspend fun upsertSession(session: ChatSession)

    @Query("DELETE FROM ChatSession WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query(ACTIVE_PATH)
    fun observePath(sessionId: String, fromId: Long?, limit: Int, stopAtBoundary: Boolean = false): Flow<List<ChatMessageEntity>>

    @Query(ACTIVE_PATH)
    suspend fun readPath(sessionId: String, fromId: Long?, limit: Int, stopAtBoundary: Boolean = false): List<ChatMessageEntity>

    @Query("SELECT * FROM ChatMessageEntity WHERE sessionId = :sessionId AND id = :id")
    suspend fun getMessage(sessionId: String, id: Long): ChatMessageEntity?

    @Insert
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("""
        UPDATE ChatMessageEntity SET message = :text, status = :status, runtimeModel = :model, loopStopped = :loop
        WHERE sessionId = :sessionId AND id = :id AND status = 'GENERATING'
    """)
    suspend fun finishAttempt(sessionId: String, id: Long, text: String, status: String, model: String? = null, loop: Boolean = false): Int

    @Query("UPDATE ChatMessageEntity SET status = 'INTERRUPTED' WHERE status = 'GENERATING'")
    suspend fun interruptUnfinishedAttempts()

    @Upsert
    suspend fun saveSegment(segment: SavedAudioSegment)

    @Query("SELECT * FROM SavedAudioSegment WHERE replyId = :replyId ORDER BY position")
    suspend fun segments(replyId: Long): List<SavedAudioSegment>

    @Query("SELECT * FROM ChatDraft WHERE sessionId = :sessionId")
    suspend fun getDraft(sessionId: String): ChatDraft?

    @Upsert
    suspend fun upsertDraft(draft: ChatDraft)

    @Query("DELETE FROM ChatDraft WHERE sessionId = :sessionId AND revision = :revision")
    suspend fun clearDraft(sessionId: String, revision: String)

    @Query("""SELECT m.* FROM AttachmentMember m INNER JOIN ChatAttachment a ON m.setId = a.id
        WHERE a.sessionId = :session AND a.id = :id ORDER BY m.position""")
    suspend fun members(session: String, id: Long): List<AttachmentMember>

    @Query("SELECT DISTINCT `key` FROM AttachmentMember WHERE legacy IS NULL")
    suspend fun referencedFiles(): List<String>

    @Insert
    suspend fun insertMembers(items: List<AttachmentMember>)

    @Transaction
    suspend fun replaceMembers(draft: ChatDraft, time: Long, items: List<AttachmentMember>): ChatDraft {
        require(items.size <= 8)
        if (items.isEmpty()) return saveDraft(draft.copy(attachmentId = null), time)
        if (getSessionById(draft.sessionId) == null) upsertSession(ChatSession(draft.sessionId, "", time))
        val id = insertAttachment(ChatAttachment(sessionId = draft.sessionId, name = items.first().name,
            mimeType = "application/vnd.maiden.attachments", bytes = byteArrayOf()))
        insertMembers(items.mapIndexed { index, item -> item.copy(setId = id, position = index) })
        return saveDraft(draft.copy(attachmentId = id), time)
    }

    @Insert
    suspend fun insertAttachment(attachment: ChatAttachment): Long

    @Query("SELECT * FROM ChatAttachment WHERE sessionId = :sessionId AND id = :id")
    suspend fun getAttachment(sessionId: String, id: Long): ChatAttachment?

    @Query("""
        DELETE FROM ChatAttachment WHERE sessionId = :sessionId
        AND NOT EXISTS (SELECT 1 FROM ChatDraft WHERE attachmentId = ChatAttachment.id)
        AND NOT EXISTS (SELECT 1 FROM ChatMessageEntity WHERE attachmentId = ChatAttachment.id)
    """)
    suspend fun discardUnreferencedAttachments(sessionId: String)

    @Query("SELECT * FROM ChatFolder ORDER BY name COLLATE NOCASE, id")
    fun observeFolders(): Flow<List<ChatFolder>>

    @Upsert
    suspend fun saveFolder(folder: ChatFolder)

    @Query("DELETE FROM ChatFolder WHERE id = :id AND id NOT LIKE 'project:%'")
    suspend fun deleteFolder(id: String)

    @Query("UPDATE ChatSession SET folderId = :destination WHERE folderId IN (:retired)")
    suspend fun reassignProjectChats(destination: String, retired: List<String>)

    @Query("DELETE FROM ChatFolder WHERE id IN (:retired) AND id LIKE 'project:%'")
    suspend fun removeRetiredProjects(retired: List<String>)

    @Transaction
    suspend fun consolidateProjects(folder: ChatFolder) {
        val retired = listOf("files", "music", "tasks", "hardware", "theme", "settings", "home", "skills")
            .map { "project:$it" }
        saveFolder(folder)
        reassignProjectChats(folder.id, retired)
        removeRetiredProjects(retired)
    }

    @Query("UPDATE ChatSession SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun moveChats(ids: List<String>, folderId: String?)

    @Query("UPDATE ChatSession SET archived = :archived WHERE id IN (:ids)")
    suspend fun archiveChats(ids: List<String>, archived: Boolean)

    @Query("UPDATE ChatSession SET isPinned = NOT isPinned WHERE id = :sessionId")
    suspend fun togglePin(sessionId: String)

    @Query("""
        UPDATE ChatSession SET title = :title, titleLocked = 1, titleRevision = titleRevision + 1
        WHERE id = :sessionId
    """)
    suspend fun renameChat(sessionId: String, title: String)

    @Query("""
        UPDATE ChatSession SET title = :title, titleRevision = titleRevision + 1
        WHERE id = :sessionId AND titleRevision = :revision AND activeMessageId = :leaf
    """)
    suspend fun applySummary(sessionId: String, title: String, revision: Long, leaf: Long)

    @Query("""
        SELECT * FROM ChatMessageEntity
        WHERE sessionId = :sessionId AND parentMessageId IS :parent AND sender = :sender ORDER BY id
    """)
    suspend fun getVersions(sessionId: String, parent: Long?, sender: String): List<ChatMessageEntity>

    @Query("""
        WITH RECURSIVE branch(id) AS (
            SELECT :messageId
            UNION ALL
            SELECT m.id FROM branch JOIN ChatMessageEntity m ON m.parentMessageId = branch.id
            WHERE m.sessionId = :sessionId
        )
        SELECT max(branch.id) FROM branch
        WHERE NOT EXISTS (
            SELECT 1 FROM ChatMessageEntity m WHERE m.sessionId = :sessionId AND m.parentMessageId = branch.id
        )
    """)
    suspend fun newestDescendant(sessionId: String, messageId: Long): Long?

    @Query("UPDATE ChatSession SET activeMessageId = :messageId WHERE id = :sessionId")
    suspend fun setActiveMessage(sessionId: String, messageId: Long)

    @Transaction
    suspend fun saveDraft(draft: ChatDraft, time: Long, attachment: ChatAttachment? = null): ChatDraft {
        if (getSessionById(draft.sessionId) == null) {
            upsertSession(ChatSession(draft.sessionId, "", time))
        }
        val savedDraft = if (attachment == null) draft else draft.copy(attachmentId = insertAttachment(attachment))
        if (attachment != null) {
            val id = requireNotNull(savedDraft.attachmentId)
            insertMembers(listOf(AttachmentMember(id, 0, "legacy-$id", attachment.name, attachment.mimeType,
                attachment.bytes.size.toLong(), "PICKER", attachment.bytes)))
        }
        upsertDraft(savedDraft)
        discardUnreferencedAttachments(draft.sessionId)
        return savedDraft
    }

    @Transaction
    suspend fun importProjectThread(id: String, folder: ChatFolder, title: String, timestamp: Long,
                            turns: List<com.example.androidmaiden.data.repository.AssistantExchange>) {
        if (getSessionById(id) != null) return
        turns.forEachIndexed { index, turn ->
            val attempt = startProjectTurn(id, folder, turn.question, title, timestamp, index != 0)
            val status = if (turn.complete) ReplyStatus.COMPLETE else ReplyStatus.INTERRUPTED
            finishAttempt(id, attempt.replyId, turn.answer, status.name)
        }
    }

    @Transaction
    suspend fun startProjectTurn(id: String, project: ChatFolder, question: String, title: String,
                                 time: Long, continuing: Boolean): ChatAttempt {
        val session = getSessionById(id)
        if (continuing) {
            check(session != null && !session.archived)
            val leaf = session.activeMessageId?.let { getMessage(id, it) }
            check(leaf?.status != ReplyStatus.GENERATING.name)
        } else {
            check(session == null)
            saveFolder(project)
            upsertSession(ChatSession(id, title, time, folderId = project.id))
        }
        return startAttempt(id, question, title, time, null, null, null, null, null, null)
    }

    @Transaction
    suspend fun startAttempt(
        sessionId: String,
        text: String,
        title: String,
        time: Long,
        draftRevision: String?,
        editId: Long?,
        replyTo: Long?,
        attachmentId: Long?,
        audioIntent: String?,
        retainedDraft: ChatDraft?
    ): ChatAttempt {
        val session = getSessionById(sessionId) ?: ChatSession(sessionId, "", time).also { upsertSession(it) }
        val prompt = if (replyTo != null) {
            requireNotNull(getMessage(sessionId, replyTo)).also { check(it.sender == Sender.USER.name) }
        } else {
            val parent = if (editId == null) session.activeMessageId else {
                requireNotNull(getMessage(sessionId, editId)).also { check(it.sender == Sender.USER.name) }.parentMessageId
            }
            val original = editId?.let { getMessage(sessionId, it) }
            val message = ChatMessageEntity(
                sessionId = sessionId, message = text, sender = Sender.USER.name, timestamp = time,
                parentMessageId = parent, attachmentId = original?.attachmentId ?: attachmentId,
                audioIntent = audioIntent
            )
            message.copy(id = insertMessage(message))
        }
        val replyId = insertMessage(ChatMessageEntity(
            sessionId = sessionId, message = "", sender = Sender.CHARACTER.name, timestamp = time,
            parentMessageId = prompt.id, status = ReplyStatus.GENERATING.name, audioIntent = prompt.audioIntent
        ))
        upsertSession(session.copy(
            activeMessageId = replyId,
            title = if (session.titleLocked) session.title else session.title.ifBlank { title },
            lastMessageAt = time
        ))
        if (draftRevision != null) {
            if (retainedDraft == null) clearDraft(sessionId, draftRevision)
            else if (getDraft(sessionId)?.revision == draftRevision) upsertDraft(retainedDraft)
        }
        discardUnreferencedAttachments(sessionId)
        return ChatAttempt(prompt, replyId)
    }

    @Transaction
    suspend fun startContext(sessionId: String, time: Long) {
        val leaf = getSessionById(sessionId)?.activeMessageId ?: return
        if (getMessage(sessionId, leaf)?.sender == Sender.CONTEXT_BOUNDARY.name) return
        val marker = insertMessage(ChatMessageEntity(
            sessionId = sessionId, message = "", sender = Sender.CONTEXT_BOUNDARY.name,
            timestamp = time, parentMessageId = leaf
        ))
        setActiveMessage(sessionId, marker)
    }

    @Transaction
    suspend fun chooseVersion(sessionId: String, messageId: Long) {
        if (getMessage(sessionId, messageId) == null) return
        newestDescendant(sessionId, messageId)?.let { setActiveMessage(sessionId, it) }
    }
}
