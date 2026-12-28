package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

/**
 * The Room database for the application storing file metadata, tags, chat history, and to-do items.
 */
@Database(
    entities = [
        ModelRecord::class, AppSummary::class,
        AppAssociation::class,
        AppScan::class,
        FileMetadata::class, 
        Tag::class, 
        FileTagXRef::class, 
        TrashEntry::class,
        FileScanVolume::class,
        FileScanDirectory::class,
        FileWorkspaceSetting::class,
        FileTrayEntry::class,
        FileOperation::class,
        FileOperationItem::class,
        FileOrganizationRule::class,
        FileSuggestionDraft::class,
        FileSuggestionSelection::class,
        FileDirtyDirectory::class,
        FileScanRun::class,
        CleanReview::class,
        CleanRow::class,
        CleanupRule::class,
        CleanupFingerprint::class,
        RecycleEntry::class,
        ChatSession::class, ChatThinking::class,
        ChatMessageEntity::class,
        ChatFolder::class,
        ChatDraft::class,
        ChatAttachment::class,
        AttachmentMember::class,
        SavedAudioSegment::class,
        TodoEntity::class,
        TodoReminderChange::class,
    ],
    version = 20,
    exportSchema = true,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    /** Returns the persistent model queue. */
    abstract fun modelDao(): ModelDao
    /**
     * Provides access to the file metadata DAO.
     */
    abstract fun fileMetadataDao(): FileMetadataDao

    /**
     * Provides access to the chat DAO.
     */
    abstract fun chatDao(): ChatDao

    /**
     * Provides access to the todo DAO.
     */
    abstract fun todoDao(): TodoDao

    companion object {
        /**
         * Migration logic from database version 2 to 3 adding isPinned column to ChatSession.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE ChatSession ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Migration logic from database version 5 to 6 adding new fields to todos table.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE todos ADD COLUMN description TEXT DEFAULT NULL")
                connection.execSQL("ALTER TABLE todos ADD COLUMN tagsString TEXT DEFAULT NULL")
                connection.execSQL("ALTER TABLE todos ADD COLUMN completedAt INTEGER DEFAULT NULL")
                connection.execSQL("ALTER TABLE todos ADD COLUMN subtasksRaw TEXT DEFAULT NULL")
                connection.execSQL("ALTER TABLE todos ADD COLUMN orderIndex INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
