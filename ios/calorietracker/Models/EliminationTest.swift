import Foundation

/// How eating the food again went after the elimination test. Stored by raw value, like Android.
nonisolated enum ReintroductionOutcome: String, CaseIterable, Codable {
    case tolerated = "TOLERATED"
    case mildReaction = "MILD_REACTION"
    case triggerConfirmed = "TRIGGER_CONFIRMED"

    var label: String {
        switch self {
        case .tolerated: "Tolerated"
        case .mildReaction: "Mild reaction"
        case .triggerConfirmed: "Trigger confirmed"
        }
    }
}

/// A 14-day trial of leaving one suspected trigger out of the diet. It finishes when its days run
/// out or when it is stopped early (`stoppedAt`); then the person records a `reintroduction`
/// outcome. Both are optional, so tests saved before they existed still decode.
nonisolated struct EliminationTest: Codable, Equatable {
    var triggerID: String
    var startedAt: Date
    var durationDays: Int = EliminationTest.defaultDays
    var stoppedAt: Date?
    var reintroduction: ReintroductionOutcome?

    static let defaultDays = 14

    /// 1 on the day it started. Past `durationDays` once the test is over.
    func dayNumber(today: Date, calendar: Calendar = .current) -> Int {
        let start = calendar.startOfDay(for: startedAt)
        let end = calendar.startOfDay(for: today)
        return (calendar.dateComponents([.day], from: start, to: end).day ?? 0) + 1
    }

    /// Days still to go, counting today; 0 when the test is over.
    func daysLeft(today: Date, calendar: Calendar = .current) -> Int {
        min(max(durationDays - dayNumber(today: today, calendar: calendar) + 1, 0), durationDays)
    }

    /// True when all `durationDays` have passed, whether or not it was stopped.
    func isComplete(today: Date, calendar: Calendar = .current) -> Bool {
        daysLeft(today: today, calendar: calendar) == 0
    }

    var isStoppedEarly: Bool { stoppedAt != nil }

    func isFinished(today: Date, calendar: Calendar = .current) -> Bool {
        isStoppedEarly || isComplete(today: today, calendar: calendar)
    }

    /// Finished, and the outcome buttons should show.
    func awaitsOutcome(today: Date, calendar: Calendar = .current) -> Bool {
        isFinished(today: today, calendar: calendar) && reintroduction == nil
    }

    /// Ends a running test now. A test that is already stopped or has run its days is left as it is.
    func stoppedEarly(now: Date, calendar: Calendar = .current) -> EliminationTest {
        guard !isFinished(today: now, calendar: calendar) else { return self }
        var copy = self
        copy.stoppedAt = now
        return copy
    }

    /// Records (or replaces) the outcome. Returns nil while the test is still running.
    func withOutcome(_ outcome: ReintroductionOutcome, today: Date, calendar: Calendar = .current) -> EliminationTest? {
        guard isFinished(today: today, calendar: calendar) else { return nil }
        var copy = self
        copy.reintroduction = outcome
        return copy
    }
}
