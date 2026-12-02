package com.kturker.multiplatform

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kturker.multiplatform.core.about.openUriSafely
import com.kturker.multiplatform.core.designsystem.language.LocalStringResources
import com.kturker.multiplatform.core.image.ImageLoaderSetup
// cmpose:insights
import com.kturker.multiplatform.core.insights.ScreenViewEffect
import com.kturker.multiplatform.core.insights.consent.ui.InsightsConsentDialog
import com.kturker.multiplatform.core.insights.consent.ui.InsightsConsentTexts
import com.kturker.multiplatform.core.insights.consent.ui.LocalInsightsConsentTexts
// /cmpose:insights
import com.kturker.multiplatform.core.multilang.language.LanguageManager
import com.kturker.multiplatform.core.multilang.resource.StringResourcesUiModel
import com.kturker.multiplatform.core.navigation.FeatureEntry
import com.kturker.multiplatform.core.navigation.NavGraphProvider
import com.kturker.multiplatform.core.navigation.NavigationCommand
import com.kturker.multiplatform.core.navigation.NavigationManager
import com.kturker.multiplatform.core.presentation.clearFocusOnTap
import com.kturker.multiplatform.core.presentation.testTagsAsResourceId
import com.kturker.multiplatform.core.review.ReviewRequestEffect
import com.kturker.multiplatform.core.update.AppUpdateEffect
import com.kturker.multiplatform.core.update.UpdateTexts
// cmpose:ads
import com.kturker.multiplatform.feature.monetization.presentation.ads.AdsDemoTexts
import com.kturker.multiplatform.feature.monetization.presentation.ads.LocalAdsDemoTexts
// /cmpose:ads
import com.kturker.multiplatform.feature.monetization.presentation.paywall.FirstLaunchPaywall
// cmpose:purchases
import com.kturker.multiplatform.feature.monetization.presentation.paywall.LocalPaywallTexts
import com.kturker.multiplatform.feature.monetization.presentation.paywall.PaywallTexts
// /cmpose:purchases
import org.koin.compose.getKoin
import org.koin.compose.koinInject

// The app's root, inside the app theme (AppTheme.kt): a guide screen listing the feature modules, then each module's
// screens. The app starts on GuideDestination (GuideDestination.kt), which the guide is registered under below.
// When you are ready, replace GuideScreen with your own home screen: register it under GuideDestination in place of
// the guide, then delete GuideScreen.kt.
// cmpose:backend
// From your home screen, leave a way to AccountSettingsDestination (account deletion, the privacy links): the stores
// require it.
// /cmpose:backend
// cmpose:insights
// Keep the privacy choices too: the About dialog shows InsightsConsentSettings (core/insights: usage data and crash
// reports); put it in your own settings, so the user can change both answers.
// /cmpose:insights
@Composable
fun MainScreen(
    languageManager: LanguageManager = koinInject(),
    navigationManager: NavigationManager = koinInject()
) {
    // Coil's one image loader (core/image): caches, and Kermit logs in debug builds
    ImageLoaderSetup()

    val navController = rememberNavController()
    val uriHandler = LocalUriHandler.current

    val koin = getKoin()
    val providers = remember(koin) { koin.getAll<NavGraphProvider>() }
    // cmpose:backend-off: val entries = remember(koin) { koin.getAll<FeatureEntry>().sortedBy { it.title } }
    val entries = remember(koin) { koin.getAll<FeatureEntry>().filter { it.visible }.sortedBy { it.title } }

    // The app's strings (LocalStringResources.current.<key>): the device language, or the saved choice
    val resources by languageManager.currentResources.collectAsState()
    // Remembered: a new lambda in AboutTexts would make the static local recompose everything below it
    val aboutTexts = remember(resources) { resources.aboutTexts() }

    LaunchedEffect(key1 = Unit) {
        languageManager.setSystemLanguage()
    }

    // cmpose:backend
    // The sign-in gate (SessionGate.kt): nothing until the restored session is known, then the sign-in while
    // nobody is signed in, else the guide; a link (an invite's too) opened before the sign-in opens after it
    // /cmpose:backend
    // cmpose:backend-off: val start: NavigationCommand.Destination = GuideDestination
    val start: NavigationCommand.Destination = rememberSessionStart(GuideDestination, navigationManager) ?: return

    AppTheme {
        CompositionLocalProvider(
            // cmpose:purchases
            LocalPaywallTexts provides resources.paywallTexts(),
            // /cmpose:purchases
            // cmpose:ads
            LocalAdsDemoTexts provides resources.adsDemoTexts(),
            // /cmpose:ads
            // cmpose:insights
            LocalInsightsConsentTexts provides resources.insightsConsentTexts(),
            // /cmpose:insights
            LocalStringResources provides resources,
            LocalAboutTexts provides aboutTexts
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize().testTagsAsResourceId().clearFocusOnTap(),
                topBar = {
                    OfflineBanner(text = LocalStringResources.current.offlineBanner)
                    // cmpose:backend
                    // Debug builds: the local server does not answer (LocalServerBanner.kt); hidden while offline
                    LocalServerBanner()
                    // /cmpose:backend
                },
                content = { paddingValues ->
                    NavHost(
                        modifier = Modifier
                            .padding(paddingValues)
                            .consumeWindowInsets(paddingValues),
                        navController = navController,
                        startDestination = start
                    ) {
                        composable<GuideDestination> {
                            GuideScreen(
                                entries = entries,
                                onEntryClick = { entry -> navigationManager.navigate(entry.destination) },
                                onDocumentationClick = {
                                    uriHandler.openUriSafely("https://whinstudio.github.io/cmpose/guide.html")
                                }
                            )
                        }
                        providers.forEach {
                            it.registerGraph(provider = this)
                        }
                    }
                }
            )

            // Update available / required (core/update): once a day at most; inside the theme for its dialog
            AppUpdateEffect(texts = LocalStringResources.current.updateTexts())
            // FirstLaunchPaywall (purchases): the paywall once, at the first launch (feature/monetization)
            FirstLaunchPaywall()
            // cmpose:insights
            // Analytics stays off until the user agrees: asked at launch until answered (core/insights)
            InsightsConsentDialog()
            // /cmpose:insights
        }
    }

    NavigationLaunchedEffect(
        navigationManager = navigationManager,
        navController = navController
    )
    // cmpose:insights

    // Analytics' screen_view for each screen opened, once the user allows analytics (core/insights)
    ScreenViewEffect(navController)
    // /cmpose:insights

    // Passes ReviewPrompter's requests (a positive moment, "Rate the app") to the platform
    ReviewRequestEffect()
}

