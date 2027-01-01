import Foundation
import Testing
@testable import calorietracker

/// The vectors mirror Android's TriggerAttributionEngineTest.kt, run on the same cohort file.
struct TriggerAttributionEngineTests {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    private var today: Date { calendar.date(from: DateComponents(year: 2027, month: 1, day: 15))! }

    private func loadCohort(today override: Date? = nil) throws -> SyntheticCohort {
        try SyntheticCohort.loadBundled(today: override ?? today, calendar: calendar)
    }

    private func analyze(_ cohort: SyntheticCohort, withBiometrics: Bool = true) -> TriggerAttributionEngine.Result {
        TriggerAttributionEngine.analyze(
            meals: cohort.meals.map(\.triggerMeal),
            checkIns: cohort.checkIns,
            rapid3: cohort.rapid3,
            biometrics: withBiometrics ? cohort.biometrics : [],
            calendar: calendar
        )
    }

    private func stats(_ id: String, _ result: TriggerAttributionEngine.Result) throws -> TriggerAttributionEngine.TriggerStats {
        try #require(result.triggers.first { $0.id == id })
    }

    // MARK: - Loader

    @Test func cohortIsShiftedSoDayThirtyIsToday() throws {
        let cohort = try loadCohort()
        #expect(cohort.checkIns.count == 30)
        #expect(calendar.startOfDay(for: cohort.checkIns.last!.timestamp) == today)
        #expect(calendar.startOfDay(for: cohort.checkIns.first!.timestamp) == calendar.date(byAdding: .day, value: -29, to: today))
        // The last day's meals are today too, at their original times of day.
        let lastMeals = cohort.meals.filter { calendar.startOfDay(for: $0.timestamp) == today }
        #expect(lastMeals.map { calendar.component(.hour, from: $0.timestamp) }.sorted() == [9, 13, 19])
        #expect(cohort.condition == .rheumatoidArthritis)
        #expect(cohort.confounderDays == [9, 21])
    }

    @Test func loadingTwiceUsesTheSameIdsWhateverTheDate() throws {
        let first = try loadCohort()
        let later = try loadCohort(today: calendar.date(byAdding: .day, value: 40, to: today))
        #expect(first.foodIDs == later.foodIDs)
        #expect(first.checkInIDs == later.checkInIDs)
        #expect(first.foodIDs.count == 90)
        #expect(first.rapid3IDs.count == 30)
        #expect(first.promisIDs.count == 30)
    }

    @Test func cohortMealsCarryTheirTriggerFlags() throws {
        let meals = try loadCohort().meals
        #expect(meals.filter { $0.triggerFlags.contains("NIGHTSHADES") }.count == 5)
        #expect(meals.filter { $0.triggerFlags.contains("DAIRY") }.count == 5)
        #expect(meals.filter { $0.triggerFlags.contains("GLUTEN") }.count == 4)
    }

    @Test func todayIsAnEarlyFlareWatchDay() throws {
        let cohort = try loadCohort()
        let assessment = try #require(BiometricBaselineEngine.assess(cohort.biometrics, date: today, calendar: calendar))
        #expect(assessment.isProdrome, "\(assessment.summary())")
    }

    // MARK: - Attribution

    @Test func nightshadesIsIsolatedAsTheTopTriggerAtAboutEightyFivePercentToNinety() throws {
        let result = analyze(try loadCohort())
        #expect(result.ranked.first?.id == "NIGHTSHADES")
        #expect(result.top?.id == "NIGHTSHADES")
        let nightshades = try stats("NIGHTSHADES", result)
        #expect(nightshades.verdict == .likelyTrigger)
        #expect((85.0...90.0).contains(nightshades.confidence), "confidence \(nightshades.confidence)")
        #expect((nightshades.riskRatio ?? 0) > 3.0)
    }

