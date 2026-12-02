package com.kturker.multiplatform.core.image

import coil3.Canvas
import coil3.Image
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ImageCacheCleanerTest {

    private val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "image-cache-cleaner-test"

    private val memoryCache = MemoryCache.Builder().maxSizeBytes(MAX_BYTES).build()
    private val diskCache = run {
        FileSystem.SYSTEM.deleteRecursively(directory)
        DiskCache.Builder().directory(directory).maxSizeBytes(MAX_BYTES).build()
    }

    @AfterTest
    fun tearDown() {
        diskCache.shutdown()
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    @Test
    fun emptiesTheMemoryAndTheDiskCache() = runTest {
        memoryCache[MemoryCache.Key("avatar")] = MemoryCache.Value(TinyImage)
        val editor = assertNotNull(diskCache.openEditor("avatar"))
        diskCache.fileSystem.write(editor.data) { writeUtf8("image bytes") }
        editor.commit()

        ImageCacheCleaner { memoryCache to diskCache }.clear()

        assertEquals(0, memoryCache.size)
        assertNull(diskCache.openSnapshot("avatar"))
    }

    @Test
    fun aLoaderWithoutCachesIsNoError() = runTest {
        ImageCacheCleaner { null to null }.clear()
    }

    private object TinyImage : Image {
        override val size: Long = 1
        override val width: Int = 1
        override val height: Int = 1
        override val shareable: Boolean = true

        override fun draw(canvas: Canvas) = Unit
    }

    private companion object {
        const val MAX_BYTES = 1024L * 1024
    }
}
