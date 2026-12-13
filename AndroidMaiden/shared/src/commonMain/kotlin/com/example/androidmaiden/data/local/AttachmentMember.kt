package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

// A draft and every message version reference immutable, ordered attachment sets.
@Entity(primaryKeys = ["setId", "position"], foreignKeys = [
    ForeignKey(entity = ChatAttachment::class, parentColumns = ["id"], childColumns = ["setId"],
        onDelete = ForeignKey.CASCADE)
])
data class AttachmentMember(
    val setId: Long,
    val position: Int,
    val key: String,
    val name: String,
    val mime: String,
    val size: Long,
    val source: String,
    val legacy: ByteArray? = null
)

val chatMigration12To13 = object : Migration(12, 13) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""
            CREATE TABLE AttachmentMember (
                setId INTEGER NOT NULL, position INTEGER NOT NULL, `key` TEXT NOT NULL,
                name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, source TEXT NOT NULL,
                legacy BLOB, PRIMARY KEY(setId, position),
                FOREIGN KEY(setId) REFERENCES ChatAttachment(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        connection.execSQL("""
            INSERT INTO AttachmentMember
            SELECT id, 0, 'legacy-' || id, name, mimeType, length(bytes), 'PICKER', bytes FROM ChatAttachment
        """.trimIndent())
    }
}
