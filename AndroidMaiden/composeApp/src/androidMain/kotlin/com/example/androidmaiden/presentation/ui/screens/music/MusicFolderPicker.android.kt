package com.example.androidmaiden.presentation.ui.screens.music

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.platform.documentName
import kotlinx.coroutines.*

@Composable
internal actual fun rememberMusicFolderPicker(result: (Result<MusicDirectory?>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(result)
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        scope.launch {
            val selection = withContext(Dispatchers.IO) {
                runCatching {
                    tree?.let {
                        val id = DocumentsContract.getTreeDocumentId(tree)
                        val root = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        MusicDirectory(tree.toString(), resolver.documentName(root).ifBlank { id.substringAfterLast('/') })
                    }
                }
            }
            callback(selection)
        }
    }
    return { launcher.launch(null) }
}
