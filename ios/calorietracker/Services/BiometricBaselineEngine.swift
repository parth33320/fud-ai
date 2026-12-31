import Foundation

/// The user's usual recovery numbers: the median of the days before the one being judged.
nonisolated struct BiometricBaseline: Equatable {
    var hrvMs: Double?
    var restingHrBpm: Double?
    var sleepHours: Double?
    /// How many earlier days had at least one reading.
    var daysUsed: Int
}

/// How one day compares with its baseline.
nonisolated struct ProdromeAssessment: Equatable {
    var day: Date
    var baseline: BiometricBaseline
    /// Negative when HRV fell, as a percent of the baseline (-21.0 is 21% lower). Nil without both values.
    var hrvChangePercent: Double?
    /// Positive when resting heart rate rose, in bpm. Nil without both values.
    var rhrChangeBpm: Double?
    /// HRV more than 15% below baseline and resting heart rate more than 5 bpm above it.
    var isProdrome: Bool

    /// "Overnight HRV -21%, RHR +7 bpm" for the alert card.
    func summary() -> String {
        func signed(_ value: Int) -> String { value > 0 ? "+\(value)" : "\(value)" }
        let hrv = hrvChangePercent.map { "HRV \(signed(roundHalfUp($0)))%" }
        let rhr = rhrChangeBpm.map { "RHR \(signed(roundHalfUp($0))) bpm" }
        let joined = [hrv, rhr].compactMap { $0 }.joined(separator: ", ")
        return hrv != nil ? "Overnight \(joined)" : joined
    }
}

/// Why a day is not a fair test of a food.
nonisolated struct ConfounderAssessment: Equatable {
    var day: Date
    var isConfoundedBySleepOrStress: Bool
    var shortSleep: Bool
    var unexplainedHrvDrop: Bool
}

