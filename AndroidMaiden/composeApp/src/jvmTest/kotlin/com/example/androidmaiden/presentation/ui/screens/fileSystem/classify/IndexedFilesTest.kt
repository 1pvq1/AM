@file:OptIn(kotlin.time.ExperimentalTime::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.screens.fileSystem.initialCategories
import com.example.androidmaiden.presentation.privacy.PrivacyProvider
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import com.example.androidmaiden.domain.model.FilePrivacySettings
import com.example.androidmaiden.data.repository.AppBranch
import com.example.androidmaiden.data.repository.AppTree
import com.example.androidmaiden.data.repository.AppDescriptor
import com.example.androidmaiden.presentation.ui.screens.pages.CompactHeader
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import java.nio.file.Files
import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import com.example.androidmaiden.domain.model.SubcategoryInfo
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components.MainTopBar
import java.nio.file.Path
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

class IndexedFilesTest {
    private val report = Files.createDirectories(Path.of("build/reports/classify"))
    private fun ImageComposeScene.capture(name: String) {
        repeat(3) { render().close() }
        render().use { frame ->
            requireNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use {
                Files.write(report.resolve("$name.png"), it.bytes)
            }
        }
    }

    @Test
    fun filterSheetStagesChangesAndKeepsCategoryScope() {
        var applied: ClassifyQuery? = null
        var dismissals = 0
        val query = ClassifyQuery("LargeFiles")
        val window = BrowseWindow(query, emptyList(), 0, 0,
            listOf(com.example.androidmaiden.domain.model.Tag(42, "Work", "#ffffff")),
            { applied = it }, {}, {})
        val scene = ImageComposeScene(360, 540, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize()) {
                    FileFilters(window, 123, emptyList()) { dismissals++ }
                }
            }
        }
        try {
            scene.capture("filter-sheet")
            fun click(x: Float, y: Float) {
                val point = Offset(x, y)
                scene.sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse,
                    buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse,
                    button = PointerButton.Primary)
                repeat(3) { scene.render().close() }
            }
            click(50f, 88f)
            click(200f, 367f)
            assertNull(applied)
            assertEquals(1, dismissals)
            click(308f, 22f)
            click(300f, 368f)
            assertEquals(query, applied)
            click(55f, 88f)
            click(53f, 247f)
            click(46f, 310f)
            assertEquals(query, applied)
            click(300f, 368f)
            assertEquals(query.copy(fileType = "Images", recentSince = 123, tag = 42), applied)
        } finally { scene.close() }
    }

    @Test
    fun appIdentityMaskingDoesNotExposePackageOrLabel() {
        fun render(name: String) {
            val tree = AppTree(listOf(AppBranch("org.example.$name", AppDescriptor(name, "Audio"),
                emptyList(), count = 7, bytes = 4096)), false, 1700000000000L)
            val scene = ImageComposeScene(400, 480, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.DARK) {
                    PrivacyProvider(DeveloperDisplaySettings(developer = true, privacy = FilePrivacySettings(true))) {
                        Surface(Modifier.fillMaxSize()) {
                            Column {
                                CompactHeader("Apps", Icons.Default.Apps, {}) {}
                                AppFilesTree(tree)
                            }
                        }
                    }
                }
            }
            try { scene.capture(name) } finally { scene.close() }
        }
        render("music")
        render("player")
        assertContentEquals(Files.readAllBytes(report.resolve("music.png")),
            Files.readAllBytes(report.resolve("player.png")))
    }

    @Test
    fun compactHeaderAndOthersCells() {
        val png = report.resolve("lake.png").toAbsolutePath()
        val sample = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 100) for (y in 0 until 100) {
            sample.setRGB(x, y, if (y < 50) 0x1979ec else 0xffbf45)
        }
        ImageIO.write(sample, "png", png.toFile())
        for (type in listOf("Other", "Thumbnails", "Images", "Classify")) {
            for (mode in listOf(ViewMode.GRID, ViewMode.LIST)) {
                val files = when (type) {
                    "Thumbnails" -> listOf(file(0).copy(path = png.toString(), name = "lake.png"),
                        file(1).copy(path = "/missing.jpg", name = "missing.jpg"))
                    else -> listOf(file(0).copy(name = "data.xyz", path = "/storage/emulated/0/Android/media/org.sample.music/data.xyz"),
                        file(1).copy(name = "track.bin"), file(2).copy(name = "export.abc", parentPath = "/Downloads"))
                }
                val source = AppSource(files[1].path, "org.example.photos", "Gallery", "MediaStore contributor")
                val window = BrowseWindow(ClassifyQuery(type), listOf(FileBucket(
                    when (type) {
                        "Images" -> "2023-11"
                        "Other" -> "D"
                        else -> "L"
                    }, files.size)),
                    0, 0, emptyList(), {}, {}, {}, mode, sources = mapOf(source.path to source))
                val scene = ImageComposeScene(320, 560, density = Density(1f, 1.2f)) {
                    AppTheme(themeMode = ThemeMode.DARK) {
                        Surface(Modifier.fillMaxSize()) {
                            if (type == "Classify") Column { MainTopBar(false, mode, {}, {}, {}, {}) }
                            else FilesListPage(type, files, {},
                                if (type == "Images") listOf(SubcategoryInfo("camera", "Camera Photos", 3)) else emptyList(),
                                window = window, onSuggestions = {})
                        }
                    }
                }
                try {
                    val name = "$type-$mode"
                    scene.capture(name)
                    if (type == "Thumbnails") {
                        fun loaded(): Boolean {
                            val image = ImageIO.read(report.resolve("$name.png").toFile())
                            return (0 until image.height step 3).any { y ->
                                (0 until image.width step 3).any { x -> (image.getRGB(x, y) and 0xffffff) == 0x1979ec }
                            }
                        }
                        for (attempt in 1..25) {
                            if (loaded()) break
                            Thread.sleep(40)
                            scene.capture(name)
                        }
                        assertTrue(loaded(), "Expected local thumbnail in $mode")
                    }
                } finally { scene.close() }
            }
        }
    }

    @Test
    fun queryDefaultsAndRestoration() {
        assertEquals(2800, windowStart(2900))
        assertEquals(0, windowStart(0))
        assertEquals(FileOrder.DATE, ClassifyQuery("Videos").order)
        assertEquals(FileOrder.NAME, ClassifyQuery("APKs").order)
        assertTrue(ClassifyQuery("LargeFiles").descending)
        val restored = restoreQuery("Documents", "/sd", "DATE|false|pdf|8|true|true", 91)
        assertEquals(ClassifyQuery("Documents", "/sd", "pdf", 8, 91, true, FileOrder.DATE, false), restored)
        assertEquals(listOf(0, 11, 113), sections(listOf(FileBucket("A", 10), FileBucket("B", 101),
            FileBucket("Z", 30))).map { it.header })
    }

    private fun file(i: Int): FileItem {
        val name = when {
            i >= 2900 -> "Zone"
            i >= 1400 -> "Notes"
            else -> "Agenda"
        } + " $i.txt"
        return FileItem("/sample/$name", name, false, 1700000000000L, 12345, "/sample")
    }

    @Test
    fun rendersDetailControlsAndHeaders() {
        for (width in listOf(320, 720)) for (order in FileOrder.entries) {
            val category = when (order) {
                FileOrder.SIZE -> "LargeFiles"
                FileOrder.DATE -> "Audio"
                FileOrder.NAME -> "Documents"
            }
            val labels = when (order) {
                FileOrder.NAME -> listOf("B", "N", "Z")
                FileOrder.SIZE -> listOf("3", "2", "1")
                FileOrder.DATE -> listOf("2026-03", "2026-02", "2026-01")
            }
            val samples = List(12) { i ->
                val group = i / 4
                val name = when (order) {
                    FileOrder.NAME -> listOf("Budget", "Notes", "Zoo")[group] + " $i.txt"
                    FileOrder.SIZE -> "Archive $i.zip"
                    FileOrder.DATE -> "Recording $i.wav"
                }
                file(i).copy(
                    name = name, path = "/sample/$name",
                    size = if (order == FileOrder.SIZE) listOf(1300L, 720L, 240L)[group] * 1048576 else 12345L,
                    lastModified = if (order == FileOrder.DATE) listOf(1773576000000L, 1771156800000L, 1768478400000L)[group]
                        else 1700000000000L
                )
            }
            val window = BrowseWindow(restoreQuery(category, null, null, 1), labels.map { FileBucket(it, 4) },
                0, 0, listOf(com.example.androidmaiden.domain.model.Tag(1, "Work", "#ffffff")), {}, {}, {})
            val scene = ImageComposeScene(width, 700, density = Density(1f, if (width == 320) 1.25f else 1f)) {
                CompositionLocalProvider(LocalLayoutDirection provides if (width == 720) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    AppTheme(themeMode = if (width == 320) ThemeMode.DARK else ThemeMode.LIGHT) {
                        FilesListPage(initialCategories.first { it.type == category }.name, samples, {},
                            window = window, onSuggestions = {})
                    }
                }
            }
            try { scene.capture("$order-$width") } finally { scene.close() }
        }
    }

    @Test
    fun conversationAnchorKeysRemainIndependentOfFilePositions() {
        val jumps = mutableListOf<String>()
        var active by mutableIntStateOf(0)
        val anchors = listOf(
            IndexAnchor("start", "01", "January", "message-100"),
            IndexAnchor("bookmark", "★", "Saved message", "message-589")
        )
        val scene = ImageComposeScene(360, 600, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.DARK) {
                Box(Modifier.fillMaxSize()) {
                    EdgeIndex(anchors, active, false, "Jump to message") { jumps.add(it) }
                }
            }
        }
        try {
            repeat(2) { scene.render().close() }
            scene.sendPointerEvent(PointerEventType.Press, Offset(340f, 72f), type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Move, Offset(340f, 528f), type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.capture("bookmark")
            scene.sendPointerEvent(PointerEventType.Release, Offset(340f, 528f), type = PointerType.Mouse,
                button = PointerButton.Primary)
            active = 1
            repeat(3) { scene.render().close() }
            assertEquals(listOf("message-589"), jumps)
        } finally { scene.close() }
    }

    @Test
    fun adjacentHeadersPushAndReleaseInBothDirections() {
        for (mode in listOf(ViewMode.LIST, ViewMode.GRID)) {
            val state = LazyGridState()
            val groups = listOf(FileBucket("A", 9), FileBucket("N", 90))
            val scene = ImageComposeScene(360, 400, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    FileCellFactory(mode, "Other", List(99) { file(if (it < 9) it else 1400 + it) }, 3,
                        BrowseWindow(ClassifyQuery("Other"), groups, 0, 0, emptyList(), {}, {}, {}),
                        {}, {}, state)
                }
            }
            try {
                repeat(3) { scene.render().close() }
                val height = state.layoutInfo.visibleItemsInfo.first { it.index == 0 }.size.height
                state.requestScrollToItem(10, -height / 2)
                scene.capture("push-$mode")
                val items = state.layoutInfo.visibleItemsInfo
                val old = items.first { it.index == 0 }
                val next = items.first { it.index == 10 }
                assertTrue(old.offset.y < 0)
                assertEquals(next.offset.y, old.offset.y + height)
                state.requestScrollToItem(13)
                repeat(3) { scene.render().close() }
                assertEquals(0, state.layoutInfo.visibleItemsInfo.first { it.index == 10 }.offset.y)
                state.requestScrollToItem(4)
                repeat(3) { scene.render().close() }
                assertEquals(0, state.layoutInfo.visibleItemsInfo.first { it.index == 0 }.offset.y)
            } finally { scene.close() }
        }
    }

    @Test
    fun dragIntoUnloadedGroupThenReturn() {
        for (mode in listOf(ViewMode.LIST, ViewMode.GRID)) {
            var start by mutableIntStateOf(0)
            var top = -1
            val groups = listOf(FileBucket("A", 1400), FileBucket("N", 1500), FileBucket("Z", 100))
            val scene = ImageComposeScene(360, 600, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.DARK) {
                    Surface(Modifier.fillMaxSize()) {
                        FileCellFactory(mode, "Other", List(100) { file(it + start) }, 3,
                            BrowseWindow(ClassifyQuery("Other"), groups, start, 0, emptyList(), {}, {
                                top = it
                                start = it / 100 * 100
                            }, {}), {}, {})
                    }
                }
            }
            fun event(type: PointerEventType, y: Float) {
                scene.sendPointerEvent(type, Offset(346f, y), type = PointerType.Mouse,
                    buttons = PointerButtons(isPrimaryPressed = type != PointerEventType.Release),
                    button = if (type == PointerEventType.Move) null else PointerButton.Primary)
                repeat(4) { scene.render().close() }
            }
            try {
                scene.capture("initial-$mode")
                event(PointerEventType.Press, 72f)
                event(PointerEventType.Move, 300f)
                event(PointerEventType.Move, 528f)
                scene.capture("drag-$mode")
                event(PointerEventType.Release, 528f)
                assertEquals(2900, top)
                event(PointerEventType.Press, 528f)
                event(PointerEventType.Move, 72f)
                event(PointerEventType.Release, 72f)
                assertEquals(0, top)
            } finally { scene.close() }
        }
    }
}
