import HealthKit

/// Reads overnight HRV, resting heart rate and sleep from Apple Health for the Early Flare Watch.
///
/// iOS differences from Android's Health Connect reader:
/// - Apple Health stores HRV as SDNN, not RMSSD. The value is used the same way (a drop against
///   the user's own 7-day median), so the thresholds are unchanged, but the number is not RMSSD.
/// - iOS never says whether read access was granted. A denied read looks like no data, so the
///   sync reports how many days it found rather than whether it was allowed.
/// - Sleep arrives as stage segments, not sessions. Segments less than 90 minutes apart form one
///   session, and overlapping segments from several sources are merged so time is not counted twice.
final class BiometricHealthReader {
    private let store = HKHealthStore()

    /// Segments with a gap shorter than this belong to one night's sleep.
    private static let sessionGap: TimeInterval = 90 * 60

    static var readTypes: Set<HKObjectType> {
        [
            HKQuantityType(.heartRateVariabilitySDNN),
            HKQuantityType(.restingHeartRate),
            HKCategoryType(.sleepAnalysis)
        ]
    }

    static var isAvailable: Bool { HKHealthStore.isHealthDataAvailable() }

    /// Asks for read access. True when the request ran, not when access was granted.
    func requestAccess() async -> Bool {
        guard Self.isAvailable else { return false }
        do {
            try await store.requestAuthorization(toShare: [], read: Self.readTypes)
            return true
        } catch {
            return false
        }
    }

    /// One entry per wake-up day between `from` and `to`. Nil when a query failed, so a failed read
    /// never looks like a quiet week.
    func readDays(from: Date, to: Date = .now, calendar: Calendar = .current) async -> [DailyBiometrics]? {
        guard Self.isAvailable else { return nil }
        do {
            let hrvSamples = try await samples(of: HKQuantityType(.heartRateVariabilitySDNN), from: from, to: to)
            let rhrSamples = try await samples(of: HKQuantityType(.restingHeartRate), from: from, to: to)
            let sleepSamples = try await samples(of: HKCategoryType(.sleepAnalysis), from: from.addingTimeInterval(-12 * 3600), to: to)
            let hrv = hrvSamples.compactMap { sample -> BiometricSample? in
                guard let quantity = sample as? HKQuantitySample else { return nil }
                return BiometricSample(time: quantity.startDate, value: quantity.quantity.doubleValue(for: .secondUnit(with: .milli)))
            }
            let perMinute = HKUnit.count().unitDivided(by: .minute())
            let resting = rhrSamples.compactMap { sample -> BiometricSample? in
                guard let quantity = sample as? HKQuantitySample else { return nil }
                return BiometricSample(time: quantity.startDate, value: quantity.quantity.doubleValue(for: perMinute))
            }
            let sleeps = Self.sleepSessions(from: sleepSamples.compactMap { $0 as? HKCategorySample })
            return BiometricDayBuilder.build(hrv: hrv, restingHr: resting, sleeps: sleeps, calendar: calendar)
        } catch {
            return nil
        }
    }

    private func samples(of type: HKSampleType, from: Date, to: Date) async throws -> [HKSample] {
        try await withCheckedThrowingContinuation { continuation in
            let predicate = HKQuery.predicateForSamples(withStart: from, end: to, options: [])
            let sort = NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)
            let query = HKSampleQuery(
                sampleType: type, predicate: predicate, limit: HKObjectQueryNoLimit, sortDescriptors: [sort]
            ) { _, results, error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume(returning: results ?? [])
                }
            }
            store.execute(query)
        }
    }

    private static func isAsleep(_ value: Int) -> Bool {
        switch HKCategoryValueSleepAnalysis(rawValue: value) {
        case .asleepUnspecified, .asleepCore, .asleepDeep, .asleepREM: true
        default: false
        }
    }

    /// Groups sleep segments into nights and counts the time actually asleep.
    static func sleepSessions(from segments: [HKCategorySample]) -> [SleepSample] {
        let spans = segments.map { (start: $0.startDate, end: $0.endDate, asleep: isAsleep($0.value)) }
        return sessions(from: spans)
    }

    /// The pure part of `sleepSessions`, so tests can feed it plain intervals.
    static func sessions(from spans: [(start: Date, end: Date, asleep: Bool)]) -> [SleepSample] {
        let sorted = spans.sorted { $0.start < $1.start }
        var groups: [[(start: Date, end: Date, asleep: Bool)]] = []
        for span in sorted {
            if let last = groups.last?.map(\.end).max(), span.start.timeIntervalSince(last) < sessionGap {
                groups[groups.count - 1].append(span)
            } else {
                groups.append([span])
            }
        }
        return groups.compactMap { group in
            let asleepSpans = group.filter(\.asleep)
            guard let start = group.map(\.start).min(), let end = group.map(\.end).max(), !asleepSpans.isEmpty else { return nil }
            return SleepSample(start: start, end: end, asleep: unionDuration(asleepSpans.map { ($0.start, $0.end) }))
        }
    }

    /// Total length of the intervals, counting overlapping time once.
    static func unionDuration(_ intervals: [(Date, Date)]) -> TimeInterval {
        var total: TimeInterval = 0
        var currentEnd: Date?
        for (start, end) in intervals.sorted(by: { $0.0 < $1.0 }) {
            if let end0 = currentEnd, start < end0 {
                if end > end0 {
                    total += end.timeIntervalSince(end0)
                    currentEnd = end
                }
            } else {
                total += end.timeIntervalSince(start)
                currentEnd = end
            }
        }
        return total
    }
}
