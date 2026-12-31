import Foundation

/// Dietary categories commonly suspected as autoimmune flare triggers. Separate from
/// `CanonicalFoodAllergens`: those are allergy IDs, these are trigger-tracking tags that the
/// user can also set by hand. Keep in sync with AutoimmuneTriggers.kt.
nonisolated enum AutoimmuneTriggers {
    /// The exact set the AI may return and the app stores.
    static let ids: [String] = [
        "NIGHTSHADES", "GLUTEN", "DAIRY", "ADDED_SUGAR",
        "SEED_OILS", "EMULSIFIERS", "HIGH_FODMAP", "ALCOHOL"
    ]

    static func displayName(_ id: String) -> String {
        switch id {
        case "NIGHTSHADES": "Nightshades"
        case "GLUTEN": "Gluten"
        case "DAIRY": "Dairy"
        case "ADDED_SUGAR": "Added sugar"
        case "SEED_OILS": "Seed oils"
        case "EMULSIFIERS": "Emulsifiers"
        case "HIGH_FODMAP": "High FODMAP"
        case "ALCOHOL": "Alcohol"
        default: id
        }
    }

    /// Keeps only known IDs, in the canonical order, without duplicates. Case-insensitive.
    static func clean(_ values: [String]) -> [String] {
        let given = Set(values.map {
            $0.trimmingCharacters(in: .whitespacesAndNewlines).uppercased().replacingOccurrences(of: " ", with: "_")
        })
        return ids.filter { given.contains($0) }
    }

    /// Adds `id` when absent, removes it when present.
    static func toggled(_ flags: [String], id: String) -> [String] {
        clean(flags.contains(id) ? flags.filter { $0 != id } : flags + [id])
    }

    /// Added to every meal request so the reply carries a `trigger_flags` array.
    static var prompt: String {
        """
        Also include a "trigger_flags" array in the JSON. Add each of these IDs that applies to the food, judged from its ingredients: \(ids.joined(separator: ", ")).
        NIGHTSHADES: tomato, potato, bell pepper, chili, eggplant, paprika, goji. GLUTEN: wheat, barley, rye and foods made from them. DAIRY: milk, cheese, yogurt, butter, whey, casein. ADDED_SUGAR: sugar added in processing or preparation. SEED_OILS: canola, soybean, sunflower, safflower, corn, grapeseed oil. EMULSIFIERS: polysorbate, carrageenan, lecithin, gums, mono- and diglycerides. HIGH_FODMAP: onion, garlic, wheat, legumes, apples, honey and similar. ALCOHOL: beer, wine, spirits.
        Use only those exact IDs. Use an empty array when none apply.
        """
    }
}
