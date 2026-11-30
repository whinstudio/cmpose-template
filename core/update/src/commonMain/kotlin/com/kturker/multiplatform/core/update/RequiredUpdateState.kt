package com.kturker.multiplatform.core.update

import com.kturker.multiplatform.core.navigation.BlockingScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.koin.core.annotation.Single

/**
 * The "Update required" screen as a blocking screen: [showing] is true while AppUpdateEffect has it up, that is
 * when the backend answered 426 ([ForcedUpdateSignal]) or the daily check decided Required. The launch prompts and
 * the first-launch paywall wait meanwhile, so they never open on top of a screen the user cannot pass.
 */
@Single(binds = [BlockingScreen::class])
class RequiredUpdateState(signal: ForcedUpdateSignal) : BlockingScreen {
    private val decisionRequired = MutableStateFlow(false)

    // Read from the signal itself, not from what AppUpdateEffect composed: a 426 raised before MainScreen composes
    // (session restore, a recreated Activity) blocks from the first frame. Unconfined: a change lands in the
    // caller's own call, never a frame later. The scope lives as long as this single and holds nothing else.
    override val showing: StateFlow<Boolean> = combine(signal.required, decisionRequired) { server, decided ->
        server || decided
    }.stateIn(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        started = SharingStarted.Eagerly,
        initialValue = signal.required.value
    )

    // AppUpdateEffect hands over the daily check's decision (null: none yet, or the dialog is gone)
    internal fun reportDecision(decision: UpdateDecision?) {
        decisionRequired.value = decision is UpdateDecision.Required
    }
}
