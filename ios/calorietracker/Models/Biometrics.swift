import Foundation

/// One day of smartwatch recovery numbers, from Apple Health or the synthetic cohort. The values
/// describe the night before `measuredAt` (the wake-up time), so they belong to the local day
/// `measuredAt` falls on. Any value can be missing when the watch did not record it.
///
/// `measuredAt` is stored as ISO-8601 text like the symptom entries, and `epochMillis` gives the
/// same moment in the epoch milliseconds that diary entries use on Android.
nonisolated struct DailyBiometrics: Codable, Equatable {
    var measuredAt: Date
    /// Overnight heart-rate variability (RMSSD), milliseconds.
    var hrvRmssdMs: Double?
    /// Resting heart rate, beats per minute.
    var restingHrBpm: Double?
    /// Time asleep the night before, hours.
    var sleepHours: Double?
    /// `healthSource` or `syntheticSource`.
    var source: String = DailyBiometrics.healthSource

    /// Android calls this "health_connect"; the value is only a label for where the day came from.
    static let healthSource = "health_connect"
    static let syntheticSource = "synthetic"

    var epochMillis: Int64 { Int64((measuredAt.timeIntervalSince1970 * 1000).rounded(.down)) }

    func day(calendar: Calendar = .current) -> Date { BiometricTime.dayOf(measuredAt, calendar: calendar) }
}

/// Day arithmetic shared by biometrics, diary entries and symptom check-ins. A "day" is the start
/// of a local calendar day, so days compare and subtract like Android's `LocalDate`.
nonisolated enum BiometricTime {
    static func dayOf(_ date: Date, calendar: Calendar = .current) -> Date {
        calendar.startOfDay(for: date)
    }

    static func addingDays(_ days: Int, to day: Date, calendar: Calendar = .current) -> Date {
        calendar.date(byAdding: .day, value: days, to: day) ?? day
    }

    /// A date-only record (the synthetic cohort) gets a morning wake-up time on that day.
    static func wakeTime(_ day: Date, calendar: Calendar = .current) -> Date {
        calendar.date(bySettingHour: 7, minute: 0, second: 0, of: day) ?? day
    }
}

/// A single timed reading, such as one HRV or resting heart rate sample.
nonisolated struct BiometricSample: Equatable {
    let time: Date
    let value: Double
}

/// One sleep session. `asleep` already leaves out time spent awake in bed.
nonisolated struct SleepSample: Equatable {
    let start: Date
    let end: Date
    let asleep: TimeInterval
}

/// Turns raw Apple Health readings into one `DailyBiometrics` per wake-up day.
nonisolated enum BiometricDayBuilder {
    /// Hours with no sleep session count as overnight: midnight to this hour.
    private static let fallbackNightEndHour = 9

    static func build(
        hrv: [BiometricSample],
        restingHr: [BiometricSample],
        sleeps: [SleepSample],
        calendar: Calendar = .current,
        source: String = DailyBiometrics.healthSource
    ) -> [DailyBiometrics] {
        let sleepByDay = Dictionary(grouping: sleeps) { BiometricTime.dayOf($0.end, calendar: calendar) }
        let rhrByDay = Dictionary(grouping: restingHr) { BiometricTime.dayOf($0.time, calendar: calendar) }
        let hrvDays = Set(hrv.map { BiometricTime.dayOf($0.time, calendar: calendar) })
        let days = Set(sleepByDay.keys).union(rhrByDay.keys).union(hrvDays).sorted()
        return days.compactMap { day in
            let sessions = sleepByDay[day] ?? []
            let overnight = overnightHrv(day: day, sessions: sessions, hrv: hrv, calendar: calendar)
            let rhr = rhrByDay[day].flatMap { samples in mean(samples.map(\.value)) }
            let sleepHours: Double? = sessions.isEmpty
                ? nil
                : Double(sessions.reduce(0) { $0 + Int($1.asleep / 60) }) / 60.0
            if overnight == nil && rhr == nil && sleepHours == nil { return nil }
            let wake = sessions.map(\.end).max() ?? BiometricTime.wakeTime(day, calendar: calendar)
            return DailyBiometrics(
                measuredAt: wake,
                hrvRmssdMs: overnight,
                restingHrBpm: rhr,
                sleepHours: sleepHours,
                source: source
            )
        }
    }

    private static func mean(_ values: [Double]) -> Double? {
        values.isEmpty ? nil : values.reduce(0, +) / Double(values.count)
    }

    /// Mean HRV of readings taken during the night's sleep, or before 9:00 when no sleep was recorded.
    private static func overnightHrv(day: Date, sessions: [SleepSample], hrv: [BiometricSample], calendar: Calendar) -> Double? {
        let inWindow: [BiometricSample]
        if !sessions.isEmpty {
            inWindow = hrv.filter { sample in sessions.contains { sample.time >= $0.start && sample.time <= $0.end } }
        } else {
            let to = calendar.date(bySettingHour: fallbackNightEndHour, minute: 0, second: 0, of: day) ?? day
            inWindow = hrv.filter { $0.time >= day && $0.time <= to }
        }
        return mean(inWindow.map(\.value))
    }
}
