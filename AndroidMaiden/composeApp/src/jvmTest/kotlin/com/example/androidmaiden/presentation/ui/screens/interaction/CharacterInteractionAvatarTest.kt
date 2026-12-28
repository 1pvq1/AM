package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.model.DisplayOption
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.SystemTimeProvider
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.data.local.AppDatabase
import com.example.androidmaiden.data.local.ChatDao
import com.example.androidmaiden.data.local.ChatDraft
import com.example.androidmaiden.data.local.ChatMessageEntity
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.data.repository.ChatRepository
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.data.repository.AttachmentStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filter
import kotlin.io.path.createTempDirectory
import com.example.androidmaiden.domain.service.LlmTurnEvent
import com.example.androidmaiden.domain.service.LlmTurnRequest
import com.example.androidmaiden.domain.service.LlmUsage
import com.example.androidmaiden.presentation.ui.features.character.BundledCharacterActionCatalog
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.AvatarPhase
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.ChatBackground
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.service.LlmService
import com.example.androidmaiden.domain.service.SttAudioSource
import com.example.androidmaiden.domain.service.SttEngine
import com.example.androidmaiden.domain.service.SttEvent
import com.example.androidmaiden.domain.service.SttOptions
import com.example.androidmaiden.domain.service.Transcript
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import com.example.androidmaiden.presentation.ui.screens.themeMatching.ThemeMatchingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.test.assertSame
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
            assertEquals(listOf("USER", "CHARACTER"), dao.savedMessages().map { it.sender })
            assertEquals(listOf("Hi", " Hello there"), dao.savedMessages().map { it.message })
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
                val halfBow = ActionId(ActionCategory.ETIQUETTE, "Bow", "HalfBow_15deg")
                themeMatching.selectAction(run)
                assertEquals(run, themeMatching.uiState.value.activeAction)
                themeMatching.selectAction(halfBow)
                assertEquals(halfBow, themeMatching.uiState.value.plannedAction?.id)

                themeMatching.selectArtStyle(AvatarArtStyle.DETAILED_25D)
                runCurrent()
                val illustration = themeMatching.uiState.value
                assertEquals(AvatarArtStyle.DETAILED_25D, illustration.artStyle)
                assertEquals(ActionId.Idle, illustration.activeAction)
                assertNull(illustration.plannedAction)
                assertEquals(registry.forPreview().actions(CharacterBackend.LAYERED), illustration.actions)
                assertEquals(14, illustration.actions.size)
                assertEquals(5, registry.actions(CharacterBackend.LAYERED).size)
                assertTrue(illustration.plannedActions.none { it.id == run })
                val tea = ActionId(ActionCategory.IDLE_ACTIVITY, "DrinkTea", "InspectTeaCup")
                assertNull(registry[CharacterBackend.LAYERED, tea])
                themeMatching.selectAction(tea)
                runCurrent()
                assertEquals(tea, themeMatching.uiState.value.activeAction)
                themeMatching.selectArtStyle(AvatarArtStyle.DETAILED_SVG)
                runCurrent()
                assertEquals(tea, themeMatching.uiState.value.activeAction)
                assertEquals(illustration.actions, themeMatching.uiState.value.actions)
                themeMatching.selectArtStyle(AvatarArtStyle.DETAILED_25D)
                runCurrent()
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
    fun inspectingAPlannedActionPreservesPausedPlaybackAndSpeed() = runTest {
        withChat(flowOf()) { _, _, settings ->
            val registry = requireNotNull(BundledCharacterActionCatalog().load())
            val themeMatching = ThemeMatchingViewModel(CharacterActionCatalog { registry }, settings)
            try {
                runCurrent()
                val animation = themeMatching.animation
                val run = ActionId(ActionCategory.LOCOMOTION, "Run", "Standard")
                val halfBow = ActionId(ActionCategory.ETIQUETTE, "Bow", "HalfBow_15deg")
                themeMatching.updateSpeedScale(1.5f)
                themeMatching.selectAction(run)
                runCurrent()
                animation.submit(CharacterInput.Visibility(true))
                animation.frame(0)
                animation.frame(100_000_000)
                themeMatching.togglePlayback()
                animation.submit(CharacterInput.Playing(false))
                val paused = animation.state.value.body
                assertEquals(run, paused.action)
                assertEquals(150.0, paused.positionMs)

                themeMatching.selectAction(halfBow)
                runCurrent()
                assertEquals(halfBow, themeMatching.uiState.value.plannedAction?.id)
                assertEquals(run, themeMatching.uiState.value.activeAction)
                animation.frame(10_000_000_000)
                assertEquals(paused, animation.state.value.body)

                themeMatching.selectAction(ActionId.Wave)
                runCurrent()
                assertNull(themeMatching.uiState.value.plannedAction)
                assertFalse(themeMatching.uiState.value.isPlaying)
                assertEquals(1.5f, themeMatching.uiState.value.speedScale)
                assertEquals(ActionId.Wave, animation.state.value.body.action)
                assertEquals(0.0, animation.state.value.body.positionMs)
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
            assertEquals(listOf("Hi"), dao.savedMessages().map { it.message })
        }
    }

    @Test
    fun stopAndSessionSwitchImmediatelyResetTheAvatarAndKeepPartialReplies() = runTest {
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
            val saved = dao.readPath(originalSessionId, null, 50).asReversed()
            assertEquals(listOf("Hi", "Partial", "Hi", "Partial"), saved.map { it.message })
            assertEquals(listOf("COMPLETE", "INTERRUPTED", "COMPLETE", "INTERRUPTED"), saved.map { it.status })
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
            assertEquals(listOf("Hi"), dao.savedMessages().map { it.message })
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

            model.stopMessage()
            model.sendPrompt()
            runCurrent()
            val beforeOptOut = requireNotNull(inFlight)
            model.setModelDrivenAvatarActions(false)
            model.setModelDrivenAvatarActions(true)
            runCurrent()
            assertEquals(CharacterToolStatus.INACTIVE, beforeOptOut.dispatch(waveCall).status)
        }
    }

    @Test
    fun chatAndSettingsShareDeveloperAndDisplayPreferences() = runTest {
        withChat(flowOf()) { model, _, settings ->
            settings.saveChatDeveloperMode(true)
            settings.saveChatViewMode(ChatViewMode.VIRTUAL)
            settings.saveAnchoredChat(true)
            settings.saveChatBackground(ChatBackground.COMPANION)
            settings.saveUseMatureMarkdown(true)
            runCurrent()

            assertTrue(model.developerMode.value)
            assertEquals(ChatViewMode.VIRTUAL, model.viewMode)
            assertEquals(ChatBackground.COMPANION, model.displaySettings.value.background)
            assertTrue(model.displaySettings.value.anchoredParagraphs)
            assertTrue(model.displaySettings.value.richMarkdown)

            model.onViewModeChange(ChatViewMode.REGULAR)
            model.setDeveloperMode(false)
            model.setAnchoredChat(false)
            runCurrent()
            assertFalse(settings.chatDeveloperMode.first())
            assertFalse(settings.chatDisplaySettings.first().anchoredParagraphs)
            assertEquals(ChatViewMode.REGULAR, settings.chatDisplaySettings.first().viewMode)
        }
    }

    @Test
    fun estimatesAreDisplayOnlyAndNeverInferAudioOrCacheCounts() {
        val request = LlmTurnRequest("hello", emptyList())
        val estimate = assertNotNull(request.textEstimate(12))
        assertTrue(estimate.estimatedPrompt && estimate.estimatedCompletion)
        assertNull(estimate.cachedTokens)
        assertNull(request.copy(parts = listOf(ChatContentPart.Audio(ByteArray(44)))).textEstimate(12))
    }

    @Test
    fun contextDetailsReceiveUsageWithDeveloperModeOffAndResetAtANewContext() = runTest {
        val usage = LlmUsage(promptTokens = 120, completionTokens = 19, cachedTokens = 24)
        withChat(flowOf(), typedReply = { request ->
            assertTrue(request.reportUsage)
            flowOf(LlmTurnEvent.TextDelta("Measured reply"), LlmTurnEvent.Finished(usage))
        }) { model, _, _ ->
            assertFalse(model.developerMode.value)
            model.sendPrompt()
            runCurrent()
            assertEquals(usage, model.metrics.value.usage)
            assertEquals(model.selectedProvider?.id, model.metrics.value.providerId)
            assertNull(model.metrics.value.promptContextFraction)

            model.startNewContext()
            runCurrent()
            assertEquals(ChatTurnMetrics(), model.metrics.value)
        }
    }

    @Test
    fun stoppedLoopKeepsPartialReplyAndRoutedModelOutOfNextPrompt() = runTest {
        val calls = mutableListOf<LlmTurnRequest>()
        withChat(flowOf(), typedReply = { request ->
            calls += request
            flow {
                emit(LlmTurnEvent.Progress(InferencePhase.PROCESSING, "routed", 2048, 256))
                if (calls.size == 1) {
                    emit(LlmTurnEvent.TextDelta("partial"))
                    throw GenerationLoop()
                }
                emit(LlmTurnEvent.TextDelta("OK"))
                emit(LlmTurnEvent.Finished())
            }
        }) { vm, dao, _ ->
            vm.sendPrompt()
            runCurrent()
            val row = dao.savedMessages().last()
            assertTrue(row.loopStopped)
            assertEquals("partial", row.message)
            assertEquals("routed", row.runtimeModel)
            assertEquals(256, vm.metrics.value.replyLimit)
            assertEquals(1, calls.size)
            assertFalse(vm.isSending)
            vm.sendPrompt()
            runCurrent()
            assertEquals(2, calls.size)
            assertFalse(calls.last().history.any { it.message == "partial" })
        }
    }

    @Test
    fun browsingProvidersDoesNotCommitUntilModelSelection() = runTest {
        withChat(flowOf("Reply"), lanModels = listOf("one", "two")) { model, _, settings ->
            model.onTextChanged("Keep my draft")
            val lan = model.availableProviders.single { it.id == "local" }
            assertEquals(listOf("one", "two"), model.browseModels(lan).keys.toList())
            assertEquals("gemini", settings.selectedProviderId.first())
            model.chooseChatModel(lan, "two")
            runCurrent()
            assertEquals("local", settings.selectedProviderId.first())
            assertEquals("two", settings.selectedModel.first())
            assertEquals("two", model.selectedModel)
            assertEquals("Keep my draft", model.composer.value.text)
        }
    }

    @Test
    fun unavailableProviderKeepsTheDraftUntilASupportedProviderIsSelected() = runTest {
        withChat(flowOf("Reply"), supportedProvider = { it == "local" }) { model, dao, _ ->
            assertEquals(ChatProviderIssue.UNAVAILABLE, model.providerIssue)
            model.onTextChanged("Saved input")
            model.sendMessage()
            runCurrent()
            assertEquals("Saved input", dao.getDraft(model.currentSessionId)?.text)
            assertTrue(dao.readPath(model.currentSessionId, null, 10).isEmpty())

            model.onProviderSelect(model.availableProviders.first { it.id == "local" })
            runCurrent()
            assertNull(model.providerIssue)
            model.sendMessage()
            runCurrent()
            assertEquals(listOf("Saved input", "Reply"), model.chatHistory.map { it.message })
        }
    }

    @Test
    fun lateRestorationOfTheDefaultSessionKeepsItsLoadedTranscriptAndDraft() = runTest {
        val draft = ChatDraft("default-session", "Saved draft", 2, 6, "qa-draft")
        withChat(
            flowOf(),
            settingsReadDelayMillis = 100,
            seed = { dao, settings ->
                dao.saveDraft(draft, time = 30)
                val prior = dao.insertMessage(
                    ChatMessageEntity(sessionId = draft.sessionId, message = "Existing reply", sender = "CHARACTER", timestamp = 10)
                )
                dao.setActiveMessage(draft.sessionId, prior)
                settings.saveLastChatSession(draft.sessionId)
            }
        ) { model, _, _ ->
            assertEquals(listOf("Existing reply"), model.timeline.value.map { it.message })
            advanceTimeBy(100)
            runCurrent()
            assertEquals(listOf("Existing reply"), model.timeline.value.map { it.message })
            assertEquals(draft, model.composer.value)
        }
    }

    @Test
    fun switchingChatsRestoresTheSavedSelectionAndEditCancelKeepsTheOrdinaryDraft() = runTest {
        withChat(flowOf("Reply")) { model, _ ->
            model.sendPrompt()
            runCurrent()
            val sent = model.chatHistory.first()
            model.updateDraft("Unsent", 2, 4)
            runCurrent()
            val original = model.allSessions.first { it.id == model.currentSessionId }
            model.createNewSession()
            model.onTextChanged("Different draft")
            runCurrent()

            model.onSessionSelect(original)
            runCurrent()
            assertEquals("Unsent", model.composer.value.text)
            assertEquals(2, model.composer.value.selectionStart)
            assertEquals(4, model.composer.value.selectionEnd)
            model.beginEdit(sent)
            model.onEditChanged("Edited")
            model.cancelEdit()
            assertEquals("Unsent", model.composer.value.text)
        }
    }

    @Test
    fun longStreamKeepsEveryChunkAndLimitsLiveUpdatesWithAThousandSavedMessages() = runTest {
        val chunks = List(500) { "Paragraph $it with **Markdown**.\n\n" }
        val response = flow {
            chunks.forEach {
                emit(it)
                delay(5)
            }
        }
        withChat(response) { model, dao ->
            val sessionId = model.currentSessionId
            dao.upsertSession(ChatSession(sessionId, "Long transcript", 0))
            var previousId: Long? = null
            repeat(1_000) { index ->
                previousId = dao.insertMessage(ChatMessageEntity(
                    sessionId = sessionId, message = "Message $index",
                    sender = if (index % 2 == 0) "USER" else "CHARACTER",
                    timestamp = index.toLong(), parentMessageId = previousId
                ))
            }
            dao.setActiveMessage(sessionId, requireNotNull(previousId))
            runCurrent()
            assertEquals(50, model.timeline.value.size)
            val anchor = model.timeline.value.first().id
            model.loadOlderMessages()
            runCurrent()
            assertEquals(100, model.timeline.value.size)
            assertEquals(anchor, model.timeline.value[50].id)
            val updates = mutableListOf<String>()
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                model.liveReply.collect { it?.text?.let(updates::add) }
            }
            try {
                model.sendPrompt()
                runCurrent()
                assertEquals(chunks.first(), updates.first())
                val activeRows = model.timeline.value
                advanceTimeBy(1_000)
                runCurrent()
                assertTrue(activeRows === model.timeline.value)
                advanceTimeBy(1_550)
                runCurrent()
                assertEquals(chunks.joinToString(""), dao.readPath(sessionId, null, 1).single().message)
                assertTrue(updates.size in 2..52, "Published ${updates.size} live updates from 500 chunks")
            } finally {
                collector.cancel()
            }
        }
    }

    @Test
    fun audioActionTogglesPreserveTypedContentAndCursor() {
        val draft = ChatDraft("session", "Keep this", 3, 5, "rev", 12)
        val transcript = draft.selectAudio("file", AudioIntent.TRANSCRIBE, "Write the words.")
        assertEquals("Write the words.\n\nKeep this", transcript.audioPrompt())
        val translated = transcript.selectAudio("file", AudioIntent.TRANSLATE, "Translate.")
        assertEquals("Translate.\n\nKeep this", translated.audioPrompt())
        assertEquals(draft, translated.selectAudio("file", AudioIntent.TRANSLATE, "Translate."))
        assertEquals("Keep this", translated.selectAudio("file", AudioIntent.ASK, "Describe.").audioPrompt())
    }

    @Test
    fun sendQueuesUntilReadyThenFollowUpExcludesHistoricalAudio() = runTest {
        withAudioDraft { vm, dao, ready, calls ->
            vm.sendMessage()
            assertTrue(vm.waitingToSend)
            assertTrue(calls.isEmpty())
            ready.complete(Unit)
            vm.attachments.first { it.second.singleOrNull()?.waveform != null }
            runCurrent()
            assertEquals(1, calls.size)
            assertEquals("", calls.single().prompt)
            assertTrue(calls.single().parts.single() is ChatContentPart.Audio)
            val reply = dao.savedMessages().last()
            assertEquals("heard", reply.message)
            assertEquals(1, dao.segments(reply.id).size)
            vm.onTextChanged("Follow up")
            vm.sendMessage()
            runCurrent()
            assertEquals(2, calls.size)
            assertEquals("heard", calls.last().history.last().message)
            assertTrue(calls.last().history.all { it.parts.isEmpty() })
            assertTrue(calls.last().parts.isEmpty())
        }
    }

    @Test
    fun previousRecordingRequiresExplicitApproval() = runTest {
        withAudioDraft { vm, _, ready, calls ->
            ready.complete(Unit)
            vm.attachments.first { it.second.singleOrNull()?.waveform != null }
            vm.sendMessage()
            runCurrent()
            vm.onTextChanged("try to transcribe again")
            vm.sendMessage()
            runCurrent()
            assertEquals(1, calls.size)
            val pending = assertNotNull(vm.fileReview)
            assertEquals("clip.wav", pending.files.single().name)
            vm.cancelPendingSend()
            vm.confirmReview(pending)
            assertEquals(1, calls.size)
            assertEquals("try to transcribe again", vm.composer.value.text)
            vm.sendMessage()
            runCurrent()
            val updated = assertNotNull(vm.fileReview)
            vm.confirmReview(pending)
            assertSame(updated, vm.fileReview)
            vm.confirmReview(updated)
            vm.progress.first { it == null }
            assertEquals(null, vm.generationError)
            runCurrent()
            assertEquals(2, calls.size)
            assertTrue(calls.last().parts.single() is ChatContentPart.Audio)
        }
    }

    @Test
    fun removingWhilePreparingCancelsPendingSendAndRetainsText() = runTest {
        withAudioDraft { vm, _, ready, calls ->
            vm.onTextChanged("Keep this")
            val item = vm.attachments.value.second.single()
            vm.chooseAudio(item, AudioIntent.TRANSCRIBE, "Transcribe.")
            vm.sendMessage()
            assertTrue(vm.waitingToSend)
            vm.removeFile(item.member)
            runCurrent()
            ready.complete(Unit)
            assertFalse(vm.waitingToSend)
            assertNull(vm.composer.value.attachmentId)
            assertNull(vm.composer.value.audioIntent)
            assertEquals("Keep this", vm.text)
            assertTrue(calls.isEmpty())
        }
    }

    @Test
    fun unsupportedProviderSendsOnlyTypedTextAfterConfirmation() = runTest {
        withAudioDraft(supported = false) { vm, dao, ready, calls ->
            ready.complete(Unit)
            val item = vm.attachments.first { it.second.singleOrNull()?.waveform != null }.second.single()
            vm.onTextChanged("A separate question")
            vm.chooseAudio(item, AudioIntent.TRANSCRIBE, "Transcribe.")
            vm.sendMessage()
            runCurrent()
            assertTrue(vm.reviewAudio)
            assertTrue(calls.isEmpty())
            vm.sendTextOnly()
            runCurrent()
            assertEquals("A separate question", calls.single().prompt)
            assertTrue(calls.single().parts.isEmpty())
            assertNull(dao.savedMessages().first().attachmentId)
            val retained = assertNotNull(dao.getDraft(vm.currentSessionId))
            assertNotNull(retained.attachmentId)
            assertEquals("Transcribe.", retained.audioInstruction)
            assertEquals("", retained.text)
        }
    }

    @Test
    fun turnProgressTracksRealModelEventsAndClearsAfterStop() = runTest {
        withChat(flowOf(), typedReply = {
            flow {
                emit(LlmTurnEvent.Progress(InferencePhase.LOADING))
                delay(50)
                emit(LlmTurnEvent.Progress(InferencePhase.PROCESSING))
                delay(50)
                emit(LlmTurnEvent.Progress(InferencePhase.THINKING))
                delay(50)
                emit(LlmTurnEvent.TextDelta("hello"))
                delay(50)
                emit(LlmTurnEvent.Finished())
            }
        }) { vm, _, _ ->
            vm.sendPrompt()
            runCurrent()
            assertEquals(TurnPhase.LOADING, vm.progress.value?.phase)
            advanceTimeBy(51)
            assertEquals(TurnPhase.PROCESSING, vm.progress.value?.phase)
            advanceTimeBy(51)
            assertEquals(TurnPhase.THINKING, vm.progress.value?.phase)
            advanceTimeBy(51)
            assertEquals(TurnPhase.STREAMING, vm.progress.value?.phase)
            vm.stopMessage()
            advanceTimeBy(100)
            assertNull(vm.progress.value)
        }
    }

    @Test
    fun protectedDraftSkipsPreparationAndRejectsDirectSendButTextStillWorks() = runTest {
        withAudioDraft(protected = true) { vm, _, ready, calls ->
            val item = vm.attachments.value.second.single()
            assertNull(item.part)
            assertFalse(item.preparing)
            vm.sendMessage()
            ready.complete(Unit)
            runCurrent()
            assertTrue(calls.isEmpty())
            assertNotNull(vm.composer.value.attachmentId)
            vm.removeFile(item.member)
            runCurrent()
            vm.sendPrompt()
            runCurrent()
            assertEquals("Hi", calls.single().prompt)
            assertTrue(calls.single().parts.isEmpty())
        }
    }

    private suspend fun TestScope.withAudioDraft(
        supported: Boolean = true,
        protected: Boolean = false,
        test: suspend (CharacterInteractionViewModel, ChatDao, CompletableDeferred<Unit>, List<LlmTurnRequest>) -> Unit
    ) {
        val folder = createTempDirectory("audio-draft").toFile()
        val ready = CompletableDeferred<Unit>()
        val member = AttachmentMember(0, 0, "file", "clip.wav", "audio/wav", 44L, "PICKER")
        val calls = mutableListOf<LlmTurnRequest>()
        val processor = object : AttachmentProcessor {
            override suspend fun prepare(item: AttachmentMember, path: String): PreparedAttachment {
                ready.await()
                return PreparedAttachment(item, ChatContentPart.Audio(ByteArray(44)), "0:01",
                    WaveformFrame(.2f, elapsedMillis = 1000))
            }
            override fun windows(path: String) = flowOf(AudioWindow(0, 1000, ByteArray(44)))
        }
        try {
            folder.resolve("file").writeBytes(ByteArray(44))
            withChat(flowOf(), files = AttachmentStore(folder.path, processor),
                inputs = if (supported) ModelInputCapabilities(audio = 1, audioOnly = true, segmentedAudio = true)
                    else ModelInputCapabilities(),
                typedReply = {
                    calls += it
                    flowOf(LlmTurnEvent.TextDelta("heard"), LlmTurnEvent.Finished())
                }, seed = { dao, settings ->
                    settings.saveDisplayOption(DisplayOption.PROTECT, protected)
                    dao.replaceMembers(ChatDraft("default-session", "", 0, 0, "draft"), 1, listOf(member))
                }) { vm, dao, _ ->
                Snapshot.sendApplyNotifications()
                runCurrent()
                vm.attachments.first { it.second.isNotEmpty() }
                test(vm, dao, ready, calls)
            }
        } finally {
            ready.complete(Unit)
            folder.deleteRecursively()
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

    @Test
    fun dictationSavesFinalAndInterruptedTextInTheOriginatingDraft() = runTest {
        val events = Channel<SttEvent>(Channel.UNLIMITED)
        val engine = object : SttEngine {
            override fun supports(source: SttAudioSource) = true
            override fun recognize(source: SttAudioSource, options: SttOptions, finish: Deferred<Unit>) =
                events.receiveAsFlow()
        }
        withChat(flowOf(), sttEngine = engine) { model, dao, _ ->
            val origin = model.currentSessionId
            model.updateDraft("Say goodbye today", 4, 11)
            model.startDictation(origin)
            events.trySend(SttEvent.Ready)
            events.trySend(SttEvent.Partial(Transcript("he", 25)))
            events.trySend(SttEvent.Final(Transcript("hello", 50)))
            runCurrent()
            val firstDraft = assertNotNull(dao.getDraft(origin))
            assertEquals("Say hello today", firstDraft.text)
            assertEquals(9, firstDraft.selectionStart)

            model.updateDraft(firstDraft.text, firstDraft.text.length, firstDraft.text.length)
            model.startDictation(origin)
            events.trySend(SttEvent.Ready)
            events.trySend(SttEvent.Partial(Transcript("again", 100)))
            runCurrent()
            model.onSessionSelect(ChatSession("other", "Other", lastMessageAt = 0))
            runCurrent()
            assertEquals("Say hello today again", dao.getDraft(origin)?.text)
            assertEquals("", model.composer.value.text)
            assertTrue(dao.savedMessages().isEmpty())
        }
    }

    private suspend fun TestScope.withChat(
        reply: Flow<String>,
        test: suspend (CharacterInteractionViewModel, ChatDao) -> Unit
    ) = withChat(reply) { model, dao, _ -> test(model, dao) }

    private suspend fun TestScope.withChat(
        reply: Flow<String>,
        toolReply: ((CharacterToolSession) -> Flow<LlmTurnEvent>)? = null,
        settingsReadDelayMillis: Long = 0,
        supportedProvider: (String) -> Boolean = { true },
        lanModels: List<String>? = null,
        typedReply: ((LlmTurnRequest) -> Flow<LlmTurnEvent>)? = null,
        seed: suspend (ChatDao, SettingsRepository) -> Unit = { _, _ -> },
        sttEngine: SttEngine? = null,
        files: AttachmentStore? = null,
        inputs: ModelInputCapabilities = ModelInputCapabilities(),
        test: suspend (CharacterInteractionViewModel, ChatDao, SettingsRepository) -> Unit
    ) {
        val registry = requireNotNull(BundledCharacterActionCatalog().load())
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val db = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .build()
        val dao = db.chatDao()
        val clock = SystemTimeProvider()
        val settingsStore = object : DataStore<Preferences> {
            private val stored = MutableStateFlow<Preferences>(emptyPreferences())
            override val data = stored.onStart { if (settingsReadDelayMillis > 0) delay(settingsReadDelayMillis) }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                return transform(stored.value).also { stored.value = it }
            }
        }
        val service = object : LlmService {
            override fun supportsChatProvider(providerId: String) = supportedProvider(providerId)
            override fun generateContentStream(prompt: String, history: List<ChatMessage>) = reply
            override fun generateTurn(prompt: String, history: List<ChatMessage>, tools: CharacterToolSession) =
                toolReply?.invoke(tools) ?: super.generateTurn(prompt, history, tools)
            override fun streamTurn(request: LlmTurnRequest) = typedReply?.invoke(request) ?: super.streamTurn(request)
            override suspend fun getLanModels() = lanModels ?: getAvailableModels()
            override suspend fun getAvailableModels() = if (files != null) listOf("test") else emptyList()
            override suspend fun modelCapabilities(modelId: String?) = LlmModelCapabilities(inputs = inputs)
            override suspend fun validate() = true
        }
        val settings = SettingsRepository(settingsStore)
        seed(dao, settings)
        val model = CharacterInteractionViewModel(settings, ChatRepository(dao, clock, files), clock, service,
            catalog = CharacterActionCatalog { registry }, sttEngine = sttEngine)
        try {
            runCurrent()
            test(model, dao, settings)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            db.close()
            Dispatchers.resetMain()
        }
    }

    private suspend fun ChatDao.savedMessages(): List<ChatMessageEntity> =
        readPath("default-session", null, 50).asReversed().filter { it.message.isNotBlank() }
}
