package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A 14-day trial of leaving one suspected trigger out of the diet. Stored in DataStore as JSON. */
@Serializable
data class EliminationTest(
    val triggerId: String,
    @Serializable(with = IsoInstantSerializer::class)
    val startedAt: Instant,
    val durationDays: Int = DEFAULT_DAYS
) {
    /** 1 on the day it started. Past [durationDays] once the test is over. */
    fun dayNumber(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        ChronoUnit.DAYS.between(startedAt.atZone(zone).toLocalDate(), today).toInt() + 1

    /** Days still to go, counting today; 0 when the test is over. */
    fun daysLeft(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        (durationDays - dayNumber(today, zone) + 1).coerceIn(0, durationDays)

    fun isComplete(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean = daysLeft(today, zone) == 0

    companion object {
        const val DEFAULT_DAYS = 14
    }
}