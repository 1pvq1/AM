@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.lifecycle.*
import androidx.sqlite.*
import androidx.sqlite.driver.bundled.*
import com.example.androidmaiden.core.experimental.time.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.viewmodel.*
import com.example.androidmaiden.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.*
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Exercises the production Room schema and repository on a real SQLite file. */
class TodoPersistenceTest {
    private val now = Instant.parse("2026-05-04T10:00:00Z")
    private val clock = object : TimeProvider {
        /** Returns a fixed completion and scheduling time. */
        override fun now() = now
        /** Returns the same time in epoch milliseconds. */
        override fun nowMillis() = now.toEpochMilliseconds()
        /** Offsets the fixed time by the requested number of milliseconds. */
        override fun nowPlus(offsetMillis: Long) = Instant.fromEpochMilliseconds(nowMillis() + offsetMillis)
    }

    /** Upgrades actual v5 and v6 table layouts while retaining unrelated records and raw legacy text. */
    @Test
    fun migratesExistingDatabases() = runBlocking {
        for (version in listOf(5, 6)) {
            withDatabase(version) { db, path ->
                val row = assertNotNull(db.todoDao().getTodoById(17))
                val item = row.toDomain()
                assertEquals("Legacy task", item.text)
                assertEquals(now.toLocalDateTime(TimeZone.currentSystemDefault()).date, item.dueDate)
                assertEquals(listOf(17L), db.todoDao().observeReminderChanges().first().map { it.taskId })
                if (version == 6) {
                    assertEquals(listOf("Home", "Urgent"), item.tags)
                    assertEquals(listOf(Subtask("one", "Compare | verify\nresults", true)), item.subtasks)
                    assertEquals("one|Compare | verify\nresults|true", row.subtasksRaw)
                }

                val connection = BundledSQLiteDriver().open(path)
                try {
                    connection.prepare("SELECT title FROM ChatSession WHERE id = 'legacy-chat'").use {
                        assertTrue(it.step())
                        assertEquals("Existing chat", it.getText(0))
                    }
                    connection.prepare("SELECT name FROM file_metadata WHERE path = 'legacy-file'").use {
                        assertTrue(it.step())
                        assertEquals("Existing file", it.getText(0))
                    }
                } finally {
                    connection.close()
                }
            }
        }
    }

    /** Applies stale editor changes without undoing checklist progress or completing its parent. */
    @Test
    fun mergesEditsWithChecklistProgress() = runBlocking {
        withDatabase { db, _ ->
            val repository = TodoRepositoryImpl(db.todoDao(), clock)
            val id = repository.add(TodoItem(text = "Original", createdAt = now, subtasks = listOf(Subtask("step", "Old"))))
            val original = assertNotNull(repository.find(id))
            repository.setStepCompleted(id, "step", true)
            repository.edit(original, original.copy(text = "Edited", subtasks = listOf(Subtask("step", "New | title\nline"))))
            val edited = assertNotNull(repository.find(id))
            assertEquals("Edited", edited.text)
            assertEquals(listOf(Subtask("step", "New | title\nline", true)), edited.subtasks)
            assertFalse(edited.isChecked)
            assertNull(edited.completedAt)
        }
    }

    /** Repeated and concurrent completion produce exactly one successor with freshly reset steps. */
    @Test
    fun completionCreatesOnlyOneRecurringOccurrence() = runBlocking {
        withDatabase { db, _ ->
            val repository = TodoRepositoryImpl(db.todoDao(), clock)
            val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val id = repository.add(TodoItem(text = "Repeat", createdAt = now, dueDate = today,
                recurrence = TodoRecurrence.WEEKLY, subtasks = listOf(Subtask("step", "Review", true))))
            coroutineScope {
                repeat(8) { launch { repository.setCompleted(id, true) } }
            }
            repository.setCompleted(id, false)
            repository.setCompleted(id, true)
            val tasks = repository.observeTasks().first()
            assertEquals(2, tasks.size)
            assertEquals(now, tasks.single { it.id == id }.completedAt)
            val next = tasks.single { it.id != id }
            assertEquals(today.plus(7, DateTimeUnit.DAY), next.dueDate)
            assertFalse(next.subtasks.single().isCompleted)
        }
    }

