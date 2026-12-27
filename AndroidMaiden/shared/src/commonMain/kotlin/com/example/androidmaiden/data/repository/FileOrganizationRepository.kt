@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package com.example.androidmaiden.data.repository

import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.FileAccess
import com.example.androidmaiden.domain.service.FileStorage
import com.example.androidmaiden.domain.service.FileStorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

data class SuggestionScope(val folder: String? = null, val category: String? = null, val search: String = "", val subcategory: String? = null,
    val tag: Long? = null, val after: Long? = null, val minimum: Long? = null, val type: String? = null
) {
    constructor(query: ClassifyQuery) : this(
        query.volume, query.category, subcategory = query.subtype, tag = query.tag,
        after = query.recentSince, minimum = if (query.large) LARGE_FILE_BYTES + 1 else null,
        type = query.fileType.takeIf { query.mixedTypes }
    )
}

sealed interface OrganizationAction {
    data object Stage : OrganizationAction
    data class Tags(val add: Set<Long>, val remove: Set<Long>) : OrganizationAction
    data class Move(val review: TransferReview, val decisions: Map<String, FileConflictDecision>) : OrganizationAction
}

data class SuggestionPreview(
    val draft: FileSuggestionDraft,
    val rule: FileOrganizationRule,
    val files: List<FileMetadata>,
    val selected: List<FileSuggestionSelection>,
    val exclusions: Map<String, String>,
    val nextPage: String?
)

internal fun FileSuggestionSelection.toTrayEntry(now: Long, operationId: String? = null) =
    FileTrayEntry(path, name, bytes, stamp, now, null, operationId)