private fun StringResourcesUiModel.updateTexts() = UpdateTexts(
    availableTitle = updateAvailableTitle,
    availableMessage = updateAvailableMessage,
    update = updateNow,
    later = updateLater,
    requiredTitle = updateRequiredTitle,
    requiredMessage = updateRequiredMessage,
    downloaded = updateDownloaded,
    restart = updateRestart
)

private fun StringResourcesUiModel.aboutTexts() = AboutTexts(
    title = aboutTitle,
    version = { "$settingsVersion $it" },
    privacyPolicy = settingsPrivacyPolicy,
    terms = settingsTerms,
    licenses = settingsLicenses,
    close = close
)
// cmpose:insights

private fun StringResourcesUiModel.insightsConsentTexts() = InsightsConsentTexts(
    promptTitle = insightsPromptTitle,
    promptMessage = insightsPromptMessage,
    allow = insightsAllow,
    deny = insightsDeny,
    settingsTitle = insightsSettingsTitle,
    analytics = insightsAnalytics,
    analyticsDescription = insightsAnalyticsDescription,
    crashReports = insightsCrashReports,
    crashReportsDescription = insightsCrashReportsDescription
)
// /cmpose:insights
// cmpose:purchases

private fun StringResourcesUiModel.paywallTexts() = PaywallTexts(
    title = settingsPremium,
    notNow = paywallNotNow,
    retry = retry,
    headline = paywallHeadline,
    // cmpose:ads
    benefitRemoveAds = paywallBenefitRemoveAds,
    // /cmpose:ads
    benefitOne = paywallBenefitOne,
    benefitTwo = paywallBenefitTwo,
    continueLabel = paywallContinue,
    restore = paywallRestore,
    purchasesDisabled = paywallPurchasesDisabled,
    renewalTerms = paywallRenewalTerms,
    missingLegalLinks = paywallMissingLegalLinks,
    privacyPolicy = settingsPrivacyPolicy,
    terms = settingsTerms,
    periodWeekly = paywallPeriodWeekly,
    periodMonthly = paywallPeriodMonthly,
    periodAnnual = paywallPeriodAnnual,
    periodLifetime = paywallPeriodLifetime,
    periodOther = paywallPeriodOther,
    priceWeekly = paywallPriceWeekly,
    priceMonthly = paywallPriceMonthly,
    priceAnnual = paywallPriceAnnual,
    priceLifetime = paywallPriceLifetime,
    pricePerMonth = paywallPricePerMonth,
    save = paywallSave,
    freeTrial = paywallFreeTrial,
    plansUnavailable = paywallPlansUnavailable,
    failureUnavailable = purchaseErrorUnavailable,
    failurePackageUnavailable = purchaseErrorPackageUnavailable,
    failureNothingToRestore = purchaseErrorNothingToRestore,
    failureNetwork = purchaseErrorNetwork,
    failurePending = purchaseErrorPending,
    failureStore = purchaseErrorStore,
    failureNotAllowed = purchaseErrorNotAllowed,
    failureFailed = purchaseErrorFailed
)
// /cmpose:purchases
// cmpose:ads

private fun StringResourcesUiModel.adsDemoTexts() = AdsDemoTexts(
    title = settingsAdExamples,
    back = back,
    premiumAdsOff = adsPremiumOff,
    showInterstitial = adsShowInterstitial,
    watchRewarded = adsWatchRewarded,
    privacyOptions = adsPrivacyOptions,
    coins = adsCoins,
    testAdsNote = adsTestNote,
    consentFailed = adsConsentFailed,
    interstitialPaced = adsInterstitialPaced,
    interstitialSkipped = adsInterstitialSkipped,
    adFailed = adsFailed
)
// /cmpose:ads
