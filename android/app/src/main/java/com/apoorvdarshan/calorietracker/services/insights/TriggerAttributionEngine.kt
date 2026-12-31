package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.AutoimmuneTriggers
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.Rapid3
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import com.apoorvdarshan.calorietracker.services.health.BiometricBaselineEngine
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.LocalTime

/** A meal reduced to what attribution needs: when, and which trigger categories it carries. */
data class TriggerMeal(val time: Instant, val flags: List<String>)

fun FoodEntry.toTriggerMeal(): TriggerMeal = TriggerMeal(timestamp, triggerFlags)

/**
 * 24 to 72 hour lagged food-trigger attribution, as plain Kotlin.
 *
 * Every time is an [Instant]: diary meals (epoch milliseconds), symptom check-ins and RAPID3
 * entries (ISO text) and biometrics all decode to the same type, so they compare directly.
 *
 * A day is a flare day when joint pain is 6 or more or RAPID3 is 12 or more. A trigger counts as
 * exposed on a day when a meal with that flag was eaten between 72 and 24 hours before the day's
 * last check-in. The score compares how often flare days and calm days were exposed.
 */
object TriggerAttributionEngine {
    val LAG_MIN: Duration = Duration.ofHours(24)
    val LAG_MAX: Duration = Duration.ofHours(72)

    /** A flare day that sleep or stress may explain counts this much, 40% less. */
    const val CONFOUNDED_WEIGHT = 0.6

    /** Exposed flare days (weighted) needed for full confidence. */
    const val FULL_SUPPORT = 3.0

    /** Fewer exposed days than this and a food has not been tested. */
    const val MIN_EXPOSED_DAYS = 3

    const val LIKELY_CONFIDENCE = 60.0
    const val POSSIBLE_CONFIDENCE = 25.0

    enum class Verdict(val label: String) {
        LIKELY_TRIGGER("Likely trigger"),
        POSSIBLE("Possible trigger"),
        SAFE("Cleared: safe"),
        NOT_TESTED("Not enough data")
    }

    data class DayObservation(
        val date: LocalDate,
        /** The day's last check-in; exposure is measured back from here. */
        val anchor: Instant,
        val isFlare: Boolean,
        val isConfounded: Boolean,
        /** Sleep under 5.5 hours that day. */
        val shortSleep: Boolean,
        /** 1.0, or [CONFOUNDED_WEIGHT] for a confounded flare day. */
        val weight: Double,
        /** False for the first days, which have no full 72 hours of meals before them. */
        val evaluable: Boolean
    ) {
        /** The badge text shown on a discounted flare day. */
        val confounderBadge: String?
            get() = if (isFlare && isConfounded) {
                if (shortSleep) "Confounder Adjusted (Sleep < 5.5h)" else "Confounder Adjusted (HRV drop)"
            } else null
    }

    data class TriggerStats(
        val id: String,
        val flareDays: Int,
        val exposedFlareDays: Int,
        val calmDays: Int,
        val exposedCalmDays: Int,
        /** Weighted share of flare days with the trigger in the lag window, 0 to 1. */
        val flareExposureRate: Double,
        /** Share of calm days with it, 0 to 1. */
        val calmExposureRate: Double,
        /** Flare rate divided by calm rate. Infinity when only flare days were exposed, null when never exposed. */
        val riskRatio: Double?,
        /** 0 to 100. */
        val confidence: Double,
        val verdict: Verdict,
        /** Flare days the 40% discount applied to that were also exposed. */
        val adjustedDates: List<LocalDate>
    ) {
        val name: String get() = AutoimmuneTriggers.displayName(id)
        val confounderAdjusted: Boolean get() = adjustedDates.isNotEmpty()
    }

    data class Result(
        val triggers: List<TriggerStats>,
        val days: List<DayObservation>
    ) {
        val flareDays: List<DayObservation> get() = days.filter { it.evaluable && it.isFlare }
        val hasEnoughData: Boolean get() = days.count { it.evaluable && it.isFlare } > 0 && days.count { it.evaluable && !it.isFlare } > 0
        /** Ranked best first; only tested triggers. */
        val ranked: List<TriggerStats> get() = triggers.filter { it.verdict != Verdict.NOT_TESTED }
        val top: TriggerStats? get() = ranked.firstOrNull()?.takeIf { it.verdict != Verdict.SAFE }
    }

    fun isFlareDay(checkIns: List<SymptomCheckIn>, rapid3: List<Rapid3Entry>): Boolean =
        checkIns.any { it.jointPain >= SymptomCheckIn.FLARE_PAIN } || rapid3.any { it.score >= Rapid3.FLARE_SCORE }

