package com.kturker.multiplatform.core.insights.consent

import com.kturker.multiplatform.core.insights.Insights
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The user's answer to the analytics prompt. Unknown until they answer: a dismissed prompt asks again. */
enum class AnalyticsConsent { Unknown, Granted, Denied }

/**
 * Where the answers are kept: the platform's own key-value storage (SharedPreferences, NSUserDefaults), not
 * core/database, which a project without DataStore does not have. A new store has no analytics answer and
 * the crash switch on (it takes effect only once the user agrees to analytics). Each save writes its own key only,
 * so a quick second change cannot put back the other's older value.
 */
interface InsightsConsentStore {
    val analytics: AnalyticsConsent
    val crashReports: Boolean

    fun saveAnalytics(answer: AnalyticsConsent)

    fun saveCrashReports(enabled: Boolean)
}

/**
 * Analytics and crash reports stay off until the user agrees, and go off again when the user withdraws: both follow
 * the analytics answer, and the crash switch can turn crash reports off on top of it. Firebase starts with both
 * already off (the manifest's firebase_analytics_collection_enabled and firebase_crashlytics_collection_enabled,
 * Info.plist's FIREBASE_ANALYTICS_COLLECTION_ENABLED and FirebaseCrashlyticsCollectionEnabled), and [apply] turns on
 * what the saved answers allow. Each answer is saved and reaches Firebase at once. While collection is off,
 * Crashlytics keeps crash reports on the device and sends them once it is on: whenever crash reports are not allowed
 * after an answer (a refusal, a withdrawal, the crash switch off) the unsent ones are deleted, so they never leave the
 * device. Before any answer nothing is deleted.
 */
class InsightsConsentController(private val store: InsightsConsentStore, private val insights: Insights) {

    private val analytics = MutableStateFlow(store.analytics)
    val analyticsConsent: StateFlow<AnalyticsConsent> = analytics.asStateFlow()

    // The crash switch as saved; Crashlytics is on only while the analytics answer is Granted as well
    private var crashSwitch = store.crashReports

    private val crashReports = MutableStateFlow(crashReportsAllowed())

    /** Whether crash reports are sent: the analytics answer is Granted and the crash switch is on. */
    val crashReportsEnabled: StateFlow<Boolean> = crashReports.asStateFlow()

    /**
     * True until the user answers, on every launch: a dismissed prompt or a killed app leaves the answer Unknown.
     * False without the app's Firebase config, where there is no analytics to ask about.
     */
    val needsAnalyticsPrompt: Boolean
        get() = insights.isEnabled && analytics.value == AnalyticsConsent.Unknown

    // Tapping outside or back: the prompt goes for this run only, and comes back at the next launch
    private var promptDismissed = false

    private val promptPending = MutableStateFlow(false)

    /**
     * True while the prompt is to be shown now: [needsAnalyticsPrompt], and not dismissed in this run. The prompt
     * (InsightsConsentDialog) shows while it is true unless the "Update required" screen is up (it stays true behind
     * it), and the first-launch paywall waits for it (AnalyticsLaunchPrompt).
     */
    val analyticsPromptPending: StateFlow<Boolean> = promptPending.asStateFlow()

    init {
        updatePromptPending()
    }

    /**
     * Hands the saved answers to Firebase. At launch: Android when Koin starts (InsightsModule), iOS once the Swift
     * bridge is registered (registerInsightsBridge), since before that no call reaches Firebase.
     */
    fun apply() {
        insights.setAnalyticsEnabled(analytics.value == AnalyticsConsent.Granted)
        applyCrashReports()
        // iOS: Firebase is there only from now on, so the prompt may have become due
        updatePromptPending()
    }

    fun grantAnalytics() = answerAnalytics(AnalyticsConsent.Granted)

    fun denyAnalytics() = answerAnalytics(AnalyticsConsent.Denied)

    /** The prompt was closed without an answer: nothing is saved, and it is not shown again in this run. */
    fun dismissAnalyticsPrompt() {
        promptDismissed = true
        updatePromptPending()
    }

    /** The crash switch. Saved either way; it turns crash reports on only while the analytics answer is Granted. */
    fun setCrashReports(enabled: Boolean) {
        store.saveCrashReports(enabled)
        crashSwitch = enabled
        applyCrashReports()
    }

    private fun answerAnalytics(answer: AnalyticsConsent) {
        store.saveAnalytics(answer)
        analytics.value = answer
        insights.setAnalyticsEnabled(answer == AnalyticsConsent.Granted)
        applyCrashReports()
        updatePromptPending()
    }

    private fun crashReportsAllowed(): Boolean =
        analytics.value == AnalyticsConsent.Granted && crashSwitch

    private fun applyCrashReports() {
        val allowed = crashReportsAllowed()
        crashReports.value = allowed
        insights.setCrashReportsEnabled(allowed)
        if (!allowed && analytics.value != AnalyticsConsent.Unknown) insights.deleteUnsentCrashReports()
    }

    private fun updatePromptPending() {
        promptPending.value = needsAnalyticsPrompt && !promptDismissed
    }
}

/** Android without a Context (host tests): kept for the process only. There is no Firebase there either. */
internal class InMemoryConsentStore : InsightsConsentStore {
    override var analytics = AnalyticsConsent.Unknown
        private set
    override var crashReports = true
        private set

    override fun saveAnalytics(answer: AnalyticsConsent) {
        analytics = answer
    }

    override fun saveCrashReports(enabled: Boolean) {
        crashReports = enabled
    }
}