    /** Cancellation and restore each persist scheduling state, including after a stale acknowledgement. */
    @Test
    fun undoAndPermanentDeletionKeepReminderChangesConsistent() = runBlocking {
        withDatabase { db, _ ->
            val dao = db.todoDao()
            val repository = TodoRepositoryImpl(dao, clock)
            val trigger = clock.nowPlus(3_600_000)
            val id = repository.add(TodoItem(text = "Remind me", createdAt = now,
                reminderSettings = ReminderSettings(trigger, ReminderFrequency.ONCE)))
            val scheduled = dao.observeReminderChanges().first().single()
            assertEquals(trigger.toEpochMilliseconds(), scheduled.triggerMillis)
            val firstDeletion = repository.trash(id)
            assertNull(dao.observeReminderChanges().first().single().triggerMillis)
            repository.restore(id)
            val secondDeletion = repository.trash(id)
            repository.undo(firstDeletion)
            assertNotNull(repository.find(id)?.deletedAt)
            repository.undo(secondDeletion)
            assertNull(repository.find(id)?.deletedAt)
            val restored = dao.observeReminderChanges().first().single()
            assertEquals(trigger.toEpochMilliseconds(), restored.triggerMillis)
            dao.acknowledgeReminderChange(id, scheduled.revision, scheduled.triggerMillis)
            assertEquals(restored, dao.observeReminderChanges().first().single())
            dao.finishReminder(id, scheduled.revision, trigger.toEpochMilliseconds(), null)
            assertEquals(trigger.toEpochMilliseconds(), dao.getTodoById(id)?.nextReminderAt)
            repository.setCompleted(id, true)
            assertEquals(listOf(id), repository.trashCompleted().ids)
            repository.purge(id)
            assertNull(repository.find(id))
            assertNull(dao.observeReminderChanges().first().single().triggerMillis)
        }
    }

    /** Applies calendar views independently of the home query and combines all selected tags. */
    @Test
    fun calendarViewsAndTags() = runBlocking {
        withDatabase { db, _ ->
            val query = GetTodosUseCase(TodoRepositoryImpl(db.todoDao(), clock))
            val today = LocalDate(2026, 5, 4)
            val base = TodoItem(text = "Base", createdAt = now)
            val items = listOf(
                base.copy(id = 1, dueDate = today.plus(-1, DateTimeUnit.DAY)),
                base.copy(id = 2, dueDate = today, tags = listOf("Home", "Urgent")),
                base.copy(id = 3, dueDate = today.plus(7, DateTimeUnit.DAY), tags = listOf("Home")),
                base.copy(id = 4, dueDate = today.plus(8, DateTimeUnit.DAY)),
                base.copy(id = 5, dueDate = today, isChecked = true),
                base.copy(id = 6, dueDate = today, deletedAt = now)
            )
            assertEquals(listOf(1L), query.filter(items, TodoQuery(filter = TodoFilter.OVERDUE), today).map { it.id })
            assertEquals(listOf(2L), query.filter(items, TodoQuery(filter = TodoFilter.TODAY), today).map { it.id })
            assertEquals(listOf(3L), query.filter(items, TodoQuery(filter = TodoFilter.UPCOMING), today).map { it.id })
            assertEquals(listOf(2L), query.filter(items, TodoQuery(tags = setOf("home", "urgent")), today).map { it.id })
            assertEquals(listOf(1L, 2L, 3L), query.home(items, today).map { it.id })
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            assertTrue(query.filter(items, TodoQuery(filter = TodoFilter.TODAY), tomorrow).isEmpty())
        }
    }

