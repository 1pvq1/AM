package com.example.androidmaiden.presentation.ui.screens.themeMatching

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.ActionVariant
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterActionCatalog
import com.example.androidmaiden.domain.character.CharacterInput
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.characterBackend
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.PixelArtClips
import com.example.androidmaiden.domain.themematching.model.CharacterStats
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ThemeMatchingUiState(
    val activeAction: ActionId = ActionId.Idle,
    val speedScale: Float = 1f,
    val isPlaying: Boolean = true,
    val selectedTableTab: Int = 0,
    val actions: List<BoundAction> = emptyList(),
    val plannedActions: List<ActionVariant> = emptyList(),
    val plannedAction: ActionVariant? = null,
    val stats: List<CharacterStats> = emptyList(),
    val artStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART
)

class ThemeMatchingViewModel(
    catalog: CharacterActionCatalog,
    private val settingsRepository: SettingsRepository
) : BaseViewModel() {
    val animation = AnimationDirector(viewModelScope, preview = true)
    private val mutableState = MutableStateFlow(ThemeMatchingUiState())
    val uiState: StateFlow<ThemeMatchingUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { animation.submit(CharacterInput.SetRegistry(catalog.load())) }
        combine(settingsRepository.avatarArtStyle.distinctUntilChanged(), animation.registry) { style, registry ->
            val backend = style.characterBackend
            Triple(style, registry?.actions(backend).orEmpty(), registry?.plannedActions(backend).orEmpty())
        }.onEach { (style, actions, plannedActions) ->
            val stats = if (style.usesIllustrationRig) {
                listOf(
                    CharacterStats("Playable actions", actions.size.toString(), "Illustration"),
                    CharacterStats("Motion", "Layered", "Pointer-following parallax")
                )
            } else {
                listOf(
                    CharacterStats("Playable actions", actions.size.toString(), "Companion"),
                    CharacterStats("Frames", actions.sumOf {
                        when (val binding = it.binding) {
                            is RendererBinding.PixelAtlas -> PixelArtClips[binding.atlas].frameCount
                            is RendererBinding.IllustrationFrames -> binding.timeline.frameCount
                            else -> 0
                        }
                    }.toString(), "Across all clips")
                )
            }
            mutableState.update { state ->
                state.copy(
                    artStyle = style,
                    actions = actions,
                    plannedActions = plannedActions,
                    plannedAction = if (state.artStyle.characterBackend == style.characterBackend) {
                        plannedActions.firstOrNull { it.id == state.plannedAction?.id }
                    } else null,
                    stats = stats,
                    activeAction = state.activeAction.takeIf { selected -> actions.any { it.id == selected } } ?: ActionId.Idle
                )
            }
        }.launchIn(viewModelScope)
    }

    fun selectArtStyle(style: AvatarArtStyle) {
        viewModelScope.launch { settingsRepository.saveAvatarArtStyle(style) }
    }

    fun selectAction(action: ActionId) {
        val state = uiState.value
        val planned = state.plannedActions.firstOrNull { it.id == action }
        if (planned != null) {
            mutableState.update { it.copy(plannedAction = planned) }
            return
        }
        if (state.actions.none { it.id == action }) return
        mutableState.update { it.copy(activeAction = action, plannedAction = null) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            animation.submit(CharacterInput.Select(action, loop = true))
        }
    }

    fun updateSpeedScale(speed: Float) {
        mutableState.update { it.copy(speedScale = speed) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { animation.submit(CharacterInput.Speed(speed)) }
    }

    fun togglePlayback() = mutableState.update { it.copy(isPlaying = !it.isPlaying) }
    fun selectTableTab(tab: Int) = mutableState.update { it.copy(selectedTableTab = tab) }
}
