package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.room.migration.*
import androidx.sqlite.*

/** One restart-safe JSON manifest per immutable model revision and entry point. */
@Entity
data class ModelRecord(@PrimaryKey val id: String, val manifest: String)

@Dao
interface ModelDao {
    /** Restores jobs in insertion order. */
    @Query("SELECT * FROM ModelRecord ORDER BY rowid")
    suspend fun records(): List<ModelRecord>

    /** Replaces a complete checkpoint atomically. */
    @Upsert
    suspend fun save(record: ModelRecord)
}

val modelMigration15To16 = object : Migration(15, 16) {
    /** Adds the download journal without modifying chat or file tables. */
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS ModelRecord (id TEXT NOT NULL PRIMARY KEY, manifest TEXT NOT NULL)")
    }
}
