import Foundation
import Testing
@testable import calorietracker

/// The vectors mirror Android's AutoimmuneTrackingTest.kt, so both apps score the same answers the same way.
struct AutoimmuneTrackingTests {
    // MARK: - RAPID3

    @Test func functionScoreIsTheItemSumOverThree() {
        #expect(Rapid3.functionScore(Array(repeating: 0, count: 10)) == 0.0)
        #expect(Rapid3.functionScore(Array(repeating: 3, count: 10)) == 10.0)
        // 15 / 3
        #expect(Rapid3.functionScore([3, 3, 3, 3, 3, 0, 0, 0, 0, 0]) == 5.0)
        // 10 / 3 = 3.33, kept to one decimal
        #expect(Rapid3.functionScore(Array(repeating: 1, count: 10)) == 3.3)
    }

    @Test func rapid3ScoreAddsFunctionPainAndGlobal() {
        #expect(Rapid3.score(functionScore: 5.0, pain: 6.0, global: 7.0) == 18.0)
        #expect(Rapid3.score(functionScore: 10.0, pain: 10.0, global: 10.0) == 30.0)
        #expect(Rapid3.score(functionScore: 0.0, pain: 0.0, global: 0.0) == 0.0)
    }

    @Test func rapid3CategoriesFollowTheCutPoints() {
        #expect(Rapid3.category(3.0) == .remission)
        #expect(Rapid3.category(3.1) == .low)
        #expect(Rapid3.category(6.0) == .low)
        #expect(Rapid3.category(6.1) == .moderate)
        #expect(Rapid3.category(12.0) == .moderate)
        #expect(Rapid3.category(12.1) == .high)
    }

    @Test func rapid3EntryBuildsFromAnswersAndMarksFlare() {
        let entry = Rapid3.entry(functionItems: Array(repeating: 2, count: 10), pain: 6.0, global: 5.0) // function 20/3 = 6.7
        #expect(entry?.physicalFunction == 6.7)
        #expect(entry?.score == 17.7)
        #expect(entry?.isFlare == true)
        #expect(Rapid3.entry(functionItems: Array(repeating: 0, count: 10), pain: 2.0, global: 2.0)?.isFlare == false)
    }

    @Test func rapid3RejectsWrongItemsInsteadOfThrowing() {
        #expect(Rapid3.functionScore([1, 2, 3]) == nil)
        #expect(Rapid3.functionScore(Array(repeating: 4, count: 10)) == nil)
        #expect(Rapid3.score(functionScore: 11, pain: 0, global: 0) == nil)
    }

    // MARK: - PROMIS-29

    @Test func rawSumAddsTheFourItems() {
        #expect(Promis29.rawSum(.fatigue, answers: [1, 2, 3, 4]) == 10)
        #expect(Promis29.rawSum(.painInterference, answers: [5, 5, 5, 5]) == 20)
        #expect(Promis29.rawSum(.anxiety, answers: [1, 1, 1, 1]) == 4)
    }

    @Test func sleepQualityAndRefreshingAreReversed() {
        // 5 and 5 (good, refreshing) count as 1 each; the two problem items count as given.
        #expect(Promis29.rawSum(.sleepDisturbance, answers: [5, 5, 1, 1]) == 4)
        #expect(Promis29.rawSum(.sleepDisturbance, answers: [1, 1, 5, 5]) == 20)
    }

    @Test func tScoreIsFiftyPlusTenPerStandardDeviation() {
        // Fatigue: mean raw 8.7, SD 3.8.
        #expect(Promis29.tScore(.fatigue, rawSum: 9) == 50.8)
        #expect(Promis29.tScore(.fatigue, rawSum: 12) == 58.7)
        // Physical function: mean raw 16.5, SD 3.0. Lower raw is lower function, so a lower T.
        #expect(Promis29.tScore(.physicalFunction, rawSum: 17) == 51.7)
        #expect(Promis29.tScore(.physicalFunction, rawSum: 12) == 35.0)
    }

    @Test func tScoreRisesWithRawSum() {
        for domain in Promis29.Domain.allCases {
            let scores = (Promis29.rawMin...Promis29.rawMax).compactMap { Promis29.tScore(domain, rawSum: $0) }
            #expect(scores == scores.sorted())
        }
    }

