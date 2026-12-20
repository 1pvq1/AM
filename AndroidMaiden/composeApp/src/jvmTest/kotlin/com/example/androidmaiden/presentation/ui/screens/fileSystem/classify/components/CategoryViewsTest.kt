package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import com.example.androidmaiden.domain.model.FileHeaderPosition
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.initialCategories
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class CategoryViewsTest {
    @Test
    fun phoneGridHasTwoIndependentTargetsWhereListHasOne() {
        val report = Files.createDirectories(Path.of("build/reports/categories"))
        val categories = initialCategories.mapIndexed { i, item -> item.copy(count = i * 157, totalSizeBytes = 345678L) }
        for (grid in listOf(true, false)) {
            for (width in listOf(320, 360, 400)) {
                val position = when (width) {
                    320 -> FileHeaderPosition.CENTER
                    400 -> FileHeaderPosition.END
                    else -> FileHeaderPosition.START
                }
                val selection = mutableListOf<String>()
                val scene = ImageComposeScene(width, if (grid) 660 else 1200, density = Density(1f, if (width == 320) 1.2f else 1f)) {
                    AppTheme(themeMode = if (width == 320) ThemeMode.DARK else ThemeMode.LIGHT) {
                        Surface(Modifier.fillMaxSize()) {
                            CompositionLocalProvider(LocalFileHeaderPosition provides position) {
                                if (grid) CategoryGridView(categories, onSelect = { selection.add(it.type) })
                                else CategoryListView(categories, onSelect = { selection.add(it.type) })
                            }
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { image ->
                        requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                            Files.write(report.resolve("$width-${if (grid) "grid" else "list"}.png"), it.bytes)
                        }
                    }
                    for (x in listOf(width * .25f, width * .6f)) {
                        val point = Offset(x, if (grid) 86f else 110f)
                        scene.sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse,
                            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                        scene.sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse,
                            button = PointerButton.Primary)
                        scene.render().close()
                    }
                    assertEquals(listOf("Images", if (grid) "Videos" else "Images"), selection)
                } finally {
                    scene.close()
                }
            }
        }
    }
}
