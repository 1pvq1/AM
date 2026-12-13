package com.example.androidmaiden.presentation.ui.screens.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.model.TodoItem
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.features.character.CharacterLayout
import com.example.androidmaiden.presentation.ui.features.panel.TaskPanelContent
import com.example.androidmaiden.presentation.ui.screens.todo.TodoHomeState
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class HomeRenderingTest {
    @Test
    fun rendersDashboardAcrossWidthsAndTaskStates() {
        val report = Files.createDirectories(Path.of("build/reports/home"))
        val titles = listOf("Review the weekly plan", "Book a table for Saturday evening with the team", "Water the plants")
        val tasks = titles.mapIndexed { i, title -> TodoItem(id = i + 1L, text = title, createdAt = kotlin.time.Instant.fromEpochMilliseconds(0)) }
        val active = TodoHomeState(tasks, 6, 2, false)
        fun render(name: String, width: Int, state: TodoHomeState, visible: Boolean = true) {
            val scene = ImageComposeScene(width, 760, density = Density(1f)) {
                AppTheme(themeMode = if (width >= 600) ThemeMode.DARK else ThemeMode.LIGHT) {
                    Surface(Modifier.fillMaxSize()) {
                        HomeContent(width >= 900, width in 600..899, visible, {}, CharacterLayout.Horizontal, {},
                            stringResource("home_greeting_default")) {
                            TaskPanelContent(state) { _, _ -> }
                        }
                    }
                }
            }
            try {
                scene.render().close()
                scene.render().use { image ->
                    requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                        assertTrue(it.size > 4000)
                        Files.write(report.resolve("$name.png"), it.bytes)
                    }
                }
            } finally {
                scene.close()
            }
        }
        render("compact", 360, active)
        render("wide", 1080, active)
        render("medium", 700, TodoHomeState(totalCount = 3, completedCount = 3, isLoading = false))
        render("empty", 360, TodoHomeState(isLoading = false), false)
        render("loading", 360, TodoHomeState())
        render("error", 360, active.copy(error = "Could not update this task. Try again."))
    }
}