    @Test func worseningFollowsTheDirectionOfEachDomain() {
        #expect(abs(Promis29.worsening(.fatigue, previous: 50, current: 55) - 5.0) < 1e-9)
        #expect(abs(Promis29.worsening(.physicalFunction, previous: 50, current: 44) - 6.0) < 1e-9)
        #expect(abs(Promis29.worsening(.physicalFunction, previous: 50, current: 56) + 6.0) < 1e-9)
    }

    @Test func aFivePointWorseningIsMeaningfulAndLessIsNot() {
        #expect(Promis29.isMeaningfulWorsening(.fatigue, previous: 50, current: 55))
        #expect(Promis29.isMeaningfulWorsening(.physicalFunction, previous: 50, current: 44))
        #expect(!Promis29.isMeaningfulWorsening(.fatigue, previous: 50, current: 54.9))
        #expect(!Promis29.isMeaningfulWorsening(.fatigue, previous: 60, current: 50))
        #expect(!Promis29.isMeaningfulWorsening(.physicalFunction, previous: 50, current: 60))
    }

    @Test func entryScoresEveryDomainAndComparesProfiles() throws {
        func answers(_ value: Int) -> [Promis29.Domain: [Int]] {
            Dictionary(uniqueKeysWithValues: Promis29.Domain.allCases.map { ($0, Array(repeating: value, count: 4)) })
        }
        let calm = try #require(Promis29.entry(answers: answers(2), painIntensity: 2))
        let rough = try #require(Promis29.entry(answers: answers(4), painIntensity: 7))
        #expect(calm.tScores.count == 7)
        #expect(calm.rawSums.count == 7)
        #expect(calm.rawSums["FATIGUE"] == 8)
        let worse = Promis29.meaningfulWorsenings(previous: calm, current: rough)
        #expect(worse.contains(.fatigue))
        #expect(worse.contains(.anxiety))
        // Function and participation answers rise with 4, so they improve rather than worsen.
        #expect(!worse.contains(.physicalFunction))
        #expect(!worse.contains(.socialRoles))
    }

    // MARK: - Formats and ids

    @Test func timestampsAreStoredAsIsoText() throws {
        let when = try #require(IsoDate.parse("2026-12-01T08:00:00Z"))
        let entry = SymptomCheckIn(timestamp: when, jointPain: 7, fatigue: 8, gutSymptoms: 3, crpMgL: 9.5)
        let data = try IsoDate.encoder().encode(entry)
        let text = String(decoding: data, as: UTF8.self)
        #expect(text.contains("\"2026-12-01T08:00:00Z\""))
        let back = try IsoDate.decoder().decode(SymptomCheckIn.self, from: data)
        #expect(back == entry)
        #expect(back.esrMmHr == nil)
        #expect(back.isPainFlare)
    }

