package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.EliminationTest
import com.apoorvdarshan.calorietracker.models.PromisEntry
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.ReintroductionOutcome
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Reads and writes the autoimmune symptom check-ins, RAPID3 results and PROMIS-29 profiles,
 * each stored as a JSON list in DataStore like the weight and diary entries. Lists are oldest
 * first so the last item is the latest.
 */
class SymptomRepository(private val prefs: PreferencesStore) {
    val checkIns: Flow<List<SymptomCheckIn>> = prefs.symptomCheckIns.map { it.sortedBy { e -> e.timestamp } }
    val rapid3: Flow<List<Rapid3Entry>> = prefs.rapid3Entries.map { it.sortedBy { e -> e.timestamp } }
    val promis: Flow<List<PromisEntry>> = prefs.promisEntries.map { it.sortedBy { e -> e.timestamp } }
    val condition: Flow<AutoimmuneCondition?> = prefs.autoimmuneCondition
    val flareMode: Flow<Boolean> = prefs.flareMode

    suspend fun addCheckIn(entry: SymptomCheckIn) {
        prefs.updateSymptomCheckIns { it + entry }
    }

    suspend fun deleteCheckIn(id: UUID) {
        prefs.updateSymptomCheckIns { list -> list.filter { it.id != id } }
    }

    suspend fun addRapid3(entry: Rapid3Entry) {
        prefs.updateRapid3Entries { it + entry }
    }

    suspend fun addPromis(entry: PromisEntry) {
        prefs.updatePromisEntries { it + entry }
    }

    /** Replaces everything in one go; the synthetic cohort loader uses this. */
    suspend fun replaceAll(
        checkIns: List<SymptomCheckIn>,
        rapid3: List<Rapid3Entry>,
        promis: List<PromisEntry>
    ) {
        prefs.updateSymptomCheckIns { checkIns }
        prefs.updateRapid3Entries { rapid3 }
        prefs.updatePromisEntries { promis }
    }

    suspend fun setCondition(condition: AutoimmuneCondition?) = prefs.setAutoimmuneCondition(condition)

    suspend fun setFlareMode(enabled: Boolean) = prefs.setFlareMode(enabled)

    // ---- Elimination test ----
    private val json = Json { ignoreUnknownKeys = true }

    /** The running or finished 14-day test, or null. */
    val eliminationTest: Flow<EliminationTest?> = prefs.eliminationTestRaw.map { raw ->
        raw?.let { runCatching { json.decodeFromString(EliminationTest.serializer(), it) }.getOrNull() }
    }

    suspend fun startEliminationTest(triggerId: String, now: Instant = Instant.now()) {
        prefs.setEliminationTestRaw(json.encodeToString(EliminationTest.serializer(), EliminationTest(triggerId, now)))
    }

    /** Ends a running test early and keeps it, so the reintroduction outcome can be recorded. */
    suspend fun stopEliminationTest(now: Instant = Instant.now()) {
        val test = eliminationTest.first() ?: return
        saveEliminationTest(test.stoppedEarly(now))
    }

    suspend fun recordReintroduction(outcome: ReintroductionOutcome, today: LocalDate = LocalDate.now()) {
        val test = eliminationTest.first() ?: return
        if (test.isFinished(today)) saveEliminationTest(test.withOutcome(outcome, today))
    }

    /** Removes the test, finished or not. */
    suspend fun clearEliminationTest() = prefs.setEliminationTestRaw(null)

    private suspend fun saveEliminationTest(test: EliminationTest) =
        prefs.setEliminationTestRaw(json.encodeToString(EliminationTest.serializer(), test))

    // ---- Demo data: add and remove by id, so a person's own entries are never touched ----
    suspend fun addDemo(checkIns: List<SymptomCheckIn>, rapid3: List<Rapid3Entry>, promis: List<PromisEntry>) {
        val c = checkIns.mapTo(mutableSetOf()) { it.id }
        val r = rapid3.mapTo(mutableSetOf()) { it.id }
        val p = promis.mapTo(mutableSetOf()) { it.id }
        prefs.updateSymptomCheckIns { cur -> cur.filterNot { it.id in c } + checkIns }
        prefs.updateRapid3Entries { cur -> cur.filterNot { it.id in r } + rapid3 }
        prefs.updatePromisEntries { cur -> cur.filterNot { it.id in p } + promis }
    }

    suspend fun removeDemo(checkInIds: Set<UUID>, rapid3Ids: Set<UUID>, promisIds: Set<UUID>) {
        prefs.updateSymptomCheckIns { cur -> cur.filterNot { it.id in checkInIds } }
        prefs.updateRapid3Entries { cur -> cur.filterNot { it.id in rapid3Ids } }
        prefs.updatePromisEntries { cur -> cur.filterNot { it.id in promisIds } }
    }
}