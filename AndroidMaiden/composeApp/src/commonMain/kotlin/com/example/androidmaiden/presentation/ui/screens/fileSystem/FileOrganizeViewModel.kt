package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.local.StorageScope
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.domain.model.FileWithTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal data class TagQuery(
    val includes: Set<Long> = emptySet(),
    val excludes: Set<Long> = emptySet(),
    val untagged: Boolean = false
) {
    val active get() = untagged || includes.isNotEmpty() || excludes.isNotEmpty()

    fun encode() = "${includes.joinToString(",")}|${excludes.joinToString(",")}|$untagged"

    companion object {
        fun decode(value: String?): TagQuery {
            val parts = value.orEmpty().split('|')
            fun ids(index: Int) = parts.getOrNull(index).orEmpty().split(',').mapNotNull(String::toLongOrNull).toSet()
            return TagQuery(ids(0), ids(1), parts.getOrNull(2) == "true")
        }
    }
}

internal const val BrowsePageSize = 100

internal data class OrganizeQuery(val scope: StorageScope, val search: String, val filter: TagQuery)

internal enum class PagePhase { Loading, Ready, Failed }

internal data class OrganizePage(
    val query: OrganizeQuery? = null,
    val offset: Int = 0,
    val rows: List<FileWithTags> = emptyList(),
    val phase: PagePhase = PagePhase.Loading
)

class FileOrganizeViewModel(private val repository: FileRepository) : ViewModel() {
    private val page = MutableStateFlow(OrganizePage())
    internal val state = page.asStateFlow()
    val allTags = repository.getAllTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var reading: Job? = null

    internal fun browse(query: OrganizeQuery, offset: Int = 0) {
        require(offset >= 0)
        reading?.cancel()
        val previous = page.value.takeIf { it.query == query } ?: OrganizePage(query)
        page.value = previous.copy(phase = PagePhase.Loading)
        reading = viewModelScope.launch {
            try {
                val filter = query.filter
                repository.organizePage(query.scope, query.search, filter.includes, filter.excludes,
                    filter.untagged, BrowsePageSize + 1, offset).collect { rows ->
                    page.value = OrganizePage(query, offset, rows, PagePhase.Ready)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                page.value = previous.copy(phase = PagePhase.Failed)
            }
        }
    }
}
