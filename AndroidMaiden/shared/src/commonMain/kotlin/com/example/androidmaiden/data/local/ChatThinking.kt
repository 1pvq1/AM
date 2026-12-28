package com.example.androidmaiden.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Entity(primaryKeys = ["sessionId", "modelId"], foreignKeys = [
    ForeignKey(entity = ChatSession::class, parentColumns = ["id"], childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE)
])
data class ChatThinking(val sessionId: String, val modelId: String, val mode: String, val budget: Int)

val chatMigration19To20 = object : Migration(19, 20) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""CREATE TABLE IF NOT EXISTS ChatThinking (
            sessionId TEXT NOT NULL, modelId TEXT NOT NULL, mode TEXT NOT NULL, budget INTEGER NOT NULL,
            PRIMARY KEY(sessionId, modelId), FOREIGN KEY(sessionId) REFERENCES ChatSession(id) ON DELETE CASCADE)""")
        connection.execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN runtimeModel TEXT")
        connection.execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN loopStopped INTEGER NOT NULL DEFAULT 0")
    }
}
