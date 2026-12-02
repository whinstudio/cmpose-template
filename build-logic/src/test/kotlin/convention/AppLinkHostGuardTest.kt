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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppLinkHostGuardTest {
    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun deleteTempDirs() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    @Test
    fun theHostIsReadFromDeepLinkConfig() {
        assertEquals("", appLinkHost(config("")))
        assertEquals("example.com", appLinkHost(config("example.com")))
    }

    @Test
    fun aCommentedOutHostDoesNotCount() {
        val source = """
            // const val APP_LINK_HOST = "example.com"
            const val APP_LINK_HOST = ""
        """.trimIndent()

        assertEquals("", appLinkHost(source))
    }

    @Test
    fun aHostThePatternDoesNotFindIsUnknown() {
        assertNull(appLinkHost("const val APP_LINK_HOST = BuildHosts.MAIN"))
    }

    @Test
    fun theTemplatesCommentedOutFilterDoesNotCount() {
        assertFalse(hasVerifiedAppLinkFilter(manifest(filterCommentedOut = true, host = "example.com"), "example.com"))
    }

    @Test
    fun anUncommentedVerifiedFilterForTheHostCounts() {
        assertTrue(hasVerifiedAppLinkFilter(manifest(host = "example.com"), "example.com"))
    }

    @Test
    fun aFilterForAnotherHostDoesNotCount() {
        assertFalse(hasVerifiedAppLinkFilter(manifest(host = "example.com"), "example.org"))
    }

    @Test
    fun aFilterWithoutAutoVerifyDoesNotCount() {
        assertFalse(hasVerifiedAppLinkFilter(manifest(host = "example.com", autoVerify = false), "example.com"))
    }

    @Test
    fun aFilterWithTheSchemeAndTheHostOnSeparateDataTagsCounts() {
        val manifest = """
            <activity android:name=".MainActivity">
                <intent-filter android:autoVerify="true">
                    <action android:name="android.intent.action.VIEW" />
                    <data android:scheme="https" />
                    <data android:host="example.com" />
                </intent-filter>
            </activity>
        """.trimIndent()

        assertTrue(hasVerifiedAppLinkFilter(manifest, "example.com"))
    }

    @Test
    fun aFilterForHttpOnlyDoesNotCount() {
        val manifest = manifest(host = "example.com").replace("android:scheme=\"https\"", "android:scheme=\"http\"")

        assertFalse(hasVerifiedAppLinkFilter(manifest, "example.com"))
    }

    @Test
    fun theEntitlementsNeedTheApplinksDomain() {
        assertTrue(hasAppLinksDomain(entitlements("applinks:example.com"), "example.com"))
        assertTrue(hasAppLinksDomain(entitlements("applinks:example.com?mode=developer"), "example.com"))
        assertFalse(hasAppLinksDomain(entitlements("applinks:example.org"), "example.com"))
        assertFalse(hasAppLinksDomain(entitlements("webcredentials:example.com"), "example.com"))
        assertFalse(hasAppLinksDomain(NO_DOMAINS_ENTITLEMENTS, "example.com"))
    }

    @Test
    fun aCommentedOutApplinksDomainDoesNotCount() {
        val source = entitlements("applinks:example.org")
            .replace("<string>applinks:example.org</string>", "<!-- <string>applinks:example.com</string> -->")

        assertFalse(hasAppLinksDomain(source, "example.com"))
    }

    // The template as it ships: no host, no sharing (blank without the backend)
    @Test
    fun noHostAndNoSharingIsFine() {
        AppLinkPlatform.entries.forEach { platform ->
            assertEquals(
                emptyList(),
                appLinkHostProblems(platform, config(""), platformFile = null, sharingPresent = false)
            )
        }
    }

    @Test
    fun sharingWithoutAHostIsAProblemOnBothPlatforms() {
        AppLinkPlatform.entries.forEach { platform ->
            val problems = appLinkHostProblems(platform, config(""), platformFile = null, sharingPresent = true)

            assertEquals(1, problems.size, platform.name)
            assertTrue("APP_LINK_HOST" in problems.single(), problems.single())
        }
    }

    @Test
    fun aHostWithoutTheManifestFilterIsAnAndroidProblem() {
        val problems = appLinkHostProblems(
            AppLinkPlatform.ANDROID,
            config("example.com"),
            platformFile = manifest(filterCommentedOut = true, host = "example.com"),
            sharingPresent = false
        )

        assertEquals(1, problems.size)
        assertTrue("autoVerify" in problems.single(), problems.single())
        assertTrue("example.com" in problems.single(), problems.single())
    }

    @Test
    fun aHostWithoutTheApplinksEntitlementIsAnIosProblem() {
        val missingKey = appLinkHostProblems(
            AppLinkPlatform.IOS,
            config("example.com"),
            platformFile = NO_DOMAINS_ENTITLEMENTS,
            sharingPresent = true
        )
        val missingFile = appLinkHostProblems(
            AppLinkPlatform.IOS,
            config("example.com"),
            platformFile = null,
            sharingPresent = false
        )

        assertEquals(1, missingKey.size)
        assertTrue("applinks:example.com" in missingKey.single(), missingKey.single())
        assertEquals(1, missingFile.size)
    }

    @Test
    fun aHostWithItsPlatformSetupIsFine() {
        assertEquals(
            emptyList(),
            appLinkHostProblems(
                AppLinkPlatform.ANDROID,
                config("example.com"),
                manifest(host = "example.com"),
                sharingPresent = true
            )
        )
        assertEquals(
            emptyList(),
            appLinkHostProblems(
                AppLinkPlatform.IOS,
                config("example.com"),
                entitlements("applinks:example.com"),
                sharingPresent = true
            )
        )
    }

    // Written another way (read from a build config, say): there is no literal to judge, so nothing is reported
    @Test
    fun aHostThePatternDoesNotFindIsNotReported() {
        val source = "const val APP_LINK_HOST = BuildHosts.MAIN"

        AppLinkPlatform.entries.forEach { platform ->
            assertEquals(emptyList(), appLinkHostProblems(platform, source, platformFile = null, sharingPresent = true))
        }
    }

    @Test
    fun theTaskStopsAStoreBuildWithSharingAndNoHost() {
        val root = project(host = "", withSharing = true)

        val error = assertFailsWith<GradleException> { checkTask(root, AppLinkPlatform.ANDROID).check() }
        assertTrue("APP_LINK_HOST" in error.message.orEmpty())
        assertTrue("cmpose.allowEmptyAppLinkHost" in error.message.orEmpty())
        assertFailsWith<GradleException> { checkTask(root, AppLinkPlatform.IOS).check() }
    }

    @Test
    fun theTaskPassesWithoutSharingAndWithoutAHost() {
        val root = project(host = "", withSharing = false)

        checkTask(root, AppLinkPlatform.ANDROID).check()
        checkTask(root, AppLinkPlatform.IOS).check()
    }

    @Test
    fun theTaskChecksEachPlatformsOwnFile() {
        val root = project(host = "example.com", withSharing = true, manifestHost = "example.com")

        checkTask(root, AppLinkPlatform.ANDROID).check()
        val error = assertFailsWith<GradleException> { checkTask(root, AppLinkPlatform.IOS).check() }
        assertTrue("applinks:example.com" in error.message.orEmpty())
    }

    @Test
    fun theOverrideOnlyWarns() {
        val root = project(host = "", withSharing = true)
        val task = checkTask(root, AppLinkPlatform.ANDROID)
        task.allowEmptyHost.set(true)

        task.check()
    }

    @Test
    fun theTasksAreRegisteredOncePerPlatform() {
        val root = project(host = "", withSharing = false)

        root.registerAppLinkHostCheck(AppLinkPlatform.ANDROID)
        root.registerAppLinkHostCheck(AppLinkPlatform.ANDROID)
        root.registerAppLinkHostCheck(AppLinkPlatform.IOS)

        assertEquals(
            listOf("checkAppLinkHostAndroid", "checkAppLinkHostIos"),
            root.tasks.names.filter { it.startsWith("checkAppLinkHost") }.sorted()
        )
    }

    private fun checkTask(root: Project, platform: AppLinkPlatform): CheckAppLinkHostTask =
        root.registerAppLinkHostCheck(platform).get() as CheckAppLinkHostTask

    private fun project(host: String, withSharing: Boolean, manifestHost: String? = null): Project {
        val dir = createTempDirectory("app-link-host").toFile().also { tempDirs += it }
        write(dir, "core/navigation/src/commonMain/kotlin/com/example/core/navigation/DeepLinkConfig.kt", config(host))
        write(
            dir,
            "androidApp/src/main/AndroidManifest.xml",
            manifest(filterCommentedOut = manifestHost == null, host = manifestHost ?: "example.com")
        )
        write(dir, "iosApp/iosApp/iosApp.entitlements", NO_DOMAINS_ENTITLEMENTS)
        val root = ProjectBuilder.builder().withProjectDir(dir).build()
        if (withSharing) {
            val feature = ProjectBuilder.builder().withName("feature").withParent(root).build()
            ProjectBuilder.builder().withName("sharing").withParent(feature).build()
        }
        return root
    }

    private fun write(root: File, path: String, text: String) {
        val file = File(root, path)
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    private fun config(host: String): String = """
        package com.example.core.navigation

        const val DEEP_LINK_SCHEME = "myapp"

        // Your domain for App Links (Android) and Universal Links (iOS), e.g. "example.com"; empty: off.
        const val APP_LINK_HOST = "$host"
    """.trimIndent()

    private fun manifest(
        filterCommentedOut: Boolean = false,
        host: String,
        autoVerify: Boolean = true
    ): String {
        val verify = if (autoVerify) " android:autoVerify=\"true\"" else ""
        val filter = """
            <intent-filter$verify>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="https" android:host="$host" />
            </intent-filter>
        """.trimIndent()
        val app = if (filterCommentedOut) "<!-- App Links: set APP_LINK_HOST and uncomment\n$filter\n-->" else filter
        return """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application>
                    <activity android:name=".MainActivity">
                        <intent-filter>
                            <action android:name="android.intent.action.VIEW" />
                            <data android:scheme="myapp" />
                        </intent-filter>
                        $app
                    </activity>
                </application>
            </manifest>
        """.trimIndent()
    }

    private fun entitlements(domain: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <plist version="1.0">
        <dict>
            <key>com.apple.developer.associated-domains</key>
            <array>
                <string>$domain</string>
            </array>
        </dict>
        </plist>
    """.trimIndent()

    private companion object {
        val NO_DOMAINS_ENTITLEMENTS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <plist version="1.0">
            <dict>
                <key>aps-environment</key>
                <string>development</string>
            </dict>
            </plist>
        """.trimIndent()
    }
}
