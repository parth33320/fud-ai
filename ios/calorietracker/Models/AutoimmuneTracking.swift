import CryptoKit
import Foundation

// The autoimmune flare-tracking models and scoring. The rules match Android's
// AutoimmuneTracking.kt one for one, and the shared test vectors in
// AutoimmuneTrackingTests.swift mirror AutoimmuneTrackingTest.kt.

/// Rounds half up, like Kotlin's `roundToInt()` (Swift's `rounded()` rounds negative halves away from zero).
nonisolated func roundHalfUp(_ value: Double) -> Int { Int((value + 0.5).rounded(.down)) }

/// Kotlin's `round1`: one decimal, half up.
nonisolated func roundToTenth(_ value: Double) -> Double { Double(roundHalfUp(value * 10)) / 10.0 }

/// Symptom and score timestamps are stored as ISO-8601 text ("2026-12-01T08:00:00Z"), like Android,
/// so a clinician can read an export. A time without a zone, as in the synthetic cohort file, is
/// read in the device's zone.
nonisolated enum IsoDate {
    static func string(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.string(from: date)
    }

    static func parse(_ text: String, calendar: Calendar = .current) -> Date? {
        let plain = ISO8601DateFormatter()
        plain.formatOptions = [.withInternetDateTime]
        if let date = plain.date(from: text) { return date }
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = fractional.date(from: text) { return date }
        let local = DateFormatter()
        local.locale = Locale(identifier: "en_US_POSIX")
        local.calendar = calendar
        local.timeZone = calendar.timeZone
        local.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        return local.date(from: text)
    }

    static func encoder() -> JSONEncoder {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .custom { date, encoder in
            var container = encoder.singleValueContainer()
            try container.encode(IsoDate.string(date))
        }
        return encoder
    }

    static func decoder() -> JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let text = try decoder.singleValueContainer().decode(String.self)
            guard let date = IsoDate.parse(text) else {
                throw DecodingError.dataCorrupted(
                    DecodingError.Context(codingPath: decoder.codingPath, debugDescription: "Not an ISO-8601 date: \(text)")
                )
            }
            return date
        }
        return decoder
    }
}

/// `UUID.nameUUIDFromBytes` as Java and Android compute it (MD5, version 3), so the demo cohort
/// gets the same ids on both platforms.
nonisolated enum NameUUID {
    static func make(_ name: String) -> UUID {
        var bytes = Array(Insecure.MD5.hash(data: Data(name.utf8)))
        bytes[6] = (bytes[6] & 0x0F) | 0x30
        bytes[8] = (bytes[8] & 0x3F) | 0x80
        return UUID(uuid: (
            bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
            bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15]
        ))
    }
}

/// The conditions the user can pick as their primary one. `rawValue` is what is stored.
nonisolated enum AutoimmuneCondition: String, CaseIterable, Codable, Identifiable {
    case rheumatoidArthritis = "RHEUMATOID_ARTHRITIS"
    case lupus = "LUPUS"
    case ibd = "IBD"
    case sjogrens = "SJOGRENS"
    case systemicSclerosis = "SYSTEMIC_SCLEROSIS"
    case myastheniaGravis = "MYASTHENIA_GRAVIS"
    case hashimotos = "HASHIMOTOS"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .rheumatoidArthritis: "Rheumatoid Arthritis"
        case .lupus: "Systemic Lupus (SLE)"
        case .ibd: "Crohn's / Ulcerative Colitis"
        case .sjogrens: "Sjogren's Syndrome"
        case .systemicSclerosis: "Systemic Sclerosis"
        case .myastheniaGravis: "Myasthenia Gravis"
        case .hashimotos: "Hashimoto's Thyroiditis"
        }
    }

    static func from(key: String?) -> AutoimmuneCondition? {
        key.flatMap { AutoimmuneCondition(rawValue: $0) }
    }

    /// The quick symptom tags offered in the daily check-in for this condition.
    var symptomTags: [ConditionSymptomTag] {
        ConditionSymptomTag.allCases.filter { $0.condition == self }
    }
}

