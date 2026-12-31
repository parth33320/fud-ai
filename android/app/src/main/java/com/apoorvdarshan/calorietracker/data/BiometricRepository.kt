package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.BiometricTime
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import com.apoorvdarshan.calorietracker.services.health.HealthConnectManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Daily smartwatch recovery numbers, stored as a JSON list in DataStore. They arrive either from
 * Health Connect ([syncFromHealthConnect]) or from the synthetic cohort loader ([replaceAll]).
 * One entry is kept per local day; the newest write for a day wins. Oldest first.
 */
class BiometricRepository(
    private val prefs: PreferencesStore,
    private val health: HealthConnectManager? = null
) {
    val days: Flow<List<DailyBiometrics>> = prefs.biometricDays.map { it.sortedBy { d -> d.measuredAt } }

    /** Adds or replaces the entries for the days in [incoming]. */
    suspend fun upsert(incoming: List<DailyBiometrics>, zone: ZoneId = ZoneId.systemDefault()) {
        if (incoming.isEmpty()) return
        val byDay = incoming.associateBy { BiometricTime.dayOf(it.measuredAt, zone) }
        prefs.updateBiometricDays { current ->
            current.filterNot { BiometricTime.dayOf(it.measuredAt, zone) in byDay } + byDay.values
        }
    }

    /** Replaces everything, used when loading the synthetic cohort. */
    suspend fun replaceAll(entries: List<DailyBiometrics>) {
        prefs.updateBiometricDays { entries }
    }

    /** Removes the synthetic demo days and keeps days read from Health Connect. */
    suspend fun removeSynthetic() {
        prefs.updateBiometricDays { current -> current.filterNot { it.source == DailyBiometrics.SOURCE_SYNTHETIC } }
    }

    /** Whether Health Connect is available and the three read permissions are granted. */
    suspend fun canReadHealthConnect(): Boolean = health?.hasBiometricRead() == true

    /**
     * Reads the last [daysBack] days from Health Connect and stores them. Returns how many days
     * were stored, or null when nothing could be read (no permission, or a read failed), so a
     * failure never looks like a quiet week.
     */
    suspend fun syncFromHealthConnect(daysBack: Int = 14, now: Instant = Instant.now()): Int? {
        val manager = health ?: return null
        if (!manager.hasBiometricRead()) return null
        val read = manager.readBiometricDays(now.minus(daysBack.toLong(), ChronoUnit.DAYS), now) ?: return null
        upsert(read)
        return read.size
    }
}
