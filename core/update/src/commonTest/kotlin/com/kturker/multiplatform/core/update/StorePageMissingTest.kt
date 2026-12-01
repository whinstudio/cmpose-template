package com.kturker.multiplatform.core.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// "Update" on the required screen: iOS looks the App Store page up first when it is not known (a 426, or the
// daily check's lookup failed); Android never needs it
class StorePageMissingTest {

    @Test
    fun missingOnIosWithoutAStorePage() {
        assertTrue(storePageMissing(storeUrl = null, platform = UpdatePlatform.Ios))
    }

    @Test
    fun notMissingOnIosWithAStorePage() {
        assertFalse(storePageMissing(storeUrl = "https://apps.apple.com/app/id1", platform = UpdatePlatform.Ios))
    }

    @Test
    fun neverMissingOnAndroid() {
        assertFalse(storePageMissing(storeUrl = null, platform = UpdatePlatform.Android))
    }
}
