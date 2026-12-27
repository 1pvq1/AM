package com.example.androidmaiden.presentation.ui.screens.themeMatching

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.character.CharacterBackend
import com.example.androidmaiden.domain.character.CharacterInput
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeClass
import com.example.androidmaiden.presentation.ui.features.character.BundledCharacterActionCatalog
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class ThemeMatchingMotionTest {
    @Test
    fun pausedTeaIsVisibleBesideThePlayableLibrary() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        val director = AnimationDirector(scope, preview = true)
        try {
            director.submit(CharacterInput.SetRegistry(BundledCharacterActionCatalog().load()))
            director.submit(CharacterInput.UseBackend(CharacterBackend.LAYERED))
            director.submit(CharacterInput.Visibility(true))
            val actions = requireNotNull(director.registry.value).actions(CharacterBackend.LAYERED)
            val tea = actions.single { (it.binding as RendererBinding.Layered).pose == LayeredPose.INSPECT_TEA }
            director.submit(CharacterInput.Select(tea.id, loop = true))
            director.frame(0)
            director.frame(1_400_000_000)
            director.submit(CharacterInput.Playing(false))
            val state = ThemeMatchingUiState(
                activeAction = tea.id, actions = actions, artStyle = AvatarArtStyle.DETAILED_25D, isPlaying = false
            )
            val report = Files.createDirectories(Path.of("build/reports/layered-motion"))
            for (width in listOf(720, 1040)) {
                val height = 780
                val scene = ImageComposeScene(width, height, density = Density(1f)) {
                    CompositionLocalProvider(
                        LocalLifecycleOwner provides owner,
                        LocalWindowSizeClass provides WindowSizeClass.calculate(width.dp, height.dp)
                    ) {
                        AppTheme(themeMode = if (width == 720) ThemeMode.DARK else ThemeMode.LIGHT) {
                            ThemeMatchingContent(state, {}, {}, {}, {}, {}, director = director)
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { frame ->
                        val output = report.resolve("theme-tea-$width.png")
                        requireNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use { Files.write(output, it.bytes) }
                        val screen = ImageIO.read(output.toFile())
                        val colors = screen.getRGB(width / 2, 260, width / 2, 400, null, 0, width / 2)
                        assertTrue(colors.toSet().size > 1000, "Missing painted preview at width $width")
                        assertEquals(1400.0, director.state.value.body.positionMs)
                    }
                } finally {
                    scene.close()
                }
            }
        } finally {
            scope.cancel()
        }
    }
}
