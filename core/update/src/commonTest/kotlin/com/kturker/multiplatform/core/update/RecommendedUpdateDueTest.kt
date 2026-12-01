package com.kturker.multiplatform.core.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Play's flexible update (Android) for a None answer, once no launch prompt is due
class RecommendedUpdateDueTest {

    @Test
    fun dueForANoneAnswerOnceNoLaunchPromptIsPending() {
        assertTrue(recommendedUpdateDue(decision = UpdateDecision.None, promptPending = false))
    }

    // The analytics consent dialog is up: Play's prompt waits behind it
    @Test
    fun waitsWhileALaunchPromptIsPending() {
        assertFalse(recommendedUpdateDue(decision = UpdateDecision.None, promptPending = true))
    }

    // Required has its own screen, Available its own dialog; null: no answer, or already started
    @Test
    fun notDueForAnyOtherDecision() {
        assertFalse(recommendedUpdateDue(decision = UpdateDecision.Required(storeUrl = null), promptPending = false))
        assertFalse(recommendedUpdateDue(decision = UpdateDecision.Available(storeUrl = null), promptPending = false))
        assertFalse(recommendedUpdateDue(decision = null, promptPending = false))
    }
}
