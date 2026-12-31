package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One day of smartwatch recovery numbers, from Health Connect or the synthetic cohort.
 * The values describe the night before [measuredAt] (the wake-up time), so they belong to the
 * local day [measuredAt] falls on. Any value can be missing when the watch did not record it.
 *
 * [measuredAt] is stored as ISO-8601 text like the symptom entries, and [epochMillis] gives the
 * same moment in the epoch milliseconds that [FoodEntry.timestamp] uses.
 */
@Serializable
data class DailyBiometrics(
    @Serializable(with = IsoInstantSerializer::class)
    val measuredAt: Instant,
    /** Overnight heart-rate variability (RMSSD), milliseconds. */
    val hrvRmssdMs: Double? = null,
    /** Resting heart rate, beats per minute. */
    val restingHrBpm: Double? = null,
    /** Time asleep the night before, hours. */
    val sleepHours: Double? = null,
    /** "health_connect" or "synthetic". */
    val source: String = SOURCE_HEALTH_CONNECT
) {
    val epochMillis: Long get() = measuredAt.toEpochMilli()

    fun date(zone: ZoneId = ZoneId.systemDefault()): LocalDate = BiometricTime.dayOf(measuredAt, zone)

    companion object {
        const val SOURCE_HEALTH_CONNECT = "health_connect"
        const val SOURCE_SYNTHETIC = "synthetic"
    }
}

/** Day arithmetic shared by biometrics, diary entries and symptom check-ins. */
object BiometricTime {
    /** The local calendar day an instant falls on. */
    fun dayOf(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        instant.atZone(zone).toLocalDate()

    /** Epoch millis to an [Instant], for [FoodEntry.timestamp]-style values. */
    fun instantOfEpochMillis(millis: Long): Instant = Instant.ofEpochMilli(millis)

    /** A date-only record (the synthetic cohort) gets a morning wake-up time on that day. */
    fun wakeTime(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Instant =
        date.atTime(LocalTime.of(7, 0)).atZone(zone).toInstant()
}

/** A single timed reading, such as one HRV or resting heart rate record. */
data class BiometricSample(val time: Instant, val value: Double)

/** One sleep session. [asleep] already leaves out time spent awake in bed. */
data class SleepSample(val start: Instant, val end: Instant, val asleep: Duration)

/** Turns raw Health Connect readings into one [DailyBiometrics] per wake-up day. */
object BiometricDayBuilder {
    /** Hours with no sleep session count as overnight: midnight to this time. */
    private val FALLBACK_NIGHT_END = LocalTime.of(9, 0)

    fun build(
        hrv: List<BiometricSample>,
        restingHr: List<BiometricSample>,
        sleeps: List<SleepSample>,
        zone: ZoneId = ZoneId.systemDefault(),
        source: String = DailyBiometrics.SOURCE_HEALTH_CONNECT
    ): List<DailyBiometrics> {
        val sleepByDay = sleeps.groupBy { BiometricTime.dayOf(it.end, zone) }
        val hrvByDay = hrv.groupBy { BiometricTime.dayOf(it.time, zone) }
        val rhrByDay = restingHr.groupBy { BiometricTime.dayOf(it.time, zone) }
        val days = (sleepByDay.keys + hrvByDay.keys + rhrByDay.keys).toSortedSet()
        return days.mapNotNull { day ->
            val sessions = sleepByDay[day].orEmpty()
            val overnight = overnightHrv(day, sessions, hrv, zone)
            val rhr = rhrByDay[day]?.map { it.value }?.average()?.takeIf { it.isFinite() }
            val sleepHours = sessions.takeIf { it.isNotEmpty() }
                ?.sumOf { it.asleep.toMinutes() }?.let { it / 60.0 }
            if (overnight == null && rhr == null && sleepHours == null) return@mapNotNull null
            val wake = sessions.maxOfOrNull { it.end } ?: BiometricTime.wakeTime(day, zone)
            DailyBiometrics(
                measuredAt = wake,
                hrvRmssdMs = overnight,
                restingHrBpm = rhr,
                sleepHours = sleepHours,
                source = source
            )
        }
    }

    /** Mean HRV of readings taken during the night's sleep, or before 9:00 when no sleep was recorded. */
    private fun overnightHrv(
        day: LocalDate,
        sessions: List<SleepSample>,
        hrv: List<BiometricSample>,
        zone: ZoneId
    ): Double? {
        val inWindow = if (sessions.isNotEmpty()) {
            hrv.filter { sample -> sessions.any { sample.time >= it.start && sample.time <= it.end } }
        } else {
            val from = day.atStartOfDay(zone).toInstant()
            val to = day.atTime(FALLBACK_NIGHT_END).atZone(zone).toInstant()
            hrv.filter { it.time >= from && it.time <= to }
        }
        return inWindow.map { it.value }.average().takeIf { it.isFinite() }
    }
}
