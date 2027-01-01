import Foundation
import Observation

/// Autoimmune flare tracking: daily check-ins, RAPID3 and PROMIS-29 results, smartwatch recovery
/// days, the chosen condition and the elimination test. Each list is a JSON blob in
/// `UserDefaults` behind a `PersistedBlobGuard`, like the weight and diary entries. Android keeps
/// the same data in DataStore (SymptomRepository and BiometricRepository). Lists are oldest first.
@Observable
final class FlareStore {
    private(set) var checkIns: [SymptomCheckIn] = []
    private(set) var rapid3: [Rapid3Entry] = []
    private(set) var promis: [PromisEntry] = []
    private(set) var biometrics: [DailyBiometrics] = []
    private(set) var condition: AutoimmuneCondition?
    private(set) var eliminationTest: EliminationTest?
    /// Set while a Health sync runs, for the card's button.
    private(set) var isSyncing = false
    /// A short result of the last sync or demo action, shown under the buttons.
    var statusMessage: String?
    /// Bumped by the Home cards; ContentView then selects the Flare tab.
    private(set) var flareTabRequest = 0
    /// True when the request was for Trigger Radar; the Flare screen clears it once it opens.
    var radarRequested = false

    static let checkInsKey = "symptomCheckIns"
    static let rapid3Key = "rapid3Entries"
    static let promisKey = "promisEntries"
    static let biometricsKey = "biometricDays"
    static let conditionKey = "autoimmuneCondition"
    static let eliminationKey = "eliminationTest"
    /// Flare Mode: the low-glare high-contrast theme with larger touch targets.
    static let flareModeKey = "flareMode"

    private let defaults: UserDefaults
    private let checkInsBlob: PersistedBlobGuard
    private let rapid3Blob: PersistedBlobGuard
    private let promisBlob: PersistedBlobGuard
    private let biometricsBlob: PersistedBlobGuard
    private let reader = BiometricHealthReader()

    init(defaults: UserDefaults = .standard, corruptBackupDirectory: URL? = nil) {
        self.defaults = defaults
        checkInsBlob = PersistedBlobGuard(defaults: defaults, key: Self.checkInsKey, backupDirectory: corruptBackupDirectory)
        rapid3Blob = PersistedBlobGuard(defaults: defaults, key: Self.rapid3Key, backupDirectory: corruptBackupDirectory)
        promisBlob = PersistedBlobGuard(defaults: defaults, key: Self.promisKey, backupDirectory: corruptBackupDirectory)
        biometricsBlob = PersistedBlobGuard(defaults: defaults, key: Self.biometricsKey, backupDirectory: corruptBackupDirectory)
        checkIns = Self.load(checkInsBlob, SymptomCheckIn.self).sorted { $0.timestamp < $1.timestamp }
        rapid3 = Self.load(rapid3Blob, Rapid3Entry.self).sorted { $0.timestamp < $1.timestamp }
        promis = Self.load(promisBlob, PromisEntry.self).sorted { $0.timestamp < $1.timestamp }
        biometrics = Self.load(biometricsBlob, DailyBiometrics.self).sorted { $0.measuredAt < $1.measuredAt }
        condition = AutoimmuneCondition.from(key: defaults.string(forKey: Self.conditionKey))
        if let data = defaults.data(forKey: Self.eliminationKey) {
            eliminationTest = try? IsoDate.decoder().decode(EliminationTest.self, from: data)
        }
    }

    private static func load<Element: Decodable>(_ blob: PersistedBlobGuard, _ type: Element.Type) -> [Element] {
        switch blob.loadList(type, decoder: IsoDate.decoder()) {
        case .missing, .corrupt: return []
        case .decoded(let items, _): return items
        }
    }

    /// Asks the tab bar to show Flare & Scores, and optionally Trigger Radar inside it.
    func requestFlareTab(radar: Bool) {
        radarRequested = radar
        flareTabRequest += 1
    }

    // MARK: - Check-ins and scores

