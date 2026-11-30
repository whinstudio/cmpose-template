package com.kturker.multiplatform.core.insights.consent.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.kturker.multiplatform.core.insights.consent.InsightsConsentController
import com.kturker.multiplatform.core.navigation.BlockingScreen
import com.kturker.multiplatform.core.navigation.anyShowing
import com.kturker.multiplatform.core.navigation.anyShowingNow
import org.koin.compose.getKoin
import org.koin.compose.koinInject

/**
 * Asks once whether Analytics may collect usage data; Analytics stays off until the user allows it. Shown while
 * there is no answer and the app has its Firebase config ([InsightsConsentController.analyticsPromptPending]); gone
 * as soon as the user answers. Tapping outside or back is no answer: the prompt goes for this run and comes back at
 * the next launch. The first-launch paywall waits until it is gone. While a screen the user cannot pass is up (a
 * [BlockingScreen]: core/update's "Update required" screen) it does not show and stays pending, so it is asked once
 * that screen is gone or at a later launch. Put it inside the app theme, once (MainScreen.kt).
 */
@Composable
fun InsightsConsentDialog(controller: InsightsConsentController = koinInject()) {
    val pending by controller.analyticsPromptPending.collectAsState()
    val koin = getKoin()
    val screens = remember(koin) { koin.getAll<BlockingScreen>() }
    val blocked by remember(screens) { screens.anyShowing() }.collectAsState(initial = screens.anyShowingNow())
    if (!consentPromptVisible(pending = pending, blocked = blocked)) return

    val texts = LocalInsightsConsentTexts.current
    AlertDialog(
        // Kept in the controller, not here: the first-launch paywall waits for it too
        onDismissRequest = controller::dismissAnalyticsPrompt,
        // The dialog has its own window, so it does not inherit a resource-id setting from the app's root
        modifier = Modifier.testTagsAsResourceId(),
        title = { Text(texts.promptTitle) },
        text = { Text(texts.promptMessage) },
        confirmButton = {
            TextButton(
                onClick = controller::grantAnalytics,
                modifier = Modifier.testTag(InsightsConsentTags.ALLOW)
            ) {
                Text(texts.allow)
            }
        },
        dismissButton = {
            TextButton(
                onClick = controller::denyAnalytics,
                modifier = Modifier.testTag(InsightsConsentTags.DENY)
            ) {
                Text(texts.deny)
            }
        }
    )
}

// Up while the answer is due and nothing covers the app; hidden by a blocking screen it is not dismissed, so it stays
// pending (and the first-launch paywall keeps waiting for it)
internal fun consentPromptVisible(
    pending: Boolean,
    blocked: Boolean
): Boolean = pending && !blocked