/// A disease-specific symptom the person can tick in the daily check-in. `rawValue` is what is
/// stored in `SymptomCheckIn.conditionTags`, the same keys as Android.
nonisolated enum ConditionSymptomTag: String, CaseIterable, Codable, Identifiable {
    case morningStiffness = "MORNING_STIFFNESS"
    case swollenJoints = "SWOLLEN_JOINTS"
    case malarRash = "MALAR_RASH"
    case photosensitivity = "PHOTOSENSITIVITY"
    case mouthUlcers = "MOUTH_ULCERS"
    case stoolUrgency = "STOOL_URGENCY"
    case cramping = "CRAMPING"
    case dryEyes = "DRY_EYES"
    case dryMouth = "DRY_MOUTH"
    case raynaudsFlare = "RAYNAUDS_FLARE"
    case skinTightness = "SKIN_TIGHTNESS"
    case bulbarEyeWeakness = "BULBAR_EYE_WEAKNESS"
    case shortnessOfBreath = "SHORTNESS_OF_BREATH"
    case brainFog = "BRAIN_FOG"
    case coldIntolerance = "COLD_INTOLERANCE"

    var id: String { rawValue }
    var key: String { rawValue }

    var condition: AutoimmuneCondition {
        switch self {
        case .morningStiffness, .swollenJoints: .rheumatoidArthritis
        case .malarRash, .photosensitivity, .mouthUlcers: .lupus
        case .stoolUrgency, .cramping: .ibd
        case .dryEyes, .dryMouth: .sjogrens
        case .raynaudsFlare, .skinTightness: .systemicSclerosis
        case .bulbarEyeWeakness, .shortnessOfBreath: .myastheniaGravis
        case .brainFog, .coldIntolerance: .hashimotos
        }
    }

    var label: String {
        switch self {
        case .morningStiffness: "Morning stiffness >30m"
        case .swollenJoints: "Swollen joints"
        case .malarRash: "Malar rash"
        case .photosensitivity: "Photosensitivity"
        case .mouthUlcers: "Mouth ulcers"
        case .stoolUrgency: "Stool urgency"
        case .cramping: "Cramping"
        case .dryEyes: "Dry eyes"
        case .dryMouth: "Dry mouth"
        case .raynaudsFlare: "Raynaud's flare"
        case .skinTightness: "Skin tightness"
        case .bulbarEyeWeakness: "Bulbar/eye weakness"
        case .shortnessOfBreath: "Shortness of breath"
        case .brainFog: "Brain fog"
        case .coldIntolerance: "Cold intolerance"
        }
    }

    static func from(key: String?) -> ConditionSymptomTag? {
        key.flatMap { ConditionSymptomTag(rawValue: $0) }
    }
}

/// One daily flare check-in. Biomarkers are optional because most days have no lab result.
nonisolated struct SymptomCheckIn: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var timestamp: Date = .now
    var jointPain: Int
    var fatigue: Int
    var gutSymptoms: Int
    var crpMgL: Double?
    var esrMmHr: Double?
    /// `ConditionSymptomTag` keys ticked that day. Check-ins saved before tags existed read as empty.
    var conditionTags: [String] = []

    /// The flare rule shared with the trigger analysis: joint pain of 6 or more.
    static let flarePain = 6

    var isPainFlare: Bool { jointPain >= Self.flarePain }

    /// The joint pain value as shown live under the slider, with the flare-day badge from 6.
    static func painReading(_ value: Int, flareAt: Int = flarePain) -> String {
        value >= flareAt ? "\(value) / 10 · Flare day" : "\(value) / 10"
    }
}

nonisolated extension SymptomCheckIn {
    /// Written out so a check-in stored before `conditionTags` existed still decodes.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        timestamp = try c.decode(Date.self, forKey: .timestamp)
        jointPain = try c.decode(Int.self, forKey: .jointPain)
        fatigue = try c.decode(Int.self, forKey: .fatigue)
        gutSymptoms = try c.decode(Int.self, forKey: .gutSymptoms)
        crpMgL = try c.decodeIfPresent(Double.self, forKey: .crpMgL)
        esrMmHr = try c.decodeIfPresent(Double.self, forKey: .esrMmHr)
        conditionTags = try c.decodeIfPresent([String].self, forKey: .conditionTags) ?? []
    }
}