    @Test func timeWithoutZoneIsReadInTheCalendarZone() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "America/New_York"))
        let parsed = try #require(IsoDate.parse("2026-12-01T09:00:00", calendar: calendar))
        #expect(parsed == IsoDate.parse("2026-12-01T14:00:00Z"))
        // Fractional seconds, as Kotlin prints some instants.
        #expect(IsoDate.parse("2026-12-01T08:00:00.500Z") != nil)
    }

    @Test func conditionsRoundTripThroughTheirKey() {
        #expect(AutoimmuneCondition.allCases.count == 7)
        for condition in AutoimmuneCondition.allCases {
            #expect(AutoimmuneCondition.from(key: condition.rawValue) == condition)
        }
        #expect(AutoimmuneCondition.from(key: "UNKNOWN") == nil)
        #expect(AutoimmuneCondition.from(key: nil) == nil)
    }

    /// The same names give the same ids on Android (`UUID.nameUUIDFromBytes`).
    @Test func demoIdsMatchAndroids() {
        #expect(NameUUID.make("fudai-demo-meal-1-0").uuidString.lowercased() == "d1a4024e-2d8a-356e-a4b9-d9a12a9d6224")
        #expect(NameUUID.make("fudai-demo-checkin-30-0").uuidString.lowercased() == "bfa02a71-0769-3f79-8570-9749a7f8172c")
        #expect(NameUUID.make("fudai-demo-rapid3-9-0").uuidString.lowercased() == "5bd4c20d-7347-3c95-90b1-41ff3de67e0b")
    }

    @Test func roundingMatchesKotlin() {
        #expect(roundHalfUp(2.5) == 3)
        #expect(roundHalfUp(-2.5) == -2)
        #expect(roundHalfUp(-21.0) == -21)
        #expect(roundToTenth(20.0 / 3.0) == 6.7)
    }

    // MARK: - Voice check-in

    @Test func voiceCheckInReadsDigitsAndWords() {
        let heard = VoiceCheckInParser.parse("Joint pain six, fatigue 7, gut 2")
        #expect(heard.jointPain == 6)
        #expect(heard.fatigue == 7)
        #expect(heard.gut == 2)
    }

    @Test func voiceCheckInReadsLooserPhrasing() {
        let heard = VoiceCheckInParser.parse("my tiredness is ten and my stomach is at three")
        #expect(heard.jointPain == nil)
        #expect(heard.fatigue == 10)
        #expect(heard.gut == 3)
    }

    @Test func voiceCheckInIgnoresNoiseAndOutOfRangeNumbers() {
        #expect(VoiceCheckInParser.parse("hello there").isEmpty)
        #expect(VoiceCheckInParser.parse("pain 11").jointPain == nil)
    }

    // MARK: - Condition symptom tags (mirrors Android AutoimmuneTrackingTest)

    @Test func everyConditionHasItsOwnQuickSymptomTags() {
        func labels(_ c: AutoimmuneCondition) -> [String] { c.symptomTags.map(\.label) }
        #expect(labels(.rheumatoidArthritis) == ["Morning stiffness >30m", "Swollen joints"])
        #expect(labels(.lupus) == ["Malar rash", "Photosensitivity", "Mouth ulcers"])
        #expect(labels(.ibd) == ["Stool urgency", "Cramping"])
        #expect(labels(.sjogrens) == ["Dry eyes", "Dry mouth"])
        #expect(labels(.systemicSclerosis) == ["Raynaud's flare", "Skin tightness"])
        #expect(labels(.myastheniaGravis) == ["Bulbar/eye weakness", "Shortness of breath"])
        #expect(labels(.hashimotos) == ["Brain fog", "Cold intolerance"])
        ConditionSymptomTag.allCases.forEach { #expect(ConditionSymptomTag.from(key: $0.key) == $0) }
        #expect(ConditionSymptomTag.from(key: "NOT_A_TAG") == nil)
    }

    @Test func checkInTagsAreStoredAsKeysAndOlderCheckInsStillLoad() throws {
        let when = try #require(IsoDate.parse("2026-12-01T08:00:00Z"))
        let entry = SymptomCheckIn(timestamp: when, jointPain: 4, fatigue: 2, gutSymptoms: 1, conditionTags: ["MALAR_RASH", "MOUTH_ULCERS"])
        let data = try IsoDate.encoder().encode(entry)
        #expect(try IsoDate.decoder().decode(SymptomCheckIn.self, from: data) == entry)

        let old = #"{"id":"3F1C2A4E-9B7D-4C2E-8A1F-2B3C4D5E6F70","timestamp":"2026-12-01T08:00:00Z","jointPain":7,"fatigue":5,"gutSymptoms":2,"crpMgL":9.5}"#
        let back = try IsoDate.decoder().decode(SymptomCheckIn.self, from: Data(old.utf8))
        #expect(back.jointPain == 7)
        #expect(back.conditionTags.isEmpty)
    }

    @Test func clinicianBriefListsTheMostReportedTagsFirst() throws {
        let start = try #require(IsoDate.parse("2027-01-01T08:00:00Z"))
        func day(_ n: Int, _ tags: [ConditionSymptomTag]) -> SymptomCheckIn {
            SymptomCheckIn(timestamp: start.addingTimeInterval(Double(n) * 86_400), jointPain: 3, fatigue: 3, gutSymptoms: 0,
                           conditionTags: tags.map(\.key) + ["RETIRED_TAG"])
        }
        let checkIns = [
            day(0, [.morningStiffness, .swollenJoints]), day(1, [.morningStiffness]),
            day(2, [.morningStiffness, .brainFog]), day(3, [.swollenJoints]), day(4, [.dryEyes]), day(5, [])
        ]
        let top = ClinicianBrief.topTags(checkIns)
        #expect(top.map(\.label) == ["Morning stiffness >30m", "Swollen joints", "Dry eyes"])
        #expect(top.map(\.days) == [3, 2, 1])
    }

    @Test func jointPainReadsAsAFlareDayFromSix() {
        #expect(SymptomCheckIn.painReading(5) == "5 / 10")
        #expect(SymptomCheckIn.painReading(6) == "6 / 10 · Flare day")
    }
}
