package com.kturker.multiplatform.core.navigation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/**
 * A screen that covers the whole app and cannot be passed (core/update: the "Update required" screen). The launch
 * prompts (core/insights: the analytics consent prompt) and the first-launch paywall (feature/monetization) wait
 * while one is [showing], so nothing opens on top of it or behind it. A module adds one with
 * `@Single(binds = [BlockingScreen::class])` and Koin collects them all (getAll), like [LaunchPrompt].
 */
interface BlockingScreen {
    /**
     * True while the screen is up, and while it may come up any moment: core/update's is also true at launch until
     * its update check answers (a few seconds at most), so nothing opens only to be covered.
     */
    val showing: StateFlow<Boolean>
}

/** True while any of the screens is showing; false at once when there are none. */
fun List<BlockingScreen>.anyShowing(): Flow<Boolean> =
    if (isEmpty()) flowOf(false) else combine(map { it.showing }) { states -> states.any { it } }

/** The same answer, now: the first value for a UI that collects [anyShowing]. */
fun List<BlockingScreen>.anyShowingNow(): Boolean = any { it.showing.value }
