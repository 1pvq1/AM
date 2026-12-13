package com.example.androidmaiden.domain.service

data class FileAppContext(
    val packageName: String,
    val label: String?,
    val source: String,
    val installed: Boolean? = null
)

data class CleanupFile(
    val identity: FileIdentity,
    val volume: String,
    val app: FileAppContext?,
    val ownedCache: Boolean,
    val managedDirectory: Boolean
)

data class RecyclePayload(val sha256: String, val size: Long, val directory: Boolean)

/** Validates shared storage and owns physical access to the private bin on each original volume. */
interface CleanupStorage {
    suspend fun roots(): List<String>
    suspend fun volumeAt(path: String): String
    suspend fun inspect(path: String): CleanupFile?
    suspend fun contextFor(path: String): FileAppContext?
    suspend fun cacheFiles(olderThan: Long): List<String>
    suspend fun emptyDirectory(path: String, expected: String): Boolean
    suspend fun digest(path: String, expected: String): String
    suspend fun stageInBin(source: CleanupFile, id: String): RecyclePayload
    suspend fun binPayload(volume: String, id: String): RecyclePayload?
    suspend fun removeOriginal(source: CleanupFile)
    suspend fun restoreFromBin(volume: String, id: String, path: String, expected: RecyclePayload): FileIdentity
    suspend fun purgeBin(volume: String, id: String, expected: RecyclePayload)
}
