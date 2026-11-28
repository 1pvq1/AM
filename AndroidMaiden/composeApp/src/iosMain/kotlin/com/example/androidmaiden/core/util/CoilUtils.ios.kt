package com.example.androidmaiden.core.util

import coil3.ImageLoader
import coil3.PlatformContext

actual fun getAsyncImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context).build()
