@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.data.local

import androidx.room.migration.*
import androidx.sqlite.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.usecase.*
import kotlinx.datetime.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlin.time.Clock

/** Upgrades existing due dates, checklist steps, tags, and reminder jobs without dropping task rows. */
val todoMigration6To7 = object : Migration(6, 7) {
    /** Backfills calendar dates and creates an outbox for migrating existing reminder work. */
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE todos ADD COLUMN dueDay TEXT")
        connection.execSQL("ALTER TABLE todos ADD COLUMN tagsJson TEXT")
        connection.execSQL("ALTER TABLE todos ADD COLUMN stepsJson TEXT")
        connection.execSQL("ALTER TABLE todos ADD COLUMN reminderZone TEXT")
        connection.execSQL("ALTER TABLE todos ADD COLUMN deletedAt INTEGER")
        connection.execSQL("ALTER TABLE todos ADD COLUMN deletionToken TEXT")
        connection.execSQL("ALTER TABLE todos ADD COLUMN recurrence TEXT NOT NULL DEFAULT 'NONE'")
        connection.execSQL("ALTER TABLE todos ADD COLUMN nextOccurrenceCreated INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE todos ADD COLUMN reminderRevision INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE todos ADD COLUMN nextReminderAt INTEGER")
        connection.execSQL(
            "CREATE TABLE todo_reminder_changes (taskId INTEGER NOT NULL PRIMARY KEY, revision INTEGER NOT NULL, triggerMillis INTEGER)"
        )
        val zone = TimeZone.currentSystemDefault()
        val now = Clock.System.now()
        connection.prepare(
            "SELECT id, dueDate, tagsString, subtasksRaw, reminderTime, reminderFrequency, isChecked FROM todos"
        ).use { read ->
            connection.prepare(
                "UPDATE todos SET dueDay = ?, tagsJson = ?, stepsJson = ?, reminderZone = ?, reminderRevision = ?, nextReminderAt = ? WHERE id = ?"
            ).use { update ->
                connection.prepare(
                    "INSERT INTO todo_reminder_changes (taskId, revision, triggerMillis) VALUES (?, 1, ?)"
                ).use { schedule ->
                    while (read.step()) {
                        val id = read.getLong(0)
                        val hasReminder = !read.isNull(4)
                        val dueDay = if (read.isNull(1)) null else
                            Instant.fromEpochMilliseconds(read.getLong(1)).toLocalDateTime(zone).date.toString()
                        val trigger = if (!hasReminder || read.getLong(6) != 0L) null else {
                            val frequency = ReminderFrequency.entries.firstOrNull { !read.isNull(5) && it.name == read.getText(5) }
                                ?: ReminderFrequency.ONCE
                            val settings = ReminderSettings(Instant.fromEpochMilliseconds(read.getLong(4)), frequency, zone.id)
                            TodoCalendar.nextReminder(settings, now)?.toEpochMilliseconds()
                        }
                        update.bindNullableText(1, dueDay)
                        update.bindText(2, Json.encodeToString(TodoLegacyFields.tags(read.nullableText(2))))
                        update.bindText(3, Json.encodeToString(TodoLegacyFields.steps(read.nullableText(3))))
                        update.bindNullableText(4, zone.id.takeIf { hasReminder })
                        update.bindLong(5, if (hasReminder) 1 else 0)
                        update.bindNullableLong(6, trigger)
                        update.bindLong(7, id)
                        update.step()
                        update.reset()
                        if (hasReminder) {
                            schedule.bindLong(1, id)
                            schedule.bindNullableLong(2, trigger)
                            schedule.step()
                            schedule.reset()
                        }
                    }
                }
            }
        }
    }
}

/** Upgrades version 7 to 8 adding groupName and subTopic columns to todos table. */
val todoMigration7To8 = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE todos ADD COLUMN groupName TEXT DEFAULT NULL")
        connection.execSQL("ALTER TABLE todos ADD COLUMN subTopic TEXT DEFAULT NULL")
    }
}

/** Reads nullable legacy text without converting SQL NULL to an empty value. */
private fun SQLiteStatement.nullableText(index: Int): String? = if (isNull(index)) null else getText(index)

/** Binds a nullable migration field as text. */
private fun SQLiteStatement.bindNullableText(index: Int, value: String?) {
    if (value == null) bindNull(index) else bindText(index, value)
}

/** Binds a nullable migration field as an integer. */
private fun SQLiteStatement.bindNullableLong(index: Int, value: Long?) {
    if (value == null) bindNull(index) else bindLong(index, value)
}