class FileOrganizationRepository(
    private val dao: FileMetadataDao,
    private val storage: FileStorage,
    private val workspace: FileWorkspaceRepository,
    private val clock: TimeProvider,
    private val privacy: SettingsRepository? = null
) {
    private val edits = Mutex()
    val rules = dao.organizationRules()
    val draft = dao.observeSuggestionDraft()

    suspend fun saveRule(rule: FileOrganizationRule) = edits.withLock {
        check(privacy?.filesProtected() != true) { "File protection active" }
        require(rule.name.isNotBlank()) { "Enter a rule name" }
        require(rule.category == null || rule.category in FileTypeUtils.categories)
        require(rule.minimumBytes == null || rule.minimumBytes >= 0)
        require(rule.minimumDays == null || rule.minimumDays in 0..365_000)
        require(rule.folder == null || rule.folder.startsWith('/')) { "Choose an absolute source folder" }
        val previous = dao.organizationRule(rule.id)
        dao.saveOrganizationRule(rule.copy(name = rule.name.trim(), folder = rule.folder?.let(::canonicalFolder),
            revision = (previous?.revision ?: 0) + 1))
    }

    suspend fun deleteRule(id: String) = edits.withLock {
        check(privacy?.filesProtected() != true) { "File protection active" }
        dao.removeOrganizationRule(id)
    }

    suspend fun start(ruleId: String, scope: SuggestionScope) = edits.withLock {
        val rule = checkNotNull(dao.organizationRule(ruleId)) { "Rule is unavailable" }
        dao.replaceSuggestionDraft(FileSuggestionDraft(ruleId = ruleId, revision = rule.revision,
            scope = scope.folder?.let(::canonicalFolder), category = scope.category,
            subcategory = scope.subcategory?.takeUnless { it.endsWith("_all") }, search = scope.search.trim(),
            filterTag = scope.tag, filterAfter = scope.after, filterMinimum = scope.minimum, filterType = scope.type,
            evaluatedAt = clock.nowMillis(), token = Uuid.random().toString()))
    }

    suspend fun preview(after: String = "", verifySelection: Boolean = true): SuggestionPreview {
        val current = checkNotNull(dao.suggestionDraft()) { "Choose a rule to preview" }
        val rule = currentRule(current)
        val scope = intersect(current.scope, rule.folder)
        val category = current.filterType ?: current.category?.takeIf { it in FileTypeUtils.categories || it == "Thumbnails" }
        val categoryConflict = category != null && rule.category != null && category != rule.category
        val files = if (scope == null || categoryConflict) emptyList() else {
            val prefix = scope.trimEnd('/') + "/"
            val minimum = maxOf(rule.minimumBytes ?: 0L, current.filterMinimum ?: 0L, if (current.category == "LargeFiles") LARGE_FILE_BYTES + 1 else 0L)
            val recentSince = current.filterAfter ?: if (current.category == "RecentFiles") current.evaluatedAt - RECENT_WINDOW_MS else null
            dao.suggestionPage(prefix, prefix.dropLast(1) + "0", category ?: rule.category, current.subcategory,
                minimum, rule.minimumDays?.let { current.evaluatedAt - it * DAY_MILLIS },
                recentSince, current.search, after, PAGE_SIZE + 1, current.filterTag)
        }
        val selected = dao.suggestionSelection()
        val exclusions = if (!verifySelection) emptyMap() else buildMap {
            for (entry in selected) {
                val reason = if (current.filterTag != null && current.filterTag !in dao.tagIds(entry.path)) {
                    "File no longer matches the tag filter"
                } else inspectSelection(entry)
                if (reason != null) put(entry.path, reason)
            }
        }
        return SuggestionPreview(current, rule, files.take(PAGE_SIZE), selected, exclusions,
            files.getOrNull(PAGE_SIZE - 1)?.path?.takeIf { files.size > PAGE_SIZE })
    }

    suspend fun select(preview: SuggestionPreview, file: FileMetadata, selected: Boolean) = edits.withLock {
        check(dao.suggestionDraft() == preview.draft) { "Review changed" }
        currentRule(preview.draft)
        if (!selected) {
            dao.unselectSuggestion(file.path)
            return@withLock
        }
        check(file in preview.files) { "Open a fresh preview" }
        val live = storage.identify(file.path) ?: throw FileStorageException(FileAccess.Missing)
        check(!live.file.isDirectory && live.file.size == file.size && live.file.lastModified == file.lastModified) {
            "File changed. Refresh the folder before applying this rule."
        }
        dao.selectSuggestion(FileSuggestionSelection(path = file.path, name = live.file.name, bytes = file.size, stamp = live.stamp))
    }

    suspend fun removeSelection(draft: FileSuggestionDraft, path: String) = edits.withLock {
        check(dao.suggestionDraft() == draft) { "Review changed" }
        dao.unselectSuggestion(path)
    }

    suspend fun reviewMove(preview: SuggestionPreview, folder: String): TransferReview {
        currentRule(preview.draft)
        check(dao.suggestionDraft() == preview.draft && dao.suggestionSelection() == preview.selected) { "Selection changed" }
        return workspace.review(folder, preview.selected.map { it.toTrayEntry(preview.draft.evaluatedAt) })
    }

    fun apply(preview: SuggestionPreview, action: OrganizationAction) =
        workspace.applySuggestion(preview.draft, preview.rule, preview.selected, action)

    private suspend fun currentRule(draft: FileSuggestionDraft): FileOrganizationRule {
        val rule = dao.organizationRule(draft.ruleId)
        check(rule != null && rule.revision == draft.revision) { "Rule changed. Start a fresh preview." }
        return rule
    }

    private suspend fun inspectSelection(item: FileSuggestionSelection): String? = try {
        val live = storage.identify(item.path)
        when {
            live == null -> "File unavailable"
            live.file.isDirectory || live.stamp != item.stamp -> "File changed since selection"
            else -> null
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        error.message ?: "File unavailable"
    }

    private fun canonicalFolder(path: String): String {
        val folder = path.trim().trimEnd('/')
        require(folder.split('/').none { it == "." || it == ".." }) { "Choose a canonical folder path" }
        return folder.ifEmpty { "/" }
    }

    private fun intersect(first: String?, second: String?): String? {
        val a = first ?: "/"
        val b = second ?: "/"
        return when {
            a == b || b.startsWith(a.trimEnd('/') + "/") -> b
            a.startsWith(b.trimEnd('/') + "/") -> a
            else -> null
        }
    }

    companion object {
        private const val PAGE_SIZE = 60
        private const val DAY_MILLIS = 86_400_000L

        fun newRule() = FileOrganizationRule(Uuid.random().toString(), "", null, null, null, null, 0)
    }
}
