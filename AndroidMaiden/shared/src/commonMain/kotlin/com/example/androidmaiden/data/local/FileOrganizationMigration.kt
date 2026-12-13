package com.example.androidmaiden.data.local

import androidx.room.migration.Migration
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.domain.model.FileItem
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val fileOrganizationMigration11To12 = object : Migration(11, 12) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE file_metadata ADD COLUMN category TEXT NOT NULL DEFAULT 'Other'")
        val categories = FileTypeUtils.categoryExtensions.entries.joinToString(" ") { (category, extensions) ->
            val matches = extensions.joinToString(" OR ") { "lower(name) LIKE '%.$it'" }
            "WHEN $matches THEN '$category'"
        }
        connection.execSQL("UPDATE file_metadata SET category = CASE $categories ELSE 'Other' END WHERE isDirectory = 0")
        connection.execSQL("ALTER TABLE file_metadata ADD COLUMN subcategory TEXT NOT NULL DEFAULT ''")
        fillSubcategories(connection)
        connection.execSQL("CREATE INDEX index_file_metadata_category_path ON file_metadata(category, path)")
        connection.execSQL("ALTER TABLE file_operations ADD COLUMN ruleId TEXT")
        connection.execSQL("ALTER TABLE file_operations ADD COLUMN ruleName TEXT")
        connection.execSQL("ALTER TABLE file_tray ADD COLUMN stagingOperationId TEXT")
        connection.execSQL("""
            CREATE TABLE file_organization_rules (
                id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, folder TEXT, category TEXT,
                minimumBytes INTEGER, minimumDays INTEGER, revision INTEGER NOT NULL
            )
        """.trimIndent())
        connection.execSQL("""
            CREATE TABLE file_suggestion_draft (
                id INTEGER NOT NULL PRIMARY KEY, ruleId TEXT NOT NULL, revision INTEGER NOT NULL,
                scope TEXT, category TEXT, subcategory TEXT, search TEXT NOT NULL, evaluatedAt INTEGER NOT NULL, token TEXT NOT NULL
            )
        """.trimIndent())
        connection.execSQL("""
            CREATE TABLE file_suggestion_selection (
                draftId INTEGER NOT NULL, path TEXT NOT NULL, name TEXT NOT NULL, bytes INTEGER NOT NULL,
                stamp TEXT NOT NULL, PRIMARY KEY(draftId, path),
                FOREIGN KEY(draftId) REFERENCES file_suggestion_draft(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        connection.execSQL("CREATE TABLE file_dirty_directories (path TEXT NOT NULL PRIMARY KEY, recursive INTEGER NOT NULL)")
        connection.execSQL("""
            INSERT INTO file_dirty_directories (path, recursive)
            SELECT scope, MAX(recursive) FROM file_scan_runs WHERE state = 'Running' GROUP BY scope
        """.trimIndent())
    }
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun fillSubcategories(connection: SQLiteConnection) {
    val select = connection.prepare("""
        SELECT path, name, category, duration, artist FROM file_metadata
        WHERE path > ? AND isDirectory = 0 AND category != 'Other' ORDER BY path LIMIT 500
    """.trimIndent())
    try {
        val update = connection.prepare("UPDATE file_metadata SET subcategory = ? WHERE path = ?")
        try {
            var after = ""
            while (true) {
                select.bindText(1, after)
                val rows = buildList {
                    while (select.step()) {
                        val path = select.getText(0)
                        val file = FileItem(path, select.getText(1), false, 0, 0, "",
                            duration = if (select.isNull(3)) null else select.getLong(3),
                            artist = if (select.isNull(4)) null else select.getText(4))
                        add(path to FileTypeUtils.subcategory(select.getText(2), file))
                    }
                }
                select.reset()
                if (rows.isEmpty()) break
                for ((path, category) in rows) {
                    update.bindText(1, category)
                    update.bindText(2, path)
                    update.step()
                    update.reset()
                }
                after = rows.last().first
            }
        } finally {
            update.close()
        }
    } finally {
        select.close()
    }
}
