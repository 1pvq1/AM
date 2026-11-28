package com.example.androidmaiden.platform

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.allStringResources
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun stringResource(id: String): String =
    Res.allStringResources[id]?.let { stringResource(it) } ?: id

@Composable
actual fun stringResource(id: String, vararg formatArgs: Any): String =
    Res.allStringResources[id]?.let { stringResource(it, *formatArgs) } ?: id