    @Test func dairyAndGlutenAreClearedAsSafe() throws {
        let result = analyze(try loadCohort())
        #expect(try stats("DAIRY", result).verdict == .safe)
        #expect(try stats("GLUTEN", result).verdict == .safe)
        #expect(try stats("DAIRY", result).confidence < TriggerAttributionEngine.possibleConfidence)
        #expect(try stats("GLUTEN", result).confidence == 0.0)
        #expect(try stats("GLUTEN", result).exposedFlareDays == 0)
    }

    @Test func foodsThatWereNeverEatenAreNotTested() throws {
        let result = analyze(try loadCohort())
        for id in ["ADDED_SUGAR", "SEED_OILS", "EMULSIFIERS", "HIGH_FODMAP", "ALCOHOL"] {
            #expect(try stats(id, result).verdict == .notTested)
        }
        #expect(Set(result.ranked.map(\.id)) == ["NIGHTSHADES", "DAIRY", "GLUTEN"])
    }

    @Test func confoundedFlareDaysCountSixtyPercentAndShowTheBadge() throws {
        let result = analyze(try loadCohort())
        // Days 9 and 21 are the two sleep flares.
        let badge = "Confounder Adjusted (Sleep < 5.5h)"
        #expect(result.days[8].confounderBadge == badge)
        #expect(result.days[20].confounderBadge == badge)
        #expect(result.days[8].weight == 0.6)
        #expect(result.days[20].weight == 0.6)
        // The other flare days (food, with a trigger meal before them) are not discounted.
        for (index, day) in result.days.enumerated() where day.isFlare && index != 8 && index != 20 {
            #expect(day.confounderBadge == nil)
            #expect(day.weight == 1.0)
        }
        #expect(result.days.filter { $0.confounderBadge != nil }.count == 2)
    }

    @Test func theDiscountChangesTheNightshadeRateAsWeighted() throws {
        let cohort = try loadCohort()
        let discounted = try stats("NIGHTSHADES", analyze(cohort))
        let plain = try stats("NIGHTSHADES", analyze(cohort, withBiometrics: false))
        // Six flare days; five followed nightshades, one of those (Day 21) was a sleep flare.
        #expect(discounted.flareDays == 6)
        #expect(discounted.exposedFlareDays == 5)
        #expect(abs(plain.flareExposureRate - 5.0 / 6.0) < 1e-9)
        #expect(abs(discounted.flareExposureRate - 4.6 / 5.2) < 1e-9)
        let dayTwentyOne = calendar.date(byAdding: .day, value: -9, to: today)!
        #expect(discounted.adjustedDays == [dayTwentyOne])
        #expect(discounted.confounderAdjusted)
        #expect(!plain.confounderAdjusted)
    }

    @Test func aConfoundedExposedFlareDayCountsSixtyPercentOfAnUnconfoundedOne() throws {
        // Two flare days, both exposed; the second is a short-sleep day.
        let start = try #require(IsoDate.parse("2027-01-01T08:00:00Z"))
        func at(_ day: Double) -> Date { start.addingTimeInterval(day * 86400) }
        let meals = [
            TriggerMeal(time: start.addingTimeInterval(-3600), flags: []),
            TriggerMeal(time: at(3).addingTimeInterval(-40 * 3600), flags: ["DAIRY"]),
            TriggerMeal(time: at(5).addingTimeInterval(-40 * 3600), flags: ["DAIRY"])
        ]
        func checkIn(_ day: Double, _ pain: Int) -> SymptomCheckIn {
            SymptomCheckIn(timestamp: at(day), jointPain: pain, fatigue: 1, gutSymptoms: 1)
        }
        let checkIns = [checkIn(3, 7), checkIn(5, 7), checkIn(6, 1), checkIn(7, 1)]
        let biometrics = (0...7).map { day in
            DailyBiometrics(measuredAt: at(Double(day)).addingTimeInterval(-3600), hrvRmssdMs: 60, restingHrBpm: 60, sleepHours: day == 5 ? 4.5 : 7.5)
        }
        let result = TriggerAttributionEngine.analyze(meals: meals, checkIns: checkIns, rapid3: [], biometrics: biometrics, calendar: calendar)
        #expect(result.days.filter(\.isFlare).map(\.weight) == [1.0, 0.6])
        let dairy = try stats("DAIRY", result)
        // Both flare days exposed: (1.0 + 0.6) / (1.0 + 0.6) = 1.0. Calm day 6 is exposed by the day-5 meal, day 7 is not.
        #expect(abs(dairy.flareExposureRate - 1.0) < 1e-9)
        #expect(abs(dairy.calmExposureRate - 0.5) < 1e-9)
    }

