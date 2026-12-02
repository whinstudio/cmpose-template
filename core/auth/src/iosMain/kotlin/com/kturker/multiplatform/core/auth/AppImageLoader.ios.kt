package com.kturker.multiplatform.core.auth

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader

internal actual fun appImageLoader(): ImageLoader =
    SingletonImageLoader.get(PlatformContext.INSTANCE)