/// Baselines and early-flare signals from daily smartwatch numbers. Pure functions, no HealthKit.
/// Days are matched by local calendar day (the start of that day). Diary and symptom times are
/// compared as `Date`s, so every source lines up. Mirrors Android's BiometricBaselineEngine.
nonisolated enum BiometricBaselineEngine {
    static let baselineDays = 7
    /// Fewer earlier days than this and there is no baseline to compare with.
    static let minBaselineDays = 3

    /// HRV must fall by more than this share of baseline for a prodrome.
    static let prodromeHrvDrop = 0.15
    /// Resting heart rate must rise by more than this many bpm for a prodrome.
    static let prodromeRhrRiseBpm = 5.0

    /// Under this many hours of sleep the day is confounded.
    static let shortSleepHours = 5.5
    /// An HRV fall of more than this share, with no trigger meal before it, is stress rather than food.
    static let stressHrvDrop = 0.20
    /// Meals this far back, up to the moment of the reading, count as "prior" trigger meals.
    static let priorTriggerWindow: TimeInterval = 72 * 3600

    /// The median of the up to `baselineDays` days before `asOf`. `asOf` itself is left out so a dip never lowers its own baseline.
    static func baseline(_ days: [DailyBiometrics], asOf: Date, calendar: Calendar = .current) -> BiometricBaseline {
        let asOfDay = BiometricTime.dayOf(asOf, calendar: calendar)
        let earliest = BiometricTime.addingDays(-baselineDays, to: asOfDay, calendar: calendar)
        let window = days.filter {
            let day = $0.day(calendar: calendar)
            return day < asOfDay && day >= earliest
        }
        return BiometricBaseline(
            hrvMs: median(window.compactMap(\.hrvRmssdMs)),
            restingHrBpm: median(window.compactMap(\.restingHrBpm)),
            sleepHours: median(window.compactMap(\.sleepHours)),
            daysUsed: window.count
        )
    }

    /// The reading for `date`, or nil when that day has none. A later reading replaces an earlier one.
    static func dayOn(_ days: [DailyBiometrics], date: Date, calendar: Calendar = .current) -> DailyBiometrics? {
        let day = BiometricTime.dayOf(date, calendar: calendar)
        return days.filter { $0.day(calendar: calendar) == day }.max { $0.measuredAt < $1.measuredAt }
    }

    /// Nil when the day has no reading or there is too little history for a baseline.
    static func assess(_ days: [DailyBiometrics], date: Date, calendar: Calendar = .current) -> ProdromeAssessment? {
        guard let today = dayOn(days, date: date, calendar: calendar) else { return nil }
        let day = BiometricTime.dayOf(date, calendar: calendar)
        let base = baseline(days, asOf: day, calendar: calendar)
        guard base.daysUsed >= minBaselineDays else { return nil }
        let hrvChange = percentChange(today.hrvRmssdMs, baseline: base.hrvMs)
        var rhrChange: Double?
        if let rhr = today.restingHrBpm, let baseRhr = base.restingHrBpm { rhrChange = rhr - baseRhr }
        var prodrome = false
        if let hrvChange, let rhrChange {
            prodrome = hrvChange < -prodromeHrvDrop * 100 && rhrChange > prodromeRhrRiseBpm
        }
        return ProdromeAssessment(day: day, baseline: base, hrvChangePercent: hrvChange, rhrChangeBpm: rhrChange, isProdrome: prodrome)
    }

    /// Whether sleep or stress, not food, may explain how `date` went: under 5.5 hours of sleep, or
    /// HRV more than 20% below baseline with none of `triggerMealTimes` in the 72 hours up to that
    /// day's reading.
    static func confounders(
        _ days: [DailyBiometrics],
        date: Date,
        triggerMealTimes: [Date],
        calendar: Calendar = .current
    ) -> ConfounderAssessment {
        let day = BiometricTime.dayOf(date, calendar: calendar)
        let today = dayOn(days, date: date, calendar: calendar)
        let shortSleep = today?.sleepHours.map { $0 < shortSleepHours } ?? false
        let base = baseline(days, asOf: day, calendar: calendar)
        let hrvChange = base.daysUsed >= minBaselineDays ? percentChange(today?.hrvRmssdMs, baseline: base.hrvMs) : nil
        let bigDrop = hrvChange.map { $0 < -stressHrvDrop * 100 } ?? false
        var priorTrigger = false
        if let readAt = today?.measuredAt {
            priorTrigger = triggerMealTimes.contains { $0 <= readAt && $0 >= readAt.addingTimeInterval(-priorTriggerWindow) }
        }
        let unexplained = bigDrop && !priorTrigger
        return ConfounderAssessment(
            day: day,
            isConfoundedBySleepOrStress: shortSleep || unexplained,
            shortSleep: shortSleep,
            unexplainedHrvDrop: unexplained
        )
    }

    private static func percentChange(_ value: Double?, baseline: Double?) -> Double? {
        guard let value, let baseline, baseline > 0 else { return nil }
        return (value - baseline) / baseline * 100.0
    }

    /// Middle value, or the mean of the two middle ones. Nil for an empty list.
    static func median(_ values: [Double]) -> Double? {
        guard !values.isEmpty else { return nil }
        let sorted = values.sorted()
        let mid = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}

/// Early Flare Watch: the latest reading's prodrome assessment, when that reading is recent.
nonisolated enum EarlyFlareWatch {
    /// A reading older than this no longer says how the body is doing now.
    static let freshWindow: TimeInterval = 48 * 3600

    /// The assessment of the latest reading when it is recent and shows a prodrome, otherwise nil.
    static func active(_ days: [DailyBiometrics], now: Date = .now, calendar: Calendar = .current) -> ProdromeAssessment? {
        guard let latest = days.max(by: { $0.measuredAt < $1.measuredAt }) else { return nil }
        guard now.timeIntervalSince(latest.measuredAt) <= freshWindow else { return nil }
        guard let assessment = BiometricBaselineEngine.assess(days, date: latest.measuredAt, calendar: calendar),
              assessment.isProdrome else { return nil }
        return assessment
    }
}