/// A stored RAPID3 result with the three components it was built from.
nonisolated struct Rapid3Entry: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var timestamp: Date = .now
    /// 0-10, from the ten function items.
    var physicalFunction: Double
    /// 0-10.
    var pain: Double
    /// Patient global estimate, 0-10.
    var globalEstimate: Double
    /// 0-30, the sum of the three components.
    var score: Double

    var category: Rapid3.Category { Rapid3.category(score) }
    var isFlare: Bool { score >= Rapid3.flareScore }
}

/// A stored PROMIS-29 profile: seven domain T-scores plus the separate 0-10 pain intensity.
nonisolated struct PromisEntry: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var timestamp: Date = .now
    /// Keyed by `Promis29.Domain.rawValue`. Raw sum of the four items, 4-20.
    var rawSums: [String: Int]
    /// Keyed by `Promis29.Domain.rawValue`.
    var tScores: [String: Double]
    var painIntensity: Int = 0
}

nonisolated enum Rapid3 {
    /// A score at or above this is a flare day. Matches the high-severity cut.
    static let flareScore = 12.0

    static let functionItemCount = 10
    static let functionItemMax = 3

    nonisolated enum Category: Equatable {
        case remission, low, moderate, high

        var label: String {
            switch self {
            case .remission: "Remission"
            case .low: "Low severity"
            case .moderate: "Moderate severity"
            case .high: "High severity"
            }
        }
    }

    /// The ten daily-activity items, each answered 0 (no difficulty) to 3 (unable to do).
    static let functionItems: [String] = [
        "Dress yourself, including tying shoelaces and doing buttons",
        "Get in and out of bed",
        "Lift a full cup or glass to your mouth",
        "Walk outdoors on flat ground",
        "Wash and dry your whole body",
        "Bend down to pick up clothing from the floor",
        "Turn regular faucets on and off",
        "Get in and out of a car, bus, train or plane",
        "Walk two miles or three kilometers",
        "Take part in recreation and sports you enjoy"
    ]

    /// Ten items of 0-3 give 0-30; dividing by 3 puts function on the same 0-10 scale as the other two.
    /// Nil when there are not ten items or one is outside 0-3 (Android throws).
    static func functionScore(_ items: [Int]) -> Double? {
        guard items.count == functionItemCount, items.allSatisfy({ (0...functionItemMax).contains($0) }) else { return nil }
        return roundToTenth(Double(items.reduce(0, +)) / 3.0)
    }

    /// Function (0-10) + pain (0-10) + global estimate (0-10), 0-30. Nil when a part is outside 0-10.
    static func score(functionScore: Double, pain: Double, global: Double) -> Double? {
        guard (0.0...10.0).contains(functionScore), (0.0...10.0).contains(pain), (0.0...10.0).contains(global) else { return nil }
        return roundToTenth(functionScore + pain + global)
    }

    static func category(_ score: Double) -> Category {
        if score <= 3.0 { return .remission }
        if score <= 6.0 { return .low }
        if score <= 12.0 { return .moderate }
        return .high
    }

    static func entry(functionItems: [Int], pain: Double, global: Double, timestamp: Date = .now) -> Rapid3Entry? {
        guard let function = functionScore(functionItems),
              let total = score(functionScore: function, pain: pain, global: global) else { return nil }
        return Rapid3Entry(timestamp: timestamp, physicalFunction: function, pain: pain, globalEstimate: global, score: total)
    }
}

