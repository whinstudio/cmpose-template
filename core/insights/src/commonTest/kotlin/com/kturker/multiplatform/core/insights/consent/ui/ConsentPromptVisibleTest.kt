package com.kturker.multiplatform.core.insights.consent.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConsentPromptVisibleTest {

    @Test
    fun visibleWhileDueAndNothingCoversTheApp() {
        assertTrue(consentPromptVisible(pending = true, blocked = false))
    }

    // The "Update required" screen is up (core/update): the prompt waits behind it, still pending
    @Test
    fun hiddenWhileABlockingScreenIsShowing() {
        assertFalse(consentPromptVisible(pending = true, blocked = true))
    }

    @Test
    fun hiddenOnceAnsweredOrDismissed() {
        assertFalse(consentPromptVisible(pending = false, blocked = false))
        assertFalse(consentPromptVisible(pending = false, blocked = true))
    }
}
