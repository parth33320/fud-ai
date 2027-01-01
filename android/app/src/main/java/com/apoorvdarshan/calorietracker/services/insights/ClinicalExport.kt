package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.ConditionSymptomTag
import com.apoorvdarshan.calorietracker.models.Promis29
import com.apoorvdarshan.calorietracker.models.PromisEntry
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Codes used in exports. */
object ClinicalCodes {
    /**
     * RAPID3 panel. Checked against loinc.org: the code 71969-0 first suggested for RAPID3 is the
     * PROMIS-10 Global Mental Health T-score, so it is not used here.
     */
    const val RAPID3 = "90028-2"
    const val RAPID3_NAME = "Routine Assessment of Patient Index Data 3 [RAPID3]"

    /** Checked against loinc.org: the PCORI PROMIS common and recommended measures panel. */
    const val PROMIS_PANEL = "75418-4"
    const val PROMIS_PANEL_NAME = "PCORI patient-reported outcomes common measures [PROMIS]"

    const val CRP = "1988-5"
    const val CRP_NAME = "C reactive protein [Mass/volume] in Serum or Plasma"
    const val ESR = "4537-7"
    const val ESR_NAME = "Erythrocyte sedimentation rate"

    const val LOINC_SYSTEM = "http://loinc.org"
}

/** A de-identified HL7 FHIR R4 Bundle of the user's scores and biomarkers. */
object FhirExport {
    private val pretty = Json { prettyPrint = true }

    fun bundle(
        checkIns: List<SymptomCheckIn>,
        rapid3: List<Rapid3Entry>,
        promis: List<PromisEntry>,
        generatedAt: Instant = Instant.now()
    ): String {
        val entries = mutableListOf<JsonElement>()
        fun add(resource: JsonElement) {
            entries += buildJsonObject { put("resource", resource) }
        }
        rapid3.forEach { add(rapid3Observation(it)) }
        checkIns.forEach { c ->
            c.crpMgL?.let { add(labObservation("crp-${c.id}", ClinicalCodes.CRP, ClinicalCodes.CRP_NAME, it, "mg/L", c.timestamp)) }
            c.esrMmHr?.let { add(labObservation("esr-${c.id}", ClinicalCodes.ESR, ClinicalCodes.ESR_NAME, it, "mm/h", c.timestamp)) }
        }
        promis.forEach { add(promisResponse(it)) }
        val bundle = buildJsonObject {
            put("resourceType", "Bundle")
            put("type", "collection")
            put("timestamp", generatedAt.toString())
            put("total", entries.size)
            put("entry", JsonArray(entries))
        }
        return pretty.encodeToString(JsonElement.serializer(), bundle)
    }

    private fun subject() = buildJsonObject { put("reference", "Patient/deidentified") }

    private fun rapid3Observation(e: Rapid3Entry) = buildJsonObject {
        put("resourceType", "Observation")
        put("id", "rapid3-${e.id}")
        put("status", "final")
        putJsonObject("code") {
            putJsonArray("coding") {
                add(buildJsonObject {
                    put("system", ClinicalCodes.LOINC_SYSTEM)
                    put("code", ClinicalCodes.RAPID3)
                    put("display", ClinicalCodes.RAPID3_NAME)
                })
            }
            put("text", "RAPID3 total (0-30)")
        }
        put("subject", subject())
        put("effectiveDateTime", e.timestamp.toString())
        putJsonObject("valueQuantity") {
            put("value", e.score)
            put("unit", "{score}")
            put("system", "http://unitsofmeasure.org")
            put("code", "{score}")
        }
        putJsonArray("interpretation") {
            add(buildJsonObject { put("text", e.category.label) })
        }
    }

    private fun labObservation(id: String, code: String, name: String, value: Double, unit: String, at: Instant) = buildJsonObject {
        put("resourceType", "Observation")
        put("id", id)
        put("status", "final")
        putJsonArray("category") {
            add(buildJsonObject {
                putJsonArray("coding") {
                    add(buildJsonObject {
                        put("system", "http://terminology.hl7.org/CodeSystem/observation-category")
                        put("code", "laboratory")
                    })
                }
            })
        }
        putJsonObject("code") {
            putJsonArray("coding") {
                add(buildJsonObject {
                    put("system", ClinicalCodes.LOINC_SYSTEM)
                    put("code", code)
                    put("display", name)
                })
            }
        }
        put("subject", subject())
        put("effectiveDateTime", at.toString())
        putJsonObject("valueQuantity") {
            put("value", value)
            put("unit", unit)
            put("system", "http://unitsofmeasure.org")
            put("code", unit)
        }
    }

