package com.example.androidmaiden.platform

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.cinterop.ExperimentalForeignApi
import okio.Path.Companion.toPath
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/**
 * iOS implementation for creating DataStore.
 */
actual fun createDataStore(context: Any?): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath {
        "${documentsDirectory()}/$DATASTORE_FILE_NAME".toPath()
    }

@OptIn(ExperimentalForeignApi::class)
internal fun documentsDirectory(): String {
    val directory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null
    )
    return requireNotNull(directory?.path)
}
