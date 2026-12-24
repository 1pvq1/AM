package com.example.androidmaiden.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(tableName = "file_organization_rules")
data class FileOrganizationRule(
    @PrimaryKey val id: String,
    val name: String,
    val folder: String?,
    val category: String?,
    val minimumBytes: Long?,
    val minimumDays: Int?,
    val revision: Long
)

@Entity(tableName = "file_suggestion_draft")
data class FileSuggestionDraft(
    @PrimaryKey val id: Int = 0,
    val ruleId: String,
    val revision: Long,
    val scope: String?,
    val category: String?,
    val subcategory: String?,
    val search: String,
    val evaluatedAt: Long,
    val token: String,
    val filterTag: Long? = null,
    val filterAfter: Long? = null,
    val filterMinimum: Long? = null,
    val filterType: String? = null
)

@Entity(
    tableName = "file_suggestion_selection",
    primaryKeys = ["draftId", "path"],
    foreignKeys = [ForeignKey(
        entity = FileSuggestionDraft::class,
        parentColumns = ["id"],
        childColumns = ["draftId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class FileSuggestionSelection(
    val draftId: Int = 0,
    val path: String,
    val name: String,
    val bytes: Long,
    val stamp: String
)

@Entity(tableName = "file_dirty_directories")
data class FileDirtyDirectory(@PrimaryKey val path: String, val recursive: Boolean)

val fileMigration18To19 = object : Migration(18, 19) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_file_metadata_size_path ON file_metadata(size, path)")
        connection.execSQL("ALTER TABLE file_suggestion_draft ADD COLUMN filterTag INTEGER")
        connection.execSQL("ALTER TABLE file_suggestion_draft ADD COLUMN filterAfter INTEGER")
        connection.execSQL("ALTER TABLE file_suggestion_draft ADD COLUMN filterMinimum INTEGER")
        connection.execSQL("ALTER TABLE file_suggestion_draft ADD COLUMN filterType TEXT")
    }
}
