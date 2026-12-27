package com.example.androidmaiden.domain.service

/** Refreshes mounted volumes. Cancellation follows the calling coroutine. */
fun interface FileSystemScanner {
    suspend fun syncRoot(): FileAccess
}
