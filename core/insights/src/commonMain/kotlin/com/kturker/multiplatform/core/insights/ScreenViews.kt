package com.kturker.multiplatform.core.insights

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import com.kturker.multiplatform.core.insights.consent.AnalyticsConsent
import com.kturker.multiplatform.core.insights.consent.InsightsConsentController
import org.koin.compose.koinInject
import org.koin.core.annotation.Single

// Firebase Analytics' own event and parameters for a screen the user opens
internal const val SCREEN_VIEW_EVENT = "screen_view"
internal const val SCREEN_NAME_PARAM = "screen_name"
internal const val SCREEN_CLASS_PARAM = "screen_class"

private const val DESTINATION_SUFFIX = "Destination"

/**
 * The screen's name for a navigation route: the destination class's simple name without "Destination"
 * (`com.example.feature.home.contract.HomeScreenDestination/{githubUsername}` -> `HomeScreen`). The arguments never
 * go out: they can be user data (a user name, an invite token). Null for no route.
 */
internal fun screenName(route: String?): String? {
    val className = route?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('.')
    val name = className?.removeSuffix(DESTINATION_SUFFIX)?.ifEmpty { className }
    return name?.takeIf { it.isNotBlank() }
}

/**
 * Sends Analytics a `screen_view` for each screen the user opens, only while they allow analytics
 * ([AnalyticsConsent.Granted]). The same back stack entry is sent once, so recreating the activity (rotation)
 * does not count the screen again; going back to a screen does.
 */
@Single
class ScreenViewReporter(private val insights: Insights, private val consent: InsightsConsentController) {

    private var lastEntryId: String? = null

    fun report(
        entryId: String,
        route: String?
    ) {
        if (entryId == lastEntryId) return
        if (consent.analyticsConsent.value != AnalyticsConsent.Granted) return
        val name = screenName(route) ?: return
        lastEntryId = entryId
        insights.logEvent(SCREEN_VIEW_EVENT, mapOf(SCREEN_NAME_PARAM to name, SCREEN_CLASS_PARAM to name))
    }
}

/**
 * Reports each screen of [navController]'s back stack to Analytics (screen_view; see [ScreenViewReporter]). Firebase
 * sees one activity / view controller only, so it cannot tell Compose screens apart by itself. Put it once, next to
 * the NavHost (MainScreen.kt).
 */
@Composable
fun ScreenViewEffect(
    navController: NavController,
    reporter: ScreenViewReporter = koinInject()
) {
    LaunchedEffect(navController, reporter) {
        navController.currentBackStackEntryFlow.collect { entry ->
            reporter.report(entryId = entry.id, route = entry.destination.route)
        }
    }
}
