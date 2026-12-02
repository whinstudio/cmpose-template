package com.kturker.multiplatform.core.auth

import coil3.ImageLoader

/** Coil's singleton ImageLoader, the one core:image's ImageLoaderSetup sets up when the app's UI starts. */
internal expect fun appImageLoader(): ImageLoader
