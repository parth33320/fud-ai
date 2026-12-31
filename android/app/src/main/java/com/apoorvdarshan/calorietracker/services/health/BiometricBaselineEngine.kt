package com.apoorvdarshan.calorietracker.services.health

import com.apoorvdarshan.calorietracker.models.BiometricTime
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** The user's usual recovery numbers: the median of the days before the one being judged. */
data class BiometricBaseline(
    val hrvMs: Double?,
    val restingHrBpm: Double?,
    val sleepHours: Double?,
    /** How many earlier days had at least one reading. */
    val daysUsed: Int
)

/** How one day compares with its baseline. */
data class ProdromeAssessment(
    val date: LocalDate,
    val baseline: BiometricBaseline,
    /** Negative when HRV fell, as a percent of the baseline (-21.0 is 21% lower). Null without both values. */
    val hrvChangePercent: Double?,
    /** Positive when resting heart rate rose, in bpm. Null without both values. */
    val rhrChangeBpm: Double?,
    /** HRV more than 15% below baseline and resting heart rate more than 5 bpm above it. */
    val isProdrome: Boolean
) {
    /** "Overnight HRV -21%, RHR +7 bpm" for the alert card. */
    fun summary(): String {
        val hrv = hrvChangePercent?.let { "HRV ${signed(it.roundToInt())}%" }
        val rhr = rhrChangeBpm?.let { "RHR ${signed(it.roundToInt())} bpm" }
        return listOfNotNull(hrv, rhr).joinToString(", ").let { if (hrv != null) "Overnight $it" else it }
    }

    private fun signed(value: Int) = if (value > 0) "+$value" else "$value"
}

/** Why a day is not a fair test of a food. */
data class ConfounderAssessment(
    val date: LocalDate,
    val isConfoundedBySleepOrStress: Boolean,
    val shortSleep: Boolean,
    val unexplainedHrvDrop: Boolean
)

/**
 * Baselines and early-flare signals from daily smartwatch numbers. Pure functions, no Android.
 * Days are matched by local calendar day. Diary and symptom times are compared as [Instant]s, so
 * epoch milliseconds and ISO text line up.
 */
object BiometricBaselineEngine {
    const val BASELINE_DAYS = 7
    /** Fewer earlier days than this and there is no baseline to compare with. */
    const val MIN_BASELINE_DAYS = 3

    /** HRV must fall by more than this share of baseline for a prodrome. */
    const val PRODROME_HRV_DROP = 0.15
    /** Resting heart rate must rise by more than this many bpm for a prodrome. */
    const val PRODROME_RHR_RISE_BPM = 5.0

    /** Under this many hours of sleep the day is confounded. */
    const val SHORT_SLEEP_HOURS = 5.5
    /** An HRV fall of more than this share, with no trigger meal before it, is stress rather than food. */
    const val STRESS_HRV_DROP = 0.20
    /** Meals this far back, up to the moment of the reading, count as "prior" trigger meals. */
    val PRIOR_TRIGGER_WINDOW: Duration = Duration.ofHours(72)

    /** The median of the up to [BASELINE_DAYS] days before [asOf]. [asOf] itself is left out so a dip never lowers its own baseline. */
    fun baseline(
        days: List<DailyBiometrics>,
        asOf: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): BiometricBaseline {
        val window = days
            .map { it.date(zone) to it }
            .filter { (date, _) -> date < asOf && date >= asOf.minusDays(BASELINE_DAYS.toLong()) }
            .map { it.second }
        return BiometricBaseline(
            hrvMs = median(window.mapNotNull { it.hrvRmssdMs }),
            restingHrBpm = median(window.mapNotNull { it.restingHrBpm }),
            sleepHours = median(window.mapNotNull { it.sleepHours }),
            daysUsed = window.size
        )
    }

    /** The reading for [date], or null when that day has none. A later reading replaces an earlier one. */
    fun dayOn(days: List<DailyBiometrics>, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): DailyBiometrics? =
        days.filter { it.date(zone) == date }.maxByOrNull { it.measuredAt }

    /** Null when the day has no reading or there is too little history for a baseline. */
    fun assess(
        days: List<DailyBiometrics>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): ProdromeAssessment? {
        val today = dayOn(days, date, zone) ?: return null
        val base = baseline(days, date, zone)
        if (base.daysUsed < MIN_BASELINE_DAYS) return null
        val hrvChange = percentChange(today.hrvRmssdMs, base.hrvMs)
        val rhrChange = if (today.restingHrBpm != null && base.restingHrBpm != null) {
            today.restingHrBpm - base.restingHrBpm
        } else null
        val prodrome = hrvChange != null && rhrChange != null &&
            hrvChange < -PRODROME_HRV_DROP * 100 && rhrChange > PRODROME_RHR_RISE_BPM
        return ProdromeAssessment(date, base, hrvChange, rhrChange, prodrome)
    }

    /**
     * Whether sleep or stress, not food, may explain how [date] went: under 5.5 hours of sleep,
     * or HRV more than 20% below baseline with none of [triggerMealTimes] in the 72 hours up to
     * that day's reading.
     */
    fun confounders(
        days: List<DailyBiometrics>,
        date: LocalDate,
        triggerMealTimes: List<Instant>,
        zone: ZoneId = ZoneId.systemDefault()
    ): ConfounderAssessment {
        val today = dayOn(days, date, zone)
        val shortSleep = today?.sleepHours?.let { it < SHORT_SLEEP_HOURS } == true
        val base = baseline(days, date, zone)
        val hrvChange = if (base.daysUsed >= MIN_BASELINE_DAYS) percentChange(today?.hrvRmssdMs, base.hrvMs) else null
        val bigDrop = hrvChange != null && hrvChange < -STRESS_HRV_DROP * 100
        val readAt = today?.measuredAt
        val priorTrigger = readAt != null && triggerMealTimes.any {
            it <= readAt && it >= readAt.minus(PRIOR_TRIGGER_WINDOW)
        }
        val unexplained = bigDrop && !priorTrigger
        return ConfounderAssessment(date, shortSleep || unexplained, shortSleep, unexplained)
    }

    /** Day of an instant, for callers that hold diary epoch milliseconds. */
    fun dayOfEpochMillis(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        BiometricTime.dayOf(BiometricTime.instantOfEpochMillis(millis), zone)

    private fun percentChange(value: Double?, baseline: Double?): Double? =
        if (value == null || baseline == null || baseline <= 0.0) null else (value - baseline) / baseline * 100.0

    /** Middle value, or the mean of the two middle ones. Null for an empty list. */
    internal fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
