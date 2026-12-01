package convention

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.register

private const val ALLOW_TEST_KEY_PROPERTY = "cmpose.allowTestStoreKey"
private const val ALLOW_TEST_KEY_ENV = "CMPOSE_ALLOW_TEST_STORE_KEY"
private const val TEST_STORE_PREFIX = "test_"
private val COMMENT_STARTS = listOf("//", "/*", "*")
private val API_KEY_PATTERN = Regex("""\bval\s+revenueCatApiKey\s*(?::\s*String\s*)?=\s*"([^"]*)"""")

/**
 * Whether [source] sets `revenueCatApiKey` to a RevenueCat Test Store key (`test_…`) on one line.
 *
 * A key the pattern does not find counts as a platform key, since it may be written another way (read from a build
 * config, for example), and a commented-out line never counts.
 */
fun hasTestStoreKey(source: String): Boolean = source.lineSequence()
    .filterNot { line -> COMMENT_STARTS.any { line.trimStart().startsWith(it) } }
    .mapNotNull { line -> API_KEY_PATTERN.find(line) }
    .any { match -> match.groupValues[1].trim().startsWith(TEST_STORE_PREFIX) }

/**
 * A platform's RevenueCat key and the store build that ships it: each store build checks only its own platform's key,
 * so an Android bundle with a goog_ key is not stopped by the iOS key (and the other way round).
 */
enum class RevenueCatPlatform(
    val taskName: String,
    val sourceSet: String,
    val storeName: String,
    val keyPrefix: String
) {
    ANDROID("checkRevenueCatKeysAndroid", "androidMain", "Play Store", "goog_"),
    IOS("checkRevenueCatKeysIos", "iosMain", "App Store", "appl_")
}

/**
 * Fails while core/purchases' `revenueCatApiKey` in [platformName]'s source set is still a Test Store key: a release
 * build with one keeps purchases disabled, so the paywall cannot sell anything. With
 * `-Pcmpose.allowTestStoreKey=true` or `CMPOSE_ALLOW_TEST_STORE_KEY=true` in the environment it logs a warning instead.
 */
abstract class CheckRevenueCatKeysTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Input
    abstract val platformName: Property<String>

    @get:Input
    abstract val keyPrefix: Property<String>

    @get:Input
    abstract val allowTestKey: Property<Boolean>

    @TaskAction
    fun check() {
        val withTestKey = sources.files.filter { hasTestStoreKey(it.readText()) }.map { it.name }.sorted()
        if (withTestKey.isEmpty()) return
        val problem = "Put your RevenueCat ${platformName.get()} key (${keyPrefix.get()}…) in place of the " +
            "Test Store key before a store build (test_ key in: ${withTestKey.joinToString()})."
        if (allowTestKey.get()) {
            logger.warn(
                "$problem The check was skipped by the $ALLOW_TEST_KEY_PROPERTY / $ALLOW_TEST_KEY_ENV override."
            )
        } else {
            throw GradleException(
                "$problem To build anyway, pass -P$ALLOW_TEST_KEY_PROPERTY=true or set $ALLOW_TEST_KEY_ENV=true " +
                    "in the environment."
            )
        }
    }
}

/**
 * Registers [platform]'s key check on the root project once and returns it: `checkRevenueCatKeysAndroid` (Android
 * `bundleRelease` depends on it) or `checkRevenueCatKeysIos` (the Xcode archive). `assembleRelease` and an Xcode
 * `build` do not check. Without core/purchases it finds no key and passes.
 */
fun Project.registerRevenueCatKeysCheck(platform: RevenueCatPlatform): TaskProvider<Task> {
    val root = rootProject
    if (platform.taskName !in root.tasks.names) {
        root.tasks.register<CheckRevenueCatKeysTask>(platform.taskName) {
            group = "verification"
            description = "Fails while core/purchases' ${platform.sourceSet} RevenueCat API key is a Test Store key."
            // The platform's own source set only: commonTest may name a test_ key on purpose. The files are found by
            // their content, so a renamed package or file still works.
            sources.from(
                root.fileTree(root.file("core/purchases/src")) { include("${platform.sourceSet}/kotlin/**/*.kt") }
            )
            platformName.set(platform.storeName)
            keyPrefix.set(platform.keyPrefix)
            // Either escape works: the Gradle property, or the environment variable (easier to set around an
            // `xcodebuild archive`, whose script phase inherits the environment)
            val fromProperty = root.providers.gradleProperty(ALLOW_TEST_KEY_PROPERTY).map { it.trim().toBoolean() }
            val fromEnv = root.providers.environmentVariable(ALLOW_TEST_KEY_ENV).map { it.trim().toBoolean() }
            allowTestKey.set(fromProperty.orElse(false).zip(fromEnv.orElse(false)) { property, env -> property || env })
        }
    }
    return root.tasks.named(platform.taskName)
}
