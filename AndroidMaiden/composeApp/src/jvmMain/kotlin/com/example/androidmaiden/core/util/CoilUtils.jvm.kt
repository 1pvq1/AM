package com.example.androidmaiden.core.util

import coil3.*

/** Builds the desktop image loader used by the shared Compose UI. */
actual fun getAsyncImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context).build()
