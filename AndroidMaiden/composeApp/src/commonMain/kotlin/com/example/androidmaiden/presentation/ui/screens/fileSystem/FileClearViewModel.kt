package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.CleanupBatchResult
import com.example.androidmaiden.data.repository.CleanupFinding
import com.example.androidmaiden.data.repository.FileClearRepository
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CleanupUiState(
    val findings: List<CleanupFinding> = emptyList(),
    val busy: Boolean = true,
    val outcome: CleanupBatchResult? = null,
    val error: String? = null,
    val availableVolumes: Set<String> = emptySet()
)

class FileClearViewModel(private val repository: FileClearRepository) : BaseViewModel() {
    private val _state = MutableStateFlow(CleanupUiState())
    val state = _state.asStateFlow()
    val rules = repository.rules
    val bin = repository.recycleBin
    val legacy = repository.legacyTrash
    private var verifiedDuplicates = false

    init {
        viewModelScope.launch {
            update {
                repository.recoverInterrupted()
                reload()
            }
        }
    }

    fun review(checkDuplicates: Boolean = verifiedDuplicates) = run {
        verifiedDuplicates = checkDuplicates
        reload()
    }

    fun protectPath(item: CleanupFinding) = run {
        check(repository.addPathRule(item)) { "Path is unavailable" }
        reload()
    }

    fun protectPath(path: String) = run {
        check(repository.addPathRule(path)) { "Path is unavailable" }
        reload()
    }

    fun protectApp(packageName: String) = run {
        repository.addAppRule(packageName)
        reload()
    }

    fun removeRule(id: String) = run {
        repository.removeRule(id)
        reload()
    }

    fun stage(items: List<CleanupFinding>) = run {
        _state.value = _state.value.copy(outcome = repository.stage(items))
        reload()
    }

    fun restore(ids: Set<String>) = run {
        _state.value = _state.value.copy(outcome = repository.restore(ids))
        reload()
    }

    fun purge(ids: Set<String>) = run {
        _state.value = _state.value.copy(outcome = repository.purge(ids))
    }

    private suspend fun reload() {
        val volumes = repository.availableVolumes()
        _state.value = _state.value.copy(availableVolumes = volumes, findings = repository.findings(verifiedDuplicates))
    }

    private fun run(action: suspend () -> Unit) {
        if (!_state.value.busy) {
            _state.value = _state.value.copy(busy = true, outcome = null, error = null)
            viewModelScope.launch { update(action) }
        }
    }

    private suspend fun update(action: suspend () -> Unit) {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.value = _state.value.copy(error = error.message ?: "Cleanup could not finish")
        } finally {
            _state.value = _state.value.copy(busy = false)
        }
    }
}
