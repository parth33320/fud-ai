package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.AutoimmuneTriggers
import com.apoorvdarshan.calorietracker.models.BiometricTime
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.Promis29
import com.apoorvdarshan.calorietracker.models.PromisEntry
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Everything one synthetic cohort file turns into, with dates shifted so the last day is today. */
data class SyntheticCohort(
    val condition: AutoimmuneCondition,
    val meals: List<FoodEntry>,
    val biometrics: List<DailyBiometrics>,
    val checkIns: List<SymptomCheckIn>,
    val rapid3: List<Rapid3Entry>,
    val promis: List<PromisEntry>,
    /** 1-based day numbers the file marks as sleep confounder days. */
    val confounderDays: List<Int>,
    /** How many days every date moved forward. */
    val shiftedDays: Long
) {
    /** The ids this cohort owns, so Reset Demo Data removes exactly these. */
    val foodIds: Set<UUID> get() = meals.map { it.id }.toSet()
    val checkInIds: Set<UUID> get() = checkIns.map { it.id }.toSet()
    val rapid3Ids: Set<UUID> get() = rapid3.map { it.id }.toSet()
    val promisIds: Set<UUID> get() = promis.map { it.id }.toSet()

    companion object {
        const val ASSET_NAME = "synthetic_patient_cohort.json"
        private const val CHECK_IN_TIME_HOUR = 8

        /**
         * What the demo check-ins currently stored cover: how many days and the last day, or null
         * when none are. Reads only the fixed ids, so it needs no asset read.
         */
        fun loadedSummary(checkIns: List<SymptomCheckIn>, zone: ZoneId = ZoneId.systemDefault(), maxDays: Int = 366): Pair<Int, LocalDate>? {
            val ids = (1..maxDays).mapTo(HashSet()) { id("checkin", it) }
            val demo = checkIns.filter { it.id in ids }
            val last = demo.maxOfOrNull { it.timestamp } ?: return null
            return demo.size to last.atZone(zone).toLocalDate()
        }

        /** Ids come from the day and slot, never from the date, so loading twice replaces rather than duplicates. */
        private fun id(kind: String, day: Int, slot: Int = 0): UUID =
            UUID.nameUUIDFromBytes("fudai-demo-$kind-$day-$slot".toByteArray())

        /**
         * Reads [text] and moves every date forward so the file's last day is [today]. Times of
         * day are kept as written, in [zone].
         */
        fun parse(text: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): SyntheticCohort {
            val root = Json.parseToJsonElement(text).jsonObject
            val timeline: JsonArray = root.getValue("timeline").jsonArray
            require(timeline.isNotEmpty()) { "The cohort has no days" }
            val lastDate = LocalDate.parse(timeline.last().jsonObject.getValue("date").jsonPrimitive.content)
            val shift = ChronoUnit.DAYS.between(lastDate, today)

            val profile = root["patient_profile"]?.jsonObject
            val condition = conditionFor(profile?.get("primary_condition")?.jsonPrimitive?.content)
            val confounders = profile?.get("planted_ground_truth")?.jsonObject
                ?.get("confounder_days")?.jsonArray?.map { it.jsonPrimitive.int }.orEmpty()

            val meals = mutableListOf<FoodEntry>()
            val biometrics = mutableListOf<DailyBiometrics>()
            val checkIns = mutableListOf<SymptomCheckIn>()
            val rapid3 = mutableListOf<Rapid3Entry>()
            val promis = mutableListOf<PromisEntry>()

            timeline.forEach { element ->
                val day = element.jsonObject
                val number = day.getValue("day").jsonPrimitive.int
                val date = LocalDate.parse(day.getValue("date").jsonPrimitive.content).plusDays(shift)

                day.getValue("meals").jsonArray.forEachIndexed { slot, meal ->
                    val m = meal.jsonObject
                    val at = LocalDateTime.parse(m.getValue("timestamp").jsonPrimitive.content)
                        .plusDays(shift).atZone(zone).toInstant()
                    meals += FoodEntry(
                        id = id("meal", number, slot),
                        name = m.getValue("name").jsonPrimitive.content,
                        calories = m.getValue("calories").jsonPrimitive.int,
                        protein = m.getValue("protein_g").jsonPrimitive.double,
                        // Older cohort files have no carbs, fat or fiber; they read as 0 / none.
                        carbs = m["carbs_g"]?.jsonPrimitive?.double ?: 0.0,
                        fat = m["fat_g"]?.jsonPrimitive?.double ?: 0.0,
                        fiber = m["fiber_g"]?.jsonPrimitive?.double,
                        timestamp = at,
                        source = FoodSource.MANUAL,
                        mealType = mealTypeAt(at.atZone(zone).toLocalTime()),
                        triggerFlags = AutoimmuneTriggers.clean(
                            m["trigger_flags"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                        )
                    )
                }

                val bio = day.getValue("biometrics").jsonObject
                biometrics += DailyBiometrics(
                    measuredAt = BiometricTime.wakeTime(date, zone),
                    hrvRmssdMs = bio.getValue("hrv_rmssd_ms").jsonPrimitive.double,
                    restingHrBpm = bio.getValue("resting_hr_bpm").jsonPrimitive.double,
                    sleepHours = bio.getValue("sleep_hours").jsonPrimitive.double,
                    source = DailyBiometrics.SOURCE_SYNTHETIC
                )

                val scores = day.getValue("clinical_scores").jsonObject
                val marks = day.getValue("biomarkers").jsonObject
                val checkInTime = date.atTime(LocalTime.of(CHECK_IN_TIME_HOUR, 0)).atZone(zone).toInstant()
                val pain = scores.getValue("joint_pain_0_10").jsonPrimitive.int
                checkIns += SymptomCheckIn(
                    id = id("checkin", number),
                    timestamp = checkInTime,
                    jointPain = pain,
                    fatigue = scores.getValue("fatigue_0_10").jsonPrimitive.int,
                    gutSymptoms = scores.getValue("gut_symptoms_0_10").jsonPrimitive.int,
                    crpMgL = marks["crp_mg_l"]?.jsonPrimitive?.double,
                    esrMmHr = marks["esr_mm_hr"]?.jsonPrimitive?.double
                )

                val rapidScore = scores.getValue("rapid3_0_30").jsonPrimitive.double
                rapid3 += rapid3Entry(number, checkInTime, rapidScore, pain)

                val fatigueT = scores.getValue("promis29_fatigue_t_score").jsonPrimitive.double
                promis += promisEntry(number, checkInTime, fatigueT, pain)
            }

            return SyntheticCohort(condition, meals, biometrics, checkIns, rapid3, promis, confounders, shift)
        }

        private fun conditionFor(text: String?): AutoimmuneCondition = when {
            text == null -> AutoimmuneCondition.RHEUMATOID_ARTHRITIS
            text.contains("Rheumatoid", ignoreCase = true) -> AutoimmuneCondition.RHEUMATOID_ARTHRITIS
            text.contains("Lupus", ignoreCase = true) -> AutoimmuneCondition.LUPUS
            else -> AutoimmuneCondition.RHEUMATOID_ARTHRITIS
        }

        private fun mealTypeAt(time: LocalTime): MealType = when {
            time.hour < 11 -> MealType.BREAKFAST
            time.hour < 16 -> MealType.LUNCH
            else -> MealType.DINNER
        }

        /** The file gives the total only, so the function and global parts are the remainder split evenly. */
        private fun rapid3Entry(day: Int, at: java.time.Instant, score: Double, pain: Int): Rapid3Entry {
            val remainder = (score - pain).coerceAtLeast(0.0)
            val function = (remainder / 2.0).coerceAtMost(10.0)
            val global = (remainder - function).coerceAtMost(10.0)
            return Rapid3Entry(
                id = id("rapid3", day), timestamp = at,
                physicalFunction = round1(function), pain = pain.toDouble(), globalEstimate = round1(global),
                score = score
            )
        }

        /**
         * The file has only the fatigue T-score. The other domains move with it the way they do
         * in a flare: symptom domains up, function and participation down, at 70% of its distance
         * from 50. Raw sums are the nearest whole numbers that give those scores.
         */
        private fun promisEntry(day: Int, at: java.time.Instant, fatigueT: Double, pain: Int): PromisEntry {
            val raws = mutableMapOf<String, Int>()
            val tScores = mutableMapOf<String, Double>()
            Promis29.Domain.entries.forEach { domain ->
                if (domain == Promis29.Domain.FATIGUE) {
                    val raw = rawFor(domain, fatigueT)
                    raws[domain.name] = raw
                    tScores[domain.name] = fatigueT
                } else {
                    val direction = if (domain.higherIsBetter) -1.0 else 1.0
                    val target = 50.0 + direction * 0.7 * (fatigueT - 50.0)
                    val raw = rawFor(domain, target)
                    raws[domain.name] = raw
                    tScores[domain.name] = Promis29.tScore(domain, raw)
                }
            }
            return PromisEntry(id = id("promis", day), timestamp = at, rawSums = raws, tScores = tScores, painIntensity = pain)
        }

        private fun rawFor(domain: Promis29.Domain, t: Double): Int =
            Math.round(domain.referenceRawMean + (t - 50.0) / 10.0 * domain.referenceRawSd).toInt()
                .coerceIn(Promis29.RAW_MIN, Promis29.RAW_MAX)

        private fun round1(value: Double) = Math.round(value * 10) / 10.0
    }
}
