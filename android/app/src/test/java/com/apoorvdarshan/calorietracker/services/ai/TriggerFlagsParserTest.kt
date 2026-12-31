package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AutoimmuneTriggers
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerFlagsParserTest {
    init {
        SharedAiPrompts.install()
    }

    @Test
    fun parsesKnownTriggerFlagsAndDropsUnknownOnes() {
        val analysis = FoodJsonParser.parseFoodResponse(
            """{"name":"Tomato pasta","calories":600,"protein":18,"carbs":90,"fat":18,"serving_size_grams":350,
                "trigger_flags":["gluten","NIGHTSHADES","PEANUTS","gluten"]}"""
        ).analysis
        assertEquals(listOf("NIGHTSHADES", "GLUTEN"), analysis.triggerFlags)
    }

    @Test
    fun missingTriggerFlagsMeansNone() {
        val analysis = FoodJsonParser.parseFoodResponse(
            """{"name":"Rice","calories":200,"protein":4,"carbs":44,"fat":1,"serving_size_grams":150}"""
        ).analysis
        assertEquals(emptyList<String>(), analysis.triggerFlags)
    }

    @Test
    fun toggleAddsAndRemovesInCanonicalOrder() {
        val added = AutoimmuneTriggers.toggled(listOf("DAIRY"), "NIGHTSHADES")
        assertEquals(listOf("NIGHTSHADES", "DAIRY"), added)
        assertEquals(listOf("DAIRY"), AutoimmuneTriggers.toggled(added, "NIGHTSHADES"))
    }
}
