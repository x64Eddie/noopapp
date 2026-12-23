package com.noop.analytics

/**
 * Sleep Regularity Index (Phillips et al. 2017, https://pmc.ncbi.nlm.nih.gov/articles/PMC5468315/):
 * SRI = 200 * P(same sleep/wake state at minute t and t + 24 h) - 100. Range -100..100, not clamped,
 * no quality bands.
 *
 * INSTRUMENTATION ONLY: logged beside the duration-CV consistency in the Sleep & Rest test mode. It
 * feeds no score, series, database row, screen or gate. Byte-identical twin of Swift `SleepRegularity`.
 *
 * Choices:
 *  - A sleep interval is a whole stored session, user-edited onset preferred. Wake inside a session
 *    counts as asleep.
 *  - The window is the seven 24 h days ending at the latest local noon. Noon to noon keeps one night
 *    inside one day, so a missing night does not leak into two days.
 *  - A day is usable when it holds at least one asleep minute. An unusable day is unknown, not awake:
 *    no pair touches it. Fewer than [MIN_USABLE_DAYS] usable days gives null.
 *  - A minute is asleep when its first second lies inside an interval.
 *  - 24 h means 86 400 s with one time-zone offset for the whole window.
 *
 * shortcut: a day holding only a nap counts as usable, so its unrecorded night reads as awake; require a
 * main night per day before SRI is allowed to feed anything.
 */
object SleepRegularity {
    const val WINDOW_DAYS = 7
    const val MIN_USABLE_DAYS = 5
    private const val DAY_MIN = 1_440

    data class Result(val sri: Double?, val usableDays: Int)

    /**
     * The latest local noon at or before [now]. [offsetSec] is seconds east of UTC.
     * Twin of Swift `SleepRegularity.windowEnd`.
     */
    fun windowEnd(now: Long, offsetSec: Long): Long = now - Math.floorMod(now + offsetSec - 43_200L, 86_400L)

    /**
     * [intervals] are (onset, end) unix seconds; overlaps are unioned.
     * Twin of Swift `SleepRegularity.compute`.
     */
    fun compute(intervals: List<Pair<Long, Long>>, windowEnd: Long): Result {
        val total = WINDOW_DAYS * DAY_MIN
        val start = windowEnd - total * 60L
        val asleep = BooleanArray(total)
        // First minute index whose first second is at or after `ts`, clipped to the window.
        val minute = { ts: Long -> ((maxOf(0L, ts - start) + 59) / 60).coerceAtMost(total.toLong()).toInt() }
        for ((onset, end) in intervals) {
            for (m in minute(onset) until minute(end)) asleep[m] = true
        }
        val usable = BooleanArray(WINDOW_DAYS) { d -> (d * DAY_MIN until (d + 1) * DAY_MIN).any { asleep[it] } }
        val usableDays = usable.count { it }
        if (usableDays < MIN_USABLE_DAYS) return Result(null, usableDays)
        var same = 0
        var pairs = 0
        // Five usable days out of seven always include two adjacent ones, so `pairs` is never zero.
        for (d in 0 until WINDOW_DAYS - 1) {
            if (!usable[d] || !usable[d + 1]) continue
            for (m in d * DAY_MIN until (d + 1) * DAY_MIN) {
                if (asleep[m] == asleep[m + DAY_MIN]) same++
                pairs++
            }
        }
        return Result(200.0 * same / pairs - 100.0, usableDays)
    }

    /**
     * The test-mode log line. [consistency] is the incumbent [VitalityEngine.sleepConsistency].
     * Twin of Swift `SleepRegularity.traceLine`.
     */
    fun traceLine(day: String, result: Result, consistency: Double?): String =
        "sleep-regularity day=$day sri=${result.sri?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "nil"} " +
            "usableDays=${result.usableDays} " +
            "consistency=${consistency?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: "nil"}"
}
