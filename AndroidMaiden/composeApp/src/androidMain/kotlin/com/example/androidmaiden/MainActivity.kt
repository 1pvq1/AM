package com.example.androidmaiden

import android.content.*
import android.os.*
import android.util.*
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.tooling.preview.Preview
import com.example.androidmaiden.worker.*

private const val TAG = "MainActivity"

/** Hosts the Android activity and forwards notification task IDs to Compose. */
class MainActivity : ComponentActivity() {
    private var openTaskId by mutableStateOf<Long?>(null)

    /** Creates the app content and reads any notification launch request. */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate Called")

        /* Koin is initialized by MaidenApplication before Compose resolves ViewModels. */
        readTaskRequest(intent)
        setContent {
            App(taskToOpen = openTaskId, onTaskOpened = {
                openTaskId = null
                intent.removeExtra(TodoNotificationWorker.TASK_ID)
            })
        }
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
