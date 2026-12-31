import SwiftUI

/// The three autoimmune touchpoints at the top of Home, each as its own row: the Early Flare Watch
/// alert (only when a prodrome shows), the Trigger Radar card and the Flare Mode switch.
struct FlareHomeCards: View {
    @Environment(FlareStore.self) private var flareStore
    @AppStorage(TabBarSettings.hiddenTabsKey) private var hiddenTabsRaw = TabBarSettings.defaultRaw
    @AppStorage(FlareStore.flareModeKey) private var flareMode = false

    private var flareTabHidden: Bool { TabBarSettings.decode(hiddenTabsRaw).contains(.flare) }

    var body: some View {
        Group {
            if let prodrome = EarlyFlareWatch.active(flareStore.biometrics) {
                EarlyFlareWatchCard(assessment: prodrome, showsButton: !flareTabHidden) {
                    flareStore.requestFlareTab(radar: false)
                }
            }
            if !flareTabHidden {
                Button {
                    flareStore.requestFlareTab(radar: true)
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Trigger Radar").font(.system(.headline, design: .rounded))
                        Text("Which foods came before your flares?")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, minHeight: flareMode ? 64 : 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("home.triggerRadar")
            }
            Toggle("Flare Mode", isOn: $flareMode)
                .font(.system(.body, design: .rounded, weight: .semibold))
                .tint(AppColors.calorie)
                .frame(minHeight: 56)
                .accessibilityIdentifier("home.flareMode")
        }
        .task { await flareStore.refreshFromHealthIfAvailable() }
    }
}

/// Early Flare Watch: shown when last night's HRV fell more than 15% below the 7-day baseline and
/// resting heart rate rose more than 5 bpm.
struct EarlyFlareWatchCard: View {
    let assessment: ProdromeAssessment
    let showsButton: Bool
    let openFlare: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Early Flare Watch")
                .font(.system(.headline, design: .rounded, weight: .bold))
            Text("\(assessment.summary()): early autonomic flare signal detected. Log a 10-second check-in and pause high-suspect foods for 48 hours.")
                .font(.subheadline)
            if showsButton {
                Button(action: openFlare) {
                    Text("Open Flare & Scores")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .frame(maxWidth: .infinity, minHeight: 56)
                }
                .buttonStyle(.borderedProminent)
                .tint(AppColors.calorie)
                .accessibilityIdentifier("home.earlyFlareWatch.open")
            }
        }
        .padding(.vertical, 6)
        .accessibilityElement(children: .contain)
    }
}