    func addCheckIn(_ entry: SymptomCheckIn) {
        var next = checkIns + [entry]
        next.sort { $0.timestamp < $1.timestamp }
        if checkInsBlob.save(next, encoder: IsoDate.encoder()) { checkIns = next }
    }

    func addRapid3(_ entry: Rapid3Entry) {
        var next = rapid3 + [entry]
        next.sort { $0.timestamp < $1.timestamp }
        if rapid3Blob.save(next, encoder: IsoDate.encoder()) { rapid3 = next }
    }

    func addPromis(_ entry: PromisEntry) {
        var next = promis + [entry]
        next.sort { $0.timestamp < $1.timestamp }
        if promisBlob.save(next, encoder: IsoDate.encoder()) { promis = next }
    }

    // MARK: - Biometrics

    /// Adds or replaces the entries for the days in `incoming`; the newest write for a day wins.
    func upsertBiometrics(_ incoming: [DailyBiometrics], calendar: Calendar = .current) {
        guard !incoming.isEmpty else { return }
        let incomingDays = Set(incoming.map { BiometricTime.dayOf($0.measuredAt, calendar: calendar) })
        var next = biometrics.filter { !incomingDays.contains(BiometricTime.dayOf($0.measuredAt, calendar: calendar)) } + incoming
        next.sort { $0.measuredAt < $1.measuredAt }
        if biometricsBlob.save(next, encoder: IsoDate.encoder()) { biometrics = next }
    }

    /// Replaces every day, used when the demo cohort loads so it gets a clean 7-day baseline.
    func replaceBiometrics(_ days: [DailyBiometrics]) {
        let next = days.sorted { $0.measuredAt < $1.measuredAt }
        if biometricsBlob.save(next, encoder: IsoDate.encoder()) { biometrics = next }
    }

    /// Removes the synthetic demo days and keeps days read from Apple Health.
    func removeSyntheticBiometrics() {
        let next = biometrics.filter { $0.source != DailyBiometrics.syntheticSource }
        if biometricsBlob.save(next, encoder: IsoDate.encoder()) { biometrics = next }
    }

    /// Reads the last `daysBack` days from Apple Health and stores them. Sets `statusMessage`.
    func syncFromHealth(daysBack: Int = 14, now: Date = .now) async {
        guard BiometricHealthReader.isAvailable else {
            statusMessage = "Apple Health is not available on this device."
            return
        }
        isSyncing = true
        defer { isSyncing = false }
        _ = await reader.requestAccess()
        let from = now.addingTimeInterval(-Double(daysBack) * 86400)
        guard let days = await reader.readDays(from: from, to: now) else {
            statusMessage = "Could not read Apple Health."
            return
        }
        upsertBiometrics(days)
        statusMessage = days.isEmpty
            ? "No HRV, resting heart rate or sleep found. Check Health access in Settings."
            : "Synced \(days.count) days."
    }

    /// Quietly pulls new readings when Health is available. Home calls this so the Early Flare Watch reacts to a fresh watch sync.
    func refreshFromHealthIfAvailable() async {
        guard BiometricHealthReader.isAvailable, !isSyncing else { return }
        guard let days = await reader.readDays(from: Date.now.addingTimeInterval(-14 * 86400)), !days.isEmpty else { return }
        upsertBiometrics(days)
    }

    // MARK: - Condition and elimination test

    func setCondition(_ condition: AutoimmuneCondition?) {
        self.condition = condition
        if let condition { defaults.set(condition.rawValue, forKey: Self.conditionKey) } else { defaults.removeObject(forKey: Self.conditionKey) }
    }

    func startEliminationTest(triggerID: String, now: Date = .now) {
        let test = EliminationTest(triggerID: triggerID, startedAt: now)
        eliminationTest = test
        if let data = try? IsoDate.encoder().encode(test) { defaults.set(data, forKey: Self.eliminationKey) }
    }

    /// Ends a running test early and keeps it, so the reintroduction outcome can be recorded.
    func stopEliminationTest(now: Date = .now) {
        guard let test = eliminationTest else { return }
        saveEliminationTest(test.stoppedEarly(now: now))
    }

