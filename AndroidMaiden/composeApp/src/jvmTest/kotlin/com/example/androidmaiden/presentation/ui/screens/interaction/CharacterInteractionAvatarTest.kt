package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import com.example.androidmaiden.data.local.ChatDao
import com.example.androidmaiden.data.local.ChatMessageEntity
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.data.repository.ChatRepository
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.service.LlmService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterInteractionAvatarTest {
    @Test
    fun avatarWaitsForNonblankTextAndReturnsToIdleAfterSaving() = runTest {
        val reply = flow {
            delay(100)
            emit(" ")
            delay(100)
            emit("Hello")
            delay(100)
            emit(" there")
        }
        withChat(reply) { model, dao ->
            assertEquals(ChatViewMode.REGULAR, model.viewMode)
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            model.sendPrompt()
            assertEquals(AvatarPhase.Thinking, model.avatarState.phase)

            advanceTimeBy(100)
            runCurrent()
            assertEquals(AvatarPhase.Thinking, model.avatarState.phase)

            advanceTimeBy(100)
            runCurrent()
            assertEquals(AvatarPhase.Responding, model.avatarState.phase)
            assertEquals(" Hello", model.chatHistory.last().message)

            advanceTimeBy(100)
            runCurrent()
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            assertFalse(model.isSending)
            assertEquals(listOf("USER", "CHARACTER"), dao.messages.value.map { it.sender })
            assertEquals(listOf("Hi", " Hello there"), dao.messages.value.map { it.message })
        }
    }

    @Test
    fun singleChunkReplyRetainsTheNodCueAfterCompletion() = runTest {
        withChat(flowOf("Hello")) { model, _ ->
            model.sendPrompt()
            runCurrent()
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            assertNotNull(model.avatarState.replyId)
        }
    }

    @Test
    fun providerFailureReturnsToIdleAndKeepsThePrompt() = runTest {
        val reply: Flow<String> = flow {
            delay(100)
            error("Provider unavailable")
        }
        withChat(reply) { model, dao ->
            model.sendPrompt()
            assertEquals(AvatarPhase.Thinking, model.avatarState.phase)
            advanceTimeBy(100)
            runCurrent()
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            assertEquals("Provider unavailable", model.generationError)
            assertEquals(listOf("Hi"), dao.messages.value.map { it.message })
        }
    }

    @Test
    fun stopAndSessionSwitchImmediatelyResetTheAvatarAndDiscardPartialReplies() = runTest {
        val reply = flow {
            emit("Partial")
            delay(100)
            emit(" reply")
        }
        withChat(reply) { model, dao ->
            val originalSessionId = model.currentSessionId
            model.sendPrompt()
            runCurrent()
            assertEquals(AvatarPhase.Responding, model.avatarState.phase)
            model.stopMessage()
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            assertNull(model.avatarState.replyId)
            runCurrent()
            assertFalse(model.isSending)

            model.sendPrompt()
            runCurrent()
            assertEquals(AvatarPhase.Responding, model.avatarState.phase)
            model.onSessionSelect(ChatSession(id = "other", title = "Other chat", lastMessageAt = 0))
            assertEquals(AvatarPhase.Idle, model.avatarState.phase)
            Snapshot.sendApplyNotifications()
            advanceTimeBy(100)
            runCurrent()
            assertFalse(model.isSending)
            assertEquals("other", model.currentSessionId)
            assertNull(model.avatarState.replyId)
            assertEquals(emptyList(), model.chatHistory)
            assertEquals(listOf(originalSessionId, originalSessionId), dao.messages.value.map { it.sessionId })
            assertEquals(listOf("USER", "USER"), dao.messages.value.map { it.sender })
        }
    }

    private fun CharacterInteractionViewModel.sendPrompt() {
        onTextChanged("Hi")
        sendMessage()
    }

    private fun TestScope.withChat(
        reply: Flow<String>,
        test: (CharacterInteractionViewModel, InMemoryChatDao) -> Unit
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = InMemoryChatDao()
        val clock = SystemTimeProvider()
        val settingsStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow<Preferences>(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                return transform(data.value).also { data.value = it }
            }
        }
        val service = object : LlmService {
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = reply
            override suspend fun getAvailableModels() = emptyList<String>()
            override suspend fun validate() = true
        }
        val model = CharacterInteractionViewModel(
            SettingsRepository(settingsStore), ChatRepository(dao, clock), clock, service
        )
        try {
            test(model, dao)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    private class InMemoryChatDao : ChatDao {
        val messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
        private val sessions = MutableStateFlow<List<ChatSession>>(emptyList())

        override fun getAllSessions() = sessions
        override suspend fun getSessionById(sessionId: String) = sessions.value.find { it.id == sessionId }
        override fun getMessagesForSession(sessionId: String) = messages.map { list ->
            list.filter { it.sessionId == sessionId }
        }

        override suspend fun upsertSession(session: ChatSession) {
            sessions.value = sessions.value.filterNot { it.id == session.id } + session
        }

        override suspend fun deleteSession(sessionId: String) {
            sessions.value = sessions.value.filterNot { it.id == sessionId }
            deleteMessagesForSession(sessionId)
        }

        override suspend fun insertMessage(message: ChatMessageEntity) {
            messages.value += message
        }

        override suspend fun deleteMessagesForSession(sessionId: String) {
            messages.value = messages.value.filterNot { it.sessionId == sessionId }
        }
    }
}
