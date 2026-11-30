package com.example.androidmaiden.domain.model

/**
 * Domain model representing a sub-topic / topic within a broader task group.
 *
 * @property name Name of the sub-topic (e.g., "ML", "DL", "NLP").
 * @property groupName Name of the parent group (e.g., "Learn AI").
 * @property items List of granular to-do items belonging to this sub-topic.
 * @property totalCount Total number of tasks under this sub-topic.
 * @property completedCount Count of completed tasks under this sub-topic.
 * @property isCompleted True if all contained tasks under this sub-topic are marked complete.
 */
data class TodoSubTopic(
    val name: String,
    val groupName: String,
    val items: List<TodoItem> = emptyList(),
    val totalCount: Int = items.size,
    val completedCount: Int = items.count { it.isChecked }
) {
    val isCompleted: Boolean get() = totalCount > 0 && completedCount == totalCount
}

/**
 * Domain model representing a high-level task group consolidating multiple sub-topics.
 *
 * @property name Name of the group (e.g., "Learn AI", "Work Projects").
 * @property subTopics List of sub-topics belonging to this group.
 * @property totalCount Combined total count of tasks across all sub-topics in this group.
 * @property completedCount Combined count of completed tasks across all sub-topics.
 */
data class TodoGroup(
    val name: String,
    val subTopics: List<TodoSubTopic> = emptyList(),
    val totalCount: Int = subTopics.sumOf { it.totalCount },
    val completedCount: Int = subTopics.sumOf { it.completedCount }
)

/**
 * UI View Mode for the To-Do feature screen.
 */
enum class TodoViewMode {
    LIST, GROUPS
}
