import Foundation

/// A meal reduced to what attribution needs: when, and which trigger categories it carries.
nonisolated struct TriggerMeal: Equatable {
    var time: Date
    var flags: [String]
}

extension FoodEntry {
    nonisolated var triggerMeal: TriggerMeal { TriggerMeal(time: timestamp, flags: triggerFlags) }
}

/// 24 to 72 hour lagged food-trigger attribution, as plain Swift. Mirrors Android's
/// TriggerAttributionEngine rule for rule, so both apps rank the same data the same way.
///
/// Every time is a `Date`: diary meals, symptom check-ins, RAPID3 entries and biometrics all use
/// it, so they compare directly.
///
/// A day is a flare day when joint pain is 6 or more or RAPID3 is 12 or more. A trigger counts as
/// exposed on a day when a meal with that flag was eaten between 72 and 24 hours before the day's
/// last check-in. The score compares how often flare days and calm days were exposed.
nonisolated enum TriggerAttributionEngine {
    static let lagMin: TimeInterval = 24 * 3600
    static let lagMax: TimeInterval = 72 * 3600

    /// A flare day that sleep or stress may explain counts this much, 40% less.
    static let confoundedWeight = 0.6

    /// Exposed flare days (weighted) needed for full confidence.
    static let fullSupport = 3.0

    /// Fewer exposed days than this and a food has not been tested.
    static let minExposedDays = 3

    static let likelyConfidence = 60.0
    static let possibleConfidence = 25.0

    nonisolated enum Verdict: Equatable {
        case likelyTrigger, possible, safe, notTested

        var label: String {
            switch self {
            case .likelyTrigger: "Likely trigger"
            case .possible: "Possible trigger"
            case .safe: "Cleared: safe"
            case .notTested: "Not enough data"
            }
        }
    }

    nonisolated struct DayObservation: Equatable {
        var day: Date
        /// The day's last check-in; exposure is measured back from here.
        var anchor: Date
        var isFlare: Bool
        var isConfounded: Bool
        /// Sleep under 5.5 hours that day.
        var shortSleep: Bool
        /// 1.0, or `confoundedWeight` for a confounded flare day.
        var weight: Double
        /// False for the first days, which have no full 72 hours of meals before them.
        var evaluable: Bool

        /// The badge text shown on a discounted flare day.
        var confounderBadge: String? {
            guard isFlare && isConfounded else { return nil }
            return shortSleep ? "Confounder Adjusted (Sleep < 5.5h)" : "Confounder Adjusted (HRV drop)"
        }
    }

    nonisolated struct TriggerStats: Equatable, Identifiable {
        var id: String
        var flareDays: Int
        var exposedFlareDays: Int
        var calmDays: Int
        var exposedCalmDays: Int
        /// Weighted share of flare days with the trigger in the lag window, 0 to 1.
        var flareExposureRate: Double
        /// Share of calm days with it, 0 to 1.
        var calmExposureRate: Double
        /// Flare rate divided by calm rate. Infinity when only flare days were exposed, nil when never exposed.
        var riskRatio: Double?
        /// 0 to 100.
        var confidence: Double
        var verdict: Verdict
        /// Flare days the 40% discount applied to that were also exposed.
        var adjustedDays: [Date]

        var name: String { AutoimmuneTriggers.displayName(id) }
        var confounderAdjusted: Bool { !adjustedDays.isEmpty }
    }

    nonisolated struct Result: Equatable {
        var triggers: [TriggerStats]
        var days: [DayObservation]

        var flareDays: [DayObservation] { days.filter { $0.evaluable && $0.isFlare } }
        var hasEnoughData: Bool {
            days.contains { $0.evaluable && $0.isFlare } && days.contains { $0.evaluable && !$0.isFlare }
        }
        /// Ranked best first; only tested triggers.
        var ranked: [TriggerStats] { triggers.filter { $0.verdict != .notTested } }
        var top: TriggerStats? {
            guard let first = ranked.first, first.verdict != .safe else { return nil }
            return first
        }
    }

    static func isFlareDay(checkIns: [SymptomCheckIn], rapid3: [Rapid3Entry]) -> Bool {
        checkIns.contains { $0.jointPain >= SymptomCheckIn.flarePain } || rapid3.contains { $0.score >= Rapid3.flareScore }
    }

    static func analyze(
        meals: [TriggerMeal],
        checkIns: [SymptomCheckIn],
        rapid3: [Rapid3Entry],
        biometrics: [DailyBiometrics],
        calendar: Calendar = .current
    ) -> Result {
        let flagged = meals.filter { !$0.flags.isEmpty }
        let firstMeal = meals.map(\.time).min()
        let checkByDay = Dictionary(grouping: checkIns) { calendar.startOfDay(for: $0.timestamp) }
        let rapidByDay = Dictionary(grouping: rapid3) { calendar.startOfDay(for: $0.timestamp) }
        let flaggedTimes = flagged.map(\.time)

        let allDays = Set(checkByDay.keys).union(rapidByDay.keys).sorted()
        let days: [DayObservation] = allDays.compactMap { day in
            let dayCheckIns = checkByDay[day] ?? []
            let dayRapid = rapidByDay[day] ?? []
            guard let anchor = (dayCheckIns.map(\.timestamp) + dayRapid.map(\.timestamp)).max() else { return nil }
            let flare = isFlareDay(checkIns: dayCheckIns, rapid3: dayRapid)
            let conf = BiometricBaselineEngine.confounders(biometrics, date: day, triggerMealTimes: flaggedTimes, calendar: calendar)
            return DayObservation(
                day: day,
                anchor: anchor,
                isFlare: flare,
                isConfounded: conf.isConfoundedBySleepOrStress,
                shortSleep: conf.shortSleep,
                weight: flare && conf.isConfoundedBySleepOrStress ? confoundedWeight : 1.0,
                evaluable: firstMeal.map { anchor >= $0.addingTimeInterval(lagMax) } ?? false
            )
        }

        let evaluable = days.filter(\.evaluable)
        let stats = AutoimmuneTriggers.ids.map { id in
            statistics(id, evaluable: evaluable, mealTimes: flagged.filter { $0.flags.contains(id) }.map(\.time))
        }
        let order = Dictionary(uniqueKeysWithValues: AutoimmuneTriggers.ids.enumerated().map { ($1, $0) })
        let sorted = stats.sorted { a, b in
            let aTested = a.verdict != .notTested
            let bTested = b.verdict != .notTested
            if aTested != bTested { return aTested }
            if a.confidence != b.confidence { return a.confidence > b.confidence }
            if a.exposedFlareDays != b.exposedFlareDays { return a.exposedFlareDays > b.exposedFlareDays }
            return (order[a.id] ?? 0) < (order[b.id] ?? 0)
        }
        return Result(triggers: sorted, days: days)
    }

    /// Hours before `anchor` of each meal in `mealTimes` that falls inside the 72 hour lookback.
    static func lagMarkers(anchor: Date, mealTimes: [Date]) -> [Double] {
        mealTimes
            .filter { $0 <= anchor && $0 >= anchor.addingTimeInterval(-lagMax) }
            .map { Double(Int(anchor.timeIntervalSince($0) / 60)) / 60.0 }
            .sorted()
    }

    /// The most recent flare day, for the lag timeline.
    static func latestFlareDay(_ result: Result) -> DayObservation? {
        result.flareDays.max { $0.anchor < $1.anchor }
    }

    private static func exposed(_ day: DayObservation, mealTimes: [Date]) -> Bool {
        mealTimes.contains { $0 >= day.anchor.addingTimeInterval(-lagMax) && $0 <= day.anchor.addingTimeInterval(-lagMin) }
    }

    private static func statistics(_ id: String, evaluable: [DayObservation], mealTimes: [Date]) -> TriggerStats {
        let flare = evaluable.filter(\.isFlare)
        let calm = evaluable.filter { !$0.isFlare }
        let exposedFlare = flare.filter { exposed($0, mealTimes: mealTimes) }
        let exposedCalm = calm.filter { exposed($0, mealTimes: mealTimes) }

        let flareWeight = flare.reduce(0.0) { $0 + $1.weight }
        let exposedFlareWeight = exposedFlare.reduce(0.0) { $0 + $1.weight }
        let flareRate = flareWeight > 0 ? exposedFlareWeight / flareWeight : 0.0
        let calmRate = calm.isEmpty ? 0.0 : Double(exposedCalm.count) / Double(calm.count)

        let excess = calmRate < 1.0 ? (flareRate - calmRate) / (1.0 - calmRate) : 0.0
        let support = min(exposedFlareWeight / fullSupport, 1.0)
        let confidence = (flare.isEmpty || calm.isEmpty) ? 0.0 : min(max(excess, 0.0), 1.0) * support * 100.0

        let totalExposed = exposedFlare.count + exposedCalm.count
        let verdict: Verdict
        if totalExposed < minExposedDays {
            verdict = .notTested
        } else if confidence >= likelyConfidence {
            verdict = .likelyTrigger
        } else if confidence >= possibleConfidence {
            verdict = .possible
        } else {
            verdict = .safe
        }
        let ratio: Double?
        if calmRate > 0 {
            ratio = flareRate / calmRate
        } else if flareRate > 0 {
            ratio = .infinity
        } else {
            ratio = nil
        }
        return TriggerStats(
            id: id,
            flareDays: flare.count,
            exposedFlareDays: exposedFlare.count,
            calmDays: calm.count,
            exposedCalmDays: exposedCalm.count,
            flareExposureRate: flareRate,
            calmExposureRate: calmRate,
            riskRatio: ratio,
            confidence: confidence,
            verdict: verdict,
            adjustedDays: exposedFlare.filter(\.isConfounded).map(\.day)
        )
    }
}
