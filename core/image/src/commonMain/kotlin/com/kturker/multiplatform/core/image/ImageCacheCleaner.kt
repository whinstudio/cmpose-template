package com.kturker.multiplatform.core.image

import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.kturker.multiplatform.core.domain.LocalDataCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/**
 * Empties the image caches, in memory and on disk: the pictures loaded for the signed-in user (avatars, images of
 * their content) do not stay for the next one. [caches] reads them when the cleaner runs.
 */
class ImageCacheCleaner internal constructor(private val caches: () -> Pair<MemoryCache?, DiskCache?>) :
    LocalDataCleaner {

    override suspend fun clear() {
        val (memory, disk) = caches()
        memory?.clear()
        // Deletes files: off the caller's thread
        withContext(Dispatchers.IO) { disk?.clear() }
    }

    companion object {
        /** The caches of [loader]'s result, the app's ImageLoader once ImageLoaderSetup has set it up. */
        fun of(loader: () -> ImageLoader): ImageCacheCleaner =
            ImageCacheCleaner { loader().let { it.memoryCache to it.diskCache } }
    }
}
