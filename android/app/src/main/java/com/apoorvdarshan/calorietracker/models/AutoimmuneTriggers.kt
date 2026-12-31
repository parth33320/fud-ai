package com.apoorvdarshan.calorietracker.models

import java.util.Locale

/**
 * Dietary categories commonly suspected as autoimmune flare triggers. Separate from
 * [CanonicalFoodAllergens]: those are allergy IDs, these are trigger-tracking tags that the user
 * can also set by hand. Android only; the shared prompt file is not touched.
 */
object AutoimmuneTriggers {
    /** The exact set the AI may return and the app stores. */
    val ids: List<String> = listOf(
        "NIGHTSHADES", "GLUTEN", "DAIRY", "ADDED_SUGAR",
        "SEED_OILS", "EMULSIFIERS", "HIGH_FODMAP", "ALCOHOL"
    )

    private val allowed = ids.toSet()

    fun displayName(id: String): String = when (id) {
        "NIGHTSHADES" -> "Nightshades"
        "GLUTEN" -> "Gluten"
        "DAIRY" -> "Dairy"
        "ADDED_SUGAR" -> "Added sugar"
        "SEED_OILS" -> "Seed oils"
        "EMULSIFIERS" -> "Emulsifiers"
        "HIGH_FODMAP" -> "High FODMAP"
        "ALCOHOL" -> "Alcohol"
        else -> id
    }

    /** Keeps only known IDs, in the canonical order, without duplicates. Case-insensitive. */
    fun clean(values: List<String>): List<String> {
        val given = values.map { it.trim().uppercase(Locale.ROOT).replace(' ', '_') }.filter { it in allowed }.toSet()
        return ids.filter { it in given }
    }

    /** Adds [id] when absent, removes it when present. */
    fun toggled(flags: List<String>, id: String): List<String> =
        clean(if (id in flags) flags - id else flags + id)

    /** Added to every meal request so the reply carries a `trigger_flags` array. */
    val prompt: String = """
        Also include a "trigger_flags" array in the JSON. Add each of these IDs that applies to the food, judged from its ingredients: ${ids.joinToString(", ")}.
        NIGHTSHADES: tomato, potato, bell pepper, chili, eggplant, paprika, goji. GLUTEN: wheat, barley, rye and foods made from them. DAIRY: milk, cheese, yogurt, butter, whey, casein. ADDED_SUGAR: sugar added in processing or preparation. SEED_OILS: canola, soybean, sunflower, safflower, corn, grapeseed oil. EMULSIFIERS: polysorbate, carrageenan, lecithin, gums, mono- and diglycerides. HIGH_FODMAP: onion, garlic, wheat, legumes, apples, honey and similar. ALCOHOL: beer, wine, spirits.
        Use only those exact IDs. Use an empty array when none apply.
    """.trimIndent()
}