    // MARK: - Flare definition, lag, elimination, exports

    @Test func aFlareDayIsPainSixOrRapid3TwelveOrMore() throws {
        let t = try #require(IsoDate.parse("2027-01-01T08:00:00Z"))
        func check(_ pain: Int) -> SymptomCheckIn { SymptomCheckIn(timestamp: t, jointPain: pain, fatigue: 0, gutSymptoms: 0) }
        func rapid(_ score: Double) -> Rapid3Entry {
            Rapid3Entry(timestamp: t, physicalFunction: 0, pain: 0, globalEstimate: 0, score: score)
        }
        #expect(TriggerAttributionEngine.isFlareDay(checkIns: [check(6)], rapid3: []))
        #expect(!TriggerAttributionEngine.isFlareDay(checkIns: [check(5)], rapid3: []))
        #expect(TriggerAttributionEngine.isFlareDay(checkIns: [check(0)], rapid3: [rapid(12.0)]))
        #expect(!TriggerAttributionEngine.isFlareDay(checkIns: [check(0)], rapid3: [rapid(11.9)]))
    }

    @Test func lagMarkersAreHoursBeforeTheFlareInsideSeventyTwo() throws {
        let anchor = try #require(IsoDate.parse("2027-01-10T08:00:00Z"))
        let markers = TriggerAttributionEngine.lagMarkers(
            anchor: anchor,
            mealTimes: [
                anchor.addingTimeInterval(-38 * 3600),
                anchor.addingTimeInterval(-10 * 3600),
                anchor.addingTimeInterval(-80 * 3600),
                anchor.addingTimeInterval(3600)
            ]
        )
        #expect(markers == [10.0, 38.0])
    }

