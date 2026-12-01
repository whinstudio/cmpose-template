package com.kturker.multiplatform.core.multilang.resource.res

import com.kturker.multiplatform.core.multilang.resource.StringResourcesUiModel

internal val resourceEN = StringResourcesUiModel(
    settingsTitle = "Settings",
    themeLight = "Light",
    themeSystem = "System",
    themeDark = "Dark",
    languageSystem = "System",
    offlineBanner = "No connection",
    aboutTitle = "About",
    settingsVersion = "Version",
    settingsPrivacyPolicy = "Privacy policy",
    settingsTerms = "Terms of use",
    settingsLicenses = "Open source licenses",
    close = "Close",
    // cmpose:insights
    insightsPromptTitle = "Help improve the app",
    insightsPromptMessage = "Can we collect usage data, such as which screens you open, to improve the app? " +
        "You can change this at any time.",
    insightsAllow = "Allow",
    insightsDeny = "Don't allow",
    insightsSettingsTitle = "Privacy",
    insightsAnalytics = "Share usage data",
    insightsAnalyticsDescription = "Which screens and features you use, to help improve the app",
    insightsCrashReports = "Send crash reports",
    insightsCrashReportsDescription = "What went wrong when the app crashes, to help fix it",
    // /cmpose:insights
    // cmpose:purchases
    settingsPremium = "Premium",
    retry = "Try again",
    paywallNotNow = "Not now",
    paywallHeadline = "Unlock Premium",
    // cmpose:ads
    paywallBenefitRemoveAds = "Remove ads",
    // /cmpose:ads
    paywallBenefitOne = "Premium feature one",
    paywallBenefitTwo = "Premium feature two",
    paywallContinue = "Continue",
    paywallRestore = "Restore purchases",
    paywallPurchasesDisabled = "Purchases are disabled in release builds that use a RevenueCat Test Store key. Add " +
        "your App Store / Play Store keys in PurchasesKeys.android.kt and PurchasesKeys.ios.kt.",
    paywallRenewalTerms = "Subscriptions renew automatically unless cancelled at least 24 hours before the end of " +
        "the current period. Manage or cancel them in your App Store or Google Play account settings.",
    paywallMissingLegalLinks = "Set PRIVACY_POLICY_URL and TERMS_URL in LegalUrls.kt before you ship: the stores " +
        "want both links on this screen.",
    paywallPeriodWeekly = "Weekly",
    paywallPeriodMonthly = "Monthly",
    paywallPeriodAnnual = "Annual",
    paywallPeriodLifetime = "Lifetime",
    paywallPeriodOther = "Plan",
    paywallPriceWeekly = "{price} / week",
    paywallPriceMonthly = "{price} / month",
    paywallPriceAnnual = "{price} / year",
    paywallPriceLifetime = "{price} once",
    paywallPricePerMonth = "{price}/month",
    paywallSave = "Save {percent}%",
    paywallFreeTrial = "{trial} free",
    paywallPlansUnavailable = "Plans could not be loaded. Check your connection and try again.",
    purchaseErrorUnavailable = "Purchases are not available in this build",
    purchaseErrorPackageUnavailable = "This plan is not available right now. Try again later.",
    purchaseErrorNothingToRestore = "No purchases to restore",
    purchaseErrorNetwork = "No connection. Check your internet and try again.",
    purchaseErrorPending = "Payment pending: premium unlocks once the store confirms it.",
    purchaseErrorStore = "The store is not responding. Try again later.",
    purchaseErrorNotAllowed = "Purchases are not allowed on this device.",
    purchaseErrorFailed = "Purchase failed. Try again.",
    // /cmpose:purchases
    // cmpose:ads
    settingsAdExamples = "Ad examples",
    back = "Back",
    adsPremiumOff = "Premium: ads are off",
    adsShowInterstitial = "Show interstitial",
    adsWatchRewarded = "Watch rewarded ad",
    adsPrivacyOptions = "Privacy options",
    adsCoins = "Coins: {coins}",
    adsTestNote = "Test ads (Google test units). Debug builds force the EEA consent form.",
    adsConsentFailed = "Ads unavailable: consent could not be gathered",
    adsInterstitialPaced = "Interstitial paced: not in the first minute, at most one per session",
    adsInterstitialSkipped = "Premium: interstitial skipped",
    adsFailed = "Ad failed: {reason}",
    // /cmpose:ads
    updateAvailableTitle = "Update available",
    updateAvailableMessage = "A new version of the app is available.",
    updateNow = "Update",
    updateLater = "Later",
    updateRequiredTitle = "Update required",
    updateRequiredMessage = "This version is no longer supported. Update the app to continue.",
    updateDownloaded = "Update downloaded",
    updateRestart = "Restart"
)
