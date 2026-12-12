package com.example.androidmaiden.platform

import android.os.Environment
import com.example.androidmaiden.data.repository.FileIndexer
import com.example.androidmaiden.domain.service.FileSystemScanner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android bridge for index refresh and existing physical file actions. */
class AndroidFileSystemScanner(private val indexer: FileIndexer) : FileSystemScanner {
    private val rootPath = Environment.getExternalStorageDirectory().absolutePath

    override suspend fun syncRoot() = indexer.refresh()

    /**
     * Placeholder for stopping an active sync operation.
     */
    override suspend fun stopSync() {
        // Implementation for stopping sync if needed
    }

    /**
     * Returns the base path being scanned.
     */
    override fun getScannedPath(): String {
        return rootPath
    }

    /**
     * Deletes a file or directory from physical storage.
     */
    override suspend fun deleteFile(path: String): Boolean = withContext(Dispatchers.IO) {
        val file = File(path)
        if (file.exists()) {
            if (file.isDirectory) {
                file.deleteRecursively()
            } else {
                file.delete()
            }
        } else {
            true
        }
    }

    /**
     * Renames a file or directory physically.
     */
    override suspend fun renameFile(oldPath: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val oldFile = File(oldPath)
        if (!oldFile.exists()) return@withContext false
        
        val parent = oldFile.parentFile ?: return@withContext false
        val newFile = File(parent, newName)
        
        if (newFile.exists()) return@withContext false
        
        oldFile.renameTo(newFile)
    }

    /**
     * Moves a file or directory to a new location.
     */
    override suspend fun moveFile(sourcePath: String, targetPath: String): Boolean = withContext(Dispatchers.IO) {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) return@withContext false
        
        val targetFile = File(targetPath)
        if (targetFile.exists()) return@withContext false
        
        targetFile.parentFile?.let {
            if (!it.exists()) it.mkdirs()
        }
        
        sourceFile.renameTo(targetFile)
    }
}