    private fun promisResponse(e: PromisEntry) = buildJsonObject {
        put("resourceType", "QuestionnaireResponse")
        put("id", "promis29-${e.id}")
        put("questionnaire", "http://loinc.org/q/${ClinicalCodes.PROMIS_PANEL}")
        put("status", "completed")
        put("subject", subject())
        put("authored", e.timestamp.toString())
        putJsonArray("item") {
            Promis29.Domain.entries.forEach { domain ->
                val t = e.tScores[domain.name] ?: return@forEach
                add(buildJsonObject {
                    put("linkId", domain.name.lowercase(Locale.ROOT))
                    put("text", "${domain.label} T-score")
                    putJsonArray("answer") { add(buildJsonObject { put("valueDecimal", t) }) }
                })
            }
            add(buildJsonObject {
                put("linkId", "pain_intensity")
                put("text", "Pain intensity (0-10)")
                putJsonArray("answer") { add(buildJsonObject { put("valueInteger", e.painIntensity) }) }
            })
        }
    }
}

/** What goes on the one-page clinician brief. Plain data, so it can be tested without a PDF. */
data class ClinicianBrief(
    val generatedAt: Instant,
    val condition: AutoimmuneCondition?,
    val periodText: String,
    val triggers: List<TriggerLine>,
    val confounderNotes: List<String>,
    val rapid3: Rapid3Entry?,
    val promis: PromisEntry?,
    val promisWorsened: List<Promis29.Domain>,
    val latestCrp: Pair<Double, Instant>?,
    val latestEsr: Pair<Double, Instant>?,
    /** The condition symptom tags reported on the most check-ins, most first. */
    val topConditionTags: List<TagCount> = emptyList()
) {
    data class TriggerLine(val name: String, val confidence: Double, val riskRatio: Double?, val verdict: String, val adjusted: Boolean)

    /** [days] is the number of check-ins that had the tag. */
    data class TagCount(val label: String, val days: Int)

    companion object {
        const val MAX_TRIGGERS = 4
        const val MAX_NOTES = 4
        const val MAX_TAGS = 3

        /** Tags that are no longer offered are skipped; ties keep the order tags are listed in. */
        fun topTags(checkIns: List<SymptomCheckIn>): List<TagCount> {
            val counts = checkIns
                .flatMap { it.conditionTags.distinct() }
                .mapNotNull { ConditionSymptomTag.fromKey(it) }
                .groupingBy { it }
                .eachCount()
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<ConditionSymptomTag, Int>> { it.value }.thenBy { it.key.ordinal })
                .take(MAX_TAGS)
                .map { TagCount(it.key.label, it.value) }
        }

        fun build(
            condition: AutoimmuneCondition?,
            attribution: TriggerAttributionEngine.Result,
            checkIns: List<SymptomCheckIn>,
            rapid3: List<Rapid3Entry>,
            promis: List<PromisEntry>,
            zone: ZoneId = ZoneId.systemDefault(),
            now: Instant = Instant.now()
        ): ClinicianBrief {
            val date = DateTimeFormatter.ISO_LOCAL_DATE.withZone(zone)
            val days = attribution.days
            val period = if (days.isEmpty()) "No logged days"
            else "${days.first().date} to ${days.last().date} (${days.size} days, ${attribution.flareDays.size} flare days)"
            val triggers = attribution.ranked
                .filter { it.verdict == TriggerAttributionEngine.Verdict.LIKELY_TRIGGER || it.verdict == TriggerAttributionEngine.Verdict.POSSIBLE }
                .take(MAX_TRIGGERS)
                .map { TriggerLine(it.name, it.confidence, it.riskRatio, it.verdict.label, it.confounderAdjusted) }
            val notes = days.filter { it.confounderBadge != null }.take(MAX_NOTES).map {
                val why = if (it.shortSleep) "sleep under 5.5 h" else "HRV fell over 20% with no prior trigger meal"
                "${date.format(it.anchor)}: flare discounted 40% ($why)"
            }
            val sortedPromis = promis.sortedBy { it.timestamp }
            val latestPromis = sortedPromis.lastOrNull()
            val worse = if (sortedPromis.size >= 2 && latestPromis != null) {
                Promis29.meaningfulWorsenings(sortedPromis[sortedPromis.size - 2], latestPromis)
            } else emptyList()
            return ClinicianBrief(
                generatedAt = now,
                condition = condition,
                periodText = period,
                triggers = triggers,
                confounderNotes = notes,
                rapid3 = rapid3.maxByOrNull { it.timestamp },
                promis = latestPromis,
                promisWorsened = worse,
                latestCrp = checkIns.filter { it.crpMgL != null }.maxByOrNull { it.timestamp }?.let { it.crpMgL!! to it.timestamp },
                latestEsr = checkIns.filter { it.esrMmHr != null }.maxByOrNull { it.timestamp }?.let { it.esrMmHr!! to it.timestamp },
                topConditionTags = topTags(checkIns)
            )
        }
    }
}
