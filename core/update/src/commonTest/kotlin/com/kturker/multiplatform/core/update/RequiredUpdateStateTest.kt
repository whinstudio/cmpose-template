package com.kturker.multiplatform.core.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Showing while the "Update required" screen is up (the 426 signal or a Required decision): what opens at launch
// waits for it
class RequiredUpdateStateTest {

    private val signal = ForcedUpdateSignal()
    private val state = RequiredUpdateState(signal)

    @Test
    fun offWhileNothingRequiresAnUpdate() {
        assertFalse(state.showing.value)
    }

    @Test
    fun onForARequiredDecision() {
        state.reportDecision(UpdateDecision.Required(storeUrl = null))

        assertTrue(state.showing.value)
    }

    // The backend answered 426: on at once, without waiting for AppUpdateEffect to compose or decide
    @Test
    fun onAsSoonAsTheSignalIsRaised() {
        signal.raise()

        assertTrue(state.showing.value)

        state.reportDecision(UpdateDecision.None)
        assertTrue(state.showing.value)
    }

    // Raised before MainScreen composed (session restore, a recreated Activity): on from the start
    @Test
    fun onFromTheStartWhenTheSignalWasRaisedBefore() {
        val raised = ForcedUpdateSignal().apply { raise() }

        assertTrue(RequiredUpdateState(raised).showing.value)
    }

    // "Update available" is an ordinary dialog the user can close: nothing waits for it
    @Test
    fun offForAnAvailableUpdateOrNone() {
        state.reportDecision(UpdateDecision.Available(storeUrl = null))
        assertFalse(state.showing.value)

        state.reportDecision(UpdateDecision.None)
        assertFalse(state.showing.value)

        state.reportDecision(null)
        assertFalse(state.showing.value)
    }

    // AppUpdateEffect left the composition: the daily check's screen is gone with it
    @Test
    fun offAgainOnceTheDecisionIsGone() {
        state.reportDecision(UpdateDecision.Required(storeUrl = null))

        state.reportDecision(null)

        assertFalse(state.showing.value)
    }
}
