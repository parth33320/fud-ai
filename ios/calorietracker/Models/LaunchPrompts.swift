import Foundation

/// Launch pop-ups and promotions: Wrapped opening by itself and its notification, the pop-ups
/// after it (follow, support, plans, rating), the post-update introductions and offers, the
/// review prompt and the Mascot Cafe invite.
///
/// Off by default, so the app opens straight into the diary and the autoimmune screens.
/// Settings > Tracking & Notifications > "Announcements on launch" turns them back on. Nothing
/// is deleted: Wrapped can still be opened from Progress, and every pop-up keeps its own "seen"
/// state for when the switch is turned on. Same key and default as Android's LaunchPrompts.
nonisolated enum LaunchPrompts {
    static let storageKey = "launchPromptsEnabled"
    static let defaultEnabled = false

    /// A missing value means the user never touched the switch.
    static func enabled(stored: Bool?) -> Bool { stored ?? defaultEnabled }

    static func isEnabled(in defaults: UserDefaults = .standard) -> Bool {
        enabled(stored: defaults.object(forKey: storageKey) as? Bool)
    }
}