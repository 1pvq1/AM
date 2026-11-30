@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.domain.usecase

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*
import kotlin.time.ExperimentalTime

/** Built-in task views. */
enum class TodoFilter(val label: String) {
    ALL("All"), INBOX("Inbox"), ACTIVE("Active"), OVERDUE("Overdue"),
    TODAY("Today"), UPCOMING("Upcoming"), COMPLETED("Completed"), TRASH("Recently Deleted")
}

/** Sort options for ordering tasks. */
enum class TodoSortOrder(val label: String) {
    CREATED_AT("Newest"), DUE_DATE("Due date"), PRIORITY("Priority"), TITLE("Title")
}

/** Filters applied together to a task list. */
data class TodoQuery(
    val search: String = "",
    val filter: TodoFilter = TodoFilter.ALL,
    val category: String? = null,
    val priority: TodoPriority? = null,
    val tags: Set<String> = emptySet(),
    val sort: TodoSortOrder = TodoSortOrder.CREATED_AT,
    val groupName: String? = null,
    val subTopic: String? = null
)

/** Projects one shared task stream into the task screen and home panel views. */
class GetTodosUseCase(private val repository: TodoRepository) {
    /** Observes persisted tasks before applying presentation filters. */
    fun observe(): Flow<List<TodoItem>> = repository.observeTasks()

    /** Applies search, date/status, category, priority, group, sub-topic, and all selected tags before sorting. */
    fun filter(items: List<TodoItem>, query: TodoQuery, today: LocalDate): List<TodoItem> {
        val keyword = query.search.trim()
        val lastUpcoming = today.plus(7, DateTimeUnit.DAY)
        return items.filter { item ->
            val due = item.dueDate
            val matchesView = if (query.filter == TodoFilter.TRASH) {
                item.deletedAt != null
            } else {
                item.deletedAt == null && when (query.filter) {
                    TodoFilter.ALL -> true
                    TodoFilter.ACTIVE -> !item.isChecked
                    TodoFilter.COMPLETED -> item.isChecked
                    TodoFilter.INBOX -> !item.isChecked && item.category.isNullOrBlank()
                    TodoFilter.OVERDUE -> !item.isChecked && due != null && due < today
                    TodoFilter.TODAY -> !item.isChecked && due == today
                    TodoFilter.UPCOMING -> !item.isChecked && due != null && due > today && due <= lastUpcoming
                    TodoFilter.TRASH -> false
                }
            }
            matchesView &&
                (keyword.isEmpty() || sequenceOf(item.text, item.description, item.category, item.groupName, item.subTopic)
                    .filterNotNull().any { it.contains(keyword, ignoreCase = true) } ||
                    item.tags.any { it.contains(keyword, ignoreCase = true) }) &&
                (query.category == null || item.category.equals(query.category, ignoreCase = true)) &&
                (query.priority == null || item.priority == query.priority) &&
                (query.groupName == null || item.groupName.equals(query.groupName, ignoreCase = true)) &&
                (query.subTopic == null || item.subTopic.equals(query.subTopic, ignoreCase = true)) &&
                query.tags.all { tag -> item.tags.any { it.equals(tag, ignoreCase = true) } }
        }.sortedWith(
            when (query.sort) {
                TodoSortOrder.CREATED_AT -> compareByDescending<TodoItem> { it.createdAt }
                TodoSortOrder.DUE_DATE -> compareBy<TodoItem>({ it.dueDate == null }, { it.dueDate })
                TodoSortOrder.PRIORITY -> compareByDescending<TodoItem> { it.priority }
                TodoSortOrder.TITLE -> compareBy<TodoItem> { it.text.lowercase() }
            }.thenBy { it.id }
        )
    }

    /** Groups tasks into a multi-tier group and sub-topic hierarchy. */
    fun group(items: List<TodoItem>): List<TodoGroup> {
        val nonDeleted = items.filter { it.deletedAt == null }
        return nonDeleted
            .filter { !it.groupName.isNullOrBlank() }
            .groupBy { it.groupName!! }
            .map { (groupName, groupItems) ->
                val subTopics = groupItems
                    .groupBy { it.subTopic?.ifBlank { "General" } ?: "General" }
                    .map { (subTopicName, subTopicItems) ->
                        TodoSubTopic(
                            name = subTopicName,
                            groupName = groupName,
                            items = subTopicItems
                        )
                    }
                    .sortedBy { it.name }
                TodoGroup(
                    name = groupName,
                    subTopics = subTopics
                )
            }
            .sortedBy { it.name }
    }

    /** Selects the three highest-ranked active tasks independently of screen filters. */
    fun home(items: List<TodoItem>, today: LocalDate): List<TodoItem> =
        items.asSequence().filter { it.deletedAt == null && !it.isChecked }
            .sortedWith(compareBy<TodoItem>({ it.dueDate == null || it.dueDate >= today }, { it.dueDate == null }, { it.dueDate })
                .thenByDescending { it.priority }.thenByDescending { it.createdAt }.thenBy { it.id })
            .take(3).toList()
}
