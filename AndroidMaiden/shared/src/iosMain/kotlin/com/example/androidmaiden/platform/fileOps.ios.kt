package com.example.androidmaiden.platform

import com.example.androidmaiden.domain.model.FileSysNode

// Device-wide file management and on-device model scanning are unavailable on this target.
actual fun listFiles(path: String): List<FileSysNode> = emptyList()
