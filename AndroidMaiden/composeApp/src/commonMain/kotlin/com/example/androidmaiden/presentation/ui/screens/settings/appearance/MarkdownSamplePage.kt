package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import com.example.androidmaiden.presentation.ui.screens.pages.*
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkdownSamplePage(back: () -> Unit) {
    BasePage(com.example.androidmaiden.platform.stringResource("chat_preview_markdown"), navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
        onNavigationIconClick = back, appBarType = AppBarType.SMALL) { padding ->
        MarkdownRenderer(sample, richMarkdown = true,
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(AppSpacing.large))
    }
}

private val sample = """
# A walk along the river

Leave **before sunset** for the *best light*.

## Pack for the trail

- Water and a snack
- A light jacket

> The bridge closes at dusk.

1. Follow the blue markers.
2. Turn left at the old mill.

| Stop | Distance |
| --- | --- |
| Bridge | 2 km |
| Mill | 4 km |

Use `distance` to track the route.

```kotlin
val distance = listOf(2, 4)
println(distance.last())
```
""".trimIndent()
