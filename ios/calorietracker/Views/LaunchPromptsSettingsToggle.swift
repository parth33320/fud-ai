import SwiftUI

/// Settings > Tracking & Notifications: "Announcements on launch", off by default (`LaunchPrompts`).
/// On brings back Wrapped opening by itself and its notification, the pop-ups after it, the
/// post-update introductions and offers, the review prompt and the Mascot Cafe invite.
struct LaunchPromptsSettingsToggle: View {
    @AppStorage(LaunchPrompts.storageKey) private var enabled = LaunchPrompts.defaultEnabled

    var body: some View {
        Toggle(isOn: Binding(get: { enabled }, set: { on in
            enabled = on
            // Nothing "ready" is announced while they are off; the next launch plans it again when on.
            if !on { WrappedNotification.cancel() }
        })) {
            SettingsLabel("Announcements on launch", systemImage: "megaphone")
        }
        .tint(AppColors.calorie)
        .accessibilityIdentifier("settings.launchPrompts.enabled")
    }
}