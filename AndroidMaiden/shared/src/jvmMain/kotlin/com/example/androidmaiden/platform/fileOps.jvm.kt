package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.model.*
import java.io.File

actual fun listFiles(path: String): List<FileSysNode> {
    val directory = File(path)
    if (!directory.exists() || !directory.isDirectory) {
        return emptyList()
    }
    return directory.listFiles()?.map { file ->
        FileSysNode(
            name = file.name,
            path = file.absolutePath,
            nodeType = if (file.isDirectory) NodeType.FOLDER else NodeType.FILE,
            size = if (file.isFile) file.length() else null,
            lastModified = file.lastModified()
        )
    } ?: emptyList()
}
