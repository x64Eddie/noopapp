import XCTest
@testable import StrandAnalytics

/// Parity oracle for `SleepRegularity` on made-up nights. The Kotlin twin `SleepRegularityParityOracleTest`
/// asserts the same block, so either platform drifting fails its own leg.
final class SleepRegularityParityOracleTests: XCTestCase {
    private let windowEnd = 1_789_646_400 // 2026-09-17 12:00 UTC
    private let hour = 3_600

    /// Night `day` (0..6) starting `onset` hours after that day's noon and lasting `hours`.
    private func night(_ day: Int, _ onset: Int, _ hours: Int) -> (start: Int, end: Int) {
        let start = windowEnd - (7 - day) * 86_400 + onset * hour
        return (start: start, end: start + hours * hour)
    }

    func testMadeUpWeeksMatchTheKotlinTwin() {
        let cases: [(String, [(start: Int, end: Int)])] = [
            ("regular", (0...6).map { night($0, 11, 8) }),
            ("alternating", (0...6).map { night($0, $0 % 2 == 0 ? 11 : 15, 8) }),
            ("missing", (0...6).filter { $0 != 3 }.map { night($0, 11, 8) }),
            ("uneven", (0...6).map { night($0, 11, $0 % 2 == 0 ? 6 : 9) }),
            ("four", (0...3).map { night($0, 11, 8) }),
        ]
        let out = cases.map { name, nights -> String in
            let consistency = VitalityEngine.sleepConsistency(
                nightlyHours: nights.map { Double($0.end - $0.start) / 3600.0 * 0.9 })
            let last = nights[nights.count - 1]
            let tst = Double(last.end - last.start) * 0.9
            func rest(_ c: Double?) -> String {
                String(format: "%.2f", AnalyticsEngine.Rest.composite(
                    tstSeconds: tst, inBedSeconds: tst / 0.9, efficiency: 0.9,
                    restorativeSeconds: tst * 0.18 + tst * 0.22, needHours: 8.0,
                    consistency: c, deepSeconds: tst * 0.18))
            }
            let result = SleepRegularity.compute(intervals: nights, windowEnd: windowEnd)
            return SleepRegularity.traceLine(day: name, result: result, consistency: consistency)
                + " rest=\(rest(nil)) restIfFed=\(rest(consistency))"
        }.joined(separator: "\n")
        XCTAssertEqual(out, """
            sleep-regularity day=regular sri=100.00 usableDays=7 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=alternating sri=33.33 usableDays=7 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=missing sri=100.00 usableDays=6 consistency=1.000 rest=84.00 restIfFed=89.00
            sleep-regularity day=uneven sri=75.00 usableDays=7 consistency=0.796 rest=72.75 restIfFed=75.71
            sleep-regularity day=four sri=nil usableDays=4 consistency=1.000 rest=84.00 restIfFed=89.00
            """)
    }

    func testWindowEndsAtTheLatestLocalNoon() {
        XCTAssertEqual(SleepRegularity.windowEnd(now: windowEnd, offsetSec: 0), windowEnd)
        XCTAssertEqual(SleepRegularity.windowEnd(now: windowEnd - 1, offsetSec: 0), windowEnd - 86_400)
        XCTAssertEqual(SleepRegularity.windowEnd(now: windowEnd + 5 * hour, offsetSec: -4 * hour),
                       windowEnd + 4 * hour)
    }
}