/// PROMIS-29 short profile scoring. Seven domains of four items each (1-5), raw sum 4-20, turned
/// into a T-score where 50 is the general-population mean and 10 points is one standard deviation.
///
/// The T-scores here come from a linear approximation around each domain's reference mean, not
/// the official HealthMeasures raw-to-T lookup tables, which this app does not ship. Use the
/// licensed tables for anything beyond trend tracking.
nonisolated enum Promis29 {
    /// A worsening of this many T-score points between two profiles is flagged as meaningful.
    static let meaningfulChange = 5.0

    static let itemsPerDomain = 4
    static let itemMin = 1
    static let itemMax = 5
    static let rawMin = itemsPerDomain * itemMin
    static let rawMax = itemsPerDomain * itemMax

    /// `higherIsBetter` is true for function and participation, where a falling score is the worsening.
    /// The reference raw mean and SD describe the raw sum in the general population (approximate).
    nonisolated enum Domain: String, CaseIterable, Identifiable {
        case physicalFunction = "PHYSICAL_FUNCTION"
        case anxiety = "ANXIETY"
        case depression = "DEPRESSION"
        case fatigue = "FATIGUE"
        case sleepDisturbance = "SLEEP_DISTURBANCE"
        case socialRoles = "SOCIAL_ROLES"
        case painInterference = "PAIN_INTERFERENCE"

        var id: String { rawValue }

        var label: String {
            switch self {
            case .physicalFunction: "Physical function"
            case .anxiety: "Anxiety"
            case .depression: "Depression"
            case .fatigue: "Fatigue"
            case .sleepDisturbance: "Sleep disturbance"
            case .socialRoles: "Ability to participate in social roles"
            case .painInterference: "Pain interference"
            }
        }

        var higherIsBetter: Bool {
            self == .physicalFunction || self == .socialRoles
        }

        var referenceRawMean: Double {
            switch self {
            case .physicalFunction: 16.5
            case .anxiety: 7.3
            case .depression: 6.3
            case .fatigue: 8.7
            case .sleepDisturbance: 10.0
            case .socialRoles: 16.5
            case .painInterference: 6.8
            }
        }

        var referenceRawSd: Double {
            switch self {
            case .physicalFunction: 3.0
            case .anxiety: 3.2
            case .depression: 2.9
            case .fatigue: 3.8
            case .sleepDisturbance: 3.6
            case .socialRoles: 3.4
            case .painInterference: 3.0
            }
        }

        var items: [String] {
            switch self {
            case .physicalFunction: [
                "Are you able to do chores such as vacuuming or yard work?",
                "Are you able to go up and down stairs at a normal pace?",
                "Are you able to go for a walk of at least 15 minutes?",
                "Are you able to run errands and shop?"
            ]
            case .anxiety: [
                "I felt fearful",
                "I found it hard to focus on anything other than my anxiety",
                "My worries overwhelmed me",
                "I felt uneasy"
            ]
            case .depression: [
                "I felt worthless",
                "I felt helpless",
                "I felt depressed",
                "I felt hopeless"
            ]
            case .fatigue: [
                "I felt fatigued",
                "I had trouble starting things because I was tired",
                "I felt run-down",
                "I felt worn out"
            ]
            case .sleepDisturbance: [
                "My sleep quality was",
                "My sleep was refreshing",
                "I had a problem with my sleep",
                "I had difficulty falling asleep"
            ]
            case .socialRoles: [
                "I have trouble doing all of my regular leisure activities with others",
                "I have trouble doing all of the family activities that I want to do",
                "I have trouble doing all of my usual work, including housework",
                "I have trouble doing all of the activities with friends that I want to do"
            ]
            case .painInterference: [
                "How much did pain interfere with your day to day activities?",
                "How much did pain interfere with work around the home?",
                "How much did pain interfere with your ability to participate in social activities?",
                "How much did pain interfere with your household chores?"
            ]
            }
        }

        /// The answer scale shown under the domain's items.
        var scaleHint: String {
            switch self {
            case .physicalFunction: "1 = Unable to do, 5 = Without any difficulty"
            case .anxiety, .depression, .fatigue: "1 = Never, 5 = Always"
            case .sleepDisturbance: "1 = Not at all (or very poor), 5 = Very much (or very good)"
            case .socialRoles: "1 = Always, 5 = Never"
            case .painInterference: "1 = Not at all, 5 = Very much"
            }
        }
    }

    /// Sleep quality and "refreshing" are worded positively, so they are scored as 6 minus the answer.
    private static func isReversed(_ domain: Domain, index: Int) -> Bool {
        domain == .sleepDisturbance && (index == 0 || index == 1)
    }

    /// Answers are 1-5 as the person gave them; reversed items are flipped here. Nil when the answers are not four values of 1-5.
    static func rawSum(_ domain: Domain, answers: [Int]) -> Int? {
        guard answers.count == itemsPerDomain, answers.allSatisfy({ (itemMin...itemMax).contains($0) }) else { return nil }
        return answers.enumerated().reduce(0) { sum, pair in
            sum + (isReversed(domain, index: pair.offset) ? itemMax + itemMin - pair.element : pair.element)
        }
    }

    /// One decimal, centered so the reference mean raw sum maps to 50. Nil when the raw sum is outside 4-20.
    static func tScore(_ domain: Domain, rawSum: Int) -> Double? {
        guard (rawMin...rawMax).contains(rawSum) else { return nil }
        let t = 50.0 + 10.0 * (Double(rawSum) - domain.referenceRawMean) / domain.referenceRawSd
        return roundToTenth(t)
    }

    static func entry(answers: [Domain: [Int]], painIntensity: Int, timestamp: Date = .now) -> PromisEntry? {
        guard (0...10).contains(painIntensity) else { return nil }
        var raws: [String: Int] = [:]
        var tScores: [String: Double] = [:]
        for domain in Domain.allCases {
            guard let domainAnswers = answers[domain],
                  let raw = rawSum(domain, answers: domainAnswers),
                  let t = tScore(domain, rawSum: raw) else { return nil }
            raws[domain.rawValue] = raw
            tScores[domain.rawValue] = t
        }
        return PromisEntry(timestamp: timestamp, rawSums: raws, tScores: tScores, painIntensity: painIntensity)
    }

    /// Positive when the person got worse from `previous` to `current`, whichever way the domain runs.
    static func worsening(_ domain: Domain, previous: Double, current: Double) -> Double {
        domain.higherIsBetter ? previous - current : current - previous
    }

    static func isMeaningfulWorsening(_ domain: Domain, previous: Double, current: Double) -> Bool {
        worsening(domain, previous: previous, current: current) >= meaningfulChange - 1e-9
    }

    /// Domains that got meaningfully worse between two profiles.
    static func meaningfulWorsenings(previous: PromisEntry, current: PromisEntry) -> [Domain] {
        Domain.allCases.filter { domain in
            guard let before = previous.tScores[domain.rawValue], let now = current.tScores[domain.rawValue] else { return false }
            return isMeaningfulWorsening(domain, previous: before, current: now)
        }
    }
}

