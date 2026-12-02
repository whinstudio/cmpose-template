package com.kturker.multiplatform.core.auth

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import org.koin.mp.KoinPlatform.getKoin

internal actual fun appImageLoader(): ImageLoader =
    SingletonImageLoader.get(getKoin().get<Context>())
