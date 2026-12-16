package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Entity(
    primaryKeys = ["replyId", "position"],
    foreignKeys = [ForeignKey(entity = ChatMessageEntity::class, parentColumns = ["id"],
        childColumns = ["replyId"], onDelete = ForeignKey.CASCADE)]
)
data class SavedAudioSegment(
    val replyId: Long,
    val position: Int,
    val attachmentKey: String,
    val startMillis: Long,
    val endMillis: Long,
    val text: String,
    val complete: Boolean
)

val chatMigration13To14 = object : Migration(13, 14) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE ChatDraft ADD COLUMN audioKey TEXT")
        connection.execSQL("ALTER TABLE ChatDraft ADD COLUMN audioIntent TEXT")
        connection.execSQL("ALTER TABLE ChatDraft ADD COLUMN audioInstruction TEXT")
        connection.execSQL("ALTER TABLE ChatMessageEntity ADD COLUMN audioIntent TEXT")
        connection.execSQL("""
            CREATE TABLE SavedAudioSegment (
                replyId INTEGER NOT NULL, position INTEGER NOT NULL, attachmentKey TEXT NOT NULL,
                startMillis INTEGER NOT NULL, endMillis INTEGER NOT NULL, text TEXT NOT NULL,
                complete INTEGER NOT NULL, PRIMARY KEY(replyId, position),
                FOREIGN KEY(replyId) REFERENCES ChatMessageEntity(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
    }
}
