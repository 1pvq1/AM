package com.example.androidmaiden.platform.litert

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Conservative preflight for an unregistered download. This never establishes trust.
 * Reads the v1 SectionMetadata table in schema/core/litertlm_header_schema.fbs.
 */
internal object StandaloneBundle {
    fun isComplete(stream: InputStream, size: Long): Boolean {
        val input = DataInputStream(stream)
        val prefix = ByteArray(32).also { input.readFully(it) }
        val header = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
        if (prefix.decodeToString(0, 8) != "LITERTLM" || header.getInt(8) != 1) return false
        val end = header.getLong(24)
        if (end !in 33..minOf(size, 1024L * 1024)) return false
        val bytes = ByteArray(end.toInt() - 32).also { input.readFully(it) }
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        // FlatBuffer table fields are addressed through a signed displacement to the vtable.
        fun field(table: Int, index: Int): Int {
            val vtable = table - data.getInt(table)
            val slot = 4 + index * 2
            require(slot + 2 <= data.getShort(vtable).toInt())
            val offset = data.getShort(vtable + slot).toInt()
            require(offset >= 4)
            return table + offset
        }
        fun indirect(at: Int) = at + data.getInt(at).also { require(it > 0) }

        return try {
            val sections = indirect(field(indirect(0), 1))
            val vector = indirect(field(sections, 0))
            val count = data.getInt(vector)
            if (count !in 1..4096) return false
            var model = false
            var tokenizer = false
            for (index in 1..count) {
                val section = indirect(vector + 4 * index)
                val start = data.getLong(field(section, 1))
                val limit = data.getLong(field(section, 2))
                if (start < end || start >= limit || limit > size) return false
                when (data.get(field(section, 3)).toInt()) {
                    3 -> model = true
                    4, 6 -> tokenizer = true
                }
            }
            model && tokenizer
        } catch (_: IndexOutOfBoundsException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
