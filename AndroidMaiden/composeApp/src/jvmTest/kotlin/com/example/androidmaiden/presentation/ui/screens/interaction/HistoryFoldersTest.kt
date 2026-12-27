package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.assistant.defaultProjectFolder
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import com.example.androidmaiden.data.local.ChatFolder
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class HistoryFoldersTest {
    @Test
    fun rendersFoldersBeforeAndAfterSelection() {
        val folders = listOf(ChatFolder("1", "Work"), ChatFolder("2", "Personal projects"))
        for (width in listOf(360, 720)) {
            val images = mutableSetOf<Int>()
            for (active in listOf("all", "1")) {
                val scene = ImageComposeScene(width, 220, density = Density(1f)) {
                    AppTheme(themeMode = if (width == 360) ThemeMode.DARK else ThemeMode.LIGHT) {
                        Surface(Modifier.fillMaxSize()) {
                            Box(Modifier.padding(12.dp)) { HistoryFolders(folders + defaultProjectFolder.copy(name = stringResource(defaultProjectFolder.name)), active) {} }
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { image ->
                        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                            File("build/reports/history").apply { mkdirs() }
                                .resolve("$width-$active.png").writeBytes(it.bytes)
                            assertTrue(images.add(it.bytes.contentHashCode()))
                        }
                    }
                } finally {
                    scene.close()
                }
            }
        }
    }
}
