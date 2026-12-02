This project was generated with **[cmpose](https://github.com/whinstudio/cmpose)**, the fastest way to bootstrap Compose Multiplatform projects.

## Requirements

<!-- cmpose:requirements -->
| Requirement | Version |
|---|---|
| JDK | 21 |
| Kotlin | 2.4.21 |
| Compose Multiplatform | 1.12.2 |
| Android Gradle Plugin | 9.5.0 |
| Gradle (wrapper) | 9.7.0 |
| Android compileSdk / targetSdk | 37 / 37 |
| Android minSdk | 30 |
| iOS minimum | 18.2 |
| Xcode | 26 or newer (App Store uploads need the iOS 26 SDK) |

iOS targets are arm64 only (`iosArm64`, `iosSimulatorArm64`): the simulator needs an Apple Silicon Mac.
<!-- /cmpose:requirements -->

Gradle runs on JDK 21 (`gradle/gradle-daemon-jvm.properties`) and downloads it when it is missing.
Android Studio's bundled JDK (JBR 21) works as is.

## Run

- **Android:** `./gradlew :androidApp:installDebug`, or run `androidApp` from Android Studio.
- **iOS:** open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme on a simulator.
  To run on a device, set your Apple team ID as `TEAM_ID` in `iosApp/Configuration/Config.xcconfig`.
  It only picks the signing team: the bundle ID stays `PRODUCT_BUNDLE_IDENTIFIER`, the ID to register in Firebase
  and App Store Connect.

## Checks

- `./gradlew detekt`: static analysis (only in projects generated with detekt).
- `./gradlew allTests`: unit tests on the JVM and the iOS simulator. `./gradlew testAndroidHostTest` runs the JVM ones only.
<!-- cmpose:ci -->
- `.github/workflows/ci.yml` runs these on every pull request; start it by hand from the Actions tab (`workflow_dispatch`).
<!-- /cmpose:ci -->

## Logging

`core/logging` sets up [Kermit](https://kermit.touchlab.co) when the app starts (`configureLogging` in `initKoin`): debug builds write every level, release builds only warnings and errors. Android writes to Logcat, iOS to the unified log (Xcode's console, Console.app). Every tag starts with the project's name, so filter on it.

Log through a tagged logger: `private val log = Logger.withTag("Checkout")`, then `log.d { "…" }` or `log.w(throwable) { "…" }`. `println` is not used in this project. Never log tokens, keys, request or response bodies, headers or user data. Debug builds also log each HTTP request's method, URL and status (`core/network`, `RequestLogging.kt`); release builds do not.

## Release

- **Android:** release builds are minified (R8, `androidApp/proguard-rules.pro`). To sign them, copy
  `keystore.properties.example` to `keystore.properties` and fill it in; the file and `*.jks` are git-ignored.
  Without it the release APK is unsigned.
- **Base URL** (projects with the network module): `core/network/.../ApiConfig.kt` holds `DEBUG_BASE_URL`
  and `RELEASE_BASE_URL`; debug builds use the first, release builds the second.

## In-app review

`core/review` asks for a review through the platform's own dialog: Play In-App Review on Android, StoreKit on iOS. Call `ReviewPrompter.recordPositiveEvent()` (Koin) right after a moment the user wanted, such as a finished task or a saved item; the third such moment asks, then every tenth. `ReviewRequestEffect()` in `MainScreen.kt` passes the request on, so keep it. Do not ask at launch or in the middle of a task, do not ask "Do you like the app?" first and do not build a rating screen of your own: Apple and Google allow only the system dialog, and the system decides whether it shows.

A **Rate the app** row or button opens the store page (`ReviewPrompter.openStorePage()`); the showcase has one on its settings screen. On Android this is the Play Store page of your application ID. On iOS, set your App Store ID in `core/review/.../AppStoreId.kt` (`APP_STORE_ID`, App Store Connect → App Information → Apple ID); until then the row shows the review dialog.

Testing: Android shows the dialog only to an app installed from Google Play (use an internal test track); on an emulator nothing appears. iOS shows it every time in debug builds and never in TestFlight.

## Connectivity and updates

- **Offline band** (projects with the network module): `core/network` watches the connection (`ConnectivityMonitor`, from `core/domain`); `OfflineBanner` in `MainScreen.kt` shows "No connection". To load again when the connection comes back, inject `ConnectivityMonitor` and call `retryOnReconnect(connectivityMonitor, error = { uiState.value.error }, retry = ::onRetry)` from your ViewModel's `init` (`CoreViewModel`): it retries each time the connection returns while the screen's error is `DataError.Network` (the showcase's Home and Onboarding do).
- **Rate limits** (projects with the network module): `BaseRepository.request` handles *429 Too Many Requests*. When the response's `Retry-After` asks for at most 5 seconds (`MAX_RETRY_AFTER_SECONDS`), it waits and makes the call once more; otherwise, or when that call fails too, the error reaches the screen as `DataError.Http(code = 429, retryAfterSeconds = …)` (`retryAfterSeconds` is also kept for other statuses, e.g. 503, which are not retried), so the screen can say when to try again.
- **Updates** (`core/update`, every project): `AppUpdateEffect()` in `MainScreen.kt` checks at most once a day. Android uses Play In-App Updates (flexible; only for an app installed from Google Play, use an internal test track). iOS compares the App Store's version (`itunes.apple.com/lookup?bundleId=…`) and offers the store page; an app that is not on the store yet is skipped. The "Update required" screen is a `BlockingScreen` (`core/navigation`): while it shows, and at launch until the day's check answers (at most 4 seconds, `UPDATE_CHECK_GRACE`; a day with no check due does not wait), what the app opens at launch on its own waits. The decision outlives an Activity recreation (rotation), and a check without a usable answer (offline) leaves it as it was. The "Update available" dialog (iOS) and Play's flexible update prompt (Android) wait until the launch prompts (`LaunchPrompt`) are answered or dismissed.
- **Forced update:** host a JSON file `{ "minVersion": { "android": 12, "ios": "1.4.0" } }` (Android: `versionCode`, iOS: `CFBundleShortVersionString`) and set `MIN_VERSION_URL` in `core/update/.../UpdateConfig.kt`; below it, the app shows an "Update required" screen that cannot be closed. Android projects without the network module and monetization have no `INTERNET` permission: add it back to `AndroidManifest.xml` when you set the URL.

## Images

Images load with [Coil 3](https://coil-kt.github.io/coil/) (`core/image`): `AsyncImage(model = url, …)` in any feature screen, or `KtAsyncImage` from the design system. `ImageLoaderSetup()` in `MainScreen.kt` configures the one loader: a memory cache, a 50 MB disk cache in the platform's cache directory and, in debug builds, Coil's logs in Kermit (tag `Image`). Network images need the network module (`coil-network-ktor3` lives in `core/network`); without it, local images (`Res`, files) still load.

## Deep links

The app opens links with its own scheme, `multiplatform://` (`DEEP_LINK_SCHEME` in `core/navigation/.../DeepLinkConfig.kt`; the generator sets it to your project's name in lower case). A link maps to a screen through a `DeepLinkRoute` (`@Single(binds = [DeepLinkRoute::class])`): `pattern = "orders/{id}"`, and `destination(arguments)` returns the screen's destination or `null`. Each generated feature module has one (`<Module>DeepLink`, path `<module>`); the showcase opens `multiplatform://user/octocat` and `multiplatform://settings`; `multiplatform://` alone just opens the app. Two routes with the same path: the first wins.

Try it: `adb shell am start -a android.intent.action.VIEW -d "multiplatform://settings"` and `xcrun simctl openurl booted "multiplatform://settings"`.

Another app may claim the same scheme; for a more unique one, use your package name (e.g. `com.example.app`) in `DeepLinkConfig.kt`, `AndroidManifest.xml` and `Info.plist` together.

**App Links and Universal Links** (https links to your domain) are ready but off:
1. Set `APP_LINK_HOST` in `DeepLinkConfig.kt` to your domain.
2. Android: uncomment the `autoVerify` intent filter in `AndroidManifest.xml` with your host, and serve `https://<domain>/.well-known/assetlinks.json` with your package name and signing certificate's SHA-256 (`keytool -list -v -keystore …`; Play App Signing shows it in the Play Console).
3. iOS: serve `https://<domain>/.well-known/apple-app-site-association` (`applinks` → your `TEAMID.bundleId`) and enable Associated Domains for the App ID. If `iosApp/iosApp/iosApp.entitlements` exists, add the `com.apple.developer.associated-domains` key from `iosApp/Configuration/UniversalLinks.entitlements.example` to it, with your domain. If it doesn't, copy that example to `iosApp/iosApp/iosApp.entitlements` with your domain and add `CODE_SIGN_ENTITLEMENTS = iosApp/iosApp.entitlements` to `Config.xcconfig`.

Store builds (`bundleRelease`, an Xcode archive) check this setup: while `APP_LINK_HOST` is set, Android's stops unless `AndroidManifest.xml` has an uncommented `android:autoVerify="true"` intent filter for `https://<APP_LINK_HOST>`, and iOS's stops unless `iosApp/iosApp/iosApp.entitlements` lists `applinks:<APP_LINK_HOST>` under `com.apple.developer.associated-domains`. The well-known files on your domain are not checked. Debug builds, `assembleRelease` and an Xcode `build` do not check. To override, pass `-Pcmpose.allowEmptyAppLinkHost=true` or set `CMPOSE_ALLOW_EMPTY_APP_LINK_HOST=true` in the environment (for an Xcode archive, in the shell that starts `xcodebuild`); the build then logs a warning.
<!-- cmpose:backend -->

**Invite links need the host.** With `feature/sharing` in the build, Share hands out `https://<APP_LINK_HOST>/invite/<token>` once `APP_LINK_HOST` is set, and the custom-scheme link `multiplatform://invite/<token>` until then: that one opens nothing where the app is not installed, and another app may claim the same scheme. So with `feature/sharing`, store builds also stop while `APP_LINK_HOST` is empty (same override). Serve a page at `https://<APP_LINK_HOST>/invite/<token>` for people without the app (a link to the stores, for example).
<!-- /cmpose:backend -->

## Before you ship

- **Privacy policy and terms:** set `PRIVACY_POLICY_URL` and `TERMS_URL` in `core/about/.../LegalUrls.kt`. Both stores ask for a privacy policy URL; while a URL is empty its row stays hidden. Store builds (`bundleRelease`, an Xcode archive) stop while a URL is empty. To override, pass `-Pcmpose.allowEmptyLegalUrls=true`, put `cmpose.allowEmptyLegalUrls=true` in `~/.gradle/gradle.properties` (not the project's tracked `gradle.properties`), or set `CMPOSE_ALLOW_EMPTY_LEGAL_URLS=true` in the environment (this also works for an Xcode archive, but only when Xcode or `xcodebuild` starts from a shell that has the variable, e.g. `CMPOSE_ALLOW_EMPTY_LEGAL_URLS=true xcodebuild archive …`; an Xcode opened from the Dock does not see it).
<!-- cmpose:backend -->
- **Account deletion:** both stores require a way to delete the account inside the app. The account settings (`AccountSettingsDestination`) delete it and link the privacy policy and terms; the start screen (`GuideScreen.kt`) opens them now. When your own home screen replaces it (`MainScreen.kt`), keep a way from it to the account settings before you delete `GuideScreen.kt`.
<!-- /cmpose:backend -->
- **Export compliance:** `ITSAppUsesNonExemptEncryption` is `false` in `iosApp/iosApp/Info.plist`, which fits an app that only uses standard HTTPS; an app with its own non-exempt encryption sets it to `true`.
- **Version:** raise `versionCode`/`versionName` in `build-logic/.../AppConfig.kt` and `MARKETING_VERSION`/`CURRENT_PROJECT_VERSION` in `iosApp/Configuration/Config.xcconfig` together; the About row shows them.
<!-- cmpose:backend -->
- **Version and the server:** `MARKETING_VERSION` must equal `versionName`, and both must be `MAJOR.MINOR.PATCH` (for example `1.4.0`): the app sends it as `X-Client-Version` and the server's `MIN_CLIENT_VERSION` compares it, one version for both platforms. A version in any other form is not sent, so the server's minimum does not apply to that build.
<!-- /cmpose:backend -->
- **iOS privacy manifest:** `iosApp/iosApp/PrivacyInfo.xcprivacy` declares the required reason APIs this app's own code uses (the Kotlin code is linked into the app) and, with ads or purchases, the data they collect. When you add code or a Kotlin library that reads `UserDefaults`, file dates, disk space or the boot time, or collects data, update it. After an archive, Xcode's *Generate Privacy Report* lists every declaration, the SDKs' own included.
- **App Store privacy form** (App Store Connect → App Privacy) and **Play data safety form:** answer them for the app as a whole, SDKs included; the privacy report is a starting point.
- **Launch screen:** Android uses the SplashScreen API (`androidx.core:core-splashscreen`): `Theme.App.Starting` in `androidApp/src/main/res/values/themes.xml` shows the app icon on `window_background` (light, and dark from `values-night`), then `installSplashScreen()` in `MainActivity` hands over to `Theme.App`. iOS shows the `LaunchBackground` colour (`iosApp/iosApp/Assets.xcassets`, light and dark; `UILaunchScreen` in `Info.plist`). Both use the palette's background, so the first frame does not flash another colour; change the colours with your theme's background.
- **Open source licences** are listed on their own screen (Settings, or About on the start screen); the list is generated from your dependencies on every build.

<!-- cmpose:monetization -->
## Monetization

<!-- cmpose:purchases -->
- **In-app purchases** (`core/purchases`, RevenueCat): purchases are simulated (RevenueCat *Test Store*) and nothing is charged: `revenueCatApiKey` (`PurchasesKeys.android.kt` and `PurchasesKeys.ios.kt`) is a Test Store key of the cmpose demo project on both platforms. `PurchasesManager` is the app's only door to RevenueCat: `offer()` (the *current* offering's packages with the store's prices, the monthly price of annual and weekly plans, the annual saving and any free trial), `purchase(packageId)`, `restore()` (`PurchaseResult`: `Success`, `Cancelled`, `Error(failure)`) and `isPremium` (the `premium` entitlement); app code never imports a RevenueCat type. The paywall (`feature/monetization` → `paywall/`) is a plain Compose screen on that API: redraw it in your design and keep `PaywallViewModel`. It offers only the packages whose period is in `PAYWALL_PERIODS` (`paywall/PaywallPlans.kt`): every package by default, `setOf(PackagePeriod.LIFETIME)` for a one-time purchase, `setOf(PackagePeriod.WEEKLY, PackagePeriod.MONTHLY, PackagePeriod.ANNUAL)` for a subscription. The plan selected first is Annual when it is offered, else the first one, and an offering with none of those periods shows the plans-unavailable message. `FirstLaunchPaywall()` in `MainScreen` opens it once at the first launch (never for a premium user; the flag `paywall_first_shown` stays on the device until the app's data is cleared), and not while a dialog the app shows at launch is still up (a `LaunchPrompt` of `core/navigation`, collected from Koin) or the "Update required" screen is (a `BlockingScreen`). In the RevenueCat dashboard: mark an offering *current*, give it packages (`$rc_annual`, `$rc_monthly`, `$rc_weekly`, `$rc_lifetime`) and attach the products to the `premium` entitlement. Release builds with a Test Store key keep purchases disabled on both platforms (RevenueCat's Android SDK would close the app; iOS does the same for consistency) and the paywall says so. Before you ship, create your own RevenueCat project, add your App Store / Play Store apps and replace the keys with your platform keys: `goog_…` in `androidMain` (`PurchasesKeys.android.kt`), `appl_…` in `iosMain` (`PurchasesKeys.ios.kt`). Each store build stops while its own platform's key is still a Test Store key: `bundleRelease` checks `PurchasesKeys.android.kt` (`checkRevenueCatKeysAndroid`), an Xcode archive `PurchasesKeys.ios.kt` (`checkRevenueCatKeysIos`), so an Android release with a `goog_…` key ships while iOS still has the Test Store key; `assembleRelease` and an Xcode build do not check. To override, pass `-Pcmpose.allowTestStoreKey=true`, put `cmpose.allowTestStoreKey=true` in `~/.gradle/gradle.properties`, or set `CMPOSE_ALLOW_TEST_STORE_KEY=true` in the environment (as for the legal URLs above).
<!-- /cmpose:purchases -->
<!-- cmpose:ads -->
- **AdMob** (`core/ads`): Android uses the GMA Next-Gen SDK, iOS the Google Mobile Ads SDK (Next-Gen is Android-only). Ads are Google's test ads (test app IDs and test ad units), which always fill and never pay. Before you ship, replace the test app IDs (Android: `androidApp/src/main/AndroidManifest.xml` and `ADMOB_APP_ID` in `AdUnitIds.android.kt`, the same ID in both; iOS: `iosApp/iosApp/Info.plist` `GADApplicationIdentifier`) and the test units (`AdUnitIds`), publish a GDPR message in AdMob → Privacy & messaging and keep `SKAdNetworkItems` current. The demo asks for consent (UMP, then App Tracking Transparency on iOS) the first time the ads screen opens; a real app usually asks at launch. Where the consent rules require it (GDPR regions), the ads screen shows a *Privacy options* button that reopens the UMP form so the user can change their choice; a real app puts this entry in its settings. Debug builds force the EEA consent form (Android `ConsentDebugSettings` in `AdsController.android.kt`, iOS `DebugSettings` in `iosApp/iosApp/AdsBridge.swift`); release builds use the user's real location. Emulators and simulators are test devices; on a physical device the EEA debug geography also needs the device's test ID (`addTestDeviceHashedId` on Android, `testDeviceIdentifiers` on iOS). The iOS Swift packages (Google Mobile Ads, UMP) are pinned by `iosApp/iosApp.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved`. With in-app purchases, until RevenueCat answers (first launch, offline) premium is unknown and the ads demo shows no banner or interstitial. `InterstitialPacer` (`core/ads`, one per app from Koin) keeps interstitials to natural breaks: none in the first minute of a session and at most one per session; ask `shouldShow()` at a break, then call `recordShown()` once the ad was on screen. Premium is the caller's check (`AdFreeSource`). For automated runs such as store screenshots, the launch flag `compassCapture` (Android: a boolean or string intent extra; iOS: a launch argument) shows no banner, interstitial or consent form and does not start the SDK; it works only in debuggable Android builds and on the iOS simulator, so a shipped app ignores it.
<!-- /cmpose:ads -->
<!-- /cmpose:monetization -->

<!-- cmpose:room -->
## Local database (Room)

`core/room` holds the app's Room database, `AppDatabase`: SQLite through the bundled driver, the same on Android and iOS. Koin provides the database and each DAO (`AppDatabase.kt`, `di/RoomModule.kt`); a module that uses a DAO takes it with `@Provided`.
<!-- cmpose:room-favorites -->
- **Favorites** (`core/room` → `favorites/`): the star on a profile saves the GitHub user (`FavoriteUserEntity`, `FavoriteUserDao`) and the onboarding screen lists the saved users live. `feature/home` wraps the DAO in `FavoritesRepository` (`domain`) and `FavoritesRepositoryImpl` (`data`).
<!-- /cmpose:room-favorites -->
<!-- cmpose:room-notes -->
- **Notes demo** (`feature/notes`, `core/room` → `notes/`): add and delete notes on one screen. The ViewModel calls `NoteDao` directly to keep the demo short; in a real feature, put a repository in a `data` layer and keep Room out of the screen.
<!-- /cmpose:room-notes -->

To add a table, add an `@Entity` and a `@Dao` in their own package, list the entity in `@Database(entities = …)` and add an abstract function and a `@Single` provider for the DAO in `AppDatabase.kt`. Once the app has shipped, changing a table needs a new `version` and a migration (`autoMigrations` or a `Migration`). `core/room/schemas/` keeps the schema of every version: commit it.
<!-- /cmpose:room -->

<!-- cmpose:insights -->
## Insights: crash reports and analytics (Firebase)

`core/insights` sends crashes to Firebase Crashlytics and events to Firebase Analytics, on Android and iOS. It stays off (every call does nothing) until you add your Firebase project's config files, which git ignores: `androidApp/google-services.json` and `iosApp/iosApp/GoogleService-Info.plist` (Firebase console → Project settings → your apps). With them, Android applies the google-services and Crashlytics Gradle plugins and iOS configures Firebase at launch; release builds upload the R8 mapping (Android) and the dSYMs (iOS, the *Upload Crashlytics symbols if configured* build step) so crash reports are readable.

- **Crashes** are reported on the next launch. On iOS a Kotlin crash arrives with its Kotlin type and message (CrashKiOS), which is why `iosApp/iosApp/iOSApp.swift` configures Firebase before Kotlin starts. Warnings and errors logged through Kermit become Crashlytics breadcrumbs, and an error logged with a throwable (`log.e(throwable) { "…" }`) becomes a non-fatal issue (`InsightsLogWriter`). Never log tokens, request or response bodies, emails or names.
- **Consent:** Analytics and crash reports stay off until the user agrees, turn on when they tap *Allow*, and go off again if they withdraw it; the *Send crash reports* switch can turn crash reports off on top of that. While crash reports are off, Crashlytics keeps them on the device and sends them once they are on, so a refusal, a withdrawal or the switch turned off deletes the unsent ones (`deleteUnsentCrashReports`); before the user answers, nothing is deleted. The app starts with both off (`firebase_analytics_collection_enabled` and `firebase_crashlytics_collection_enabled` in `core/insights`' Android manifest, `FIREBASE_ANALYTICS_COLLECTION_ENABLED` and `FirebaseCrashlyticsCollectionEnabled` in `iosApp/iosApp/Info.plist`), and at launch `InsightsConsentController` hands the saved answers to Firebase. `InsightsConsentDialog` (in `MainScreen`) asks at launch whether usage data may be shared; until the user taps *Allow* or *Don't allow* nothing is saved and it asks again at the next launch (without the config files it does not show). With in-app purchases, the first-launch paywall waits until the user answers or dismisses it (`AnalyticsLaunchPrompt`). While the "Update required" screen is up, the prompt does not show and stays due. `InsightsConsentSettings` has the two switches, *Share usage data* (Analytics) and *Send crash reports* (Crashlytics, usable only while usage data is allowed); each change is saved on the device and reaches Firebase at once. They are in two places: the showcase's settings screen and, in a blank project, the guide's About dialog. When you delete `GuideScreen.kt`, keep `InsightsConsentSettings` in your own settings, so the user can change both answers. The texts are `InsightsConsentTexts` (English); a multilang project provides them in the app's language (the `insights…` strings in `core/multilang`).
- **Screen views:** `ScreenViewEffect(navController)` in `MainScreen.kt` sends Analytics a `screen_view` for each screen the user opens, only while they allow usage data (the screen that is open when the user allows it is not reported; reporting starts with the next screen they open). Firebase sees one activity / view controller, so it cannot tell the Compose screens apart by itself: its own screen reporting is off (`google_analytics_automatic_screen_reporting_enabled` in `core/insights`' Android manifest, `FirebaseAutomaticScreenReportingEnabled` in `Info.plist`). The name is the destination class without `Destination` (`HomeScreenDestination` → `HomeScreen`); route arguments are never sent, as they can be user data.
- **The API** is `Insights` (Koin): `logEvent(name, params)`, `setUserId(id)` (your own user id, never an email), `recordNonFatal(throwable)`, `log(message)`. Change the consent answers only through `InsightsConsentController` (`grantAnalytics()`, `denyAnalytics()`, `setCrashReports(enabled)`), which saves them and applies them at every launch.
- **Try it:** with the config files in place, allow usage data in the prompt (crash reports wait for it too), throw once (`throw RuntimeException("Test crash")` behind a button), open the app again, and the crash shows in the Crashlytics console within minutes. On iOS try it with a Release build: a Debug build makes no dSYMs, so its crash is not processed. For Analytics, allow usage data in the prompt, then turn on DebugView: `adb shell setprop debug.firebase.analytics.app <applicationId>` on Android, the `-FIRDebugEnabled` launch argument on iOS.
- On iOS the Firebase SDK comes through Swift Package Manager (`FirebaseCrashlytics`, `FirebaseAnalytics`); Kotlin reaches it through `IosInsightsBridge`, which `iosApp/iosApp/InsightsBridge.swift` implements.
<!-- /cmpose:insights -->

<!-- cmpose:backend -->
## Local server

The Ktor server (`server/`) is the cmpose backend template, generated into the project as an included build: its own
`server/README.md` covers its layout, API conventions and configuration, `server/SECURITY-CHECKLIST.md` what every
route needs, and `server/deploy/README.md` the deployment. It runs on your computer while the apps are tried on an
emulator or simulator:

- `./gradlew :server:runLocal` starts it on `127.0.0.1:18001` (loopback only, never on the network) with an
  embedded PostgreSQL 16. It prints `LOCAL_SERVER_READY port=18001` once it answers; Ctrl-C stops it.
- Everything lives in the project's `.local-server/` (not in git; `localServerDir=../.local-server` in
  `server/gradle.properties`): `config.properties`, the database (`postgres/`) and the uploaded files (`files/`).
  Data survives restarts.
- `config.properties` needs `firebaseProjectId=<Firebase project id>` and may set `port=<n>`. A missing file, a bad
  port or a busy port stops the runner with a message and exit code 1.
- `./gradlew :server:resetLocal` deletes `.local-server/` (database, files and config) to start from scratch.
- Android debug builds (emulator, or a phone over USB) reach it after `adb reverse tcp:18001 tcp:18001`, run again
  after each emulator start, USB reconnection or adb restart; see **Reaching the local server** below.

The runner and the PostgreSQL binaries sit in the `local` source set, so the release jar (`:server:shadowJar`)
carries neither. `./gradlew :server:build` compiles the server and runs its detekt and its tests (an included build,
so `./gradlew allTests` does not run them).

## Backend in the app

Sign-in is required: `MainScreen.kt` shows the sign-in screen while nobody is signed in and the app's first screen
after it (`SessionGate.kt`). A link opened before the sign-in (or on a cold start, before the restored session is
known) waits and opens after it, on top of the first screen; only the last such link is kept, and a sign-out drops
it. An invite link instead opens its screen at once, which saves the token and shows the sign-in: the invite survives
an app restart during the sign-in. When the user changes (sign-out, another account, a session the server ended), the app
drops the cached token and the previous user's selected space. A start without a connection loads the selected space
when the connection comes back.

- `core/api`: the app's client models of the backend API, its requests and answers (`ApiModels.kt`) and paths
  (`ApiRoutes.kt`), checked against the server's OpenAPI description by `ApiContractTest`; the server does not use
  them.
- `core/auth`: Firebase Authentication (email and password, Google, Apple) and the signed-in user's ID token.
  On Android, Apple sign-in runs Apple's web flow through Firebase. Deleting an account signs an Apple user in once
  more and revokes the app's Apple token, as Firebase stores none. Both need the Apple provider's Services ID (return
  URL `https://<firebase-project-id>.firebaseapp.com/__/auth/handler`) and its OAuth code flow section (Team ID, key
  ID, private key) in the Firebase console; without them Apple sign-in on Android fails, and deleting an account
  still deletes it but logs the failed revocation. See the cmpose guide's
  [Sign in with Apple on Android](https://whinstudio.github.io/cmpose/guide.html#backend-apple-android) section.
- `core/network`: the backend's own `HttpClient`, named `BACKEND_CLIENT`; it sends the ID token to the backend's host
  only and retries once after a 401. A 401 `ACCOUNT_DELETED` (a token from before the account was deleted) is not
  retried: whichever call gets it, the user is signed out and the sign-in screen says the session ended
  (`AccountDeletedSignOut`, `core/auth`). The app's other `HttpClient` stays without a token. `BackendConfig.kt` holds the
  addresses: the local server in debug builds, `RELEASE_BASE_URL` (a placeholder) in release builds.
- `core/network`, the server's answers: every request to the backend carries the app's `MAJOR.MINOR.PATCH` version
  as `X-Client-Version`; a 426 (`CLIENT_UPGRADE_REQUIRED`, the app is below the server's `MIN_CLIENT_VERSION`)
  opens the "Update required" screen (`core/update`); a 429 (`RATE_LIMITED`) shows "Too many requests. Please try
  again in a minute.". `RELEASE_BASE_URL` must end in `/api/v1/` (the server serves its API there; request paths
  have no leading slash).
- `core/image`: images the backend serves load with the token (`core/auth` adds the backend client's fetcher through
  an `ImageLoaderCustomizer`); `normalizeImageForUpload` turns a picked photo into a JPEG (at most 2048 px and 5 MB,
  HEIC included) before an upload.
- `feature/account`: sign-in and account settings (sign-out, account deletion). Email sign-up asks for a name
  (required, at most 80 characters); it is saved in the Firebase profile and sent to the server with the profile.
- `feature/sharing`: the user's spaces, their members and invite links (`https://<APP_LINK_HOST>/invite/<token>`
  once `APP_LINK_HOST` is set, `multiplatform://invite/<token>` until then; see "Deep links"); an invite opened while
  signed out shows after the sign-in.
- `server/`: the Ktor server (above), an included build.

**Reaching the local server** (debug builds; release builds use `RELEASE_BASE_URL`):

- Android emulator and Android phone over USB: run `adb reverse tcp:18001 tcp:18001` again after each emulator
  start, USB reconnection or adb restart; the app uses `localhost:18001`, which the tunnel carries to the computer.
  (In apps targeting API 37, Android 17 requires the runtime `ACCESS_LOCAL_NETWORK` permission for the emulator's
  `10.0.2.2` alias, which the template does not request; loopback is not local network.)
- iOS simulator: `localhost:18001`, the Mac's own loopback. A physical iPhone cannot use `localhost`; it would need
  the Mac's address on the local network, which the template does not set and the debug App Transport Security
  exception does not cover.

Plain HTTP to these addresses is allowed in debug builds only
(`androidApp/src/debug/res/xml/network_security_config.xml`, `NSAllowsLocalNetworking` in the Debug `Info.plist`).

**Firebase files.** Each developer adds their own, and git ignores both:

- `androidApp/google-services.json` (Firebase console → Project settings → your Android app). Without it the
  google-services plugin is not applied.
- `iosApp/iosApp/GoogleService-Info.plist` (the same page, your iOS app). The build copies it into the app only when
  it exists. With it, also set `GOOGLE_REVERSED_CLIENT_ID` in `iosApp/Configuration/Config.xcconfig` to the
  plist's `REVERSED_CLIENT_ID`: Google sign-in on iOS crashes when the plist is there and that value is empty, so set
  both together. Firebase keeps the session in the keychain, which needs a signed build, on the simulator too: an
  unsigned one (`CODE_SIGNING_ALLOWED=NO`) fails every sign-in with a keychain error (17995).
- The server's `.local-server/config.properties` takes the same project's id (`firebaseProjectId`).

Without the Firebase files the app still builds, its tests pass and it starts: the sign-in screen says that Firebase is
not configured, and nobody can sign in. An invite link then waits for a sign-in that never comes; the app's other
deep links are not gated and still open their screens over the sign-in screen.

**Sharing model.** Every record belongs to a space. Each user has a personal space, created on their first request;
they can create more and invite others as editors or viewers through a link (single use, valid for 7 days). Roles
rank `OWNER` > `EDITOR` > `VIEWER`. To a non-member a space does not exist: the server answers 404, never 403.

**Email and password accounts.** The template does not verify the email address of an email and password account,
and it has no password reset: a user who forgets the password cannot get back in. The server shows a member's email
in member lists only when Firebase marks it as verified, so such a member appears with their name (or as unnamed)
instead. To add both in an app, use the Firebase Authentication calls in `FirebaseAuthService.kt` (`core/auth`):
`auth.currentUser?.sendEmailVerification()` after `createUserWithEmailAndPassword` (and again on request, e.g. from
account settings), and `auth.sendPasswordResetEmail(email)` behind a "Forgot password?" action on the sign-in
screen. Firebase sends both emails; their text and sender are set in the Firebase console (Authentication →
Templates). A verified address reaches the server with the next ID token: call `currentUser?.reload()` and refresh
the token (`getIdToken(true)`) after the user confirms it.

**Adding a table** (copy the shape of `server/src/main/kotlin/.../files/`: repository, routes, migration, tests; then
go through `server/SECURITY-CHECKLIST.md`):

1. A Flyway migration, `server/src/main/resources/db/migration/V<next>__<feature>.sql` (the number after the highest
   one there), creates the table with a `space_id` column referencing `spaces(id) ON DELETE CASCADE`, so deleting a
   space deletes its rows.
2. Its routes live under `/api/v1/spaces/{id}/...`, registered next to the other routes in `Application.kt`, and are
   described in `openapi/OpenApiSpec.kt` (`OpenApiTest` keeps the two in step).
3. Every handler starts with `call.requireRole(spaces, call.parameters["id"].orEmpty(), Role.VIEWER)` (`Role.EDITOR`
   to write) and queries with the returned `membership.spaceId`, never with the raw path value. Do not check
   membership by hand.
4. In the app, add the requests, answers and paths to `core/api` and list them in `ApiContractTest`'s
   `CLIENT_ROUTES` and `MODELS`: it checks only what is listed there against the server's API description. Read the
   current space from `SelectedSpace` (`feature/sharing`) and call the routes with the `BACKEND_CLIENT` HttpClient.
<!-- /cmpose:backend -->

## Modules

<!-- cmpose:modules -->
- `:androidApp`: Android entry point (Application, Activity)
- `:shared`: app shell: navigation graph, Koin start (`di/initKoin.kt`), the iOS framework
<!-- cmpose:backend -->
- `:core:api`: the app's client models and routes for the backend API, checked by `ApiContractTest`
- `:core:auth`: Firebase sign-in (email, Google, Apple) and the backend's ID token
- `:feature:account`: contract, presentation
- `:feature:sharing`: contract, presentation
- `server/`: Ktor server from the cmpose backend template (an included build): sign-in check, spaces, sharing, files; `./gradlew :server:runLocal`; deploying: `server/deploy/README.md`
<!-- /cmpose:backend -->
<!-- /cmpose:modules -->

## Documentation

👉 **[Developer Guide](https://whinstudio.github.io/cmpose/guide.html)**: architecture, navigation, Koin, networking, theming.

## Connect

- 🌐 **Website:** [github.com/whinstudio/cmpose](https://github.com/whinstudio/cmpose)
- 💼 **LinkedIn:** [Compose Wiki](https://www.linkedin.com/company/compose-wiki/)
