import Foundation

/// Sleep Regularity Index (Phillips et al. 2017, https://pmc.ncbi.nlm.nih.gov/articles/PMC5468315/):
/// SRI = 200 * P(same sleep/wake state at minute t and t + 24 h) - 100. Range -100..100, not clamped,
/// no quality bands.
///
/// INSTRUMENTATION ONLY: logged beside the duration-CV consistency in the Sleep & Rest test mode. It
/// feeds no score, series, database row, screen or gate. Byte-identical twin of Kotlin `SleepRegularity`.
///
/// Choices:
///  - A sleep interval is a whole stored session, user-edited onset preferred. Wake inside a session
///    counts as asleep.
///  - The window is the seven 24 h days ending at the latest local noon. Noon to noon keeps one night
///    inside one day, so a missing night does not leak into two days.
///  - A day is usable when it holds at least one asleep minute. An unusable day is unknown, not awake:
///    no pair touches it. Fewer than `minUsableDays` usable days gives nil.
///  - A minute is asleep when its first second lies inside an interval.
///  - 24 h means 86 400 s with one time-zone offset for the whole window.
///
/// shortcut: a day holding only a nap counts as usable, so its unrecorded night reads as awake; require a
/// main night per day before SRI is allowed to feed anything.
public enum SleepRegularity {
    public static let windowDays = 7
    public static let minUsableDays = 5
    private static let dayMin = 1_440

    public struct Result: Equatable {
        public let sri: Double?
        public let usableDays: Int
    }

    /// The latest local noon at or before `now`. `offsetSec` is seconds east of UTC.
    /// Twin of Kotlin `SleepRegularity.windowEnd`.
    public static func windowEnd(now: Int, offsetSec: Int) -> Int {
        let r = (now + offsetSec - 43_200) % 86_400
        return now - (r < 0 ? r + 86_400 : r)
    }

    /// `intervals` are (onset, end) unix seconds; overlaps are unioned.
    /// Twin of Kotlin `SleepRegularity.compute`.
    public static func compute(intervals: [(start: Int, end: Int)], windowEnd: Int) -> Result {
        let total = windowDays * dayMin
        let start = windowEnd - total * 60
        var asleep = [Bool](repeating: false, count: total)
        // First minute index whose first second is at or after `ts`, clipped to the window.
        let minute = { (ts: Int) -> Int in min((max(0, ts - start) + 59) / 60, total) }
        for interval in intervals {
            let from = minute(interval.start), to = minute(interval.end)
            guard from < to else { continue }
            for m in from..<to { asleep[m] = true }
        }
        let usable = (0..<windowDays).map { d in asleep[(d * dayMin)..<((d + 1) * dayMin)].contains(true) }
        let usableDays = usable.filter { $0 }.count
        guard usableDays >= minUsableDays else { return Result(sri: nil, usableDays: usableDays) }
        var same = 0
        var pairs = 0
        // Five usable days out of seven always include two adjacent ones, so `pairs` is never zero.
        for d in 0..<(windowDays - 1) where usable[d] && usable[d + 1] {
            for m in (d * dayMin)..<((d + 1) * dayMin) {
                if asleep[m] == asleep[m + dayMin] { same += 1 }
                pairs += 1
            }
        }
        return Result(sri: 200.0 * Double(same) / Double(pairs) - 100.0, usableDays: usableDays)
    }

    /// The test-mode log line. `consistency` is the incumbent `VitalityEngine.sleepConsistency`.
    /// Twin of Kotlin `SleepRegularity.traceLine`.
    public static func traceLine(day: String, result: Result, consistency: Double?) -> String {
        let posix = Locale(identifier: "en_US_POSIX")
        let sri = result.sri.map { String(format: "%.2f", locale: posix, $0) } ?? "nil"
        let c = consistency.map { String(format: "%.3f", locale: posix, $0) } ?? "nil"
        return "sleep-regularity day=\(day) sri=\(sri) usableDays=\(result.usableDays) consistency=\(c)"
    }
}
