package com.example.androidmaiden.domain.model

/** The IDs and generation of a deletion, used to undo exactly that operation. */
data class TodoDeletion(val ids: List<Long>, val token: String)
