package com.example.androidmaiden.platform

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File

// A preview can migrate Room beyond the version supported by the stable launcher.
internal val desktopDataDirectory: File
    get() = File(System.getProperty("user.home"),
        if (java.lang.Boolean.getBoolean("androidmaiden.preview")) ".androidmaiden-preview" else ".androidmaiden")

/**
 * JVM (Desktop) implementation for creating DataStore.
 */
actual fun createDataStore(context: Any?): DataStore<Preferences> {
    return PreferenceDataStoreFactory.create(
        produceFile = {
            val appDir = desktopDataDirectory
            if (!appDir.exists()) {
                appDir.mkdirs()
            }
            File(appDir, DATASTORE_FILE_NAME)
        }
    )
}
