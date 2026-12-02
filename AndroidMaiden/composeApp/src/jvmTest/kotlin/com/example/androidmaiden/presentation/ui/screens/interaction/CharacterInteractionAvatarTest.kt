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
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.presentation.ui.features.character.BundledCharacterActionCatalog
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.service.LlmService
import com.example.androidmaiden.presentation.ui.screens.themeMatching.ThemeMatchingViewModel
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
import kotlin.test.assertTrue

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
    fun themeMatchingFiltersActionsAndChatOverridesAreIsolatedAndResettable() = runTest {
        withChat(flowOf()) { chat, _, settings ->
            val registry = requireNotNull(BundledCharacterActionCatalog().load())
            val themeMatching = ThemeMatchingViewModel(CharacterActionCatalog { registry }, settings)
            try {
                runCurrent()
                val run = ActionId(ActionCategory.LOCOMOTION, "Run", "Standard")
                themeMatching.selectAction(run)
                assertEquals(run, themeMatching.uiState.value.activeAction)

                themeMatching.selectArtStyle(AvatarArtStyle.DETAILED_25D)
                runCurrent()
                val illustration = themeMatching.uiState.value
                assertEquals(AvatarArtStyle.DETAILED_25D, illustration.artStyle)
                assertEquals(ActionId.Idle, illustration.activeAction)
                assertEquals(registry.actions(CharacterBackend.LAYERED), illustration.actions)
                assertEquals(6, illustration.actions.size)
                assertEquals(AvatarArtStyle.DETAILED_25D, chat.defaultAvatarArtStyle.value)

                val original = ChatSession(id = chat.currentSessionId, title = "Original", lastMessageAt = 0)
                val other = ChatSession(id = "other", title = "Other", lastMessageAt = 0)
                assertNull(chat.avatarArtStyleOverride)
                chat.setAvatarArtStyleOverride(AvatarArtStyle.PIXEL_ART)
                chat.onSessionSelect(other)
                assertNull(chat.avatarArtStyleOverride)
                chat.setAvatarArtStyleOverride(AvatarArtStyle.DETAILED_25D)
                chat.onSessionSelect(original)
                assertEquals(AvatarArtStyle.PIXEL_ART, chat.avatarArtStyleOverride)
                chat.setAvatarArtStyleOverride(null)
                assertNull(chat.avatarArtStyleOverride)
                assertEquals(AvatarArtStyle.DETAILED_25D, chat.defaultAvatarArtStyle.value)
                chat.onSessionSelect(other)
                assertEquals(AvatarArtStyle.DETAILED_25D, chat.avatarArtStyleOverride)

                themeMatching.selectArtStyle(AvatarArtStyle.PIXEL_ART)
                runCurrent()
                assertEquals(registry.actions(CharacterBackend.PIXEL_ATLAS), themeMatching.uiState.value.actions)
                assertEquals(AvatarArtStyle.PIXEL_ART, chat.defaultAvatarArtStyle.value)
                assertEquals(AvatarArtStyle.DETAILED_25D, chat.avatarArtStyleOverride)
            } finally {
                themeMatching.viewModelScope.cancel()
            }
        }
    }

    @Test
    fun changingStylesPreservesTheChatPhaseAndAReplyCanNodOnceAfterAnAction() = runTest {
        val reply = flow {
            delay(100)
            emit("Hello")
            delay(100)
        }
        withChat(reply) { chat, _ ->
            chat.onViewModeChange(ChatViewMode.VIRTUAL)
            chat.openVirtualScene()
            val motion = chat.animation
            motion.submit(CharacterInput.UseBackend(CharacterBackend.LAYERED))
            motion.submit(CharacterInput.Visibility(true))
            motion.frame(0)
            chat.sendPrompt()
            chat.setAvatarArtStyleOverride(AvatarArtStyle.DETAILED_25D)
            assertEquals(AvatarPhase.Thinking, chat.avatarState.phase)
            motion.submit(CharacterInput.Select(ActionId.Wave))

            advanceTimeBy(100)
            runCurrent()
            val responding = chat.avatarState
            assertEquals(AvatarPhase.Responding, responding.phase)
            assertNotNull(responding.replyId)
            motion.frame(100_000_000)
            assertEquals(0f, motion.state.value.body.replyNod)

            chat.setAvatarArtStyleOverride(AvatarArtStyle.PIXEL_ART)
            assertEquals(responding, chat.avatarState)
            motion.submit(CharacterInput.UseBackend(CharacterBackend.PIXEL_ATLAS))
            motion.frame(100_000_000)
            motion.frame(260_000_000)
            assertEquals(1f, motion.state.value.body.replyNod)

            advanceTimeBy(100)
            runCurrent()
            chat.setAvatarArtStyleOverride(null)
            assertEquals(AvatarPhase.Idle, chat.avatarState.phase)
            assertEquals(responding.replyId, chat.avatarState.replyId)
            motion.frame(420_000_000)
            motion.frame(580_000_000)
            assertEquals(0f, motion.state.value.body.replyNod)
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

    @Test
    fun toolOnlyReplyPlaysAnActionAndDoesNotSaveAToolAsText() = runTest {
        withChat(flowOf(), toolReply = { tools ->
            flow { emit(LlmTurnEvent.ToolFinished("wave", tools.dispatch(waveCall))) }
        }) { model, dao, settings ->
            enableVisualTools(model, settings)
            model.sendPrompt()
            runCurrent()
            assertEquals(listOf("Hi"), dao.messages.value.map { it.message })
            assertNull(model.generationError)
            assertNull(model.avatarState.replyId)
            assertEquals(ActionSource.AGENT, model.animation.state.value.body.source)
            model.stopMessage()
            runCurrent()
            assertEquals(MotionStage.EXIT, model.animation.state.value.body.stage)
        }
    }

    @Test
    fun stopSessionChangeAndLeavingVirtualInvalidateToolDispatch() = runTest {
        var inFlight: CharacterToolSession? = null
        withChat(flowOf(), toolReply = { tools ->
            inFlight = tools
            flow { delay(1000) }
        }) { model, _, settings ->
            enableVisualTools(model, settings)
            model.sendPrompt()
            runCurrent()
            val stopped = requireNotNull(inFlight)
            model.stopMessage()
            assertEquals(CharacterToolStatus.INACTIVE, stopped.dispatch(waveCall).status)

            model.sendPrompt()
            runCurrent()
            val oldConversation = requireNotNull(inFlight)
            model.onSessionSelect(ChatSession(id = "other", title = "Other", lastMessageAt = 0))
            assertEquals(CharacterToolStatus.INACTIVE, oldConversation.dispatch(waveCall).status)

            model.sendPrompt()
            runCurrent()
            val oldScene = requireNotNull(inFlight)
            model.onViewModeChange(ChatViewMode.REGULAR)
            model.onViewModeChange(ChatViewMode.VIRTUAL)
            model.openVirtualScene()
            assertEquals(CharacterToolStatus.INACTIVE, oldScene.dispatch(waveCall).status)
            assertEquals(ActionId.Idle, model.animation.state.value.body.action)
        }
    }

    private suspend fun TestScope.enableVisualTools(model: CharacterInteractionViewModel, settings: SettingsRepository) {
        assertFalse(model.modelDrivenAvatarActions.value)
        settings.saveSelectedProviderId("local")
        model.setModelDrivenAvatarActions(true)
        model.onViewModeChange(ChatViewMode.VIRTUAL)
        model.openVirtualScene()
        model.animation.submit(CharacterInput.Visibility(true))
        runCurrent()
        assertTrue(model.modelDrivenAvatarActions.value)
    }

    private val waveCall = CharacterToolCall(
        "wave", "perform_character_action", """{"intent":"wave","emotionTag":"warm","intensity":0.6}"""
    )

    private fun CharacterInteractionViewModel.sendPrompt() {
        onTextChanged("Hi")
        sendMessage()
    }

    private suspend fun TestScope.withChat(
        reply: Flow<String>,
        test: suspend (CharacterInteractionViewModel, InMemoryChatDao) -> Unit
    ) = withChat(reply) { model, dao, _ -> test(model, dao) }

    private suspend fun TestScope.withChat(
        reply: Flow<String>,
        toolReply: ((CharacterToolSession) -> Flow<LlmTurnEvent>)? = null,
        test: suspend (CharacterInteractionViewModel, InMemoryChatDao, SettingsRepository) -> Unit
    ) {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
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
            override fun generateTurn(prompt: String, history: List<ChatMessage>, tools: CharacterToolSession) =
                toolReply?.invoke(tools) ?: super.generateTurn(prompt, history, tools)
            override suspend fun getAvailableModels() = emptyList<String>()
            override suspend fun validate() = true
        }
        val settings = SettingsRepository(settingsStore)
        val model = CharacterInteractionViewModel(settings, ChatRepository(dao, clock), clock, service,
            catalog = CharacterActionCatalog { registry })
        try {
            runCurrent()
            test(model, dao, settings)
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
