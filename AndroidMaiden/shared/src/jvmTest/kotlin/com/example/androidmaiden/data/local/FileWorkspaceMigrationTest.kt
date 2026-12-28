package com.example.androidmaiden.data.local

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class FileWorkspaceMigrationTest {
    @Test
    fun upgradesExportedSchemasThroughV19AndKeepsUserAssociationsWhenIndexRowsArePruned() = runBlocking {
        for ((version, hasKeeperColumns) in (8..19).map { it to false } + (17 to true)) {
            val folder = createTempDirectory("file-workspace-migration").toFile()
            val file = folder.resolve("test.db")
            try {
                createFixture(file, version, hasKeeperColumns)
                val database = Room.databaseBuilder<AppDatabase>(file.path, factory = ::AppDatabase_Impl)
                    .setDriver(BundledSQLiteDriver())
                    .addMigrations(chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11, fileOrganizationMigration11To12, com.example.androidmaiden.data.local.chatMigration12To13, com.example.androidmaiden.data.local.chatMigration13To14, com.example.androidmaiden.data.local.fileAppMigration14To15, com.example.androidmaiden.data.local.modelMigration15To16, com.example.androidmaiden.data.local.cleanMigration16To17, com.example.androidmaiden.data.local.cleanMigration17To18, com.example.androidmaiden.data.local.fileMigration18To19, com.example.androidmaiden.data.local.chatMigration19To20)
                    .build()
                try {
                    if (version == 19) {
                        val reply = assertNotNull(database.chatDao().getMessage("legacy-chat", 7))
                        assertEquals("Existing answer", reply.message)
                        assertNull(reply.runtimeModel)
                        assertFalse(reply.loopStopped)
                        assertTrue(database.chatDao().thinking("legacy-chat").first().isEmpty())
                    }
                    if (version >= 12) {
                        val old = database.chatDao().members("legacy-chat", 42).single()
                        assertEquals("one.png", old.name)
                        assertTrue(old.legacy!!.contentEquals(byteArrayOf(1, 2)))
                    }
                    val dao = database.fileMetadataDao()
                    if (version == 17) {
                        assertEquals("saved", dao.cleanReview()?.generation)
                        val row = dao.previousFindings().single()
                        assertEquals(!hasKeeperColumns, row.cached)
                        assertEquals(if (hasKeeperColumns) "verified" else null, row.keeperStamp)
                    } else assertNull(dao.cleanReview())
                    val document = assertNotNull(dao.metadata("/root/document.txt"))
                    assertEquals("document.txt", document.name)
                    assertEquals("Documents", document.category)
                    assertEquals("doc_code", document.subcategory)
                    assertEquals("Retain", dao.getAllTags().first().single().name)
                    assertEquals(listOf(1L), dao.tagIds("/root/document.txt"))
                    assertEquals("trashed.txt", dao.getAllTrashEntries().first().single().fileName)
                    dao.deleteByPath("/root/document.txt")
                    assertEquals(listOf(1L), dao.tagIds("/root/document.txt"))
                    val existingDirectory = dao.scanDirectory("/root")
                    assertEquals(if (version >= 10) 17L else null, existingDirectory?.lastSuccessfulAt)
                    assertNull(existingDirectory?.lastAttemptAt)
                    assertNull(existingDirectory?.verifiedEntries)
                    if (version >= 10) {
                        assertEquals("/root/staged.txt", dao.observeTray().first().single().path)
                        assertEquals("old-operation", dao.observeOperations().first().single().operation.id)
                    } else {
                        assertTrue(dao.observeTray().first().isEmpty())
                    }
                    assertEquals(if (version >= 11) listOf("existing-rule") else emptyList(),
                        dao.observeCleanupRules().first().map { it.id })
                    assertEquals(if (version == 11) FileDirtyDirectory("/root", true) else null, dao.dirtyDirectory("/root"))
                    assertTrue(dao.organizationRules().first().isEmpty())
                    if (version == 18) {
                        val draft = assertNotNull(dao.suggestionDraft())
                        assertEquals("legacy-token", draft.token)
                        assertNull(draft.filterTag)
                        assertEquals("/root/document.txt", dao.suggestionSelection().single().path)
                    } else assertNull(dao.suggestionDraft())
                    assertTrue(dao.observeRecycleBin().first().isEmpty())
                    dao.saveSetting(FileWorkspaceSetting("organize_folder", "/root"))
                    assertEquals("/root", dao.observeWorkspace().first().single().value)
                    val connection = BundledSQLiteDriver().open(file.path)
                    try {
                        for ((table, id) in listOf("ChatSession" to "'legacy-chat'", "todos" to "2")) {
                            val statement = connection.prepare("SELECT COUNT(*) FROM $table WHERE id=$id")
                            try {
                                assertTrue(statement.step())
                                assertEquals(1L, statement.getLong(0))
                            } finally {
                                statement.close()
                            }
                        }
                    } finally {
                        connection.close()
                    }
                } finally {
                    database.close()
                }
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    private fun createFixture(file: File, version: Int, hasKeeperColumns: Boolean) {
        val schema = File("schemas/com.example.androidmaiden.data.local.AppDatabase/$version.json")
        val exported = Json.parseToJsonElement(schema.readText()).jsonObject.getValue("database").jsonObject
        val connection = BundledSQLiteDriver().open(file.path)
        try {
            for (entry in exported.getValue("entities").jsonArray) {
                val table = entry.jsonObject
                val name = table.getValue("tableName").jsonPrimitive.content
                fun execute(sql: JsonElement) = connection.execSQL(sql.jsonPrimitive.content.replace("${'$'}{TABLE_NAME}", name))
                execute(table.getValue("createSql"))
                table["indices"]?.jsonArray.orEmpty().forEach { execute(it.jsonObject.getValue("createSql")) }
            }
            connection.execSQL("INSERT INTO file_metadata (path,name,isDirectory,lastModified,size,parentPath,metadataStatus,isFavorite,isTrash) VALUES ('/root/document.txt','document.txt',0,1,5,'/root',1,1,0)")
            connection.execSQL("INSERT INTO tags VALUES (1,'Retain','#ffffff')")
            connection.execSQL("INSERT INTO file_tag_xref VALUES ('/root/document.txt',1)")
            connection.execSQL("INSERT INTO trash_metadata VALUES ('/root/trashed.txt','/trash/trashed.txt',1,'trashed.txt',5,0)")
            connection.execSQL("INSERT INTO ChatSession (id,title,lastMessageAt,isPinned) VALUES ('legacy-chat','Keep',1,0)")
            if (version == 19) {
                connection.execSQL("INSERT INTO ChatMessageEntity (id,sessionId,message,sender,timestamp) " +
                    "VALUES (7,'legacy-chat','Existing answer','CHARACTER',1)")
            }
            connection.execSQL("INSERT INTO todos (id,text,isChecked,category,priority,createdAt,orderIndex,reminderFrequency) VALUES (2,'Keep me',0,'Home','HIGH',1,0,'ONCE')")
            if (version >= 12) {
                connection.execSQL("UPDATE file_metadata SET category='Documents',subcategory='doc_code'")
                connection.execSQL("INSERT INTO ChatAttachment VALUES (42,'legacy-chat','one.png','image/png',X'0102')")
                if (version >= 13) connection.execSQL("INSERT INTO AttachmentMember VALUES (42,0,'legacy-42','one.png','image/png',2,'PICKER',X'0102')")
                connection.execSQL("INSERT INTO ChatDraft (sessionId,text,selectionStart,selectionEnd,revision,attachmentId) VALUES ('legacy-chat','image',5,5,'old',42)")
            }
            if (version >= 10) {
                connection.execSQL("INSERT INTO file_scan_directories (path,volume,state,lastSuccessfulAt) VALUES ('/root','/root','Ready',17)")
                connection.execSQL("INSERT INTO file_tray (path,name,size,stamp,addedAt,issue) VALUES ('/root/staged.txt','staged.txt',4,'stamp',18,NULL)")
                connection.execSQL("INSERT INTO file_operations (id,kind,startedAt) VALUES ('old-operation','Copy',19)")
            }
            if (version >= 11) {
                connection.execSQL("INSERT INTO cleanup_rules VALUES ('existing-rule','App','com.example.app',NULL)")
                connection.execSQL("INSERT INTO file_scan_runs VALUES ('ongoing','/root',1,20,NULL,'Running')")
            }
            if (version == 18) {
                connection.execSQL("""INSERT INTO file_suggestion_draft
                    (id,ruleId,revision,search,evaluatedAt,token) VALUES (0,'legacy',2,'',42,'legacy-token')""")
                connection.execSQL("""INSERT INTO file_suggestion_selection
                    (draftId,path,name,bytes,stamp) VALUES (0,'/root/document.txt','document.txt',4,'stamp')""")
            }
            if (version == 17) {
                connection.execSQL("INSERT INTO CleanReview VALUES ('all','saved',42,'Ready',0,180,1,'{}')")
                connection.execSQL("""INSERT INTO CleanRow
                    (path,generation,volume,reason,name,bytes,modified,directory,tagged,ownedCache,managed,cached)
                    VALUES ('/root/a','saved','primary','Duplicate','a',1,42,0,0,0,0,0)""")
                if (hasKeeperColumns) {
                    connection.execSQL("ALTER TABLE CleanRow ADD COLUMN keeperStamp TEXT")
                    connection.execSQL("ALTER TABLE CleanRow ADD COLUMN keeperVolume TEXT")
                    connection.execSQL("UPDATE CleanRow SET keeperStamp='verified', keeperVolume='primary'")
                }
            }
            connection.execSQL("PRAGMA user_version = $version")
        } finally {
            connection.close()
        }
    }
}
