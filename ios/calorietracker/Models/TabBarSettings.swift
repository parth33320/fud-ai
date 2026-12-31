import Foundation

/// Tabs the user can hide from the tab bar. Home and Settings are always shown.
enum HideableTab: String, CaseIterable, Identifiable {
    case progress
    case coach
    case workouts
    case flare

    var id: String { rawValue }
}

enum TabBarSettings {
    /// Comma-separated `HideableTab` values ("coach,workouts"), the same format Android stores.
    static let hiddenTabsKey = "hiddenTabs"

    /// Hidden until the user turns them on: the lean default bar is Home, Flare, Progress, Coach, Settings.
    static let defaultHidden: Set<HideableTab> = [.workouts]
    /// What @AppStorage starts with when the key was never written.
    static let defaultRaw = "workouts"

    /// Unknown values (including Home and Settings) are ignored. A missing key (never changed) gives
    /// defaultHidden; an empty stored value means the user turned every tab on.
    static func decode(_ raw: String?) -> Set<HideableTab> {
        guard let raw else { return defaultHidden }
        return Set(
            raw
                .split(separator: ",")
                .compactMap { HideableTab(rawValue: $0.trimmingCharacters(in: .whitespaces)) }
        )
    }

    static func encode(_ hidden: Set<HideableTab>) -> String {
        HideableTab.allCases.filter(hidden.contains).map(\.rawValue).joined(separator: ",")
    }

    static func hiddenTabs(in defaults: UserDefaults = .standard) -> Set<HideableTab> {
        decode(defaults.string(forKey: hiddenTabsKey))
    }

    /// The hidden tab behind an assistant screen; nil for screens that are never hidden.
    static func hiddenTab(for screen: VoiceAssistantScreen, in hidden: Set<HideableTab>) -> HideableTab? {
        let group: HideableTab? = switch screen {
        case .progress, .weeklyChallenge: .progress
        case .coach: .coach
        case .workouts, .exerciseLibrary: .workouts
        default: nil
        }
        return group.flatMap { hidden.contains($0) ? $0 : nil }
    }
}
