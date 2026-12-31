import Foundation
import Testing
@testable import calorietracker

/// The vectors mirror Android's TriggerFlagsParserTest.kt.
struct TriggerFlagsTests {
    @Test func parsesKnownTriggerFlagsAndDropsUnknownOnes() throws {
        let analysis = try GeminiService.parseFoodAnalysis(from: """
        {"name":"Tomato pasta","calories":600,"protein":18,"carbs":90,"fat":18,"serving_size_grams":350,
         "trigger_flags":["gluten","NIGHTSHADES","PEANUTS","gluten"]}
        """)
        #expect(analysis.triggerFlags == ["NIGHTSHADES", "GLUTEN"])
    }

    @Test func missingTriggerFlagsMeansNone() throws {
        let analysis = try GeminiService.parseFoodAnalysis(from: """
        {"name":"Rice","calories":200,"protein":4,"carbs":44,"fat":1,"serving_size_grams":150}
        """)
        #expect(analysis.triggerFlags.isEmpty)
    }

    @Test func toggleAddsAndRemovesInCanonicalOrder() {
        let added = AutoimmuneTriggers.toggled(["DAIRY"], id: "NIGHTSHADES")
        #expect(added == ["NIGHTSHADES", "DAIRY"])
        #expect(AutoimmuneTriggers.toggled(added, id: "NIGHTSHADES") == ["DAIRY"])
    }

    @Test func theEightCategoriesAreTheExactSet() {
        #expect(AutoimmuneTriggers.ids == [
            "NIGHTSHADES", "GLUTEN", "DAIRY", "ADDED_SUGAR", "SEED_OILS", "EMULSIFIERS", "HIGH_FODMAP", "ALCOHOL"
        ])
        #expect(AutoimmuneTriggers.clean(["added sugar", "alcohol", "wheat"]) == ["ADDED_SUGAR", "ALCOHOL"])
    }

    @Test func foodPromptAsksForTriggerFlags() {
        let prompt = GeminiService.withFoodAnalysisAddenda("Describe the food.", referenceFoods: false, aminoAcids: false)
        #expect(prompt.contains("trigger_flags"))
        #expect(prompt.contains("NIGHTSHADES"))
    }

    @Test func entriesKeepTheirFlagsThroughSaveAndOlderEntriesStillRead() throws {
        let entry = FoodEntry(
            name: "Tomato soup", calories: 120, protein: 3, carbs: 20, fat: 3,
            source: .manual, triggerFlags: ["DAIRY", "NIGHTSHADES", "NOT_A_FLAG"]
        )
        #expect(entry.triggerFlags == ["NIGHTSHADES", "DAIRY"])
        let data = try JSONEncoder().encode(entry)
        let back = try JSONDecoder().decode(FoodEntry.self, from: data)
        #expect(back.triggerFlags == ["NIGHTSHADES", "DAIRY"])
        #expect(back.reviewAnalysis.triggerFlags == ["NIGHTSHADES", "DAIRY"])

        // An entry saved before this key existed has none.
        let plain = FoodEntry(name: "Rice", calories: 200, protein: 4, carbs: 44, fat: 1, source: .manual)
        let plainData = try JSONEncoder().encode(plain)
        #expect(!String(decoding: plainData, as: UTF8.self).contains("triggerFlags"))
        #expect(try JSONDecoder().decode(FoodEntry.self, from: plainData).triggerFlags.isEmpty)
        #expect(entry.triggerMeal == TriggerMeal(time: entry.timestamp, flags: ["NIGHTSHADES", "DAIRY"]))
    }
}
