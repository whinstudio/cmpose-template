package com.kturker.multiplatform.core.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

// Showing while the "Update required" screen is up (the 426 signal or a Required decision) and, at launch, while
// the first check has not answered (at most UPDATE_CHECK_GRACE): what opens at launch waits for it
class RequiredUpdateStateTest {

    private val signal = ForcedUpdateSignal()

    // The grace period on the test's virtual clock; unconfined like the real one, so a change lands at once
    private fun TestScope.newState(forcedUpdate: ForcedUpdateSignal = signal) =
        RequiredUpdateState(forcedUpdate, UnconfinedTestDispatcher(testScheduler))

    // The check may still decide Required: the prompts wait for its answer
    @Test
    fun onUntilTheFirstCheckAnswers() = runTest {
        val state = newState()

        assertTrue(state.showing.value)
        advanceTimeBy(UPDATE_CHECK_GRACE - 1.milliseconds)
        assertTrue(state.showing.value)

        state.reportCheck(UpdateDecision.None)

        assertFalse(state.showing.value)
    }

    // A slow or offline network does not keep the prompts away for long
    @Test
    fun offOnceTheGracePeriodIsOverWithoutAnAnswer() = runTest {
        val state = newState()

        advanceTimeBy(UPDATE_CHECK_GRACE)
        runCurrent()

        assertFalse(state.showing.value)
    }

    // The answer came after the grace period: the screen shows then
    @Test
    fun onForARequiredAnswerAfterTheGracePeriod() = runTest {
        val state = newState()
        advanceTimeBy(UPDATE_CHECK_GRACE)
        runCurrent()

        state.reportCheck(UpdateDecision.Required(storeUrl = null))

        assertTrue(state.showing.value)
    }

    // No check due today: the answer (null) comes at once and nothing waits, not even the grace period
    @Test
    fun aDayWithNoCheckDueHoldsNothing() = runTest {
        val state = newState()

        state.reportCheck(null)

        assertFalse(state.showing.value)
        assertNull(state.decision.value)
    }

    @Test
    fun onForARequiredDecision() = runTest {
        val state = newState()

        state.reportCheck(UpdateDecision.Required(storeUrl = null))

        assertTrue(state.showing.value)
    }

    // A recreated Activity composes AppUpdateEffect again on the same single: the first composition's collectors
    // are gone, the new ones get the screen from their first value, and a re-check that answers nothing (no check
    // due, or offline) keeps it
    @Test
    fun aRequiredDecisionOutlivesTheComposition() = runTest {
        val state = newState()
        val required = UpdateDecision.Required(storeUrl = "https://apps.apple.com/app/id1")
        val firstComposition = backgroundScope.launch {
            launch { state.decision.collect {} }
            launch { state.showing.collect {} }
        }
        runCurrent()
        state.reportCheck(required)
        firstComposition.cancel()

        assertEquals(required, state.decision.first())
        assertTrue(state.showing.first())

        state.reportCheck(null)

        assertEquals(required, state.decision.first())
        assertTrue(state.showing.first())
    }

    // A later check that is not Required takes the screen down
    @Test
    fun aLaterAnswerThatIsNotRequiredClearsIt() = runTest {
        val state = newState()
        state.reportCheck(UpdateDecision.Required(storeUrl = null))

        state.reportCheck(UpdateDecision.None)

        assertFalse(state.showing.value)
        assertEquals(UpdateDecision.None, state.decision.value)
    }

    // The backend answered 426: on at once, without waiting for AppUpdateEffect to compose or decide
    @Test
    fun onAsSoonAsTheSignalIsRaised() = runTest {
        val state = newState()
        state.reportCheck(UpdateDecision.None)

        signal.raise()

        assertTrue(state.showing.value)
    }

    // Whatever the check answers and however long it takes, the 426 keeps the screen up
    @Test
    fun theSignalWinsOverTheCheck() = runTest {
        val state = newState()
        signal.raise()

        advanceTimeBy(UPDATE_CHECK_GRACE)
        runCurrent()
        assertTrue(state.showing.value)

        state.reportCheck(UpdateDecision.None)
        assertTrue(state.showing.value)
    }

