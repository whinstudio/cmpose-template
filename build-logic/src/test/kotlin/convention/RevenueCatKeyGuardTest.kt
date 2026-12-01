package convention

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RevenueCatKeyGuardTest {
    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun deleteTempDirs() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    @Test
    fun aTestStoreKeyIsFound() {
        assertTrue(hasTestStoreKey(keyFile("\"test_qmHxQuucnBoXDlJVLUGsCxcGXrw\"")))
    }

    @Test
    fun platformKeysPass() {
        assertFalse(hasTestStoreKey(keyFile("\"goog_abc\"")))
        assertFalse(hasTestStoreKey(keyFile("\"appl_abc\"")))
    }

    @Test
    fun aKeyWithoutItsTypeIsFoundToo() {
        assertTrue(hasTestStoreKey("internal actual val revenueCatApiKey = \"test_abc\""))
    }

    @Test
    fun aCommentedOutTestKeyDoesNotCount() {
        val source = """
            // internal actual val revenueCatApiKey: String = "test_abc"
            internal actual val revenueCatApiKey: String = "goog_abc"
        """.trimIndent()

        assertFalse(hasTestStoreKey(source))
    }

    @Test
    fun aKeyThePatternDoesNotFindCountsAsAPlatformKey() {
        // Built another way: there is no literal to judge, so nothing is reported
        assertFalse(hasTestStoreKey("internal actual val revenueCatApiKey: String = BuildKeys.REVENUECAT"))
    }

    // Each store build checks its own platform: a goog_ key ships an Android bundle while iOS still has test_
    @Test
    fun eachPlatformChecksOnlyItsOwnKey() {
        val root = projectWithKeys(android = "\"goog_abc\"", ios = "\"test_abc\"")

        checkTask(root, RevenueCatPlatform.ANDROID).check()
        val error = assertFailsWith<GradleException> { checkTask(root, RevenueCatPlatform.IOS).check() }
        assertTrue("App Store" in error.message.orEmpty())
        assertTrue("PurchasesKeys.ios.kt" in error.message.orEmpty())
    }

    @Test
    fun theAndroidCheckStopsOnAnAndroidTestKey() {
        val root = projectWithKeys(android = "\"test_abc\"", ios = "\"appl_abc\"")

        checkTask(root, RevenueCatPlatform.IOS).check()
        assertFailsWith<GradleException> { checkTask(root, RevenueCatPlatform.ANDROID).check() }
    }

    @Test
    fun theTasksAreRegisteredOncePerPlatform() {
        val root = projectWithKeys(android = "\"goog_abc\"", ios = "\"appl_abc\"")

        root.registerRevenueCatKeysCheck(RevenueCatPlatform.ANDROID)
        root.registerRevenueCatKeysCheck(RevenueCatPlatform.ANDROID)
        root.registerRevenueCatKeysCheck(RevenueCatPlatform.IOS)

        assertEquals(
            listOf("checkRevenueCatKeysAndroid", "checkRevenueCatKeysIos"),
            root.tasks.names.filter { it.startsWith("checkRevenueCatKeys") }.sorted()
        )
    }

    private fun checkTask(root: Project, platform: RevenueCatPlatform): CheckRevenueCatKeysTask =
        root.registerRevenueCatKeysCheck(platform).get() as CheckRevenueCatKeysTask

    private fun projectWithKeys(android: String, ios: String): Project {
        val dir = createTempDirectory("revenuecat-keys").toFile().also { tempDirs += it }
        writeKey(dir, "androidMain", "PurchasesKeys.android.kt", android)
        writeKey(dir, "iosMain", "PurchasesKeys.ios.kt", ios)
        return ProjectBuilder.builder().withProjectDir(dir).build()
    }

    private fun writeKey(root: File, sourceSet: String, name: String, value: String) {
        val file = File(root, "core/purchases/src/$sourceSet/kotlin/com/example/core/purchases/$name")
        file.parentFile.mkdirs()
        file.writeText(keyFile(value))
    }

    private fun keyFile(value: String): String = """
        package com.example.core.purchases

        // Replace with your Play Store key (goog_...) from the RevenueCat dashboard before you ship.
        internal actual val revenueCatApiKey: String = $value
    """.trimIndent()
}
