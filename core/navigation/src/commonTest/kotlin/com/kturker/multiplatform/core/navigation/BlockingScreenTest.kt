package com.kturker.multiplatform.core.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// What opens at launch waits while a blocking screen is up; an app without any has nothing to wait for
class BlockingScreenTest {

    private class FakeScreen(showing: Boolean) : BlockingScreen {
        override val showing = MutableStateFlow(showing)
    }

    @Test
    fun withoutScreensNothingIsShowing() = runTest {
        val screens = emptyList<BlockingScreen>()

        assertFalse(screens.anyShowing().first())
        assertFalse(screens.anyShowingNow())
    }

    @Test
    fun showingWhileAnyScreenIs() = runTest {
        val first = FakeScreen(showing = false)
        val second = FakeScreen(showing = true)
        val screens = listOf(first, second)

        assertTrue(screens.anyShowing().first())
        assertTrue(screens.anyShowingNow())

        second.showing.value = false

        assertFalse(screens.anyShowing().first())
        assertFalse(screens.anyShowingNow())
    }
}
