import SwiftUI

/// Smartwatch recovery numbers: connect Apple Health and see the 7-day baseline. A Form section.
struct BiometricsCard: View {
    @Environment(FlareStore.self) private var flareStore
    @AppStorage(FlareStore.flareModeKey) private var flareMode = false

    private func format(_ value: Double?) -> String {
        value.map { String(format: "%.1f", $0) } ?? "--"
    }

    var body: some View {
        Section {
            if let latest = flareStore.biometrics.last {
                let baseline = BiometricBaselineEngine.baseline(flareStore.biometrics, asOf: latest.measuredAt)
                Text("Latest (\(latest.measuredAt.formatted(date: .abbreviated, time: .omitted))): HRV \(format(latest.hrvRmssdMs)) ms, resting HR \(format(latest.restingHrBpm)) bpm, sleep \(format(latest.sleepHours)) h")
                    .font(.subheadline)
                Text("7-day median: HRV \(format(baseline.hrvMs)) ms, resting HR \(format(baseline.restingHrBpm)) bpm, sleep \(format(baseline.sleepHours)) h (\(baseline.daysUsed) days)")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } else {
                Text("No readings yet. Connect Apple Health to track overnight HRV, resting heart rate and sleep.")
                    .font(.subheadline)
            }
            Button {
                Task { await flareStore.syncFromHealth() }
            } label: {
                HStack {
                    Text("Sync from Apple Health")
                    if flareStore.isSyncing { ProgressView() }
                }
                .frame(maxWidth: .infinity, minHeight: flareMode ? 64 : 44)
            }
            .disabled(flareStore.isSyncing)
            .accessibilityIdentifier("flare.syncHealth")
            if let message = flareStore.statusMessage {
                Text(message).font(.footnote).foregroundStyle(.secondary)
            }
        } header: {
            Text("Smartwatch recovery")
        } footer: {
            Text("Apple Health records HRV as SDNN, not RMSSD. The Early Flare Watch compares it with your own 7-day median, so the signal works the same.")
        }
        .listRowBackground(AppColors.appCard)
    }
}
