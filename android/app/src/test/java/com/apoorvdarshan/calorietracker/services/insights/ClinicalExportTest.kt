package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.ConditionSymptomTag
import com.apoorvdarshan.calorietracker.models.Promis29
import com.apoorvdarshan.calorietracker.models.Rapid3
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** FHIR export and clinician brief on small hand-made data, so each number can be checked by eye. */
class ClinicalExportTest {
    private val zone = ZoneOffset.UTC
    private val t0 = Instant.parse("2027-02-01T08:00:00Z")
    private fun at(day: Long) = t0.plusSeconds(day * 86_400)

    private fun resources(bundle: String): List<JsonObject> =
        Json.parseToJsonElement(bundle).jsonObject.getValue("entry").jsonArray
            .map { it.jsonObject.getValue("resource").jsonObject }

    private fun loinc(resource: JsonObject): String =
        resource.getValue("code").jsonObject.getValue("coding").jsonArray[0].jsonObject.getValue("code").jsonPrimitive.content

    @Test
    fun theCodesAreTheVerifiedLoincOnes() {
        assertEquals("90028-2", ClinicalCodes.RAPID3)
        assertEquals("75418-4", ClinicalCodes.PROMIS_PANEL)
        assertEquals("1988-5", ClinicalCodes.CRP)
        assertEquals("4537-7", ClinicalCodes.ESR)
        assertEquals("http://loinc.org", ClinicalCodes.LOINC_SYSTEM)
    }

    @Test
    fun anEmptyHistoryIsAnEmptyCollectionBundle() {
        val root = Json.parseToJsonElement(FhirExport.bundle(emptyList(), emptyList(), emptyList(), t0)).jsonObject
        assertEquals("Bundle", root.getValue("resourceType").jsonPrimitive.content)
        assertEquals("collection", root.getValue("type").jsonPrimitive.content)
        assertEquals("2027-02-01T08:00:00Z", root.getValue("timestamp").jsonPrimitive.content)
        assertEquals(0, root.getValue("total").jsonPrimitive.content.toInt())
        assertTrue(root.getValue("entry").jsonArray.isEmpty())
    }

    @Test
    fun onlyLoggedBiomarkersBecomeLabObservations() {
        val checkIns = listOf(
            SymptomCheckIn(timestamp = at(0), jointPain = 7, fatigue = 5, gutSymptoms = 1, crpMgL = 8.4, esrMmHr = 24.0),
            SymptomCheckIn(timestamp = at(1), jointPain = 3, fatigue = 2, gutSymptoms = 0, crpMgL = 2.1),
            SymptomCheckIn(timestamp = at(2), jointPain = 2, fatigue = 2, gutSymptoms = 0)
        )
        val labs = resources(FhirExport.bundle(checkIns, emptyList(), emptyList(), t0))
        assertEquals(listOf("1988-5", "4537-7", "1988-5"), labs.map { loinc(it) })
        assertEquals(8.4, labs[0].getValue("valueQuantity").jsonObject.getValue("value").jsonPrimitive.double, 1e-9)
        assertEquals("mg/L", labs[0].getValue("valueQuantity").jsonObject.getValue("unit").jsonPrimitive.content)
        assertEquals("mm/h", labs[1].getValue("valueQuantity").jsonObject.getValue("unit").jsonPrimitive.content)
        assertEquals(at(0).toString(), labs[0].getValue("effectiveDateTime").jsonPrimitive.content)
        labs.forEach {
            assertEquals("Patient/deidentified", it.getValue("subject").jsonObject.getValue("reference").jsonPrimitive.content)
        }
    }

    @Test
    fun rapid3AndPromisCarryTheirScoresAndNothingIdentifying() {
        val rapid = Rapid3.entry(List(10) { 2 }, pain = 6.0, global = 5.0, timestamp = at(0))
        val promis = Promis29.entry(Promis29.Domain.entries.associateWith { List(4) { 3 } }, painIntensity = 4, timestamp = at(0))
        val bundle = FhirExport.bundle(emptyList(), listOf(rapid), listOf(promis), t0)
        val (observation, response) = resources(bundle)
        assertEquals("90028-2", loinc(observation))
        assertEquals(17.7, observation.getValue("valueQuantity").jsonObject.getValue("value").jsonPrimitive.double, 1e-9)
        assertEquals("http://loinc.org/q/75418-4", response.getValue("questionnaire").jsonPrimitive.content)
        // Seven domain T-scores plus pain intensity.
        assertEquals(8, response.getValue("item").jsonArray.size)
        assertFalse(bundle.contains("71969-0"))
        // Symptom tags are app-only notes, not coded observations.
        assertFalse(bundle.contains("conditionTags"))
    }

    @Test
    fun anEmptyBriefSaysSoInsteadOfInventingData() {
        val attribution = TriggerAttributionEngine.analyze(emptyList(), emptyList(), emptyList(), emptyList(), zone)
        val brief = ClinicianBrief.build(null, attribution, emptyList(), emptyList(), emptyList(), zone, t0)
        assertEquals("No logged days", brief.periodText)
        assertTrue(brief.triggers.isEmpty())
        assertTrue(brief.confounderNotes.isEmpty())
        assertTrue(brief.topConditionTags.isEmpty())
        assertNull(brief.rapid3)
        assertNull(brief.promis)
        assertNull(brief.latestCrp)
        assertNull(brief.latestEsr)
    }

    @Test
    fun theBriefKeepsTheLatestBiomarkersAndAtMostThreeTags() {
        val tags = ConditionSymptomTag.entries.take(5).map { it.key }
        val checkIns = listOf(
            SymptomCheckIn(timestamp = at(0), jointPain = 7, fatigue = 5, gutSymptoms = 1, crpMgL = 8.4, esrMmHr = 24.0, conditionTags = tags),
            SymptomCheckIn(timestamp = at(3), jointPain = 3, fatigue = 2, gutSymptoms = 0, crpMgL = 2.1)
        )
        val attribution = TriggerAttributionEngine.analyze(emptyList(), checkIns, emptyList(), emptyList(), zone)
        val brief = ClinicianBrief.build(AutoimmuneCondition.LUPUS, attribution, checkIns, emptyList(), emptyList(), zone, t0)
        assertEquals(2.1 to at(3), brief.latestCrp)
        assertEquals(24.0 to at(0), brief.latestEsr)
        assertEquals(ClinicianBrief.MAX_TAGS, brief.topConditionTags.size)
        assertEquals(3, ClinicianBrief.MAX_TAGS)
    }
}
