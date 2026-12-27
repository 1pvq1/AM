package com.example.androidmaiden.presentation.ui.screens.fileSystem

import com.example.androidmaiden.data.local.CleanReview
import com.example.androidmaiden.data.local.CleanTotal
import com.example.androidmaiden.data.repository.CleanupReason
import kotlinx.coroutines.flow.update
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.CleanupBatchResult
import com.example.androidmaiden.data.repository.CleanupFinding
import com.example.androidmaiden.data.repository.FileClearRepository
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val CleanPageSize = 100

data class CleanupUiState(
    val review: CleanReview? = null,
    val totals: List<CleanTotal> = emptyList(),
    val busy: Boolean = true,
    val checks: Int? = null,
    val interrupted: Boolean = false,
    val outcome: CleanupBatchResult? = null,
    val error: String? = null,
    val availableVolumes: Set<String> = emptySet()
)

class FileClearViewModel(private val repository: FileClearRepository) : BaseViewModel() {
    private val _state = MutableStateFlow(CleanupUiState())
    val state = _state.asStateFlow()
    val downloadDays = repository.downloadDays
    val rules = repository.rules
    val bin = repository.recycleBin
    val legacy = repository.legacyTrash
    private var verifiedDuplicates = false
    private var accessCheck: Job? = null
    private var discovery: Job? = null

    fun cancelReview() {
        discovery?.cancel()
    }

    init {
        viewModelScope.launch {
            update {
                val saved = repository.savedReview()
                if (saved != null) show(saved)
                repository.recoverInterrupted()
                if (saved == null) reload()
            }
        }
    }

    fun checkAccess() {
        accessCheck?.cancel()
        accessCheck = viewModelScope.launch {
            try {
                val volumes = repository.availableVolumes()
                _state.update { it.copy(availableVolumes = volumes) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(availableVolumes = emptySet()) }
            }
        }
    }

    suspend fun page(review: CleanReview, reason: CleanupReason?, query: String, exact: String?, offset: Int) =
        repository.page(review, reason, query, exact, CleanPageSize + 1, offset)

    fun verifyStorage() = run {
        repository.verifyStorage()
        reload()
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
        discovery = kotlinx.coroutines.currentCoroutineContext()[Job]
        _state.update { it.copy(checks = 0) }
        try {
            val review = repository.refreshReview(verifiedDuplicates) { count ->
                _state.update { it.copy(checks = count) }
            }
            discovery = null
            show(review)
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(interrupted = true) }
            throw cancelled
        } finally {
            discovery = null
            _state.update { it.copy(checks = null) }
        }
    }

    private suspend fun show(review: CleanReview) {
        verifiedDuplicates = review.duplicates
        val totals = repository.totals(review)
        _state.update { it.copy(review = review, totals = totals) }
        checkAccess()
    }

    private fun run(action: suspend () -> Unit) {
        if (!_state.value.busy) {
            _state.value = _state.value.copy(busy = true, outcome = null, error = null, interrupted = false)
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
