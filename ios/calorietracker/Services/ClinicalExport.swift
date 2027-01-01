import Foundation

/// Codes used in exports.
nonisolated enum ClinicalCodes {
    /// RAPID3 panel. Checked against loinc.org: 71969-0 is the PROMIS-10 Global Mental Health
    /// T-score, so it is not used for RAPID3.
    static let rapid3 = "90028-2"
    static let rapid3Name = "Routine Assessment of Patient Index Data 3 [RAPID3]"

    /// Checked against loinc.org: the PCORI PROMIS common and recommended measures panel.
    static let promisPanel = "75418-4"
    static let promisPanelName = "PCORI patient-reported outcomes common measures [PROMIS]"

    static let crp = "1988-5"
    static let crpName = "C reactive protein [Mass/volume] in Serum or Plasma"
    static let esr = "4537-7"
    static let esrName = "Erythrocyte sedimentation rate"

    static let loincSystem = "http://loinc.org"
}

/// A de-identified HL7 FHIR R4 Bundle of the user's scores and biomarkers.
nonisolated enum FhirExport {
    static func bundle(
        checkIns: [SymptomCheckIn],
        rapid3: [Rapid3Entry],
        promis: [PromisEntry],
        generatedAt: Date = .now
    ) -> String {
        var entries: [[String: Any]] = []
        for entry in rapid3 { entries.append(["resource": rapid3Observation(entry)]) }
        for check in checkIns {
            if let crp = check.crpMgL {
                entries.append(["resource": labObservation(
                    id: "crp-\(check.id.uuidString.lowercased())", code: ClinicalCodes.crp, name: ClinicalCodes.crpName,
                    value: crp, unit: "mg/L", at: check.timestamp
                )])
            }
            if let esr = check.esrMmHr {
                entries.append(["resource": labObservation(
                    id: "esr-\(check.id.uuidString.lowercased())", code: ClinicalCodes.esr, name: ClinicalCodes.esrName,
                    value: esr, unit: "mm/h", at: check.timestamp
                )])
            }
        }
        for entry in promis { entries.append(["resource": promisResponse(entry)]) }
        let bundle: [String: Any] = [
            "resourceType": "Bundle",
            "type": "collection",
            "timestamp": IsoDate.string(generatedAt),
            "total": entries.count,
            "entry": entries
        ]
        let data = (try? JSONSerialization.data(withJSONObject: bundle, options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes])) ?? Data()
        return String(decoding: data, as: UTF8.self)
    }

    private static let subject: [String: Any] = ["reference": "Patient/deidentified"]

    private static func rapid3Observation(_ entry: Rapid3Entry) -> [String: Any] {
        [
            "resourceType": "Observation",
            "id": "rapid3-\(entry.id.uuidString.lowercased())",
            "status": "final",
            "code": [
                "coding": [[
                    "system": ClinicalCodes.loincSystem,
                    "code": ClinicalCodes.rapid3,
                    "display": ClinicalCodes.rapid3Name
                ]],
                "text": "RAPID3 total (0-30)"
            ],
            "subject": subject,
            "effectiveDateTime": IsoDate.string(entry.timestamp),
            "valueQuantity": [
                "value": entry.score,
                "unit": "{score}",
                "system": "http://unitsofmeasure.org",
                "code": "{score}"
            ],
            "interpretation": [["text": entry.category.label]]
        ]
    }

    private static func labObservation(id: String, code: String, name: String, value: Double, unit: String, at: Date) -> [String: Any] {
        [
            "resourceType": "Observation",
            "id": id,
            "status": "final",
            "category": [[
                "coding": [[
                    "system": "http://terminology.hl7.org/CodeSystem/observation-category",
                    "code": "laboratory"
                ]]
            ]],
            "code": [
                "coding": [[
                    "system": ClinicalCodes.loincSystem,
                    "code": code,
                    "display": name
                ]]
            ],
            "subject": subject,
            "effectiveDateTime": IsoDate.string(at),
            "valueQuantity": [
                "value": value,
                "unit": unit,
                "system": "http://unitsofmeasure.org",
                "code": unit
            ]
        ]
    }

    private static func promisResponse(_ entry: PromisEntry) -> [String: Any] {
        var items: [[String: Any]] = []
        for domain in Promis29.Domain.allCases {
            guard let t = entry.tScores[domain.rawValue] else { continue }
            items.append([
                "linkId": domain.rawValue.lowercased(),
                "text": "\(domain.label) T-score",
                "answer": [["valueDecimal": t]]
            ])
        }
        items.append([
            "linkId": "pain_intensity",
            "text": "Pain intensity (0-10)",
            "answer": [["valueInteger": entry.painIntensity]]
        ])
        return [
            "resourceType": "QuestionnaireResponse",
            "id": "promis29-\(entry.id.uuidString.lowercased())",
            "questionnaire": "http://loinc.org/q/\(ClinicalCodes.promisPanel)",
            "status": "completed",
            "subject": subject,
            "authored": IsoDate.string(entry.timestamp),
            "item": items
        ]
    }
}

