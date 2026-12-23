package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * Parity oracle for [SleepRegularity] on made-up nights. The Swift twin `SleepRegularityParityOracleTests`
 * asserts the same block, so either platform drifting fails its own leg.
 *
 * Each line also shows Rest for the last night: `rest` as it is stored today (no consistency, default
 * need) and `restIfFed`, the HYPOTHETICAL value with the duration-CV consistency passed in. Nothing does
 * that today.
 */
class SleepRegularityParityOracleTest {
    private val windowEnd = 1_789_646_400L // 2026-09-17 12:00 UTC
    private val hour = 3_600L

    /** Night [day] (0..6) starting [onset] hours after that day's noon and lasting [hours]. */
    private fun night(day: Int, onset: Int, hours: Int): Pair<Long, Long> {
        val start = windowEnd - (7 - day) * 86_400L + onset * hour
        return start to start + hours * hour
    }

    @Test
    fun `made-up weeks match the Swift twin`() {
        val cases = listOf(
            "regular" to (0..6).map { night(it, 11, 8) },
            "alternating" to (0..6).map { night(it, if (it % 2 == 0) 11 else 15, 8) },
            "missing" to (0..6).filter { it != 3 }.map { night(it, 11, 8) },
            "uneven" to (0..6).map { night(it, 11, if (it % 2 == 0) 6 else 9) },
            "four" to (0..3).map { night(it, 11, 8) },
        )
        val out = cases.joinToString("\n") { (name, nights) ->
            val consistency = VitalityEngine.sleepConsistency(nights.map { (s, e) -> (e - s) / 3600.0 * 0.9 })
            val tst = (nights.last().second - nights.last().first) * 0.9
            fun rest(c: Double?) = String.format(
                Locale.US, "%.2f",
                RestScorer.rest(tst, 0.9, tst * 0.18, tst * 0.22, consistency = c),
            )
            SleepRegularity.traceLine(name, SleepRegularity.compute(nights, windowEnd), consistency) +
                " rest=${rest(null)} restIfFed=${rest(consistency)}"
        }
        assertEquals(EXPECTED, out)
    }

    @Test
    fun `window ends at the latest local noon`() {
        assertEquals(windowEnd, SleepRegularity.windowEnd(windowEnd, 0))
        assertEquals(windowEnd - 86_400, SleepRegularity.windowEnd(windowEnd - 1, 0))
        assertEquals(windowEnd + 4 * hour, SleepRegularity.windowEnd(windowEnd + 5 * hour, -4 * hour))
    }

    private companion object {
        val EXPECTED = """
            sleep-regularity day=regular sri=100.00 usableDays=7 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=alternating sri=33.33 usableDays=7 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=missing sri=100.00 usableDays=6 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=uneven sri=75.00 usableDays=7 consistency=0.796 rest=72.75 restIfFed=75.71
            sleep-regularity day=four sri=nil usableDays=4 consistency=1.000 rest=84.00 restIfFed=89.00
        """.trimIndent()
    }
}
