package com.kturker.multiplatform.core.network

import io.ktor.util.date.GMTDate
import io.ktor.util.date.Month
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val NOW = GMTDate(seconds = 0, minutes = 28, hours = 7, dayOfMonth = 21, month = Month.OCTOBER, year = 2026)

class RetryAfterTest {
    @Test
    fun delaySecondsAreReadAsTheyAre() {
        assertEquals(120L, retryAfterSeconds("120", NOW))
        assertEquals(0L, retryAfterSeconds(" 0 ", NOW))
    }

    @Test
    fun anHttpDateIsCountedFromNow() {
        assertEquals(90L, retryAfterSeconds("Wed, 21 Oct 2026 07:29:30 GMT", NOW))
    }

    @Test
    fun aDateInThePastMeansNow() {
        assertEquals(0L, retryAfterSeconds("Wed, 21 Oct 2026 07:00:00 GMT", NOW))
    }

    @Test
    fun anythingElseIsNoValue() {
        assertNull(retryAfterSeconds(null, NOW))
        assertNull(retryAfterSeconds("", NOW))
        assertNull(retryAfterSeconds("soon", NOW))
        assertNull(retryAfterSeconds("-5", NOW))
    }
}
