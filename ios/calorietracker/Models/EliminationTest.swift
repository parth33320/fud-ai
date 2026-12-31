import Foundation

/// A 14-day trial of leaving one suspected trigger out of the diet.
nonisolated struct EliminationTest: Codable, Equatable {
    var triggerID: String
    var startedAt: Date
    var durationDays: Int = EliminationTest.defaultDays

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

    func isComplete(today: Date, calendar: Calendar = .current) -> Bool {
        daysLeft(today: today, calendar: calendar) == 0
    }
}
