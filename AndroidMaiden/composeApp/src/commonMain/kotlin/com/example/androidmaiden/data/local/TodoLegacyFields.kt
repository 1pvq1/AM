package com.example.androidmaiden.data.local

import com.example.androidmaiden.domain.model.*

/** Decodes older task fields while leaving the original columns available for recovery. */
internal object TodoLegacyFields {
    /** Reads the comma-separated tags used by Room version 6. */
    fun tags(raw: String?): List<String> =
        raw.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase)

    /** Reads checklist rows and recovers vertical bars within step titles. */
    fun steps(raw: String?): List<Subtask> {
        if (raw.isNullOrBlank()) return emptyList()
        val result = mutableListOf<Subtask>()
        val record = StringBuilder()
        for (line in raw.lineSequence()) {
            if (record.isNotEmpty()) record.append('\n')
            record.append(line)
            val first = record.indexOf("|")
            val last = record.lastIndexOf("|")
            if (first <= 0 || last <= first) continue
            val status = record.substring(last + 1)
            if (status != "true" && status != "false") continue
            result += Subtask(record.substring(0, first), record.substring(first + 1, last), status == "true")
            record.clear()
        }
        return result
    }
}
