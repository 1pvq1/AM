@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.screens.todo

import androidx.room.*
import androidx.lifecycle.*
import androidx.sqlite.driver.bundled.*
import com.example.androidmaiden.core.experimental.time.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.data.local.AppDatabase
import com.example.androidmaiden.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.*
import kotlin.test.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class TodoViewModelTest {
    private val now = Instant.parse("2026-05-04T10:00:00Z")
    private val clock = object : TimeProvider {
        /** Returns a fixed completion and scheduling time. */
        override fun now() = now
        /** Returns the same time in epoch milliseconds. */
        override fun nowMillis() = now.toEpochMilliseconds()
        /** Offsets the fixed time by the requested number of milliseconds. */
        override fun nowPlus(offsetMillis: Long) = Instant.fromEpochMilliseconds(nowMillis() + offsetMillis)
    }

    /** Failed quick-add keeps its draft and home results remain independent of screen filters. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun viewModelKeepsDraftAndIndependentHomeResults() = runTest {
        val db = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        try {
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
        } finally {
            db.close()
        }
    }
}
