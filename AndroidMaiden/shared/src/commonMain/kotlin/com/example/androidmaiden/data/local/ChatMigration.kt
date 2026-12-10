package com.example.androidmaiden.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val chatMigration8To9 = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        with(connection) {
            execSQL("CREATE TABLE ChatFolder (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            execSQL("ALTER TABLE ChatSession ADD COLUMN folderId TEXT REFERENCES ChatFolder(id) ON DELETE SET NULL")
            execSQL("CREATE INDEX index_ChatSession_folderId ON ChatSession(folderId)")
            execSQL("ALTER TABLE ChatSession ADD COLUMN activeMessageId INTEGER")
            execSQL("ALTER TABLE ChatSession ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            execSQL("ALTER TABLE ChatSession ADD COLUMN titleLocked INTEGER NOT NULL DEFAULT 0")
            execSQL("ALTER TABLE ChatSession ADD COLUMN titleRevision INTEGER NOT NULL DEFAULT 0")
            execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN parentMessageId INTEGER")
            execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETE'")
            execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN attachmentId INTEGER")
            execSQL("CREATE INDEX index_ChatMessageEntity_sessionId_parentMessageId ON ChatMessageEntity(sessionId, parentMessageId)")
            execSQL("""
                WITH predecessors AS MATERIALIZED (
                    SELECT id, lag(id) OVER (PARTITION BY sessionId ORDER BY timestamp, id) AS parent
                    FROM ChatMessageEntity
                )
                UPDATE ChatMessageEntity
                SET parentMessageId = (SELECT parent FROM predecessors WHERE predecessors.id = ChatMessageEntity.id)
            """.trimIndent())
            execSQL("""
                UPDATE ChatSession SET activeMessageId = (
                    SELECT id FROM ChatMessageEntity WHERE sessionId = ChatSession.id
                    ORDER BY timestamp DESC, id DESC LIMIT 1
                )
            """.trimIndent())
            execSQL("""
                CREATE TABLE ChatDraft (
                    sessionId TEXT NOT NULL PRIMARY KEY, text TEXT NOT NULL, selectionStart INTEGER NOT NULL,
                    selectionEnd INTEGER NOT NULL, revision TEXT NOT NULL, attachmentId INTEGER,
                    FOREIGN KEY (sessionId) REFERENCES ChatSession(id) ON DELETE CASCADE
                )
            """.trimIndent())
            execSQL("""
                CREATE TABLE ChatAttachment (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId TEXT NOT NULL,
                    name TEXT NOT NULL, mimeType TEXT NOT NULL, bytes BLOB NOT NULL,
                    FOREIGN KEY (sessionId) REFERENCES ChatSession(id) ON DELETE CASCADE
                )
            """.trimIndent())
            execSQL("CREATE INDEX index_ChatAttachment_sessionId ON ChatAttachment(sessionId)")
        }
    }
}