/// Reads a spoken check-in such as "pain six, fatigue 7, gut 2" into the three 0-10 values.
nonisolated enum VoiceCheckInParser {
    nonisolated struct Result: Equatable {
        var jointPain: Int?
        var fatigue: Int?
        var gut: Int?

        var isEmpty: Bool { jointPain == nil && fatigue == nil && gut == nil }
    }

    private static let numberWords: [String: Int] = [
        "zero": 0, "none": 0, "one": 1, "two": 2, "three": 3, "four": 4, "five": 5,
        "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10
    ]
    private static let number = #"(\d{1,2}|zero|none|one|two|three|four|five|six|seven|eight|nine|ten)"#
    private static let painPattern = #"(?:joint\s+)?(?:pain|joints?|aching|achy)\D{0,12}?"# + number
    private static let fatiguePattern = #"(?:fatigue|tired(?:ness)?|exhaust(?:ed|ion))\D{0,12}?"# + number
    private static let gutPattern = #"(?:gut|stomach|belly|bowel|digestion)(?:\s+symptoms?)?\D{0,12}?"# + number

    static func parse(_ spoken: String) -> Result {
        let text = spoken.lowercased()
        func find(_ pattern: String) -> Int? {
            guard let regex = try? NSRegularExpression(pattern: pattern),
                  let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
                  match.numberOfRanges > 1,
                  let range = Range(match.range(at: 1), in: text) else { return nil }
            let token = String(text[range])
            let value = Int(token) ?? numberWords[token]
            return value.flatMap { (0...10).contains($0) ? $0 : nil }
        }
        return Result(jointPain: find(painPattern), fatigue: find(fatiguePattern), gut: find(gutPattern))
    }
}
