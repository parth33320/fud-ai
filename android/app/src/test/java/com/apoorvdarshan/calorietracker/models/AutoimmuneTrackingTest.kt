package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class AutoimmuneTrackingTest {
    // ---- RAPID3 ----

    @Test
    fun functionScoreIsTheItemSumOverThree() {
        assertEquals(0.0, Rapid3.functionScore(List(10) { 0 }), 0.0)
        assertEquals(10.0, Rapid3.functionScore(List(10) { 3 }), 0.0)
        // 15 / 3
        assertEquals(5.0, Rapid3.functionScore(listOf(3, 3, 3, 3, 3, 0, 0, 0, 0, 0)), 0.0)
        // 10 / 3 = 3.33, kept to one decimal
        assertEquals(3.3, Rapid3.functionScore(listOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1)), 0.0)
    }

    @Test
    fun rapid3ScoreAddsFunctionPainAndGlobal() {
        assertEquals(18.0, Rapid3.score(5.0, 6.0, 7.0), 0.0)
        assertEquals(30.0, Rapid3.score(10.0, 10.0, 10.0), 0.0)
        assertEquals(0.0, Rapid3.score(0.0, 0.0, 0.0), 0.0)
    }

    @Test
    fun rapid3CategoriesFollowTheCutPoints() {
        assertEquals(Rapid3.Category.REMISSION, Rapid3.category(3.0))
        assertEquals(Rapid3.Category.LOW, Rapid3.category(3.1))
        assertEquals(Rapid3.Category.LOW, Rapid3.category(6.0))
        assertEquals(Rapid3.Category.MODERATE, Rapid3.category(6.1))
        assertEquals(Rapid3.Category.MODERATE, Rapid3.category(12.0))
        assertEquals(Rapid3.Category.HIGH, Rapid3.category(12.1))
    }

    @Test
    fun rapid3EntryBuildsFromAnswersAndMarksFlare() {
        val entry = Rapid3.entry(List(10) { 2 }, pain = 6.0, global = 5.0) // function 20/3 = 6.7
        assertEquals(6.7, entry.physicalFunction, 0.0)
        assertEquals(17.7, entry.score, 0.0)
        assertTrue(entry.isFlare)
        assertFalse(Rapid3.entry(List(10) { 0 }, 2.0, 2.0).isFlare)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rapid3RejectsWrongItemCount() {
        Rapid3.functionScore(listOf(1, 2, 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rapid3RejectsOutOfRangeItem() {
        Rapid3.functionScore(List(10) { 4 })
    }

    // ---- PROMIS-29 ----

    @Test
    fun rawSumAddsTheFourItems() {
        assertEquals(10, Promis29.rawSum(Promis29.Domain.FATIGUE, listOf(1, 2, 3, 4)))
        assertEquals(20, Promis29.rawSum(Promis29.Domain.PAIN_INTERFERENCE, listOf(5, 5, 5, 5)))
        assertEquals(4, Promis29.rawSum(Promis29.Domain.ANXIETY, listOf(1, 1, 1, 1)))
    }

    @Test
    fun sleepQualityAndRefreshingAreReversed() {
        // 5 and 5 (good, refreshing) count as 1 each; the two problem items count as given.
        assertEquals(1 + 1 + 1 + 1, Promis29.rawSum(Promis29.Domain.SLEEP_DISTURBANCE, listOf(5, 5, 1, 1)))
        assertEquals(5 + 5 + 5 + 5, Promis29.rawSum(Promis29.Domain.SLEEP_DISTURBANCE, listOf(1, 1, 5, 5)))
    }

    @Test
    fun tScoreIsFiftyPlusTenPerStandardDeviation() {
        // Fatigue: mean raw 8.7, SD 3.8.
        assertEquals(50.8, Promis29.tScore(Promis29.Domain.FATIGUE, 9), 0.0)
        assertEquals(58.7, Promis29.tScore(Promis29.Domain.FATIGUE, 12), 0.0)
        // Physical function: mean raw 16.5, SD 3.0. Lower raw is lower function, so a lower T.
        assertEquals(51.7, Promis29.tScore(Promis29.Domain.PHYSICAL_FUNCTION, 17), 0.0)
        assertEquals(35.0, Promis29.tScore(Promis29.Domain.PHYSICAL_FUNCTION, 12), 0.0)
    }

    @Test
    fun tScoreRisesWithRawSum() {
        Promis29.Domain.entries.forEach { domain ->
            val scores = (Promis29.RAW_MIN..Promis29.RAW_MAX).map { Promis29.tScore(domain, it) }
            assertEquals(scores.sorted(), scores)
        }
    }

    @Test
    fun worseningFollowsTheDirectionOfEachDomain() {
        // Fatigue: higher is worse.
        assertEquals(5.0, Promis29.worsening(Promis29.Domain.FATIGUE, 50.0, 55.0), 1e-9)
        // Physical function: lower is worse.
        assertEquals(6.0, Promis29.worsening(Promis29.Domain.PHYSICAL_FUNCTION, 50.0, 44.0), 1e-9)
        assertEquals(-6.0, Promis29.worsening(Promis29.Domain.PHYSICAL_FUNCTION, 50.0, 56.0), 1e-9)
    }

    @Test
    fun aFivePointWorseningIsMeaningfulAndLessIsNot() {
        assertTrue(Promis29.isMeaningfulWorsening(Promis29.Domain.FATIGUE, 50.0, 55.0))
        assertTrue(Promis29.isMeaningfulWorsening(Promis29.Domain.PHYSICAL_FUNCTION, 50.0, 44.0))
        assertFalse(Promis29.isMeaningfulWorsening(Promis29.Domain.FATIGUE, 50.0, 54.9))
        // Getting better by a lot is not a worsening.
        assertFalse(Promis29.isMeaningfulWorsening(Promis29.Domain.FATIGUE, 60.0, 50.0))
        assertFalse(Promis29.isMeaningfulWorsening(Promis29.Domain.PHYSICAL_FUNCTION, 50.0, 60.0))
    }

    @Test
    fun entryScoresEveryDomainAndComparesProfiles() {
        fun answers(value: Int) = Promis29.Domain.entries.associateWith { List(4) { value } }
        val calm = Promis29.entry(answers(2), painIntensity = 2)
        val rough = Promis29.entry(answers(4), painIntensity = 7)
        assertEquals(7, calm.tScores.size)
        assertEquals(7, calm.rawSums.size)
        assertEquals(8, calm.rawSums.getValue("FATIGUE"))
        // All answers 2 to all 4: every symptom domain worsens by far more than 5 points.
        val worse = Promis29.meaningfulWorsenings(calm, rough)
        assertTrue(Promis29.Domain.FATIGUE in worse)
        assertTrue(Promis29.Domain.ANXIETY in worse)
        // Function and participation answers rise with 4, so they improve rather than worsen.
        assertFalse(Promis29.Domain.PHYSICAL_FUNCTION in worse)
        assertFalse(Promis29.Domain.SOCIAL_ROLES in worse)
    }

    // ---- Persistence format ----

    @Test
    fun timestampsAreStoredAsIsoText() {
        val entry = SymptomCheckIn(
            timestamp = Instant.parse("2026-12-01T08:00:00Z"),
            jointPain = 7, fatigue = 8, gutSymptoms = 3, crpMgL = 9.5
        )
        val text = Json.encodeToString(SymptomCheckIn.serializer(), entry)
        assertTrue(text, text.contains("\"2026-12-01T08:00:00Z\""))
        val back = Json.decodeFromString(SymptomCheckIn.serializer(), text)
        assertEquals(entry, back)
        assertNull(back.esrMmHr)
        assertTrue(back.isPainFlare)
    }

    @Test
    fun timeWithoutZoneIsReadInTheDeviceZone() {
        val parsed = IsoInstantSerializer.parseIso("2026-12-01T09:00:00")
        val expected = java.time.LocalDateTime.of(2026, 12, 1, 9, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant()
        assertEquals(expected, parsed)
    }

    @Test
    fun conditionsRoundTripThroughTheirKey() {
        assertEquals(7, AutoimmuneCondition.entries.size)
        AutoimmuneCondition.entries.forEach {
            assertEquals(it, AutoimmuneCondition.fromKey(it.storageKey))
        }
        assertNull(AutoimmuneCondition.fromKey("UNKNOWN"))
        assertNull(AutoimmuneCondition.fromKey(null))
    }

    // ---- Voice check-in ----

    @Test
    fun voiceCheckInReadsDigitsAndWords() {
        val heard = VoiceCheckInParser.parse("Joint pain six, fatigue 7, gut 2")
        assertEquals(6, heard.jointPain)
        assertEquals(7, heard.fatigue)
        assertEquals(2, heard.gut)
    }

    @Test
    fun voiceCheckInReadsLooserPhrasing() {
        val heard = VoiceCheckInParser.parse("my tiredness is ten and my stomach is at three")
        assertNull(heard.jointPain)
        assertEquals(10, heard.fatigue)
        assertEquals(3, heard.gut)
    }

    @Test
    fun voiceCheckInIgnoresNoiseAndOutOfRangeNumbers() {
        assertTrue(VoiceCheckInParser.parse("hello there").isEmpty)
        assertNull(VoiceCheckInParser.parse("pain 11").jointPain)
    }

    // ---- Condition symptom tags ----

    private fun labels(condition: AutoimmuneCondition) = condition.symptomTags.map { it.label }

    @Test
    fun everyConditionHasItsOwnQuickSymptomTags() {
        assertEquals(listOf("Morning stiffness >30m", "Swollen joints"), labels(AutoimmuneCondition.RHEUMATOID_ARTHRITIS))
        assertEquals(listOf("Malar rash", "Photosensitivity", "Mouth ulcers"), labels(AutoimmuneCondition.LUPUS))
        assertEquals(listOf("Stool urgency", "Cramping"), labels(AutoimmuneCondition.IBD))
        assertEquals(listOf("Dry eyes", "Dry mouth"), labels(AutoimmuneCondition.SJOGRENS))
        assertEquals(listOf("Raynaud's flare", "Skin tightness"), labels(AutoimmuneCondition.SYSTEMIC_SCLEROSIS))
        assertEquals(listOf("Bulbar/eye weakness", "Shortness of breath"), labels(AutoimmuneCondition.MYASTHENIA_GRAVIS))
        assertEquals(listOf("Brain fog", "Cold intolerance"), labels(AutoimmuneCondition.HASHIMOTOS))
    }

    @Test
    fun noTagBelongsToTwoConditionsAndEveryTagRoundTripsThroughItsKey() {
        val all = AutoimmuneCondition.entries.flatMap { it.symptomTags }
        assertEquals(all.size, all.toSet().size)
        assertEquals(ConditionSymptomTag.entries.toSet(), all.toSet())
        ConditionSymptomTag.entries.forEach { assertEquals(it, ConditionSymptomTag.fromKey(it.key)) }
        assertNull(ConditionSymptomTag.fromKey("NOT_A_TAG"))
    }

    @Test
    fun checkInTagsAreStoredAsKeysAndDefaultToNone() {
        val entry = SymptomCheckIn(
            timestamp = Instant.parse("2026-12-01T08:00:00Z"), jointPain = 4, fatigue = 2, gutSymptoms = 1,
            conditionTags = listOf(ConditionSymptomTag.MALAR_RASH.key, ConditionSymptomTag.MOUTH_ULCERS.key)
        )
        val text = Json.encodeToString(SymptomCheckIn.serializer(), entry)
        assertTrue(text, text.contains("\"conditionTags\":[\"MALAR_RASH\",\"MOUTH_ULCERS\"]"))
        assertEquals(entry, Json.decodeFromString(SymptomCheckIn.serializer(), text))
        assertTrue(SymptomCheckIn(jointPain = 0, fatigue = 0, gutSymptoms = 0).conditionTags.isEmpty())
    }

    @Test
    fun checkInsSavedBeforeTagsExistedStillLoad() {
        val old = """{"id":"3f1c2a4e-9b7d-4c2e-8a1f-2b3c4d5e6f70","timestamp":"2026-12-01T08:00:00Z",""" +
            """"jointPain":7,"fatigue":5,"gutSymptoms":2,"crpMgL":9.5}"""
        val back = Json.decodeFromString(SymptomCheckIn.serializer(), old)
        assertEquals(7, back.jointPain)
        assertTrue(back.conditionTags.isEmpty())
    }

    @Test
    fun clinicianBriefListsTheMostReportedTagsFirst() {
        val start = Instant.parse("2027-01-01T08:00:00Z")
        fun day(n: Long, vararg tags: ConditionSymptomTag) = SymptomCheckIn(
            timestamp = start.plusSeconds(n * 86_400), jointPain = 3, fatigue = 3, gutSymptoms = 0,
            conditionTags = tags.map { it.key }
        )
        val checkIns = listOf(
            day(0, ConditionSymptomTag.MORNING_STIFFNESS, ConditionSymptomTag.SWOLLEN_JOINTS),
            day(1, ConditionSymptomTag.MORNING_STIFFNESS),
            day(2, ConditionSymptomTag.MORNING_STIFFNESS, ConditionSymptomTag.BRAIN_FOG),
            day(3, ConditionSymptomTag.SWOLLEN_JOINTS),
            day(4, ConditionSymptomTag.DRY_EYES),
            day(5)
        ).map { it.copy(conditionTags = it.conditionTags + "RETIRED_TAG") }
        val zone = java.time.ZoneOffset.UTC
        val attribution = com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine
            .analyze(emptyList(), checkIns, emptyList(), emptyList(), zone)
        val brief = com.apoorvdarshan.calorietracker.services.insights.ClinicianBrief
            .build(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, attribution, checkIns, emptyList(), emptyList(), zone, start)
        // Top three by days reported; a tag that no longer exists is left out. Ties keep the tag order.
        assertEquals(
            listOf("Morning stiffness >30m" to 3, "Swollen joints" to 2, "Dry eyes" to 1),
            brief.topConditionTags.map { it.label to it.days }
        )
    }

    @Test
    fun aBriefWithoutTaggedCheckInsHasNoTagSummary() {
        val checkIns = listOf(SymptomCheckIn(jointPain = 2, fatigue = 2, gutSymptoms = 2))
        val attribution = com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine
            .analyze(emptyList(), checkIns, emptyList(), emptyList())
        val brief = com.apoorvdarshan.calorietracker.services.insights.ClinicianBrief
            .build(null, attribution, checkIns, emptyList(), emptyList())
        assertTrue(brief.topConditionTags.isEmpty())
    }

    // ---- Live flare badge ----

    @Test
    fun jointPainReadsAsAFlareDayFromSix() {
        assertEquals("5 / 10", SymptomCheckIn.painReading(5))
        assertEquals("6 / 10 · Flare day", SymptomCheckIn.painReading(6))
        assertEquals("10 / 10 · Flare day", SymptomCheckIn.painReading(10))
        assertEquals("0 / 10", SymptomCheckIn.painReading(0))
    }
}
