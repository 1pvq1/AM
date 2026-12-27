package com.example.androidmaiden.data.local

import androidx.room.RoomRawQuery

const val LARGE_FILE_BYTES = 50L * 1024 * 1024
const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

sealed interface StorageScope {
    data object All : StorageScope
    data class Volume(val path: String) : StorageScope
    data class Folder(val path: String) : StorageScope

    val root: String? get() = when (this) {
        All -> null
        is Volume -> path
        is Folder -> path
    }?.trimEnd('/')
    val prefix get() = root?.plus("/") ?: ""
    val upper get() = root?.plus("0")
}

enum class FileOrder { NAME, DATE, SIZE }

data class FileBucket(val label: String, val total: Int)

/** All three reads share the predicate and ordering. Only fixed SQL fragments enter the text. */
data class ClassifyQuery(
    val category: String,
    val volume: String? = null,
    val subtype: String? = null,
    val tag: Long? = null,
    val recentSince: Long? = null,
    val large: Boolean = false,
    val order: FileOrder = defaultOrder(category),
    val descending: Boolean = order != FileOrder.NAME,
    val fileType: String? = null
) {
    companion object {
        fun defaultOrder(category: String) = when (category) {
            "LargeFiles" -> FileOrder.SIZE
            "Images", "Videos", "RecentFiles" -> FileOrder.DATE
            else -> FileOrder.NAME
        }
    }

    val mixedTypes get() = category == "LargeFiles" || category == "RecentFiles"

    private val bucket get() = when (order) {
        FileOrder.NAME -> """CASE WHEN upper(substr(name,1,1)) GLOB '[A-Z]'
            THEN upper(substr(name,1,1)) ELSE '#' END"""
        FileOrder.DATE -> "coalesce(strftime('%Y-%m', lastModified/1000, 'unixepoch', 'localtime'), 'Unknown')"
        FileOrder.SIZE -> """CASE WHEN size >= 1073741824 THEN '3'
            WHEN size >= 524288000 THEN '2' WHEN size >= 104857600 THEN '1' ELSE '0' END"""
    }

    private val direction get() = if (descending) "DESC" else "ASC"
    private val ordering get() = when (order) {
        FileOrder.NAME -> "($bucket) $direction, name COLLATE NOCASE $direction, path"
        FileOrder.DATE -> "lastModified $direction, path"
        FileOrder.SIZE -> "size $direction, path"
    }

    private fun query(select: String, suffix: String, key: String? = null): RoomRawQuery {
        val values = mutableListOf<String>()
        val where = buildString {
            append(" FROM file_metadata WHERE isTrash = 0 AND isDirectory = 0")
            volume?.trimEnd('/')?.let {
                append(" AND path >= ? AND path < ?")
                values.add("$it/")
                values.add("${it}0")
            }
            val type = if (mixedTypes) fileType else category
            if (type != null) {
                append(" AND ($DISPLAY_TYPE) = ?")
                values.add(type)
            }
            subtype?.takeUnless { it.endsWith("_all") }?.let {
                append(" AND subcategory = ?")
                values.add(it)
            }
            if (large || category == "LargeFiles") append(" AND size > $LARGE_FILE_BYTES")
            if (recentSince != null) append(" AND lastModified > $recentSince")
            if (tag != null) append(" AND EXISTS (SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path AND x.tagId = $tag)")
        }
        if (key != null) values.add(key)
        return RoomRawQuery("$select$where $suffix") { statement ->
            values.forEachIndexed { i, value -> statement.bindText(i + 1, value) }
        }
    }

    fun groups() = query("SELECT $bucket AS label, count(*) AS total", "GROUP BY label ORDER BY label $direction")

    fun window(offset: Int, limit: Int): RoomRawQuery {
        require(offset >= 0 && limit in 1..300)
        return query("SELECT *", "ORDER BY $ordering LIMIT $limit OFFSET $offset")
    }

    fun position(path: String) = query(
        "SELECT ordinal FROM (SELECT path, row_number() OVER (ORDER BY $ordering) - 1 AS ordinal",
        ") WHERE path = ?", path
    )
}
