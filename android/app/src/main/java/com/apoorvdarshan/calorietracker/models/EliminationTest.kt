package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How eating the food again went after the elimination test. Stored by name. */
enum class ReintroductionOutcome(val label: String) {
    TOLERATED("Tolerated"),
    MILD_REACTION("Mild reaction"),
    TRIGGER_CONFIRMED("Trigger confirmed")
}

/**
 * A 14-day trial of leaving one suspected trigger out of the diet. Stored in DataStore as JSON.
 * The test finishes when its days run out or when it is stopped early ([stoppedAt]); then the
 * person records a [reintroduction] outcome. Tests saved before these fields existed read as
 * never stopped and without an outcome.
 */
@Serializable
data class EliminationTest(
    val triggerId: String,
    @Serializable(with = IsoInstantSerializer::class)
    val startedAt: Instant,
    val durationDays: Int = DEFAULT_DAYS,
    @Serializable(with = IsoInstantSerializer::class)
    val stoppedAt: Instant? = null,
    val reintroduction: ReintroductionOutcome? = null
) {
    /** 1 on the day it started. Past [durationDays] once the test is over. */
    fun dayNumber(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        ChronoUnit.DAYS.between(startedAt.atZone(zone).toLocalDate(), today).toInt() + 1

    /** Days still to go, counting today; 0 when the test is over. */
    fun daysLeft(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        (durationDays - dayNumber(today, zone) + 1).coerceIn(0, durationDays)

    /** True when all [durationDays] have passed, whether or not it was stopped. */
    fun isComplete(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean = daysLeft(today, zone) == 0

    val isStoppedEarly: Boolean get() = stoppedAt != null

    fun isFinished(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        isStoppedEarly || isComplete(today, zone)

    /** Finished, and the outcome buttons should show. */
    fun awaitsOutcome(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        isFinished(today, zone) && reintroduction == null

    /** Ends a running test now. A test that is already stopped or has run its days is left as it is. */
    fun stoppedEarly(now: Instant, zone: ZoneId = ZoneId.systemDefault()): EliminationTest =
        if (isFinished(now.atZone(zone).toLocalDate(), zone)) this else copy(stoppedAt = now)

    /** Records (or replaces) the outcome. Only a finished test has one. */
    fun withOutcome(outcome: ReintroductionOutcome, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): EliminationTest {
        check(isFinished(today, zone)) { "The elimination test is still running" }
        return copy(reintroduction = outcome)
    }

    companion object {
        const val DEFAULT_DAYS = 14
    }
}
