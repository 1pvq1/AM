package com.example.androidmaiden

import com.example.androidmaiden.presentation.ui.screens.settings.LocalBuildLabel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileActions
import android.content.*
import com.example.androidmaiden.presentation.ui.screens.music.MusicViewModel
import android.os.*
import android.util.*
import androidx.activity.*
import androidx.activity.compose.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ImmersiveDisplay
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.LocalImmersiveDisplay
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import com.example.androidmaiden.presentation.ui.screens.settings.Language
import com.example.androidmaiden.presentation.ui.screens.settings.general.AppLanguageSelection
import com.example.androidmaiden.presentation.ui.screens.settings.general.LocalAppLanguageSelection
import com.example.androidmaiden.worker.*

private const val TAG = "MainActivity"

/** Hosts the Android activity and forwards notification task IDs to Compose. */
class MainActivity : AppCompatActivity() {
    private val actions by viewModels<AndroidFileActions>()
    private var openTaskId by mutableStateOf<Long?>(null)
    private var language by mutableStateOf(Language.FOLLOW_SYSTEM)

    private val settings by lazy { GlobalContext.get().get<SettingsRepository>() }
    private var immersiveEnabled by mutableStateOf(false)

    /** Creates the app content and reads any notification launch request. */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate Called")

        /* Koin is initialized by MaidenApplication before Compose resolves ViewModels. */
        readTaskRequest(intent)
        refreshLanguageSelection()
        lifecycleScope.launch {
            settings.immersiveDisplay.collect { enabled ->
                immersiveEnabled = enabled
                applySystemBars()
            }
        }
        setContent {
            CompositionLocalProvider(
                LocalBuildLabel provides "${BuildConfig.VERSION_NAME} · ${BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() }}",
                LocalFileActions provides actions,
                LocalAppLanguageSelection provides AppLanguageSelection(language, ::setAppLanguage),
                LocalImmersiveDisplay provides ImmersiveDisplay(immersiveEnabled) { enabled ->
                    lifecycleScope.launch { settings.saveImmersiveDisplay(enabled) }
                }
            ) {
                App(taskToOpen = openTaskId, onTaskOpened = {
                    openTaskId = null
                    intent.removeExtra(TodoNotificationWorker.TASK_ID)
                })
            }
        }
    }

    private val music by lazy { GlobalContext.get().get<MusicViewModel>() }

    override fun onStart() {
        super.onStart()
        music.foreground(true)
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            music.foreground(false)
            actions.background()
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshLanguageSelection()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    private fun applySystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val bars = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        if (immersiveEnabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(bars)
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(bars)
        }
    }

    private fun setAppLanguage(selection: Language) {
        val locales = if (selection == Language.FOLLOW_SYSTEM) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(selection.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
        refreshLanguageSelection()
    }

    private fun refreshLanguageSelection() {
        val languageTag = AppCompatDelegate.getApplicationLocales()[0]?.language
        language = Language.entries.firstOrNull { it.tag == languageTag } ?: Language.FOLLOW_SYSTEM
    }

    /** Opens a task when the running activity receives a notification tap. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTaskRequest(intent)
    }

    /** Accepts only a valid persisted task ID from the launch intent. */
    private fun readTaskRequest(intent: Intent) {
        openTaskId = intent.getLongExtra(TodoNotificationWorker.TASK_ID, 0).takeIf { it > 0 }
    }
}

/** Renders the app with the Android preview context. */
@Preview
@Composable
fun AppAndroidPreview() {
    val context = LocalContext.current
    /* Initialize Koin for the preview environment. */
    initKoin(context)
    App()
}