    @Test func eliminationTestCountsDownFourteenDays() throws {
        let test = EliminationTest(triggerID: "NIGHTSHADES", startedAt: try #require(IsoDate.parse("2027-01-01T20:00:00Z")))
        let start = calendar.date(from: DateComponents(year: 2027, month: 1, day: 1))!
        func later(_ days: Int) -> Date { calendar.date(byAdding: .day, value: days, to: start)! }
        #expect(test.dayNumber(today: start, calendar: calendar) == 1)
        #expect(test.daysLeft(today: start, calendar: calendar) == 14)
        #expect(test.daysLeft(today: later(2), calendar: calendar) == 12)
        #expect(test.daysLeft(today: later(13), calendar: calendar) == 1)
        #expect(test.daysLeft(today: later(14), calendar: calendar) == 0)
        #expect(test.isComplete(today: later(14), calendar: calendar))
        #expect(!test.isComplete(today: later(13), calendar: calendar))
    }

    @Test func reintroductionOutcomeFollowsTheTestState() throws {
        let test = EliminationTest(triggerID: "NIGHTSHADES", startedAt: try #require(IsoDate.parse("2027-01-01T20:00:00Z")))
        let start = calendar.date(from: DateComponents(year: 2027, month: 1, day: 1))!
        func later(_ days: Int) -> Date { calendar.date(byAdding: .day, value: days, to: start)! }
        // Running: no outcome asked for, none accepted.
        #expect(!test.awaitsOutcome(today: later(4), calendar: calendar))
        #expect(test.withOutcome(.tolerated, today: later(4), calendar: calendar) == nil)
        // Completed: asks, then keeps the answer.
        #expect(test.awaitsOutcome(today: later(14), calendar: calendar))
        let done = try #require(test.withOutcome(.mildReaction, today: later(14), calendar: calendar))
        #expect(done.reintroduction == .mildReaction)
        #expect(!done.awaitsOutcome(today: later(14), calendar: calendar))
        // Stopped early: finished on that day, asks for the outcome, and a second stop keeps the first time.
        let stopped = test.stoppedEarly(now: later(3), calendar: calendar)
        #expect(stopped.stoppedAt == later(3))
        #expect(stopped.awaitsOutcome(today: later(3), calendar: calendar))
        #expect(stopped.stoppedEarly(now: later(4), calendar: calendar).stoppedAt == later(3))
        #expect(test.stoppedEarly(now: later(20), calendar: calendar).stoppedAt == nil)
        #expect(ReintroductionOutcome.allCases.map(\.label) == ["Tolerated", "Mild reaction", "Trigger confirmed"])
    }

    @Test func eliminationTestsSavedBeforeOutcomesStillLoad() throws {
        let old = #"{"triggerID":"GLUTEN","startedAt":"2027-01-01T20:00:00Z","durationDays":14}"#
        let back = try IsoDate.decoder().decode(EliminationTest.self, from: Data(old.utf8))
        #expect(back.stoppedAt == nil)
        #expect(back.reintroduction == nil)
    }

    @Test func fhirBundleHoldsObservationsAndQuestionnaireResponses() throws {
        let cohort = try loadCohort()
        let bundle = FhirExport.bundle(
            checkIns: cohort.checkIns, rapid3: cohort.rapid3, promis: cohort.promis,
            generatedAt: try #require(IsoDate.parse("2027-01-15T10:00:00Z"))
        )
        let root = try #require(try JSONSerialization.jsonObject(with: Data(bundle.utf8)) as? [String: Any])
        #expect(root["resourceType"] as? String == "Bundle")
        let entries = try #require(root["entry"] as? [[String: Any]])
        let resources = entries.compactMap { $0["resource"] as? [String: Any] }
        let types = Dictionary(grouping: resources) { $0["resourceType"] as? String ?? "" }
        // 30 RAPID3, 30 CRP + 30 ESR, 30 PROMIS-29.
        #expect(types["Observation"]?.count == 90)
        #expect(types["QuestionnaireResponse"]?.count == 30)
        #expect(bundle.contains("\"90028-2\""))
        #expect(bundle.contains("\"1988-5\""))
        #expect(bundle.contains("\"4537-7\""))
        #expect(bundle.contains("http://loinc.org/q/75418-4"))
        #expect(!bundle.contains("71969-0"))
        #expect(bundle.contains("Patient/deidentified"))
    }

    @Test func clinicianBriefLeadsWithNightshadesAndNotesTheTwoSleepFlares() throws {
        let cohort = try loadCohort()
        let brief = ClinicianBrief.build(
            condition: cohort.condition, attribution: analyze(cohort), checkIns: cohort.checkIns,
            rapid3: cohort.rapid3, promis: cohort.promis, calendar: calendar,
            now: try #require(IsoDate.parse("2027-01-15T10:00:00Z"))
        )
        #expect(brief.triggers.first?.name == "Nightshades")
        #expect(brief.triggers.allSatisfy { $0.name != "Dairy" && $0.name != "Gluten" })
        #expect(brief.confounderNotes.count == 2)
        #expect(brief.confounderNotes.first?.contains("sleep under 5.5 h") == true)
        #expect(brief.rapid3 != nil)
        #expect(brief.promis != nil)
        #expect(brief.latestCrp != nil)
        #expect(ClinicalCodes.rapid3 == "90028-2")
        #expect(ClinicalCodes.promisPanel == "75418-4")
    }

    @Test func clinicianBriefRendersAsOnePagePDF() throws {
        let cohort = try loadCohort()
        let brief = ClinicianBrief.build(
            condition: cohort.condition, attribution: analyze(cohort), checkIns: cohort.checkIns,
            rapid3: cohort.rapid3, promis: cohort.promis, calendar: calendar
        )
        let data = ClinicianBriefPDF.data(for: brief, calendar: calendar)
        #expect(data.count > 1000)
        #expect(String(decoding: data.prefix(5), as: UTF8.self) == "%PDF-")
    }
}