    // Raised before MainScreen composed (session restore, a recreated Activity): on from the start
    @Test
    fun onFromTheStartWhenTheSignalWasRaisedBefore() = runTest {
        val raised = ForcedUpdateSignal().apply { raise() }
        val state = newState(forcedUpdate = raised)
        state.reportCheck(UpdateDecision.None)

        assertTrue(state.showing.value)
    }

    // "Update available" is an ordinary dialog the user can close: nothing waits for it
    @Test
    fun offForAnAvailableUpdate() = runTest {
        val state = newState()

        state.reportCheck(UpdateDecision.Available(storeUrl = null))

        assertFalse(state.showing.value)
    }

    // Closed by the user: a recreated AppUpdateEffect does not show it again
    @Test
    fun aDismissedAvailableUpdateIsForgotten() = runTest {
        val state = newState()
        state.reportCheck(UpdateDecision.Available(storeUrl = null))

        state.clearOffer()

        assertNull(state.decision.value)
    }

    // Play's recommended update (Android): None stays while the start is in flight (a composition that goes away
    // now cancels it, and the next one offers it again), and is forgotten once it returned
    @Test
    fun aRecommendedUpdateIsStartedThenForgotten() = runTest {
        val state = newState()
        val updater = FakeUpdater()
        state.reportCheck(UpdateDecision.None)

        val start = launch { state.startRecommendedUpdate(updater) }
        runCurrent()
        assertEquals(1, updater.recommendedStarts)
        assertEquals(UpdateDecision.None, state.decision.value)

        updater.release.complete(Unit)
        start.join()

        assertNull(state.decision.value)
    }

    // Cancelled mid-start (an Activity recreation): still None, so the new composition offers it again
    @Test
    fun aCancelledStartKeepsTheOffer() = runTest {
        val state = newState()
        val updater = FakeUpdater()
        state.reportCheck(UpdateDecision.None)

        val start = launch { state.startRecommendedUpdate(updater) }
        runCurrent()
        start.cancel()
        start.join()

        assertEquals(UpdateDecision.None, state.decision.value)
    }

    // Only for a None answer: Required and Available have their own screen and dialog, null has nothing to offer
    @Test
    fun noRecommendedUpdateForAnyOtherDecision() = runTest {
        val updater = FakeUpdater().apply { release.complete(Unit) }
        val required = UpdateDecision.Required(storeUrl = null)
        val available = UpdateDecision.Available(storeUrl = null)
        for (answer in listOf(null, required, available)) {
            val state = newState()
            state.reportCheck(answer)

            state.startRecommendedUpdate(updater)

            assertEquals(answer, state.decision.value)
        }
        assertEquals(0, updater.recommendedStarts)
    }

    // A check that answered while the start was in flight is not cleared with it
    @Test
    fun anAnswerThatArrivedDuringTheStartStays() = runTest {
        val state = newState()
        val updater = FakeUpdater()
        val required = UpdateDecision.Required(storeUrl = null)
        state.reportCheck(UpdateDecision.None)
        val start = launch { state.startRecommendedUpdate(updater) }
        runCurrent()

        state.reportCheck(required)
        updater.release.complete(Unit)
        start.join()

        assertEquals(required, state.decision.value)
    }

    // The "Update required" screen is not an offer: it cannot be closed
    @Test
    fun clearingTheOfferKeepsARequiredDecision() = runTest {
        val state = newState()
        val required = UpdateDecision.Required(storeUrl = null)
        state.reportCheck(required)

        state.clearOffer()

        assertEquals(required, state.decision.value)
        assertTrue(state.showing.value)
    }
}

// Play's recommended update that returns when the test releases it
private class FakeUpdater : PlatformUpdater {
    val release = CompletableDeferred<Unit>()
    var recommendedStarts = 0

    override suspend fun startRecommendedUpdate(): Boolean {
        recommendedStarts++
        release.await()
        return true
    }

    override fun completeUpdate() = Unit

    override fun openStore(url: String?) = Unit

    override suspend fun startRequiredUpdate(url: String?) = Unit
}
