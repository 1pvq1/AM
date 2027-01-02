package com.example.androidmaiden.platform.files

import com.example.androidmaiden.data.repository.FileIndexer
import com.example.androidmaiden.domain.service.FileSystemScanner

/** Refresh only. All writes go through the operation journal. */
class AndroidFileSystemScanner(private val indexer: FileIndexer) : FileSystemScanner {
    override suspend fun syncRoot() = indexer.refresh()
}
