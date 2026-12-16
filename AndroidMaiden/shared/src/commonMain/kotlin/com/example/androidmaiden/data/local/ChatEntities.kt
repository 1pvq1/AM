package com.example.androidmaiden.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity
data class ChatFolder(@PrimaryKey val id: String, val name: String)

@Entity(
    foreignKeys = [ForeignKey(
        entity = ChatSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class ChatDraft(
    @PrimaryKey val sessionId: String,
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val revision: String,
    val attachmentId: Long? = null,
    val audioKey: String? = null,
    val audioIntent: String? = null,
    val audioInstruction: String? = null
)

@Entity(
    foreignKeys = [ForeignKey(
        entity = ChatSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId")]
)
data class ChatAttachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val name: String,
    val mimeType: String,
    val bytes: ByteArray
)
