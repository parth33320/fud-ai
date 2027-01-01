import Foundation
import Testing
@testable import calorietracker

/// Launch pop-ups are off by default: Wrapped, its follow-ups and the review prompt stay quiet.
/// Mirrors Android's WrappedLaunchGateTest and WrappedLaunchPlanTest default cases.
struct LaunchPromptsTests {
    @Test func offByDefaultAndReadFromTheGivenDefaults() {
        let suite = "LaunchPromptsTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        #expect(LaunchPrompts.defaultEnabled == false)
        #expect(LaunchPrompts.storageKey == "launchPromptsEnabled")
        #expect(!LaunchPrompts.isEnabled(in: defaults))
        defaults.set(true, forKey: LaunchPrompts.storageKey)
        #expect(LaunchPrompts.isEnabled(in: defaults))
        defaults.set(false, forKey: LaunchPrompts.storageKey)
        #expect(!LaunchPrompts.isEnabled(in: defaults))
        #expect(LaunchPrompts.enabled(stored: nil) == false)
    }

    @Test func wrappedStaysSuppressedByDefault() {
        // Nothing passed: the app's default. In season, qualified, never completed.
        #expect(WrappedLaunchRules.automaticMode(
            inSeason: true, eligible: true, hidden: false, completed: false, hasPendingFollowUps: false
        ) == nil)
        // Completed with the "Follow Fud AI" pop-ups still owed: they do not come either.
        #expect(WrappedLaunchRules.automaticMode(
            inSeason: true, eligible: true, hidden: false, completed: true, hasPendingFollowUps: true
        ) == nil)
    }

    @Test func turningThemOnBringsWrappedBack() {
        #expect(WrappedLaunchRules.automaticMode(
            inSeason: true, eligible: true, hidden: false, completed: false, hasPendingFollowUps: false,
            launchPromptsEnabled: true
        ) == .automatic)
        #expect(WrappedLaunchRules.automaticMode(
            inSeason: true, eligible: true, hidden: false, completed: true, hasPendingFollowUps: true,
            launchPromptsEnabled: true
        ) == .followUpsOnly)
    }
}