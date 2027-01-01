package com.apoorvdarshan.calorietracker.data

import android.content.Context
import com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Loads and removes the 30-day synthetic patient cohort used for demos. Meals and symptom
 * entries are added by fixed id, so loading twice replaces them and Reset removes exactly them.
 * Biometrics are replaced as a set, as the demo needs a clean 7-day baseline; real Health Connect
 * days come back on the next sync. Demo meals are never written to Health Connect.
 */
class DemoDataManager(
    private val context: Context,
    private val food: FoodRepository,
    private val biometrics: BiometricRepository,
    private val symptoms: SymptomRepository
) {
    private suspend fun readAsset(): String = withContext(Dispatchers.IO) {
        context.assets.open(SyntheticCohort.ASSET_NAME).bufferedReader().use { it.readText() }
    }

    /** Shifts the cohort so its last day is [today], stores it, and returns what was loaded. */
    suspend fun load(today: LocalDate = LocalDate.now()): SyntheticCohort {
        val cohort = SyntheticCohort.parse(readAsset(), today)
        food.addLocalOnly(cohort.meals)
        biometrics.replaceAll(cohort.biometrics)
        symptoms.addDemo(cohort.checkIns, cohort.rapid3, cohort.promis)
        if (symptoms.condition.first() == null) symptoms.setCondition(cohort.condition)
        return cohort
    }

    /** Removes the demo meals, symptom entries and biometric days, and any running elimination test. */
    suspend fun reset() {
        val cohort = SyntheticCohort.parse(readAsset())
        food.removeLocalOnly(cohort.foodIds)
        symptoms.removeDemo(cohort.checkInIds, cohort.rapid3Ids, cohort.promisIds)
        biometrics.removeSynthetic()
        symptoms.clearEliminationTest()
    }
}