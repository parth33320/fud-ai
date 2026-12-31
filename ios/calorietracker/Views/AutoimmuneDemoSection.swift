import SwiftUI

/// Settings > Data Management > Autoimmune demo data: loads the 30-day synthetic patient cohort,
/// shifted so its last day is today, and removes exactly those entries again.
struct AutoimmuneDemoSection: View {
    @Environment(FlareStore.self) private var flareStore
    @Environment(FoodStore.self) private var foodStore
    @State private var message: String?

    var body: some View {
        Section {
            Button {
                flareStore.loadDemoCohort(into: foodStore)
                message = flareStore.statusMessage
            } label: {
                Label("Load 30-Day Synthetic Patient Cohort", systemImage: "flask")
            }
            .accessibilityIdentifier("settings.demo.load")
            Button(role: .destructive) {
                flareStore.resetDemoData(from: foodStore)
                message = flareStore.statusMessage
            } label: {
                Label("Reset Demo Data", systemImage: "arrow.counterclockwise")
            }
            .accessibilityIdentifier("settings.demo.reset")
        } header: {
            Text("Autoimmune demo data")
        } footer: {
            Text(message ?? "Adds 30 days of meals, watch data, check-ins and scores that end today. Reset removes only the demo entries. Demo meals stay on this phone and are never written to Apple Health.")
        }
        .listRowBackground(AppColors.appCard)
    }
}
