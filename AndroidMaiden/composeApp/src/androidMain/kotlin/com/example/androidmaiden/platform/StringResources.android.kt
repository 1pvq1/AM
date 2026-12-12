package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources

@Composable
actual fun stringResource(id: String): String {
    val resources = LocalResources.current
    val resourceId = resources.getIdentifier(id, "string", LocalContext.current.packageName)
    return if (resourceId != 0) {
        resources.getString(resourceId)
    } else {
        ""
    }
}

@Composable
actual fun stringResource(id: String, vararg formatArgs: Any): String {
    val resources = LocalResources.current
    val resourceId = resources.getIdentifier(id, "string", LocalContext.current.packageName)
    return if (resourceId != 0) {
        resources.getString(resourceId, *formatArgs)
    } else {
        ""
    }
}
