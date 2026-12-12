package com.example.androidmaiden.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val fileWorkspaceMigration9To10 = object : Migration(9, 10) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE file_tag_xref_new (path TEXT NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY(path, tagId), FOREIGN KEY(tagId) REFERENCES tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        connection.execSQL("INSERT INTO file_tag_xref_new (path, tagId) SELECT path, tagId FROM file_tag_xref")
        connection.execSQL("DROP TABLE file_tag_xref")
        connection.execSQL("ALTER TABLE file_tag_xref_new RENAME TO file_tag_xref")
        connection.execSQL("CREATE INDEX index_file_tag_xref_tagId ON file_tag_xref(tagId)")

        connection.execSQL("CREATE TABLE file_scan_volumes (path TEXT NOT NULL PRIMARY KEY, state TEXT NOT NULL, finishedAt INTEGER, lastSuccessfulAt INTEGER)")
        connection.execSQL("CREATE TABLE file_scan_directories (path TEXT NOT NULL PRIMARY KEY, volume TEXT NOT NULL, state TEXT NOT NULL, lastSuccessfulAt INTEGER)")
        connection.execSQL("CREATE INDEX index_file_scan_directories_volume ON file_scan_directories(volume)")
        connection.execSQL("CREATE TABLE file_workspace (`key` TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)")
        connection.execSQL("CREATE TABLE file_tray (path TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, size INTEGER NOT NULL, stamp TEXT NOT NULL, addedAt INTEGER NOT NULL, issue TEXT)")
        connection.execSQL("CREATE TABLE file_operations (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, startedAt INTEGER NOT NULL)")
        connection.execSQL("""
            CREATE TABLE file_operation_items (
                id TEXT NOT NULL PRIMARY KEY, operationId TEXT NOT NULL, source TEXT NOT NULL,
                destination TEXT, sourceStamp TEXT NOT NULL, destinationStamp TEXT,
                overwrittenStamp TEXT, backupStamp TEXT, state TEXT NOT NULL, issue TEXT,
                sourceTags TEXT NOT NULL, previousDestinationTags TEXT NOT NULL, appliedTags TEXT NOT NULL,
                FOREIGN KEY(operationId) REFERENCES file_operations(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        connection.execSQL("CREATE INDEX index_file_operation_items_operationId ON file_operation_items(operationId)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_file_metadata_parentPath ON file_metadata(parentPath)")
    }
}