    func recordReintroduction(_ outcome: ReintroductionOutcome, today: Date = .now) {
        guard let next = eliminationTest?.withOutcome(outcome, today: today) else { return }
        saveEliminationTest(next)
    }

    /// Removes the test, finished or not.
    func clearEliminationTest() {
        eliminationTest = nil
        defaults.removeObject(forKey: Self.eliminationKey)
    }

    private func saveEliminationTest(_ test: EliminationTest) {
        eliminationTest = test
        if let data = try? IsoDate.encoder().encode(test) { defaults.set(data, forKey: Self.eliminationKey) }
    }

    // MARK: - Demo cohort

    /// Shifts the bundled cohort so its last day is `today` and stores it. Meals go to `foodStore` on this phone only.
    @discardableResult
    func loadDemoCohort(into foodStore: FoodStore, today: Date = .now, calendar: Calendar = .current) -> Bool {
        guard let cohort = try? SyntheticCohort.loadBundled(today: today, calendar: calendar) else {
            statusMessage = "Could not read the demo cohort."
            return false
        }
        apply(cohort, foodStore: foodStore)
        statusMessage = "Loaded \(cohort.checkIns.count) days, ending today."
        return true
    }

    /// Stores a parsed cohort. Check-ins, RAPID3 and PROMIS-29 are added by fixed id, so a person's own entries are never touched.
    func apply(_ cohort: SyntheticCohort, foodStore: FoodStore) {
        foodStore.addDemoEntries(cohort.meals)
        replaceBiometrics(cohort.biometrics)
        mergeDemo(&checkIns, adding: cohort.checkIns, blob: checkInsBlob)
        mergeDemo(&rapid3, adding: cohort.rapid3, blob: rapid3Blob)
        mergeDemo(&promis, adding: cohort.promis, blob: promisBlob)
        if condition == nil { setCondition(cohort.condition) }
    }

    /// Removes the demo meals, scores and biometric days, and any running elimination test. Nothing else.
    func resetDemoData(from foodStore: FoodStore, calendar: Calendar = .current) {
        guard let cohort = try? SyntheticCohort.loadBundled(calendar: calendar) else {
            statusMessage = "Could not read the demo cohort."
            return
        }
        foodStore.removeDemoEntries(ids: cohort.foodIDs)
        removeDemo(&checkIns, ids: cohort.checkInIDs, blob: checkInsBlob)
        removeDemo(&rapid3, ids: cohort.rapid3IDs, blob: rapid3Blob)
        removeDemo(&promis, ids: cohort.promisIDs, blob: promisBlob)
        removeSyntheticBiometrics()
        clearEliminationTest()
        statusMessage = "Demo data removed."
    }

    private func mergeDemo<Element: Identifiable & Codable>(
        _ list: inout [Element], adding demo: [Element], blob: PersistedBlobGuard
    ) where Element.ID == UUID {
        let ids = Set(demo.map(\.id))
        let next = list.filter { !ids.contains($0.id) } + demo
        if blob.save(next, encoder: IsoDate.encoder()) { list = Self.sortedByID(next) }
    }

    private func removeDemo<Element: Identifiable & Codable>(
        _ list: inout [Element], ids: Set<UUID>, blob: PersistedBlobGuard
    ) where Element.ID == UUID {
        let next = list.filter { !ids.contains($0.id) }
        if blob.save(next, encoder: IsoDate.encoder()) { list = next }
    }

    /// Keeps lists oldest first after a merge.
    private static func sortedByID<Element>(_ list: [Element]) -> [Element] {
        list.sorted { (a, b) in
            Self.time(of: a) < Self.time(of: b)
        }
    }

    private static func time<Element>(of element: Element) -> Date {
        switch element {
        case let value as SymptomCheckIn: value.timestamp
        case let value as Rapid3Entry: value.timestamp
        case let value as PromisEntry: value.timestamp
        default: .distantPast
        }
    }
}
