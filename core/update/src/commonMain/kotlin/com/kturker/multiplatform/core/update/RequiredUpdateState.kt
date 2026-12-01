package com.kturker.multiplatform.core.update

import com.kturker.multiplatform.core.navigation.BlockingScreen
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// How long the launch's first update check may hold the launch prompts: a slow or offline network must not keep
// them away for long, so past it they open and the "Update required" screen, if the check decides so, comes later
internal val UPDATE_CHECK_GRACE: Duration = 4.seconds

/**
 * The "Update required" screen as a blocking screen: [showing] is true while AppUpdateEffect has it up, that is
 * when the backend answered 426 ([ForcedUpdateSignal]) or the daily check decided Required, and also from the start
 * of the run until its first check answers, at most [UPDATE_CHECK_GRACE]: that check may still decide Required. The
 * launch prompts and the first-launch paywall wait meanwhile, so they never open on top of a screen the user cannot
 * pass, nor open and get pulled away (or marked shown behind it) when the answer comes. A day with no check due
 * answers in AppUpdateEffect's first effect, a frame later, with no grace wait. The decision lives here, not in
 * AppUpdateEffect: a recreated Activity (a new composition, the same Koin graph) keeps the screen up and the prompts
 * waiting from its first frame, while it checks again.
 */
@Single(binds = [BlockingScreen::class])
class RequiredUpdateState(
    signal: ForcedUpdateSignal,
    // Tests pass a test dispatcher: the grace period then runs on virtual time
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined
) : BlockingScreen {
    // Unconfined: a change lands in the caller's own call, never a frame later. The scope lives as long as this
    // single and holds nothing but the grace timer and showing's sharing.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val decided = MutableStateFlow<UpdateDecision?>(null)

    // The run's first check has not answered yet. Started here, not by AppUpdateEffect: the prompts compose in the
    // same frame and must not open before it starts.
    private val awaitingCheck = MutableStateFlow(true)
    private val graceTimer = scope.launch {
        delay(UPDATE_CHECK_GRACE)
        awaitingCheck.value = false
    }

    // Read from the signal itself, not from what AppUpdateEffect composed: a 426 raised before MainScreen composes
    // (session restore, a recreated Activity) blocks from the first frame
    override val showing: StateFlow<Boolean> =
        combine(signal.required, awaitingCheck, decided) { server, awaiting, decision ->
            blocks(server, awaiting, decision)
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = blocks(signal.required.value, awaitingCheck.value, decided.value)
        )

    // What the daily check decided in this run (null: nothing to show or offer); AppUpdateEffect shows it from here
    internal val decision: StateFlow<UpdateDecision?> = decided.asStateFlow()

    // AppUpdateEffect hands over a check's answer: null (no check due today, or a check without a usable answer,
    // offline) keeps what this run decided before; any other answer replaces it, so a later check that is not
    // Required takes the screen down
    internal fun reportCheck(answer: UpdateDecision?) {
        graceTimer.cancel()
        awaitingCheck.value = false
        if (answer != null) decided.value = answer
    }

    // The user closed "Update available": a recreated AppUpdateEffect does not offer it again. A Required decision
    // stays.
    internal fun clearOffer() {
        if (decided.value !is UpdateDecision.Required) decided.value = null
    }

    // Play's recommended update for a None answer (Android), once per answer. Started first, cleared after: a
    // composition that goes away meanwhile cancels the start before the clear, so the next one offers it again.
    // Only a None still in place is cleared, never an answer that arrived meanwhile.
    internal suspend fun startRecommendedUpdate(updater: PlatformUpdater) {
        if (decided.value != UpdateDecision.None) return
        updater.startRecommendedUpdate()
        decided.compareAndSet(expect = UpdateDecision.None, update = null)
    }
}

private fun blocks(
    serverRequired: Boolean,
    awaitingCheck: Boolean,
    decision: UpdateDecision?
): Boolean = serverRequired || awaitingCheck || decision is UpdateDecision.Required
