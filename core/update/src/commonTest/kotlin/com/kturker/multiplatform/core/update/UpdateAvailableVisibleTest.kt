package com.kturker.multiplatform.core.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateAvailableVisibleTest {

    // A launch prompt is due (the analytics consent dialog): "Update available" waits behind it
    @Test
    fun hiddenWhileALaunchPromptIsPending() {
        assertFalse(updateAvailableVisible(promptPending = true))
    }

    // Answered or dismissed, or the app has none
    @Test
    fun visibleOnceNoLaunchPromptIsPending() {
        assertTrue(updateAvailableVisible(promptPending = false))
    }
}