/// What goes on the one-page clinician brief. Plain data, so it can be tested without a PDF.
nonisolated struct ClinicianBrief {
    nonisolated struct TriggerLine: Equatable {
        var name: String
        var confidence: Double
        var riskRatio: Double?
        var verdict: String
        var adjusted: Bool
    }

    var generatedAt: Date
    var condition: AutoimmuneCondition?
    var periodText: String
    var triggers: [TriggerLine]
    var confounderNotes: [String]
    var rapid3: Rapid3Entry?
    var promis: PromisEntry?
    var promisWorsened: [Promis29.Domain]
    var latestCrp: (value: Double, at: Date)?
    var latestEsr: (value: Double, at: Date)?
    /// The condition symptom tags reported on the most check-ins, most first.
    var topConditionTags: [TagCount] = []

    /// `days` is the number of check-ins that had the tag.
    nonisolated struct TagCount: Equatable {
        var label: String
        var days: Int
    }

    static let maxTriggers = 4
    static let maxNotes = 4
    static let maxTags = 3

    /// Tags that are no longer offered are skipped; ties keep the order tags are listed in.
    static func topTags(_ checkIns: [SymptomCheckIn]) -> [TagCount] {
        var counts: [ConditionSymptomTag: Int] = [:]
        for check in checkIns {
            for key in Set(check.conditionTags) {
                if let tag = ConditionSymptomTag.from(key: key) { counts[tag, default: 0] += 1 }
            }
        }
        let order = ConditionSymptomTag.allCases
        return counts
            .sorted { a, b in
                a.value != b.value ? a.value > b.value : order.firstIndex(of: a.key)! < order.firstIndex(of: b.key)!
            }
            .prefix(maxTags)
            .map { TagCount(label: $0.key.label, days: $0.value) }
    }

    static func build(
        condition: AutoimmuneCondition?,
        attribution: TriggerAttributionEngine.Result,
        checkIns: [SymptomCheckIn],
        rapid3: [Rapid3Entry],
        promis: [PromisEntry],
        calendar: Calendar = .current,
        now: Date = .now
    ) -> ClinicianBrief {
        let days = attribution.days
        let period: String
        if let first = days.first, let last = days.last {
            period = "\(isoDay(first.day, calendar)) to \(isoDay(last.day, calendar)) (\(days.count) days, \(attribution.flareDays.count) flare days)"
        } else {
            period = "No logged days"
        }
        let triggers = attribution.ranked
            .filter { $0.verdict == .likelyTrigger || $0.verdict == .possible }
            .prefix(maxTriggers)
            .map { TriggerLine(name: $0.name, confidence: $0.confidence, riskRatio: $0.riskRatio, verdict: $0.verdict.label, adjusted: $0.confounderAdjusted) }
        let notes = days.filter { $0.confounderBadge != nil }.prefix(maxNotes).map { day -> String in
            let why = day.shortSleep ? "sleep under 5.5 h" : "HRV fell over 20% with no prior trigger meal"
            return "\(isoDay(day.anchor, calendar)): flare discounted 40% (\(why))"
        }
        let sortedPromis = promis.sorted { $0.timestamp < $1.timestamp }
        let latestPromis = sortedPromis.last
        var worse: [Promis29.Domain] = []
        if sortedPromis.count >= 2, let latestPromis {
            worse = Promis29.meaningfulWorsenings(previous: sortedPromis[sortedPromis.count - 2], current: latestPromis)
        }
        let crp = checkIns.filter { $0.crpMgL != nil }.max { $0.timestamp < $1.timestamp }
        let esr = checkIns.filter { $0.esrMmHr != nil }.max { $0.timestamp < $1.timestamp }
        return ClinicianBrief(
            generatedAt: now,
            condition: condition,
            periodText: period,
            triggers: Array(triggers),
            confounderNotes: Array(notes),
            rapid3: rapid3.max { $0.timestamp < $1.timestamp },
            promis: latestPromis,
            promisWorsened: worse,
            latestCrp: crp.flatMap { entry in entry.crpMgL.map { (value: $0, at: entry.timestamp) } },
            latestEsr: esr.flatMap { entry in entry.esrMmHr.map { (value: $0, at: entry.timestamp) } },
            topConditionTags: topTags(checkIns)
        )
    }

    /// yyyy-MM-dd in the calendar's zone, like Android's ISO_LOCAL_DATE.
    static func isoDay(_ date: Date, _ calendar: Calendar) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }
}
