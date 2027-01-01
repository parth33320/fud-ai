package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.EliminationTest
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.ReintroductionOutcome
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import com.apoorvdarshan.calorietracker.services.health.BiometricBaselineEngine
import com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine.Verdict
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TriggerAttributionEngineTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2027, 1, 15)
    private val text = File("src/main/assets/synthetic_patient_cohort.json").readText()
    private val cohort = SyntheticCohort.parse(text, today, zone)

    private fun analyze(withBiometrics: Boolean = true) = TriggerAttributionEngine.analyze(
        cohort.meals.map { it.toTriggerMeal() },
        cohort.checkIns,
        cohort.rapid3,
        if (withBiometrics) cohort.biometrics else emptyList(),
        zone
    )

    private fun stats(id: String, result: TriggerAttributionEngine.Result = analyze()) =
        result.triggers.first { it.id == id }

    // ---- Loader ----

    @Test
    fun cohortIsShiftedSoDayThirtyIsToday() {
        assertEquals(30, cohort.checkIns.size)
        assertEquals(today, cohort.checkIns.last().timestamp.atZone(zone).toLocalDate())
        assertEquals(today.minusDays(29), cohort.checkIns.first().timestamp.atZone(zone).toLocalDate())
        // The last day's meals are today too, at their original times of day.
        val lastMeals = cohort.meals.filter { it.timestamp.atZone(zone).toLocalDate() == today }
        assertEquals(listOf(9, 13, 19), lastMeals.map { it.timestamp.atZone(zone).hour }.sorted())
        assertEquals(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, cohort.condition)
        assertEquals(listOf(9, 21), cohort.confounderDays)
    }

    @Test
    fun loadingTwiceUsesTheSameIdsWhateverTheDate() {
        val later = SyntheticCohort.parse(text, today.plusDays(40), zone)
        assertEquals(cohort.foodIds, later.foodIds)
        assertEquals(cohort.checkInIds, later.checkInIds)
        assertEquals(90, cohort.foodIds.size)
        assertEquals(30, cohort.rapid3Ids.size)
        assertEquals(30, cohort.promisIds.size)
    }

    @Test
    fun cohortMealsCarryTheirTriggerFlags() {
        val flagged = cohort.meals.filter { it.triggerFlags.isNotEmpty() }
        assertEquals(5, flagged.count { "NIGHTSHADES" in it.triggerFlags })
        assertEquals(5, flagged.count { "DAIRY" in it.triggerFlags })
        assertEquals(4, flagged.count { "GLUTEN" in it.triggerFlags })
    }

    @Test
    fun todayIsAnEarlyFlareWatchDay() {
        val assessment = BiometricBaselineEngine.assess(cohort.biometrics, today, zone)!!
        assertTrue(assessment.summary(), assessment.isProdrome)
    }

    // ---- Attribution ----

    @Test
    fun nightshadesIsIsolatedAsTheTopTriggerAtAboutEightyFivePercentToNinety() {
        val result = analyze()
        assertEquals("NIGHTSHADES", result.ranked.first().id)
        assertEquals("NIGHTSHADES", result.top!!.id)
        val nightshades = stats("NIGHTSHADES", result)
        assertEquals(Verdict.LIKELY_TRIGGER, nightshades.verdict)
        assertTrue("confidence ${nightshades.confidence}", nightshades.confidence in 85.0..90.0)
        assertTrue(nightshades.riskRatio!! > 3.0)
    }

    @Test
    fun dairyAndGlutenAreClearedAsSafe() {
        val result = analyze()
        assertEquals(Verdict.SAFE, stats("DAIRY", result).verdict)
        assertEquals(Verdict.SAFE, stats("GLUTEN", result).verdict)
        assertTrue(stats("DAIRY", result).confidence < TriggerAttributionEngine.POSSIBLE_CONFIDENCE)
        assertEquals(0.0, stats("GLUTEN", result).confidence, 0.0)
        assertEquals(0, stats("GLUTEN", result).exposedFlareDays)
    }

    @Test
    fun foodsThatWereNeverEatenAreNotTested() {
        val result = analyze()
        listOf("ADDED_SUGAR", "SEED_OILS", "EMULSIFIERS", "HIGH_FODMAP", "ALCOHOL").forEach {
            assertEquals(Verdict.NOT_TESTED, stats(it, result).verdict)
        }
        assertEquals(setOf("NIGHTSHADES", "DAIRY", "GLUTEN"), result.ranked.map { it.id }.toSet())
    }

    @Test
    fun confoundedFlareDaysCountSixtyPercentAndShowTheBadge() {
        val result = analyze()
        // Days 9 and 21 are the two sleep flares.
        val badge = "Confounder Adjusted (Sleep < 5.5h)"
        assertEquals(badge, result.days[8].confounderBadge)
        assertEquals(badge, result.days[20].confounderBadge)
        assertEquals(0.6, result.days[8].weight, 0.0)
        assertEquals(0.6, result.days[20].weight, 0.0)
        // The other flare days (food, with a trigger meal before them) are not discounted.
        result.days.filterIndexed { i, d -> d.isFlare && i != 8 && i != 20 }.forEach {
            assertNull(it.date.toString(), it.confounderBadge)
            assertEquals(1.0, it.weight, 0.0)
        }
        assertEquals(2, result.days.count { it.confounderBadge != null })
    }

    @Test
    fun theDiscountChangesTheNightshadeRateAsWeighted() {
        val discounted = stats("NIGHTSHADES")
        val plain = stats("NIGHTSHADES", analyze(withBiometrics = false))
        // Six flare days; five followed nightshades, one of those (Day 21) was a sleep flare.
        assertEquals(6, discounted.flareDays)
        assertEquals(5, discounted.exposedFlareDays)
        assertEquals(5.0 / 6.0, plain.flareExposureRate, 1e-9)
        assertEquals(4.6 / 5.2, discounted.flareExposureRate, 1e-9)
        assertEquals(listOf(today.minusDays(9)), discounted.adjustedDates)
        assertTrue(discounted.confounderAdjusted)
        assertFalse(plain.confounderAdjusted)
    }

    @Test
    fun aConfoundedExposedFlareDayCountsSixtyPercentOfAnUnconfoundedOne() {
        // One calm day and two flare days, both exposed. Make the second flare day a short-sleep day.
        val start = Instant.parse("2027-01-01T08:00:00Z")
        fun at(day: Long) = start.plusSeconds(day * 86400)
        val meals = listOf(
            TriggerMeal(start.minusSeconds(3600), emptyList()),
            TriggerMeal(at(3).minusSeconds(40 * 3600), listOf("DAIRY")),
            TriggerMeal(at(5).minusSeconds(40 * 3600), listOf("DAIRY"))
        )
        fun checkIn(day: Long, pain: Int) = SymptomCheckIn(timestamp = at(day), jointPain = pain, fatigue = 1, gutSymptoms = 1)
        val checkIns = listOf(checkIn(3, 7), checkIn(5, 7), checkIn(6, 1), checkIn(7, 1))
        fun bio(day: Long, sleep: Double) = com.apoorvdarshan.calorietracker.models.DailyBiometrics(
            measuredAt = at(day).minusSeconds(3600), hrvRmssdMs = 60.0, restingHrBpm = 60.0, sleepHours = sleep
        )
        val biometrics = (0L..7L).map { bio(it, if (it == 5L) 4.5 else 7.5) }
        val result = TriggerAttributionEngine.analyze(meals, checkIns, emptyList(), biometrics, zone)
        val flare = result.days.filter { it.isFlare }
        assertEquals(listOf(1.0, 0.6), flare.map { it.weight })
        val dairy = result.triggers.first { it.id == "DAIRY" }
        // Both flare days exposed: (1.0 + 0.6) / (1.0 + 0.6) = 1.0. Calm day 6 is exposed by the day-5 meal (64 hours back), day 7 is not.
        assertEquals(1.0, dairy.flareExposureRate, 1e-9)
        assertEquals(0.5, dairy.calmExposureRate, 1e-9)
    }

    // ---- Flare definition and lag ----

    @Test
    fun aFlareDayIsPainSixOrRapid3TwelveOrMore() {
        val t = Instant.parse("2027-01-01T08:00:00Z")
        fun check(pain: Int) = SymptomCheckIn(timestamp = t, jointPain = pain, fatigue = 0, gutSymptoms = 0)
        fun rapid(score: Double) = Rapid3Entry(timestamp = t, physicalFunction = 0.0, pain = 0.0, globalEstimate = 0.0, score = score)
        assertTrue(TriggerAttributionEngine.isFlareDay(listOf(check(6)), emptyList()))
        assertFalse(TriggerAttributionEngine.isFlareDay(listOf(check(5)), emptyList()))
        assertTrue(TriggerAttributionEngine.isFlareDay(listOf(check(0)), listOf(rapid(12.0))))
        assertFalse(TriggerAttributionEngine.isFlareDay(listOf(check(0)), listOf(rapid(11.9))))
    }

    @Test
    fun lagMarkersAreHoursBeforeTheFlareInsideSeventyTwo() {
        val anchor = Instant.parse("2027-01-10T08:00:00Z")
        val markers = TriggerAttributionEngine.lagMarkers(
            anchor,
            listOf(
                anchor.minusSeconds(38 * 3600),
                anchor.minusSeconds(10 * 3600),
                anchor.minusSeconds(80 * 3600),
                anchor.plusSeconds(3600)
            )
        )
        assertEquals(listOf(10.0, 38.0), markers)
    }

    // ---- Elimination test ----

    @Test
    fun eliminationTestCountsDownFourteenDays() {
        val test = EliminationTest("NIGHTSHADES", Instant.parse("2027-01-01T20:00:00Z"))
        val start = LocalDate.of(2027, 1, 1)
        assertEquals(1, test.dayNumber(start, zone))
        assertEquals(14, test.daysLeft(start, zone))
        assertEquals(12, test.daysLeft(start.plusDays(2), zone))
        assertEquals(1, test.daysLeft(start.plusDays(13), zone))
        assertEquals(0, test.daysLeft(start.plusDays(14), zone))
        assertTrue(test.isComplete(start.plusDays(14), zone))
        assertFalse(test.isComplete(start.plusDays(13), zone))
    }

    @Test
    fun aRunningTestAsksForNoOutcomeAndRefusesOne() {
        val test = EliminationTest("NIGHTSHADES", Instant.parse("2027-01-01T20:00:00Z"))
        val day5 = LocalDate.of(2027, 1, 5)
        assertFalse(test.isFinished(day5, zone))
        assertFalse(test.awaitsOutcome(day5, zone))
        assertNull(test.reintroduction)
        assertThrows(IllegalStateException::class.java) {
            test.withOutcome(ReintroductionOutcome.TOLERATED, day5, zone)
        }
    }

    @Test
    fun aCompletedTestAsksForTheReintroductionOutcomeAndKeepsIt() {
        val test = EliminationTest("NIGHTSHADES", Instant.parse("2027-01-01T20:00:00Z"))
        val done = LocalDate.of(2027, 1, 15)
        assertTrue(test.isFinished(done, zone))
        assertTrue(test.awaitsOutcome(done, zone))
        val recorded = test.withOutcome(ReintroductionOutcome.MILD_REACTION, done, zone)
        assertEquals(ReintroductionOutcome.MILD_REACTION, recorded.reintroduction)
        assertFalse(recorded.awaitsOutcome(done, zone))
        // Changing your mind replaces the outcome.
        assertEquals(
            ReintroductionOutcome.TRIGGER_CONFIRMED,
            recorded.withOutcome(ReintroductionOutcome.TRIGGER_CONFIRMED, done, zone).reintroduction
        )
    }

    @Test
    fun stoppingEarlyFinishesTheTestAndAsksForTheOutcome() {
        val test = EliminationTest("DAIRY", Instant.parse("2027-01-01T20:00:00Z"))
        val day4 = LocalDate.of(2027, 1, 4)
        val stoppedAt = Instant.parse("2027-01-04T09:00:00Z")
        val stopped = test.stoppedEarly(stoppedAt)
        assertEquals(stoppedAt, stopped.stoppedAt)
        assertTrue(stopped.isStoppedEarly)
        assertTrue(stopped.isFinished(day4, zone))
        assertFalse(stopped.isComplete(day4, zone))
        assertTrue(stopped.awaitsOutcome(day4, zone))
        assertEquals(ReintroductionOutcome.TOLERATED, stopped.withOutcome(ReintroductionOutcome.TOLERATED, day4, zone).reintroduction)
        // Stopping again keeps the first stop time.
        assertEquals(stoppedAt, stopped.stoppedEarly(stoppedAt.plusSeconds(3600)).stoppedAt)
        // A test that already ran its 14 days is not marked as stopped early.
        val complete = test.stoppedEarly(Instant.parse("2027-01-20T09:00:00Z"), zone)
        assertNull(complete.stoppedAt)
    }

    @Test
    fun theOutcomeIsStoredAndOlderTestsStillLoad() {
        val json = Json { ignoreUnknownKeys = true }
        val test = EliminationTest("NIGHTSHADES", Instant.parse("2027-01-01T20:00:00Z"))
            .withOutcome(ReintroductionOutcome.TRIGGER_CONFIRMED, LocalDate.of(2027, 1, 15), zone)
        val text = json.encodeToString(EliminationTest.serializer(), test)
        assertTrue(text, text.contains("\"reintroduction\":\"TRIGGER_CONFIRMED\""))
        assertEquals(test, json.decodeFromString(EliminationTest.serializer(), text))

        val old = json.decodeFromString(EliminationTest.serializer(), """{"triggerId":"GLUTEN","startedAt":"2027-01-01T20:00:00Z"}""")
        assertNull(old.stoppedAt)
        assertNull(old.reintroduction)
        assertEquals(EliminationTest.DEFAULT_DAYS, old.durationDays)
    }

    @Test
    fun outcomesHavePlainLabels() {
        assertEquals(
            listOf("Tolerated", "Mild reaction", "Trigger confirmed"),
            ReintroductionOutcome.entries.map { it.label }
        )
    }

    // ---- Exports ----

    @Test
    fun fhirBundleHoldsObservationsAndQuestionnaireResponses() {
        val bundle = FhirExport.bundle(cohort.checkIns, cohort.rapid3, cohort.promis, Instant.parse("2027-01-15T10:00:00Z"))
        val root = Json.parseToJsonElement(bundle).jsonObject
        assertEquals("Bundle", root.getValue("resourceType").jsonPrimitive.content)
        val resources = root.getValue("entry").jsonArray.map { it.jsonObject.getValue("resource").jsonObject }
        val types = resources.groupBy { it.getValue("resourceType").jsonPrimitive.content }
        // 30 RAPID3, 30 CRP + 30 ESR, 30 PROMIS-29.
        assertEquals(90, types.getValue("Observation").size)
        assertEquals(30, types.getValue("QuestionnaireResponse").size)
        assertTrue(bundle.contains("\"90028-2\""))
        assertTrue(bundle.contains("\"1988-5\""))
        assertTrue(bundle.contains("http://loinc.org/q/75418-4"))
        assertFalse(bundle.contains("71969-0"))
        assertTrue(bundle.contains("Patient/deidentified"))
    }

    @Test
    fun clinicianBriefLeadsWithNightshadesAndNotesTheTwoSleepFlares() {
        val brief = ClinicianBrief.build(cohort.condition, analyze(), cohort.checkIns, cohort.rapid3, cohort.promis, zone, Instant.parse("2027-01-15T10:00:00Z"))
        assertEquals("Nightshades", brief.triggers.first().name)
        assertTrue(brief.triggers.none { it.name == "Dairy" || it.name == "Gluten" })
        assertEquals(2, brief.confounderNotes.size)
        assertTrue(brief.confounderNotes.first().contains("sleep under 5.5 h"))
        assertNotNull(brief.rapid3)
        assertNotNull(brief.promis)
        assertNotNull(brief.latestCrp)
        assertEquals("90028-2", ClinicalCodes.RAPID3)
        assertEquals("75418-4", ClinicalCodes.PROMIS_PANEL)
    }
}
