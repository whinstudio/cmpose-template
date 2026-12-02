import convention.AppLinkPlatform
import convention.registerAppLinkHostCheck
import convention.registerLegalUrlsCheck
// cmpose:purchases
import convention.RevenueCatPlatform
import convention.registerRevenueCatKeysCheck
// /cmpose:purchases

plugins {
    alias(libs.plugins.multiplatform.application.plugin)
    // cmpose:firebase
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
    // /cmpose:firebase
}

// cmpose:firebase
// Firebase app config (sign-in with the backend, Crashlytics and Analytics with insights): the google-services plugin
// reads google-services.json into resources (default_web_client_id for Google sign-in, the Firebase app ID and API
// key). The file is per developer and git-ignored; without it the plugins are not applied, the app still builds,
// sign-in reports Unavailable and insights stay off. Crashlytics' plugin needs the file too (it writes the build ID
// the SDK checks at start, and uploads the R8 mapping of release builds).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// /cmpose:firebase
dependencies {
    implementation(projects.shared)
    // cmpose:backend
    // App.kt installs core:auth's CurrentActivity before Koin starts
    implementation(projects.core.auth)
    // /cmpose:backend
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.koin.android)
}

// Store builds stop while a legal URL in core/about's LegalUrls.kt is empty; assembleRelease does not check
val checkLegalUrls = registerLegalUrlsCheck()
tasks.matching { it.name == "bundleRelease" }.configureEach { dependsOn(checkLegalUrls) }
// ...and while the sharing feature has no APP_LINK_HOST for its invite links, or APP_LINK_HOST is set without the
// verified https intent filter in AndroidManifest.xml (README "Deep links")
val checkAppLinkHost = registerAppLinkHostCheck(AppLinkPlatform.ANDROID)
tasks.matching { it.name == "bundleRelease" }.configureEach { dependsOn(checkAppLinkHost) }
// cmpose:purchases
// ...and while RevenueCat's Android key is still a Test Store key (core/purchases' PurchasesKeys.android.kt)
val checkRevenueCatKeys = registerRevenueCatKeysCheck(RevenueCatPlatform.ANDROID)
tasks.matching { it.name == "bundleRelease" }.configureEach { dependsOn(checkRevenueCatKeys) }
// /cmpose:purchases

// Network monitor: release builds get the no-op artifact, so the real monitor
// (its manifest, call database and notifications) ships only in debuggable builds. Every variant whose build
// type is not debuggable counts as a release build here, whatever its name (a "staging" build type included).
// The cmpose generator deletes this whole block (first comment line through the closing brace).
androidComponents.onVariants { variant ->
    if (!variant.debuggable) {
        // components: the variant and its test components, so tests run against what the variant ships
        variant.components.flatMap { listOf(it.compileConfiguration, it.runtimeConfiguration) }.forEach { configuration ->
            configuration.resolutionStrategy.dependencySubstitution {
                substitute(module("com.kturker:networkmonitor"))
                    .using(module("com.kturker:networkmonitor-noop:${libs.versions.networkMonitor.get()}"))
            }
        }
    }
}
