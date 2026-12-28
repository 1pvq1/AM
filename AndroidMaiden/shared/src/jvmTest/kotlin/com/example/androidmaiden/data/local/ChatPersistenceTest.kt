package com.example.androidmaiden.data.local

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import com.example.androidmaiden.data.repository.ChatRepository
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.model.ThinkingMode
import com.example.androidmaiden.domain.model.ThinkingPreference
import com.example.androidmaiden.domain.model.ReplyStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class ChatPersistenceTest {
    @Test
    fun thinkingOverridesAndInterruptedRepliesSurviveRestart() = runBlocking {
        val folder = createTempDirectory("settings-recovery").toFile()
        val file = folder.resolve("db")
        try {
            withOpenDatabase(file) { db ->
                val chats = ChatRepository(db.chatDao(), SystemTimeProvider())
                chats.setThinking("A", "small", ThinkingPreference())
                chats.setThinking("A", "large", ThinkingPreference(ThinkingMode.MEDIUM))
                val attempt = chats.startAttempt(ChatDraft("A", "hello", 5, 5, "1"))
                chats.finish("A", attempt.replyId, "partial", ReplyStatus.INTERRUPTED, "large", true)
            }
            withOpenDatabase(file) { db ->
                val chats = ChatRepository(db.chatDao(), SystemTimeProvider())
                val choices = chats.thinking("A").first()
                assertEquals(ThinkingMode.OFF, choices["small"]?.mode)
                assertEquals(ThinkingMode.MEDIUM, choices["large"]?.mode)
                assertTrue(chats.thinking("B").first().isEmpty())
                val reply = chats.observeMessages("A", 50).first().last()
                assertEquals("large", reply.runtimeModel)
                assertEquals("partial", reply.message)
                assertTrue(reply.loopStopped)
                assertEquals(listOf("hello"), chats.contextThrough("A", reply.id).map { it.message })
                chats.setThinking("A", "large", null)
                assertEquals(setOf("small"), chats.thinking("A").first().keys)
                db.chatDao().deleteSession("A")
                assertTrue(chats.thinking("A").first().isEmpty())
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun consolidationPreservesChatsAndCustomFoldersAcrossRepeatedStartup() = runBlocking {
        withDatabase { dao ->
            val target = ChatFolder("project:default", "project_default")
            val custom = ChatFolder("manual", "Music")
            val previous = listOf("files", "music", "tasks", "hardware", "theme", "settings", "home", "skills")
            dao.saveFolder(custom)
            dao.upsertSession(ChatSession("manual", "Mine", 1, folderId = custom.id))
            dao.upsertSession(ChatSession("loose", "Loose", 2))
            previous.forEachIndexed { index, name ->
                val folder = ChatFolder("project:$name", name)
                dao.saveFolder(folder)
                dao.upsertSession(ChatSession(name, name, 3, folderId = folder.id, archived = index == 1))
            }
            repeat(2) { dao.consolidateProjects(target) }
            assertEquals(setOf(target, custom), dao.observeFolders().first().toSet())
            for (name in previous) assertEquals(target.id, dao.getSessionById(name)?.folderId)
            assertTrue(requireNotNull(dao.getSessionById("music")).archived)
            assertEquals(custom.id, dao.getSessionById("manual")?.folderId)
            assertNull(requireNotNull(dao.getSessionById("loose")).folderId)
        }
    }

    @Test
    fun savedAudioSegmentsAreScopedToTheReplyVersionAndSurviveRestart() = runBlocking {
        val folder = createTempDirectory("audio-versions").toFile()
        val file = folder.resolve("db")
        val draft = ChatDraft("session", "Translate", 2, 4, "revision",
            audioKey = "clip", audioIntent = "TRANSLATE", audioInstruction = "Into Chinese")
        val member = AttachmentMember(0, 0, "clip", "clip.wav", "audio/wav", 128, "PICKER")
        var first = 0L
        var second = 0L
        try {
            withOpenDatabase(file) { db -> db.chatDao().replaceMembers(draft, 1, listOf(member)) }
            withOpenDatabase(file) { db ->
                val repository = ChatRepository(db.chatDao(), SystemTimeProvider())
                val restored = assertNotNull(repository.draft("session"))
                assertEquals(draft, restored.copy(attachmentId = null))
                val attempt = repository.startAttempt(restored)
                first = attempt.replyId
                repository.saveSegment(first, AudioSegment("clip", 0, 0, 20000, SegmentStatus.DONE, "first"))
                repository.finish("session", first, "first", ReplyStatus.INTERRUPTED)
                second = repository.startAttempt(restored, replyTo = attempt.prompt.id).replyId
                repository.saveSegment(second, AudioSegment("clip", 0, 0, 20000, SegmentStatus.DONE, "second"))
                repository.finish("session", second, "second", ReplyStatus.COMPLETE)
            }
            withOpenDatabase(file) { db ->
                val repository = ChatRepository(db.chatDao(), SystemTimeProvider())
                assertEquals("first", repository.segments(first).single().text)
                assertEquals("second", repository.segments(second).single().text)
                assertEquals("TRANSLATE", repository.message("session", second)?.audioIntent)
                repository.deleteSession("session")
                assertTrue(repository.segments(first).isEmpty())
                assertTrue(repository.segments(second).isEmpty())
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun orderedAttachmentsSurviveRestartEditsRegenerationAndRemoval() = runBlocking {
        val folder = createTempDirectory("ordered-chat").toFile()
        val file = folder.resolve("db")
        try {
            val draft = ChatDraft("chat", "question", 0, 0, "rev")
            val files = listOf("notes.txt", "picture.png").mapIndexed { index, name ->
                AttachmentMember(0, index, "file-$index", name, if (index == 0) "text/plain" else "image/png", 12, "DROP")
            }
            withOpenDatabase(file) { db -> db.chatDao().replaceMembers(draft, 1, files) }
            withOpenDatabase(file) { db ->
                val dao = db.chatDao()
                val restored = assertNotNull(dao.getDraft("chat"))
                val store = ChatRepository(dao, SystemTimeProvider())
                val sent = store.startAttempt(restored)
                val edit = store.startAttempt(draft.copy(text = "new"), editId = sent.prompt.id)
                val retry = store.startAttempt(draft, replyTo = edit.prompt.id)
                for (row in listOf(sent.prompt, edit.prompt, retry.prompt)) {
                    assertEquals(files.map { it.name }, store.members("chat", row.attachmentId).map { it.name })
                }
                store.replaceMembers(draft, files.take(1))
                store.replaceMembers(draft, emptyList())
                assertEquals(setOf("file-0", "file-1"), dao.referencedFiles().toSet())
                store.deleteSession("chat")
                assertTrue(dao.referencedFiles().isEmpty())
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun migratedHistoryPreservesOrderWhenTimestampsMatchAndFolderRemovalKeepsMessages() = runBlocking {
        withDatabase(migrate = true) { dao ->
            val settings = assertNotNull(dao.getSessionById("legacy"))
            assertEquals("Existing chat", settings.title)
            assertTrue(settings.isPinned)
            assertEquals(listOf("Follow-up", "Reply", "Opening"), dao.readPath("legacy", null, 50).map { it.message })
            dao.saveFolder(ChatFolder("folder", "Ideas"))
            dao.moveChats(listOf("legacy"), "folder")
            dao.deleteFolder("folder")
            assertNull(dao.getSessionById("legacy")?.folderId)
            assertEquals(3, dao.readPath("legacy", null, 50).size)
        }
    }

    @Test
    fun draftsAndImageBytesSurviveReopenAndSendDoesNotClearNewerDraft() = runBlocking {
        val dir = createTempDirectory("chat-draft").toFile()
        val file = dir.resolve("chat.db")
        try {
            val bytes = byteArrayOf(1, 2, 3)
            val draft = ChatDraft("new", "hello", 1, 3, "first")
            withOpenDatabase(file) { db ->
                ChatRepository(db.chatDao(), SystemTimeProvider()).saveDraft(draft, ChatImage("test.png", "image/png", bytes))
            }
            withOpenDatabase(file) { db ->
                val dao = db.chatDao()
                val store = ChatRepository(dao, SystemTimeProvider())
                val restored = assertNotNull(dao.getDraft("new"))
                assertEquals(draft, restored.copy(attachmentId = null))
                assertContentEquals(bytes, store.attachment("new", assertNotNull(restored.attachmentId))?.bytes)
                store.saveDraft(restored.copy(text = "new draft", revision = "next"))
                val attempt = store.startAttempt(restored)
                assertEquals("hello", attempt.prompt.message)
                assertEquals("new draft", dao.getDraft("new")?.text)
                store.recover()
                assertEquals(ReplyStatus.INTERRUPTED.name, dao.getMessage("new", attempt.replyId)?.status)
                val retry = store.startAttempt(restored, replyTo = attempt.prompt.id)
                assertEquals(attempt.prompt.id, retry.prompt.id)
                assertEquals(1, dao.readPath("new", null, 50).count { it.sender == "USER" })
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun failedSendTransactionLeavesTheDraftAndRollsBackThePrompt() = runBlocking {
        val dir = createTempDirectory("chat-failed-send").toFile()
        val file = dir.resolve("chat.db")
        val draft = ChatDraft("chat", "Keep these words", 4, 8, "saved")
        try {
            withOpenDatabase(file) { db -> ChatRepository(db.chatDao(), SystemTimeProvider()).saveDraft(draft) }
            val connection = BundledSQLiteDriver().open(file.path)
            try {
                connection.execSQL("""
                    CREATE TRIGGER block_reply BEFORE INSERT ON ChatMessageEntity
                    WHEN NEW.status = 'GENERATING'
                    BEGIN SELECT RAISE(ABORT, 'Cannot store the attempt'); END
                """.trimIndent())
            } finally {
                connection.close()
            }
            withOpenDatabase(file) { db ->
                val dao = db.chatDao()
                val store = ChatRepository(dao, SystemTimeProvider())
                assertFailsWith<androidx.sqlite.SQLiteException> { store.startAttempt(draft) }
                assertEquals(draft, dao.getDraft("chat"))
                assertTrue(dao.readPath("chat", null, 50).isEmpty())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun editedPathKeepsOriginalContinuationAndContextResetFollowsTheSelectedPath() = runBlocking {
        withDatabase { dao ->
            val store = ChatRepository(dao, SystemTimeProvider())
            val original = store.startAttempt(ChatDraft("chat", "Original", 0, 0, "a"))
            store.finish("chat", original.replyId, "Original answer", ReplyStatus.COMPLETE)
            store.startContext("chat")
            val next = store.startAttempt(ChatDraft("chat", "New context prompt", 0, 0, "b"))
            store.finish("chat", next.replyId, "New context response", ReplyStatus.COMPLETE)
            assertTrue(store.contextBefore(next.prompt).isEmpty())

            val edit = store.startAttempt(ChatDraft("chat", "Edited", 0, 0, "c"), editId = original.prompt.id)
            assertTrue(store.contextBefore(edit.prompt).isEmpty())
            store.finish("chat", edit.replyId, "Edited answer", ReplyStatus.COMPLETE)
            assertEquals(listOf("Edited", "Edited answer"), store.observeMessages("chat", 50).first().map { it.message })
            store.chooseVersion("chat", original.prompt.id)
            assertEquals(next.replyId, dao.getSessionById("chat")?.activeMessageId)
            assertEquals(2, store.versions("chat", original.prompt.toDomain()).size)
        }
    }

    @Test
    fun lateFinalizationCannotOverwriteAClosedAttemptOrRecreateADeletedChat() = runBlocking {
        withDatabase { dao ->
            val store = ChatRepository(dao, SystemTimeProvider())
            val attempt = store.startAttempt(ChatDraft("chat", "Hello", 0, 0, "first"))
            assertEquals(1, store.finish("chat", attempt.replyId, "Partial", ReplyStatus.INTERRUPTED))
            assertEquals(0, store.finish("chat", attempt.replyId, "Late", ReplyStatus.COMPLETE))
            assertEquals("Partial", dao.getMessage("chat", attempt.replyId)?.message)
            store.deleteSession("chat")
            assertEquals(0, store.finish("chat", attempt.replyId, "Very late", ReplyStatus.COMPLETE))
            assertNull(dao.getSessionById("chat"))
        }
    }

    private suspend fun withOpenDatabase(file: File, block: suspend (AppDatabase) -> Unit) {
        val db = open(file)
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    private fun open(file: File) = Room.databaseBuilder<AppDatabase>(file.path, factory = ::AppDatabase_Impl)
        .setDriver(BundledSQLiteDriver()).addMigrations(chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11, fileOrganizationMigration11To12, com.example.androidmaiden.data.local.chatMigration12To13, com.example.androidmaiden.data.local.chatMigration13To14, com.example.androidmaiden.data.local.fileAppMigration14To15, com.example.androidmaiden.data.local.modelMigration15To16, com.example.androidmaiden.data.local.cleanMigration16To17, com.example.androidmaiden.data.local.cleanMigration17To18, com.example.androidmaiden.data.local.fileMigration18To19, com.example.androidmaiden.data.local.chatMigration19To20).build()

    private suspend fun withDatabase(migrate: Boolean = false, block: suspend (ChatDao) -> Unit) {
        val dir = createTempDirectory("chat-persistence").toFile()
        val file = dir.resolve("chat.db")
        try {
            if (migrate) createV8(file)
            withOpenDatabase(file) { block(it.chatDao()) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createV8(file: File) {
        val schema = File("schemas/com.example.androidmaiden.data.local.AppDatabase/8.json")
        val database = Json.parseToJsonElement(schema.readText()).jsonObject.getValue("database").jsonObject
        val connection = BundledSQLiteDriver().open(file.path)
        try {
            database.getValue("entities").jsonArray.forEach { entity ->
                val row = entity.jsonObject
                val name = row.getValue("tableName").jsonPrimitive.content
                val sql = row.getValue("createSql").jsonPrimitive.content
                connection.execSQL(sql.replace("\${TABLE_NAME}", name))
                row["indices"]?.jsonArray.orEmpty().forEach {
                    connection.execSQL(it.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name))
                }
            }
            connection.execSQL("INSERT INTO ChatSession VALUES ('legacy', 'Existing chat', 12, NULL, 1)")
            connection.execSQL("""
                INSERT INTO ChatMessageEntity(id,sessionId,message,sender,timestamp) VALUES
                (1,'legacy','Opening','USER',11),(2,'legacy','Reply','CHARACTER',11),(3,'legacy','Follow-up','USER',12)
            """.trimIndent())
            connection.execSQL("PRAGMA user_version = 8")
        } finally {
            connection.close()
        }
    }
}
