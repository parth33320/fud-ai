import Foundation

/// Everything one synthetic cohort file turns into, with dates shifted so the last day is today.
/// Mirrors Android's SyntheticCohort. The file is `synthetic_patient_cohort.json`, kept
/// identical in `android/app/src/main/assets` and `ios/calorietracker/Resources/SyntheticCohort`.
nonisolated struct SyntheticCohort {
    var condition: AutoimmuneCondition
    var meals: [FoodEntry]
    var biometrics: [DailyBiometrics]
    var checkIns: [SymptomCheckIn]
    var rapid3: [Rapid3Entry]
    var promis: [PromisEntry]
    /// 1-based day numbers the file marks as sleep confounder days.
    var confounderDays: [Int]
    /// How many days every date moved forward.
    var shiftedDays: Int

    static let resourceName = "synthetic_patient_cohort"
    private static let checkInHour = 8

    /// The ids this cohort owns, so Reset Demo Data removes exactly these.
    var foodIDs: Set<UUID> { Set(meals.map(\.id)) }
    var checkInIDs: Set<UUID> { Set(checkIns.map(\.id)) }
    var rapid3IDs: Set<UUID> { Set(rapid3.map(\.id)) }
    var promisIDs: Set<UUID> { Set(promis.map(\.id)) }

    enum ParseError: Error { case invalid(String) }

    /// Ids come from the day and slot, never from the date, so loading twice replaces rather than
    /// duplicates, and they match Android's.
    private static func id(_ kind: String, _ day: Int, _ slot: Int = 0) -> UUID {
        NameUUID.make("fudai-demo-\(kind)-\(day)-\(slot)")
    }

    /// Reads the bundled file.
    static func loadBundled(today: Date = .now, calendar: Calendar = .current) throws -> SyntheticCohort {
        guard let url = Bundle.main.url(forResource: resourceName, withExtension: "json"),
              let data = try? Data(contentsOf: url) else { throw ParseError.invalid("The cohort file is missing") }
        return try parse(data, today: today, calendar: calendar)
    }

    /// Reads `data` and moves every date forward so the file's last day is `today`. Times of day
    /// are kept as written, in the calendar's zone.
    static func parse(_ data: Data, today: Date = .now, calendar: Calendar = .current) throws -> SyntheticCohort {
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let timeline = root["timeline"] as? [[String: Any]], let lastDay = timeline.last,
              let lastDateText = lastDay["date"] as? String,
              let lastDate = dateOnly(lastDateText, calendar: calendar) else {
            throw ParseError.invalid("The cohort has no days")
        }
        let shift = calendar.dateComponents([.day], from: lastDate, to: calendar.startOfDay(for: today)).day ?? 0

        let profile = root["patient_profile"] as? [String: Any]
        let condition = conditionFor(profile?["primary_condition"] as? String)
        let truth = profile?["planted_ground_truth"] as? [String: Any]
        let confounders = (truth?["confounder_days"] as? [Int]) ?? []

        var meals: [FoodEntry] = []
        var biometrics: [DailyBiometrics] = []
        var checkIns: [SymptomCheckIn] = []
        var rapid3: [Rapid3Entry] = []
        var promis: [PromisEntry] = []

        for day in timeline {
            guard let number = day["day"] as? Int,
                  let dateText = day["date"] as? String,
                  let fileDate = dateOnly(dateText, calendar: calendar),
                  let date = calendar.date(byAdding: .day, value: shift, to: fileDate),
                  let mealRows = day["meals"] as? [[String: Any]],
                  let bio = day["biometrics"] as? [String: Any],
                  let scores = day["clinical_scores"] as? [String: Any],
                  let marks = day["biomarkers"] as? [String: Any]
            else { throw ParseError.invalid("A day in the cohort is incomplete") }

            for (slot, meal) in mealRows.enumerated() {
                guard let name = meal["name"] as? String,
                      let calories = meal["calories"] as? Int,
                      let protein = (meal["protein_g"] as? NSNumber)?.doubleValue,
                      let stamp = meal["timestamp"] as? String,
                      let fileTime = IsoDate.parse(stamp, calendar: calendar),
                      let at = calendar.date(byAdding: .day, value: shift, to: fileTime)
                else { throw ParseError.invalid("A meal in the cohort is incomplete") }
                meals.append(FoodEntry(
                    id: id("meal", number, slot),
                    name: name,
                    calories: calories,
                    protein: protein,
                    // Older cohort files have no carbs, fat or fiber; they read as 0 / none.
                    carbs: (meal["carbs_g"] as? NSNumber)?.doubleValue ?? 0,
                    fat: (meal["fat_g"] as? NSNumber)?.doubleValue ?? 0,
                    timestamp: at,
                    source: .manual,
                    mealType: mealType(at, calendar: calendar),
                    fiber: (meal["fiber_g"] as? NSNumber)?.doubleValue,
                    triggerFlags: AutoimmuneTriggers.clean((meal["trigger_flags"] as? [String]) ?? [])
                ))
            }

            guard let hrv = (bio["hrv_rmssd_ms"] as? NSNumber)?.doubleValue,
                  let rhr = (bio["resting_hr_bpm"] as? NSNumber)?.doubleValue,
                  let sleep = (bio["sleep_hours"] as? NSNumber)?.doubleValue,
                  let pain = scores["joint_pain_0_10"] as? Int,
                  let fatigue = scores["fatigue_0_10"] as? Int,
                  let gut = scores["gut_symptoms_0_10"] as? Int,
                  let rapidScore = (scores["rapid3_0_30"] as? NSNumber)?.doubleValue,
                  let fatigueT = (scores["promis29_fatigue_t_score"] as? NSNumber)?.doubleValue
            else { throw ParseError.invalid("The scores for a day in the cohort are incomplete") }

            biometrics.append(DailyBiometrics(
                measuredAt: BiometricTime.wakeTime(date, calendar: calendar),
                hrvRmssdMs: hrv, restingHrBpm: rhr, sleepHours: sleep,
                source: DailyBiometrics.syntheticSource
            ))
            let checkInTime = calendar.date(bySettingHour: checkInHour, minute: 0, second: 0, of: date) ?? date
            checkIns.append(SymptomCheckIn(
                id: id("checkin", number),
                timestamp: checkInTime,
                jointPain: pain,
                fatigue: fatigue,
                gutSymptoms: gut,
                crpMgL: (marks["crp_mg_l"] as? NSNumber)?.doubleValue,
                esrMmHr: (marks["esr_mm_hr"] as? NSNumber)?.doubleValue
            ))
            rapid3.append(rapid3Entry(day: number, at: checkInTime, score: rapidScore, pain: pain))
            promis.append(promisEntry(day: number, at: checkInTime, fatigueT: fatigueT, pain: pain))
        }

        return SyntheticCohort(
            condition: condition, meals: meals, biometrics: biometrics, checkIns: checkIns,
            rapid3: rapid3, promis: promis, confounderDays: confounders, shiftedDays: shift
        )
    }

    private static func dateOnly(_ text: String, calendar: Calendar) -> Date? {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: text)
    }

    private static func conditionFor(_ text: String?) -> AutoimmuneCondition {
        guard let text else { return .rheumatoidArthritis }
        if text.range(of: "Rheumatoid", options: .caseInsensitive) != nil { return .rheumatoidArthritis }
        if text.range(of: "Lupus", options: .caseInsensitive) != nil { return .lupus }
        return .rheumatoidArthritis
    }

    private static func mealType(_ time: Date, calendar: Calendar) -> MealType {
        let hour = calendar.component(.hour, from: time)
        if hour < 11 { return .breakfast }
        if hour < 16 { return .lunch }
        return .dinner
    }

    /// The file gives the total only, so the function and global parts are the remainder split evenly.
    private static func rapid3Entry(day: Int, at: Date, score: Double, pain: Int) -> Rapid3Entry {
        let remainder = max(score - Double(pain), 0.0)
        let function = min(remainder / 2.0, 10.0)
        let global = min(remainder - function, 10.0)
        return Rapid3Entry(
            id: id("rapid3", day), timestamp: at,
            physicalFunction: roundToTenth(function), pain: Double(pain), globalEstimate: roundToTenth(global),
            score: score
        )
    }

    /// The file has only the fatigue T-score. The other domains move with it the way they do in a
    /// flare: symptom domains up, function and participation down, at 70% of its distance from 50.
    /// Raw sums are the nearest whole numbers that give those scores.
    private static func promisEntry(day: Int, at: Date, fatigueT: Double, pain: Int) -> PromisEntry {
        var raws: [String: Int] = [:]
        var tScores: [String: Double] = [:]
        for domain in Promis29.Domain.allCases {
            if domain == .fatigue {
                raws[domain.rawValue] = rawFor(domain, t: fatigueT)
                tScores[domain.rawValue] = fatigueT
            } else {
                let direction = domain.higherIsBetter ? -1.0 : 1.0
                let target = 50.0 + direction * 0.7 * (fatigueT - 50.0)
                let raw = rawFor(domain, t: target)
                raws[domain.rawValue] = raw
                tScores[domain.rawValue] = Promis29.tScore(domain, rawSum: raw) ?? 50.0
            }
        }
        return PromisEntry(id: id("promis", day), timestamp: at, rawSums: raws, tScores: tScores, painIntensity: pain)
    }

    private static func rawFor(_ domain: Promis29.Domain, t: Double) -> Int {
        let raw = roundHalfUp(domain.referenceRawMean + (t - 50.0) / 10.0 * domain.referenceRawSd)
        return min(max(raw, Promis29.rawMin), Promis29.rawMax)
    }
}
