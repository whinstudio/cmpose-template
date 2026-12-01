package com.kturker.multiplatform.core.update

import com.kturker.multiplatform.core.navigation.BlockingScreen
import com.kturker.multiplatform.core.update.di.UpdateModule
import org.koin.dsl.koinApplication
import org.koin.ksp.generated.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

// Every project has core/update: Koin hands its "Update required" state to whoever waits for blocking screens (the
// analytics consent prompt and the first-launch paywall collect them with getAll), the same one AppUpdateEffect sets
class RequiredUpdateBindingTest {

    private val app = koinApplication { modules(UpdateModule().module) }

    // Koin builds the state with its real dispatcher: answering its check stops the 4 s grace timer it started, so
    // nothing is left running on the coroutines' default executor after the test
    @AfterTest
    fun tearDown() {
        app.koin.get<RequiredUpdateState>().reportCheck(null)
        app.close()
    }

    @Test
    fun updateAddsTheRequiredUpdateStateAsABlockingScreen() {
        val screens = app.koin.getAll<BlockingScreen>()

        assertEquals(1, screens.size)
        assertSame(app.koin.get<RequiredUpdateState>(), screens.single())
    }

    // The same signal core:auth's backend client raises on a 426
    @Test
    fun followsTheAppsForcedUpdateSignal() {
        val screen = app.koin.getAll<BlockingScreen>().single()

        app.koin.get<ForcedUpdateSignal>().raise()

        assertTrue(screen.showing.value)
    }
}