    /** Failed quick-add keeps its draft and home results remain independent of screen filters. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun viewModelKeepsDraftAndIndependentHomeResults() = runTest {
        withDatabase { db, _ ->
            val day = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val persisted = TodoItem(id = 7, text = "Home task", createdAt = now, dueDate = day)
            val repository = object : TodoRepository by TodoRepositoryImpl(db.todoDao(), clock) {
                /** Provides a deterministic task snapshot. */
                override fun observeTasks() = flowOf(listOf(persisted))

                /** Simulates a write failure before any task changes. */
                override suspend fun add(item: TodoItem): Long = error("Storage unavailable")
            }
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val model = TodoViewModel(repository, GetTodosUseCase(repository), clock, UnsupportedTodoReminderScheduler)
            val screen = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect() }
            val home = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.homeState.collect() }
            try {
                model.onSearchQueryChanged("Hidden from screen")
                model.onNewTextChanged("Unsent draft")
                model.onDueDateChanged(day)
                model.addItem()
                runCurrent()
                assertTrue(model.uiState.value.items.isEmpty())
                assertEquals(listOf(persisted), model.homeState.value.items)
                assertEquals("Unsent draft", model.uiState.value.draft.text)
                assertEquals(day, model.uiState.value.draft.dueDate)
                assertEquals("Couldn't add task.", model.uiState.value.error)
                assertFalse(model.uiState.value.isSaving)
            } finally {
                screen.cancelAndJoin()
                home.cancelAndJoin()
                model.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
                Dispatchers.resetMain()
            }
        }
    }

    /** Creates an isolated file and opens it through the real Room migration chain. */
    private suspend fun withDatabase(version: Int? = null, action: suspend (AppDatabase, String) -> Unit) {
        val directory = Files.createTempDirectory("maiden-todo-test-").toFile()
        val path = directory.resolve("fixture.db").absolutePath
        try {
            if (version != null) createLegacyFixture(path, version)
            val db = Room.databaseBuilder<AppDatabase>(path, factory = ::AppDatabase_Impl)
                .setDriver(BundledSQLiteDriver())
                .addMigrations(AppDatabase.MIGRATION_5_6, todoMigration6To7)
                .build()
            try {
                action(db, path)
            } finally {
                db.close()
            }
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    /** Builds a file using the task and unrelated table definitions emitted by Room for v5. */
    private fun createLegacyFixture(path: String, version: Int) {
        val connection = BundledSQLiteDriver().open(path)
        try {
            for (statement in TODO_V5_SCHEMA) {
                val sql = if (version == 6 && statement.startsWith("CREATE TABLE IF NOT EXISTS `todos`")) {
                    statement.dropLast(1) + ", description TEXT, tagsString TEXT, completedAt INTEGER, subtasksRaw TEXT, orderIndex INTEGER NOT NULL)"
                } else statement
                connection.execSQL(sql)
            }
            connection.execSQL("INSERT INTO ChatSession VALUES ('legacy-chat', 'Existing chat', 1, NULL, 0)")
            connection.execSQL("INSERT INTO file_metadata (path, name, isDirectory, lastModified, size, parentPath, metadataStatus, isFavorite, isTrash) VALUES ('legacy-file', 'Existing file', 0, 1, 2, '', 0, 0, 0)")
            connection.execSQL("INSERT INTO todos (id, text, isChecked, category, priority, dueDate, reminderTime, reminderFrequency, createdAt${if (version == 6) ", orderIndex" else ""}) VALUES (17, 'Legacy task', 0, 'Home', 'HIGH', ${now.toEpochMilliseconds()}, 1999999999999, 'ONCE', 1${if (version == 6) ", 0" else ""})")
            if (version == 6) {
                connection.prepare("UPDATE todos SET tagsString = ?, subtasksRaw = ? WHERE id = 17").use {
                    it.bindText(1, "Home,Urgent")
                    it.bindText(2, "one|Compare | verify\nresults|true")
                    it.step()
                }
            }
            connection.execSQL("PRAGMA user_version = $version")
        } finally {
            connection.close()
        }
    }
}
