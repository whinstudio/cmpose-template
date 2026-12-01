package com.kturker.multiplatform.core.multilang.resource

/**
 * Every UI string of the app, one instance per language (see `resource/res`). The properties have
 * no default values on purpose: a language that misses a string does not compile. Add your
 * screens' strings here and in every language object.
 */
data class StringResourcesUiModel(
    val settingsTitle: String,
    val themeLight: String,
    val themeSystem: String,
    val themeDark: String,
    val languageSystem: String,
    val offlineBanner: String,
    val aboutTitle: String,
    val settingsVersion: String,
    val settingsPrivacyPolicy: String,
    val settingsTerms: String,
    val settingsLicenses: String,
    val close: String,
    // cmpose:insights
    /** The analytics prompt and the privacy switches (core/insights' InsightsConsentTexts). */
    val insightsPromptTitle: String,
    val insightsPromptMessage: String,
    val insightsAllow: String,
    val insightsDeny: String,
    val insightsSettingsTitle: String,
    val insightsAnalytics: String,
    val insightsAnalyticsDescription: String,
    val insightsCrashReports: String,
    val insightsCrashReportsDescription: String,
    // /cmpose:insights
    // cmpose:purchases
    val settingsPremium: String,
    val retry: String,
    val paywallNotNow: String,
    val paywallHeadline: String,
    // cmpose:ads
    val paywallBenefitRemoveAds: String,
    // /cmpose:ads
    val paywallBenefitOne: String,
    val paywallBenefitTwo: String,
    val paywallContinue: String,
    val paywallRestore: String,
    val paywallPurchasesDisabled: String,
    val paywallRenewalTerms: String,
    val paywallMissingLegalLinks: String,
    val paywallPeriodWeekly: String,
    val paywallPeriodMonthly: String,
    val paywallPeriodAnnual: String,
    val paywallPeriodLifetime: String,
    val paywallPeriodOther: String,
    val paywallPriceWeekly: String,
    val paywallPriceMonthly: String,
    val paywallPriceAnnual: String,
    val paywallPriceLifetime: String,
    val paywallPricePerMonth: String,
    val paywallSave: String,
    val paywallFreeTrial: String,
    val paywallPlansUnavailable: String,
    val purchaseErrorUnavailable: String,
    val purchaseErrorPackageUnavailable: String,
    val purchaseErrorNothingToRestore: String,
    val purchaseErrorNetwork: String,
    val purchaseErrorPending: String,
    val purchaseErrorStore: String,
    val purchaseErrorNotAllowed: String,
    val purchaseErrorFailed: String,
    // /cmpose:purchases
    // cmpose:ads
    val settingsAdExamples: String,
    val back: String,
    val adsPremiumOff: String,
    val adsShowInterstitial: String,
    val adsWatchRewarded: String,
    val adsPrivacyOptions: String,
    val adsCoins: String,
    val adsTestNote: String,
    val adsConsentFailed: String,
    val adsInterstitialPaced: String,
    val adsInterstitialSkipped: String,
    val adsFailed: String,
    // /cmpose:ads
    val updateAvailableTitle: String,
    val updateAvailableMessage: String,
    val updateNow: String,
    val updateLater: String,
    val updateRequiredTitle: String,
    val updateRequiredMessage: String,
    val updateDownloaded: String,
    val updateRestart: String
)
