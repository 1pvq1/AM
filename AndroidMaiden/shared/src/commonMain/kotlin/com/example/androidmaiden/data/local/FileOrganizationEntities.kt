package com.example.androidmaiden.data.local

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
    val token: String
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
