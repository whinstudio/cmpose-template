package com.kturker.multiplatform.core.insights

import com.kturker.multiplatform.core.insights.consent.InMemoryConsentStore
import com.kturker.multiplatform.core.insights.consent.InsightsConsentController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScreenViewsTest {

    private val insights = EventRecordingInsights()
    private val consent = InsightsConsentController(InMemoryConsentStore(), insights)
    private val reporter = ScreenViewReporter(insights, consent)

    @Test
    fun theScreenNameIsTheDestinationWithoutItsArguments() {
        val homeRoute = "com.example.feature.home.contract.HomeScreenDestination/{githubUsername}"
        assertEquals("HomeScreen", screenName(homeRoute))
        assertEquals("Settings", screenName("com.example.feature.onboarding.contract.SettingsDestination"))
        assertEquals("Paywall", screenName("com.example.PaywallDestination?source={source}"))
    }

    @Test
    fun aRouteWithoutTheSuffixKeepsItsName() {
        assertEquals("Guide", screenName("com.example.Guide"))
        assertEquals("Destination", screenName("com.example.Destination"))
    }

    @Test
    fun noRouteIsNoScreen() {
        assertNull(screenName(null))
        assertNull(screenName(""))
    }

    @Test
    fun nothingIsSentBeforeTheUserAllowsAnalytics() {
        reporter.report(entryId = "1", route = "com.example.HomeDestination")
        consent.denyAnalytics()
        reporter.report(entryId = "2", route = "com.example.SettingsDestination")

        assertEquals(emptyList(), insights.screenViews)
    }

    @Test
    fun eachScreenIsSentOnceWithAnalyticsAllowed() {
        consent.grantAnalytics()

        reporter.report(entryId = "1", route = "com.example.HomeDestination")
        // The activity was recreated (rotation): the same entry again
        reporter.report(entryId = "1", route = "com.example.HomeDestination")
        reporter.report(entryId = "2", route = "com.example.SettingsDestination/{tab}")
        // Back to Home: the same screen, opened again
        reporter.report(entryId = "1", route = "com.example.HomeDestination")

        assertEquals(listOf("Home", "Settings", "Home"), insights.screenViews)
    }

    @Test
    fun theEventIsFirebasesScreenView() {
        consent.grantAnalytics()

        reporter.report(entryId = "1", route = "com.example.HomeDestination")

        assertEquals(
            listOf("screen_view" to mapOf<String, Any>("screen_name" to "Home", "screen_class" to "Home")),
            insights.events
        )
    }

    @Test
    fun turningAnalyticsOffStopsTheEvents() {
        consent.grantAnalytics()
        reporter.report(entryId = "1", route = "com.example.HomeDestination")

        consent.denyAnalytics()
        reporter.report(entryId = "2", route = "com.example.SettingsDestination")

        assertEquals(listOf("Home"), insights.screenViews)
    }
}

private class EventRecordingInsights : Insights {
    override val isEnabled = true
    val events = mutableListOf<Pair<String, Map<String, Any>>>()
    val screenViews: List<Any?>
        get() = events.filter { it.first == SCREEN_VIEW_EVENT }.map { it.second[SCREEN_NAME_PARAM] }

    override fun logEvent(
        name: String,
        params: Map<String, Any>
    ) {
        events += name to params
    }

    override fun setUserId(id: String?) = Unit

    override fun recordNonFatal(
        throwable: Throwable,
        message: String?
    ) = Unit

    override fun log(message: String) = Unit

    override fun setAnalyticsEnabled(enabled: Boolean) = Unit

    override fun setCrashReportsEnabled(enabled: Boolean) = Unit

    override fun deleteUnsentCrashReports() = Unit
}
