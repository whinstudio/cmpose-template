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

private const val ALLOW_EMPTY_HOST_PROPERTY = "cmpose.allowEmptyAppLinkHost"
private const val ALLOW_EMPTY_HOST_ENV = "CMPOSE_ALLOW_EMPTY_APP_LINK_HOST"
private const val SHARING_PROJECT = ":feature:sharing"
private val COMMENT_STARTS = listOf("//", "/*", "*")
private val HOST_PATTERN = Regex("""\bconst\s+val\s+APP_LINK_HOST\s*(?::\s*String\s*)?=\s*"([^"]*)"""")
private val XML_COMMENT = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
private val INTENT_FILTER = Regex("""<intent-filter\b([^>]*)>(.*?)</intent-filter>""", RegexOption.DOT_MATCHES_ALL)
private val AUTO_VERIFY = Regex("""android:autoVerify\s*=\s*"true"""")
private val HTTPS_SCHEME = Regex("""android:scheme\s*=\s*"https"""")
private val DATA_HOST = Regex("""android:host\s*=\s*"([^"]*)"""")
private val ASSOCIATED_DOMAINS = Regex(
    """<key>\s*com\.apple\.developer\.associated-domains\s*</key>\s*<array>(.*?)</array>""",
    RegexOption.DOT_MATCHES_ALL
)
private val PLIST_STRING = Regex("""<string>\s*([^<]*?)\s*</string>""")

/**
 * `APP_LINK_HOST`'s value in DeepLinkConfig.kt's [source] (`""` while App Links are off), or `null` when the pattern
 * does not find it on one line: it may be written another way, so there is nothing to judge. A commented-out line
 * never counts.
 */
fun appLinkHost(source: String): String? = source.lineSequence()
    .filterNot { line -> COMMENT_STARTS.any { line.trimStart().startsWith(it) } }
    .firstNotNullOfOrNull { line -> HOST_PATTERN.find(line) }
    ?.groupValues
    ?.get(1)
    ?.trim()

/**
 * Whether [manifest] has an uncommented `<intent-filter android:autoVerify="true">` for `https://<host>`. The scheme
 * and the host may sit on one `<data>` tag or on separate ones in the same filter.
 */
fun hasVerifiedAppLinkFilter(
    manifest: String,
    host: String
): Boolean = INTENT_FILTER.findAll(manifest.replace(XML_COMMENT, "")).any { filter ->
    val (attributes, body) = filter.destructured
    AUTO_VERIFY.containsMatchIn(attributes) &&
        HTTPS_SCHEME.containsMatchIn(body) &&
        DATA_HOST.findAll(body).any { it.groupValues[1].trim().equals(host, ignoreCase = true) }
}

/**
 * Whether the iOS [entitlements] list `applinks:<host>` (optionally with `?mode=…`) under
 * `com.apple.developer.associated-domains`, outside comments.
 */
fun hasAppLinksDomain(
    entitlements: String,
    host: String
): Boolean {
    val domains = ASSOCIATED_DOMAINS.find(entitlements.replace(XML_COMMENT, ""))?.groupValues?.get(1) ?: return false
    return PLIST_STRING.findAll(domains).map { it.groupValues[1] }.any { value ->
        val domain = value.removePrefix("applinks:").substringBefore('?')
        value.startsWith("applinks:") && domain.equals(host, ignoreCase = true)
    }
}

/**
 * A platform's App Link setup and the store build that ships it: Android's verified intent filter in the manifest,
 * iOS's Associated Domains entitlement.
 */
enum class AppLinkPlatform(
    val taskName: String,
    val storeName: String,
    val platformFile: String
) {
    ANDROID("checkAppLinkHostAndroid", "Play Store", "androidApp/src/main/AndroidManifest.xml"),
    IOS("checkAppLinkHostIos", "App Store", "iosApp/iosApp/iosApp.entitlements")
}

/**
 * What stands in the way of [platform]'s store build, given DeepLinkConfig.kt's [configSource], the platform's
 * manifest or entitlements ([platformFile], `null` when the file is missing) and whether the sharing feature is in
 * the build:
 * - sharing is there but `APP_LINK_HOST` is empty: its invite links would use the custom scheme, which opens nothing
 *   where the app is not installed and which any app may declare;
 * - `APP_LINK_HOST` is set but the platform does not claim it (no verified https filter / no `applinks:` entry), so
 *   the https links open the browser instead of the app.
 *
 * A host the pattern does not find reports nothing.
 */
fun appLinkHostProblems(
    platform: AppLinkPlatform,
    configSource: String,
    platformFile: String?,
    sharingPresent: Boolean
): List<String> {
    val host = appLinkHost(configSource) ?: return emptyList()
    if (host.isEmpty()) {
        return if (sharingPresent) {
            listOf(
                "Set APP_LINK_HOST in DeepLinkConfig.kt to your domain before a store build (${platform.storeName}): " +
                    "invite links use it (README \"Deep links\")."
            )
        } else {
            emptyList()
        }
    }
    val claimed = when (platform) {
        AppLinkPlatform.ANDROID -> platformFile != null && hasVerifiedAppLinkFilter(platformFile, host)
        AppLinkPlatform.IOS -> platformFile != null && hasAppLinksDomain(platformFile, host)
    }
    if (claimed) return emptyList()
    val missing = when (platform) {
        AppLinkPlatform.ANDROID ->
            "an uncommented android:autoVerify=\"true\" intent filter for https://$host in ${platform.platformFile}"

        AppLinkPlatform.IOS ->
            "applinks:$host under com.apple.developer.associated-domains in ${platform.platformFile}"
    }
    return listOf("APP_LINK_HOST is \"$host\", but there is no $missing (README \"Deep links\").")
}

/**
 * Fails while [platformName]'s App Link setup does not match `APP_LINK_HOST` (see [appLinkHostProblems]). With
 * `-Pcmpose.allowEmptyAppLinkHost=true` or `CMPOSE_ALLOW_EMPTY_APP_LINK_HOST=true` in the environment it logs a
 * warning instead.
 */
abstract class CheckAppLinkHostTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val configSources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val platformFiles: ConfigurableFileCollection

    @get:Input
    abstract val platformName: Property<String>

    @get:Input
    abstract val sharingPresent: Property<Boolean>

    @get:Input
    abstract val allowEmptyHost: Property<Boolean>

    @TaskAction
    fun check() {
        val platform = AppLinkPlatform.valueOf(platformName.get())
        val config = configSources.files.filter { it.isFile }.map { it.readText() }
            .firstOrNull { appLinkHost(it) != null } ?: return
        val platformFile = platformFiles.files.firstOrNull { it.isFile }?.readText()
        val problems = appLinkHostProblems(platform, config, platformFile, sharingPresent.get())
        if (problems.isEmpty()) return
        val problem = problems.joinToString(" ")
        if (allowEmptyHost.get()) {
            logger.warn(
                "$problem The check was skipped by the $ALLOW_EMPTY_HOST_PROPERTY / $ALLOW_EMPTY_HOST_ENV override."
            )
        } else {
            throw GradleException(
                "$problem To build anyway, pass -P$ALLOW_EMPTY_HOST_PROPERTY=true or set $ALLOW_EMPTY_HOST_ENV=true " +
                    "in the environment."
            )
        }
    }
}

/**
 * Registers [platform]'s App Link check on the root project once and returns it: `checkAppLinkHostAndroid` (Android
 * `bundleRelease` depends on it) or `checkAppLinkHostIos` (the Xcode archive). `assembleRelease` and an Xcode `build`
 * do not check. Without the sharing feature and with `APP_LINK_HOST` empty it passes.
 */
fun Project.registerAppLinkHostCheck(platform: AppLinkPlatform): TaskProvider<Task> {
    val root = rootProject
    if (platform.taskName !in root.tasks.names) {
        root.tasks.register<CheckAppLinkHostTask>(platform.taskName) {
            group = "verification"
            description = "Fails while APP_LINK_HOST and the ${platform.storeName} App Link setup do not match."
            // Found by name, so a renamed package still works; the files are read when the task runs
            configSources.from(
                root.fileTree(root.file("core/navigation/src/commonMain/kotlin")) { include("**/DeepLinkConfig.kt") }
            )
            platformFiles.from(root.file(platform.platformFile))
            platformName.set(platform.name)
            sharingPresent.set(root.findProject(SHARING_PROJECT) != null)
            // Either escape works: the Gradle property, or the environment variable (easier to set around an
            // `xcodebuild archive`, whose script phase inherits the environment)
            val fromProperty = root.providers.gradleProperty(ALLOW_EMPTY_HOST_PROPERTY).map { it.trim().toBoolean() }
            val fromEnv = root.providers.environmentVariable(ALLOW_EMPTY_HOST_ENV).map { it.trim().toBoolean() }
            allowEmptyHost.set(fromProperty.orElse(false).zip(fromEnv.orElse(false)) { property, env -> property || env })
        }
    }
    return root.tasks.named(platform.taskName)
}
