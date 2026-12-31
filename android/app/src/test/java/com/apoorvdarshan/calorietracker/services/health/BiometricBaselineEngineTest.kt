package com.apoorvdarshan.calorietracker.services.health

import com.apoorvdarshan.calorietracker.models.BiometricDayBuilder
import com.apoorvdarshan.calorietracker.models.BiometricSample
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import com.apoorvdarshan.calorietracker.models.SleepSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class BiometricBaselineEngineTest {
    private val zone = ZoneOffset.UTC
    private val start = LocalDate.of(2026, 12, 1)

    private fun day(offset: Int, hrv: Double?, rhr: Double?, sleep: Double? = 7.5) = DailyBiometrics(
        measuredAt = start.plusDays(offset.toLong()).atTime(7, 0).toInstant(zone),
        hrvRmssdMs = hrv, restingHrBpm = rhr, sleepHours = sleep
    )

    /** Seven steady days: HRV 60 ms, resting HR 60 bpm, 7.5 h of sleep. */
    private fun steadyWeek() = (0..6).map { day(it, 60.0, 60.0) }

    // ---- Baseline ----

    @Test
    fun baselineIsTheMedianOfTheSevenDaysBefore() {
        // HRV 50..59 over ten days. The 7 days before day 9 are days 2..8 = 52..58, median 55.
        val days = (0..9).map { day(it, 50.0 + it, 60.0 + it) }
        val baseline = BiometricBaselineEngine.baseline(days, start.plusDays(9), zone)
        assertEquals(55.0, baseline.hrvMs!!, 0.0)
        assertEquals(65.0, baseline.restingHrBpm!!, 0.0)
        assertEquals(7, baseline.daysUsed)
    }

    @Test
    fun baselineLeavesOutTheDayBeingJudgedAndOlderDays() {
        val days = steadyWeek() + day(7, 10.0, 99.0) + day(-5, 500.0, 500.0)
        val baseline = BiometricBaselineEngine.baseline(days, start.plusDays(7), zone)
        assertEquals(60.0, baseline.hrvMs!!, 0.0)
        assertEquals(60.0, baseline.restingHrBpm!!, 0.0)
    }

    @Test
    fun medianOfAnEvenCountIsTheMeanOfTheMiddleTwo() {
        val days = listOf(day(0, 40.0, 60.0), day(1, 50.0, 60.0), day(2, 60.0, 60.0), day(3, 80.0, 60.0))
        assertEquals(55.0, BiometricBaselineEngine.baseline(days, start.plusDays(4), zone).hrvMs!!, 0.0)
    }

    @Test
    fun baselineSkipsMissingReadingsPerMetric() {
        val days = listOf(day(0, 60.0, null, 8.0), day(1, null, 62.0, 6.0), day(2, 70.0, 64.0, null))
        val baseline = BiometricBaselineEngine.baseline(days, start.plusDays(3), zone)
        assertEquals(65.0, baseline.hrvMs!!, 0.0)
        assertEquals(63.0, baseline.restingHrBpm!!, 0.0)
        assertEquals(7.0, baseline.sleepHours!!, 0.0)
        assertEquals(3, baseline.daysUsed)
    }

    // ---- Prodrome ----

    @Test
    fun hrvDropOverFifteenPercentWithRhrRiseOverFiveBpmTriggers() {
        val days = steadyWeek() + day(7, 47.4, 67.0) // -21%, +7 bpm
        val result = BiometricBaselineEngine.assess(days, start.plusDays(7), zone)!!
        assertTrue(result.isProdrome)
        assertEquals(-21.0, result.hrvChangePercent!!, 1e-9)
        assertEquals(7.0, result.rhrChangeBpm!!, 1e-9)
        assertEquals("Overnight HRV -21%, RHR +7 bpm", result.summary())
    }

    @Test
    fun aNormalDayDoesNotTrigger() {
        val days = steadyWeek() + day(7, 58.0, 61.0)
        assertFalse(BiometricBaselineEngine.assess(days, start.plusDays(7), zone)!!.isProdrome)
    }

    @Test
    fun bothSignalsAreNeeded() {
        val onlyHrv = steadyWeek() + day(7, 40.0, 63.0)   // -33%, +3 bpm
        val onlyRhr = steadyWeek() + day(7, 56.0, 70.0)   // -6.7%, +10 bpm
        assertFalse(BiometricBaselineEngine.assess(onlyHrv, start.plusDays(7), zone)!!.isProdrome)
        assertFalse(BiometricBaselineEngine.assess(onlyRhr, start.plusDays(7), zone)!!.isProdrome)
    }

    @Test
    fun thresholdsAreStrict() {
        val exactly = steadyWeek() + day(7, 51.0, 65.0)   // exactly -15% and +5 bpm
        val justOver = steadyWeek() + day(7, 50.9, 65.1)
        assertFalse(BiometricBaselineEngine.assess(exactly, start.plusDays(7), zone)!!.isProdrome)
        assertTrue(BiometricBaselineEngine.assess(justOver, start.plusDays(7), zone)!!.isProdrome)
    }

    @Test
    fun withoutEnoughHistoryOrADayThereIsNoAssessment() {
        val twoDays = listOf(day(0, 60.0, 60.0), day(1, 60.0, 60.0), day(2, 40.0, 70.0))
        assertNull(BiometricBaselineEngine.assess(twoDays, start.plusDays(2), zone))
        assertNull(BiometricBaselineEngine.assess(steadyWeek(), start.plusDays(20), zone))
    }

    @Test
    fun aDayMissingHrvIsNeverAProdrome() {
        val days = steadyWeek() + day(7, null, 75.0)
        val result = BiometricBaselineEngine.assess(days, start.plusDays(7), zone)!!
        assertFalse(result.isProdrome)
        assertNull(result.hrvChangePercent)
    }

    // ---- Confounders ----

    @Test
    fun underFiveAndAHalfHoursOfSleepIsConfounded() {
        val short = steadyWeek() + day(7, 60.0, 60.0, sleep = 5.4)
        val enough = steadyWeek() + day(7, 60.0, 60.0, sleep = 5.5)
        val a = BiometricBaselineEngine.confounders(short, start.plusDays(7), emptyList(), zone)
        val b = BiometricBaselineEngine.confounders(enough, start.plusDays(7), emptyList(), zone)
        assertTrue(a.isConfoundedBySleepOrStress)
        assertTrue(a.shortSleep)
        assertFalse(b.isConfoundedBySleepOrStress)
    }

    @Test
    fun aBigHrvDropWithNoPriorTriggerMealIsStress() {
        val days = steadyWeek() + day(7, 44.0, 62.0) // -26.7%, sleep fine
        val result = BiometricBaselineEngine.confounders(days, start.plusDays(7), emptyList(), zone)
        assertTrue(result.isConfoundedBySleepOrStress)
        assertTrue(result.unexplainedHrvDrop)
        assertFalse(result.shortSleep)
    }

    @Test
    fun theSameDropAfterATriggerMealIsNotConfounded() {
        val days = steadyWeek() + day(7, 44.0, 62.0)
        val readAt = days.last().measuredAt
        val meal = readAt.minus(Duration.ofHours(30))
        val result = BiometricBaselineEngine.confounders(days, start.plusDays(7), listOf(meal), zone)
        assertFalse(result.isConfoundedBySleepOrStress)
    }

    @Test
    fun aTriggerMealOlderThanSeventyTwoHoursDoesNotExplainTheDrop() {
        val days = steadyWeek() + day(7, 44.0, 62.0)
        val old = days.last().measuredAt.minus(Duration.ofHours(80))
        assertTrue(BiometricBaselineEngine.confounders(days, start.plusDays(7), listOf(old), zone).isConfoundedBySleepOrStress)
    }

    @Test
    fun aDropOfTwentyPercentOrLessIsNotStress() {
        val days = steadyWeek() + day(7, 48.0, 62.0) // exactly -20%
        assertFalse(BiometricBaselineEngine.confounders(days, start.plusDays(7), emptyList(), zone).isConfoundedBySleepOrStress)
    }

    // ---- Timestamps ----

    @Test
    fun epochMillisAndIsoTextDescribeTheSameMoment() {
        val entry = day(0, 60.0, 60.0)
        val text = Json.encodeToString(DailyBiometrics.serializer(), entry)
        assertTrue(text, text.contains("\"2026-12-01T07:00:00Z\""))
        val back = Json.decodeFromString(DailyBiometrics.serializer(), text)
        assertEquals(entry, back)
        assertEquals(Instant.parse("2026-12-01T07:00:00Z").toEpochMilli(), back.epochMillis)
        assertEquals(start, BiometricBaselineEngine.dayOfEpochMillis(back.epochMillis, zone))
    }

    // ---- Health Connect readings to days ----

    @Test
    fun builderTurnsSessionsAndSamplesIntoOneDay() {
        val bedtime = Instant.parse("2026-12-01T23:00:00Z")
        val wake = Instant.parse("2026-12-02T07:00:00Z")
        val sleeps = listOf(SleepSample(bedtime, wake, Duration.ofMinutes(7 * 60 + 30)))
        val hrv = listOf(
            BiometricSample(Instant.parse("2026-12-02T02:00:00Z"), 50.0),
            BiometricSample(Instant.parse("2026-12-02T04:00:00Z"), 60.0),
            BiometricSample(Instant.parse("2026-12-02T15:00:00Z"), 20.0) // daytime, not overnight
        )
        val resting = listOf(BiometricSample(Instant.parse("2026-12-02T12:00:00Z"), 61.0))
        val built = BiometricDayBuilder.build(hrv, resting, sleeps, zone)
        assertEquals(1, built.size)
        val d = built.single()
        assertEquals(55.0, d.hrvRmssdMs!!, 0.0)
        assertEquals(61.0, d.restingHrBpm!!, 0.0)
        assertEquals(7.5, d.sleepHours!!, 0.0)
        assertEquals(wake, d.measuredAt)
        assertNotNull(d.date(zone))
        assertEquals(LocalDate.of(2026, 12, 2), d.date(zone))
    }
}
