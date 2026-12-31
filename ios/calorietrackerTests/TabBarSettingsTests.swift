import Foundation
import Testing
@testable import calorietracker

struct TabBarSettingsTests {
    @Test func neverChangedHidesOnlyWorkoutsAndEmptyStorageShowsEveryTab() {
        // The lean default bar is Home, Flare, Progress, Coach, Settings.
        #expect(TabBarSettings.decode(nil) == [.workouts])
        #expect(TabBarSettings.defaultRaw == TabBarSettings.encode([.workouts]))
        // Stored empty text means the user turned every tab on.
        #expect(TabBarSettings.decode("").isEmpty)
    }

    @Test func hiddenTabsRoundTripInTabOrder() {
        let encoded = TabBarSettings.encode([.flare, .workouts, .coach])
        #expect(encoded == "coach,workouts,flare")
        #expect(TabBarSettings.decode(encoded) == [.coach, .workouts, .flare])
    }

    @Test func homeSettingsAndUnknownValuesAreNeverHidden() {
        #expect(TabBarSettings.decode("home, settings,kitchen , progress") == [.progress])
        for screen in [VoiceAssistantScreen.home, .settings] {
            #expect(TabBarSettings.hiddenTab(for: screen, in: Set(HideableTab.allCases)) == nil)
        }
        #expect(TabBarSettings.hiddenTab(for: .coach, in: [.coach]) == .coach)
        #expect(TabBarSettings.hiddenTab(for: .coach, in: [.progress]) == nil)
    }

    @Test func hiddenTabsReadFromTheGivenDefaults() {
        let suiteName = "TabBarSettingsTests.\(UUID().uuidString)"
        let store = UserDefaults(suiteName: suiteName)!
        defer { store.removePersistentDomain(forName: suiteName) }

        #expect(TabBarSettings.hiddenTabs(in: store) == [.workouts])
        store.set("coach,flare", forKey: TabBarSettings.hiddenTabsKey)
        #expect(TabBarSettings.hiddenTabs(in: store) == [.coach, .flare])
        store.set("", forKey: TabBarSettings.hiddenTabsKey)
        #expect(TabBarSettings.hiddenTabs(in: store).isEmpty)
    }
}
