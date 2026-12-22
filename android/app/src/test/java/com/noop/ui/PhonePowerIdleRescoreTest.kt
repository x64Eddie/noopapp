package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PhonePowerIdleRescoreTest {
    @Test
    fun idleRescoreRunsOnlyWhenSeenOrFree() {
        val expected = mapOf(
            (true to true) to true,
            (true to false) to true,
            (false to true) to true,
            (false to false) to false, // the overnight-on-battery case that drained 382 mAh
        )
        for ((input, want) in expected) {
            assertEquals(input.toString(), want, PhonePower.shouldRunIdleRescore(input.first, input.second))
        }
    }
}
