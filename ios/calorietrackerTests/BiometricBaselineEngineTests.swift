import Foundation
import Testing
@testable import calorietracker

/// The vectors mirror Android's BiometricBaselineEngineTest.kt.
struct BiometricBaselineEngineTests {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    private func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour))!
    }

    private var start: Date { date(2026, 12, 1) }

    private func dayOffset(_ offset: Int) -> Date {
        calendar.date(byAdding: .day, value: offset, to: start)!
    }

    private func day(_ offset: Int, hrv: Double?, rhr: Double?, sleep: Double? = 7.5) -> DailyBiometrics {
        DailyBiometrics(
            measuredAt: calendar.date(bySettingHour: 7, minute: 0, second: 0, of: dayOffset(offset))!,
            hrvRmssdMs: hrv, restingHrBpm: rhr, sleepHours: sleep
        )
    }

    /// Seven steady days: HRV 60 ms, resting HR 60 bpm, 7.5 h of sleep.
    private func steadyWeek() -> [DailyBiometrics] { (0...6).map { day($0, hrv: 60, rhr: 60) } }

    // MARK: - Baseline

    @Test func baselineIsTheMedianOfTheSevenDaysBefore() {
        // HRV 50..59 over ten days. The 7 days before day 9 are days 2..8 = 52..58, median 55.
        let days = (0...9).map { day($0, hrv: 50.0 + Double($0), rhr: 60.0 + Double($0)) }
        let baseline = BiometricBaselineEngine.baseline(days, asOf: dayOffset(9), calendar: calendar)
        #expect(baseline.hrvMs == 55.0)
        #expect(baseline.restingHrBpm == 65.0)
        #expect(baseline.daysUsed == 7)
    }

    @Test func baselineLeavesOutTheDayBeingJudgedAndOlderDays() {
        let days = steadyWeek() + [day(7, hrv: 10, rhr: 99), day(-5, hrv: 500, rhr: 500)]
        let baseline = BiometricBaselineEngine.baseline(days, asOf: dayOffset(7), calendar: calendar)
        #expect(baseline.hrvMs == 60.0)
        #expect(baseline.restingHrBpm == 60.0)
    }

    @Test func medianOfAnEvenCountIsTheMeanOfTheMiddleTwo() {
        let days = [day(0, hrv: 40, rhr: 60), day(1, hrv: 50, rhr: 60), day(2, hrv: 60, rhr: 60), day(3, hrv: 80, rhr: 60)]
        #expect(BiometricBaselineEngine.baseline(days, asOf: dayOffset(4), calendar: calendar).hrvMs == 55.0)
    }

    @Test func baselineSkipsMissingReadingsPerMetric() {
        let days = [day(0, hrv: 60, rhr: nil, sleep: 8), day(1, hrv: nil, rhr: 62, sleep: 6), day(2, hrv: 70, rhr: 64, sleep: nil)]
        let baseline = BiometricBaselineEngine.baseline(days, asOf: dayOffset(3), calendar: calendar)
        #expect(baseline.hrvMs == 65.0)
        #expect(baseline.restingHrBpm == 63.0)
        #expect(baseline.sleepHours == 7.0)
        #expect(baseline.daysUsed == 3)
    }

    // MARK: - Prodrome

    @Test func hrvDropOverFifteenPercentWithRhrRiseOverFiveBpmTriggers() throws {
        let days = steadyWeek() + [day(7, hrv: 47.4, rhr: 67)] // -21%, +7 bpm
        let result = try #require(BiometricBaselineEngine.assess(days, date: dayOffset(7), calendar: calendar))
        #expect(result.isProdrome)
        #expect(abs((result.hrvChangePercent ?? 0) + 21.0) < 1e-9)
        #expect(abs((result.rhrChangeBpm ?? 0) - 7.0) < 1e-9)
        #expect(result.summary() == "Overnight HRV -21%, RHR +7 bpm")
    }

    @Test func aNormalDayDoesNotTrigger() throws {
        let days = steadyWeek() + [day(7, hrv: 58, rhr: 61)]
        #expect(try #require(BiometricBaselineEngine.assess(days, date: dayOffset(7), calendar: calendar)).isProdrome == false)
    }

    @Test func bothSignalsAreNeeded() throws {
        let onlyHrv = steadyWeek() + [day(7, hrv: 40, rhr: 63)]  // -33%, +3 bpm
        let onlyRhr = steadyWeek() + [day(7, hrv: 56, rhr: 70)]  // -6.7%, +10 bpm
        #expect(try #require(BiometricBaselineEngine.assess(onlyHrv, date: dayOffset(7), calendar: calendar)).isProdrome == false)
        #expect(try #require(BiometricBaselineEngine.assess(onlyRhr, date: dayOffset(7), calendar: calendar)).isProdrome == false)
    }

    @Test func thresholdsAreStrict() throws {
        let exactly = steadyWeek() + [day(7, hrv: 51, rhr: 65)]  // exactly -15% and +5 bpm
        let justOver = steadyWeek() + [day(7, hrv: 50.9, rhr: 65.1)]
        #expect(try #require(BiometricBaselineEngine.assess(exactly, date: dayOffset(7), calendar: calendar)).isProdrome == false)
        #expect(try #require(BiometricBaselineEngine.assess(justOver, date: dayOffset(7), calendar: calendar)).isProdrome)
    }

    @Test func withoutEnoughHistoryOrADayThereIsNoAssessment() {
        let twoDays = [day(0, hrv: 60, rhr: 60), day(1, hrv: 60, rhr: 60), day(2, hrv: 40, rhr: 70)]
        #expect(BiometricBaselineEngine.assess(twoDays, date: dayOffset(2), calendar: calendar) == nil)
        #expect(BiometricBaselineEngine.assess(steadyWeek(), date: dayOffset(20), calendar: calendar) == nil)
    }

    @Test func aDayMissingHrvIsNeverAProdrome() throws {
        let days = steadyWeek() + [day(7, hrv: nil, rhr: 75)]
        let result = try #require(BiometricBaselineEngine.assess(days, date: dayOffset(7), calendar: calendar))
        #expect(!result.isProdrome)
        #expect(result.hrvChangePercent == nil)
    }

    // MARK: - Confounders

    @Test func underFiveAndAHalfHoursOfSleepIsConfounded() {
        let short = steadyWeek() + [day(7, hrv: 60, rhr: 60, sleep: 5.4)]
        let enough = steadyWeek() + [day(7, hrv: 60, rhr: 60, sleep: 5.5)]
        let a = BiometricBaselineEngine.confounders(short, date: dayOffset(7), triggerMealTimes: [], calendar: calendar)
        let b = BiometricBaselineEngine.confounders(enough, date: dayOffset(7), triggerMealTimes: [], calendar: calendar)
        #expect(a.isConfoundedBySleepOrStress)
        #expect(a.shortSleep)
        #expect(!b.isConfoundedBySleepOrStress)
    }

    @Test func aBigHrvDropWithNoPriorTriggerMealIsStress() {
        let days = steadyWeek() + [day(7, hrv: 44, rhr: 62)] // -26.7%, sleep fine
        let result = BiometricBaselineEngine.confounders(days, date: dayOffset(7), triggerMealTimes: [], calendar: calendar)
        #expect(result.isConfoundedBySleepOrStress)
        #expect(result.unexplainedHrvDrop)
        #expect(!result.shortSleep)
    }

    @Test func theSameDropAfterATriggerMealIsNotConfounded() {
        let days = steadyWeek() + [day(7, hrv: 44, rhr: 62)]
        let meal = days[days.count - 1].measuredAt.addingTimeInterval(-30 * 3600)
        let result = BiometricBaselineEngine.confounders(days, date: dayOffset(7), triggerMealTimes: [meal], calendar: calendar)
        #expect(!result.isConfoundedBySleepOrStress)
    }

    @Test func aTriggerMealOlderThanSeventyTwoHoursDoesNotExplainTheDrop() {
        let days = steadyWeek() + [day(7, hrv: 44, rhr: 62)]
        let old = days[days.count - 1].measuredAt.addingTimeInterval(-80 * 3600)
        #expect(BiometricBaselineEngine.confounders(days, date: dayOffset(7), triggerMealTimes: [old], calendar: calendar).isConfoundedBySleepOrStress)
    }

    @Test func aDropOfTwentyPercentOrLessIsNotStress() {
        let days = steadyWeek() + [day(7, hrv: 48, rhr: 62)] // exactly -20%
        #expect(!BiometricBaselineEngine.confounders(days, date: dayOffset(7), triggerMealTimes: [], calendar: calendar).isConfoundedBySleepOrStress)
    }

    // MARK: - Timestamps and day building

    @Test func epochMillisAndIsoTextDescribeTheSameMoment() throws {
        let entry = day(0, hrv: 60, rhr: 60)
        let data = try IsoDate.encoder().encode(entry)
        #expect(String(decoding: data, as: UTF8.self).contains("\"2026-12-01T07:00:00Z\""))
        let back = try IsoDate.decoder().decode(DailyBiometrics.self, from: data)
        #expect(back == entry)
        #expect(back.epochMillis == Int64(IsoDate.parse("2026-12-01T07:00:00Z")!.timeIntervalSince1970 * 1000))
        #expect(back.day(calendar: calendar) == start)
    }

    @Test func builderTurnsSessionsAndSamplesIntoOneDay() throws {
        let bedtime = try #require(IsoDate.parse("2026-12-01T23:00:00Z"))
        let wake = try #require(IsoDate.parse("2026-12-02T07:00:00Z"))
        let sleeps = [SleepSample(start: bedtime, end: wake, asleep: 7.5 * 3600)]
        let hrv = [
            BiometricSample(time: try #require(IsoDate.parse("2026-12-02T02:00:00Z")), value: 50),
            BiometricSample(time: try #require(IsoDate.parse("2026-12-02T04:00:00Z")), value: 60),
            BiometricSample(time: try #require(IsoDate.parse("2026-12-02T15:00:00Z")), value: 20) // daytime, not overnight
        ]
        let resting = [BiometricSample(time: try #require(IsoDate.parse("2026-12-02T12:00:00Z")), value: 61)]
        let built = BiometricDayBuilder.build(hrv: hrv, restingHr: resting, sleeps: sleeps, calendar: calendar)
        #expect(built.count == 1)
        let single = try #require(built.first)
        #expect(single.hrvRmssdMs == 55.0)
        #expect(single.restingHrBpm == 61.0)
        #expect(single.sleepHours == 7.5)
        #expect(single.measuredAt == wake)
        #expect(single.day(calendar: calendar) == date(2026, 12, 2))
    }

    // MARK: - iOS-only: sleep segments and the recent-reading window

    @Test func sleepSegmentsMakeOneNightAndCountOverlapOnce() throws {
        func at(_ text: String) -> Date { IsoDate.parse(text)! }
        let spans: [(start: Date, end: Date, asleep: Bool)] = [
            (at("2026-12-01T23:00:00Z"), at("2026-12-02T03:00:00Z"), true),
            // The same hour from a second source.
            (at("2026-12-02T02:00:00Z"), at("2026-12-02T03:00:00Z"), true),
            // Awake in bed for half an hour does not count.
            (at("2026-12-02T03:00:00Z"), at("2026-12-02T03:30:00Z"), false),
            (at("2026-12-02T03:30:00Z"), at("2026-12-02T07:30:00Z"), true),
            // A nap in the afternoon is its own session.
            (at("2026-12-02T14:00:00Z"), at("2026-12-02T14:30:00Z"), true)
        ]
        let sessions = BiometricHealthReader.sessions(from: spans)
        #expect(sessions.count == 2)
        #expect(sessions[0].asleep == 8 * 3600)
        #expect(sessions[0].end == at("2026-12-02T07:30:00Z"))
        #expect(sessions[1].asleep == 30 * 60)
    }

    @Test func earlyFlareWatchNeedsARecentProdrome() {
        // Day 7 is the prodrome; "now" is that morning.
        let days = steadyWeek() + [day(7, hrv: 47.4, rhr: 67)]
        let now = days[days.count - 1].measuredAt.addingTimeInterval(3600)
        #expect(EarlyFlareWatch.active(days, now: now, calendar: calendar) != nil)
        // Three days later the reading is stale.
        #expect(EarlyFlareWatch.active(days, now: now.addingTimeInterval(72 * 3600), calendar: calendar) == nil)
        #expect(EarlyFlareWatch.active(steadyWeek(), now: now, calendar: calendar) == nil)
    }
}