    fun analyze(
        meals: List<TriggerMeal>,
        checkIns: List<SymptomCheckIn>,
        rapid3: List<Rapid3Entry>,
        biometrics: List<DailyBiometrics>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Result {
        val flagged = meals.filter { it.flags.isNotEmpty() }
        val firstMeal = meals.minOfOrNull { it.time }
        val checkByDay = checkIns.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val rapidByDay = rapid3.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val flaggedTimes = flagged.map { it.time }

        val days = (checkByDay.keys + rapidByDay.keys).sorted().map { date ->
            val dayCheckIns = checkByDay[date].orEmpty()
            val dayRapid = rapidByDay[date].orEmpty()
            val anchor = (dayCheckIns.map { it.timestamp } + dayRapid.map { it.timestamp }).max()
            val flare = isFlareDay(dayCheckIns, dayRapid)
            val conf = BiometricBaselineEngine.confounders(biometrics, date, flaggedTimes, zone)
            DayObservation(
                date = date,
                anchor = anchor,
                isFlare = flare,
                isConfounded = conf.isConfoundedBySleepOrStress,
                shortSleep = conf.shortSleep,
                weight = if (flare && conf.isConfoundedBySleepOrStress) CONFOUNDED_WEIGHT else 1.0,
                evaluable = firstMeal != null && !anchor.isBefore(firstMeal.plus(LAG_MAX))
            )
        }

        val evaluable = days.filter { it.evaluable }
        val stats = AutoimmuneTriggers.ids.map { id ->
            val times = flagged.filter { id in it.flags }.map { it.time }
            stats(id, evaluable, times)
        }.sortedWith(
            compareByDescending<TriggerStats> { it.verdict != Verdict.NOT_TESTED }
                .thenByDescending { it.confidence }
                .thenByDescending { it.exposedFlareDays }
        )
        return Result(stats, days)
    }

    /** Hours before [anchor] of each meal in [mealTimes] that falls inside the 72 hour lookback. */
    fun lagMarkers(anchor: Instant, mealTimes: List<Instant>): List<Double> =
        mealTimes.filter { !it.isAfter(anchor) && !it.isBefore(anchor.minus(LAG_MAX)) }
            .map { Duration.between(it, anchor).toMinutes() / 60.0 }
            .sorted()

    /** The top-ranked trigger's most recent flare day anchor, for the lag timeline. */
    fun latestFlareDay(result: Result): DayObservation? = result.flareDays.maxByOrNull { it.anchor }

    private fun exposed(day: DayObservation, mealTimes: List<Instant>): Boolean =
        mealTimes.any { it >= day.anchor.minus(LAG_MAX) && it <= day.anchor.minus(LAG_MIN) }

    private fun stats(id: String, evaluable: List<DayObservation>, mealTimes: List<Instant>): TriggerStats {
        val flare = evaluable.filter { it.isFlare }
        val calm = evaluable.filterNot { it.isFlare }
        val exposedFlare = flare.filter { exposed(it, mealTimes) }
        val exposedCalm = calm.filter { exposed(it, mealTimes) }

        val flareWeight = flare.sumOf { it.weight }
        val exposedFlareWeight = exposedFlare.sumOf { it.weight }
        val flareRate = if (flareWeight > 0) exposedFlareWeight / flareWeight else 0.0
        val calmRate = if (calm.isNotEmpty()) exposedCalm.size.toDouble() / calm.size else 0.0

        val excess = if (calmRate < 1.0) (flareRate - calmRate) / (1.0 - calmRate) else 0.0
        val support = (exposedFlareWeight / FULL_SUPPORT).coerceAtMost(1.0)
        val confidence = if (flare.isEmpty() || calm.isEmpty()) 0.0 else excess.coerceIn(0.0, 1.0) * support * 100.0

        val totalExposed = exposedFlare.size + exposedCalm.size
        val verdict = when {
            totalExposed < MIN_EXPOSED_DAYS -> Verdict.NOT_TESTED
            confidence >= LIKELY_CONFIDENCE -> Verdict.LIKELY_TRIGGER
            confidence >= POSSIBLE_CONFIDENCE -> Verdict.POSSIBLE
            else -> Verdict.SAFE
        }
        val ratio = when {
            calmRate > 0 -> flareRate / calmRate
            flareRate > 0 -> Double.POSITIVE_INFINITY
            else -> null
        }
        return TriggerStats(
            id = id,
            flareDays = flare.size,
            exposedFlareDays = exposedFlare.size,
            calmDays = calm.size,
            exposedCalmDays = exposedCalm.size,
            flareExposureRate = flareRate,
            calmExposureRate = calmRate,
            riskRatio = ratio,
            confidence = confidence,
            verdict = verdict,
            adjustedDates = exposedFlare.filter { it.isConfounded }.map { it.date }
        )
    }

    /** Local midnight, used when a date-only value needs a time. */
    internal fun startOf(date: LocalDate, zone: ZoneId): Instant = date.atTime(LocalTime.MIDNIGHT).atZone(zone).toInstant()
}
