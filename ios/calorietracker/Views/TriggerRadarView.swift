import SwiftUI

/// Trigger Radar: which foods came 24 to 72 hours before flare days. Patient View ranks the foods
/// and shows a lag timeline; Researcher View shows the N-of-1 numbers, biomarkers and the HL7 FHIR
/// export. Both can export the one-page clinician brief.
struct TriggerRadarView: View {
    @Environment(FlareStore.self) private var flareStore
    @Environment(FoodStore.self) private var foodStore
    @AppStorage(FlareStore.flareModeKey) private var flareMode = false

    @State private var researcher = false
    @State private var shareItem: ShareItem?
    @State private var fhirPreview: String?
    @State private var status: String?

    private struct ShareItem: Identifiable {
        let id = UUID()
        let url: URL
    }

    private var target: CGFloat { flareMode ? 64 : 44 }

    private var meals: [TriggerMeal] { foodStore.entries.map(\.triggerMeal) }

    private var result: TriggerAttributionEngine.Result {
        TriggerAttributionEngine.analyze(
            meals: meals, checkIns: flareStore.checkIns, rapid3: flareStore.rapid3, biometrics: flareStore.biometrics
        )
    }

    var body: some View {
        let analysis = self.result
        Form {
            Section {
                Picker("View", selection: $researcher) {
                    Text("Patient View").tag(false)
                    Text("Researcher View").tag(true)
                }
                .pickerStyle(.segmented)
                .frame(minHeight: target)
            }
            .listRowBackground(Color.clear)

            if !analysis.hasEnoughData {
                Section("Not enough data yet") {
                    Text("Trigger Radar needs a few flare days and calm days with meals logged. Settings > Autoimmune demo data loads a 30-day example.")
                        .font(.subheadline)
                }
                .listRowBackground(AppColors.appCard)
            } else if !researcher {
                patientView(analysis)
            } else {
                researcherView(analysis)
            }

            Section("Clinician brief") {
                Button {
                    exportBrief(analysis)
                } label: {
                    Text("Export Clinician Brief (PDF)").frame(maxWidth: .infinity, minHeight: target)
                }
                .buttonStyle(.borderedProminent)
                .tint(AppColors.calorie)
                .foregroundStyle(flareMode ? AppColors.flareInk : Color.white)
                .accessibilityIdentifier("radar.exportBrief")
                if let status { Text(status).font(.footnote).foregroundStyle(.secondary) }
            }
            .listRowBackground(AppColors.appCard)
        }
        .settingsList()
        .navigationTitle("Trigger Radar")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $shareItem) { item in ActivityShareSheet(activityItems: [item.url]) }
        .sheet(isPresented: Binding(get: { fhirPreview != nil }, set: { if !$0 { fhirPreview = nil } })) {
            fhirSheet
        }
    }

    // MARK: - Patient view

    @ViewBuilder
    private func patientView(_ result: TriggerAttributionEngine.Result) -> some View {
        Section("Ranked suspects") {
            ForEach(result.ranked) { stats in CulpritRow(stats: stats) }
        }
        .listRowBackground(AppColors.appCard)

        if let top = result.top {
            lagSection(result, top: top)
        }

        let adjusted = result.days.enumerated().filter { $0.element.confounderBadge != nil }
        if !adjusted.isEmpty {
            Section {
                ForEach(adjusted, id: \.offset) { pair in
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Day \(pair.offset + 1), \(pair.element.day.formatted(date: .abbreviated, time: .omitted))")
                        Text(pair.element.confounderBadge ?? "")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(AppColors.calorie)
                    }
                }
            } header: {
                Text("Flares sleep or stress may explain")
            } footer: {
                Text("These days count 40% less when blaming a food.")
            }
            .listRowBackground(AppColors.appCard)
        }

        eliminationSection(top: result.top)
    }

    @ViewBuilder
    private func lagSection(_ result: TriggerAttributionEngine.Result, top: TriggerAttributionEngine.TriggerStats) -> some View {
        let times = meals.filter { $0.flags.contains(top.id) }.map(\.time)
        let withLag = result.flareDays.filter { day in
            TriggerAttributionEngine.lagMarkers(anchor: day.anchor, mealTimes: times).contains { $0 >= 24 }
        }
        if let flare = withLag.max(by: { $0.anchor < $1.anchor }) ?? TriggerAttributionEngine.latestFlareDay(result) {
            Section {
                LagTimeline(
                    hoursBefore: TriggerAttributionEngine.lagMarkers(anchor: flare.anchor, mealTimes: times),
                    color: triggerFlagColor(top.id)
                )
            } header: {
                Text("72-hour lag: \(top.name)")
            } footer: {
                Text("Flare on \(flare.day.formatted(date: .abbreviated, time: .omitted)). Dots are \(top.name) meals; the shaded part is 24 to 72 hours before.")
            }
            .listRowBackground(AppColors.appCard)
        }
    }

    @ViewBuilder
    private func eliminationSection(top: TriggerAttributionEngine.TriggerStats?) -> some View {
        Section("Elimination test") {
            if let test = flareStore.eliminationTest {
                let name = AutoimmuneTriggers.displayName(test.triggerID)
                if !test.isFinished(today: .now) {
                    Text("Avoiding \(name): day \(test.dayNumber(today: .now)) of \(test.durationDays), \(test.daysLeft(today: .now)) days left.")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                    ProgressView(value: min(Double(test.dayNumber(today: .now)) / Double(test.durationDays), 1))
                        .tint(AppColors.calorie)
                    Button("Stop test", role: .destructive) { flareStore.stopEliminationTest() }
                        .frame(minHeight: target)
                } else {
                    if let stoppedAt = test.stoppedAt {
                        Text("The \(name) test was stopped on day \(test.dayNumber(today: stoppedAt)).")
                    } else {
                        Text("The 14-day \(name) test is finished. Compare how you felt with the days before.")
                    }
                    if let outcome = test.reintroduction {
                        Text("Reintroduction: \(outcome.label)")
                            .font(.system(.body, design: .rounded, weight: .semibold))
                    } else {
                        Text("After eating \(name) again, how did it go?")
                            .font(.system(.body, design: .rounded, weight: .semibold))
                        ForEach(ReintroductionOutcome.allCases, id: \.self) { choice in
                            Button(choice.label) { flareStore.recordReintroduction(choice) }
                                .frame(maxWidth: .infinity, minHeight: target)
                                .accessibilityIdentifier("radar.reintro.\(choice.rawValue)")
                        }
                    }
                    Button("Clear test", role: .destructive) { flareStore.clearEliminationTest() }
                        .frame(minHeight: target)
                }
            } else if let top {
                Text("Leave \(top.name) out for 14 days and keep logging.").font(.subheadline)
                Button {
                    flareStore.startEliminationTest(triggerID: top.id)
                } label: {
                    Text("Start 14-Day Elimination Test").frame(maxWidth: .infinity, minHeight: target)
                }
                .buttonStyle(.borderedProminent)
                .tint(AppColors.calorie)
                .foregroundStyle(flareMode ? AppColors.flareInk : Color.white)
                .accessibilityIdentifier("radar.startElimination")
            } else {
                Text("No likely trigger to test yet.").font(.subheadline)
            }
        }
        .listRowBackground(AppColors.appCard)
    }

    // MARK: - Researcher view

    @ViewBuilder
    private func researcherView(_ result: TriggerAttributionEngine.Result) -> some View {
        Section {
            ResearchTableRow(cells: ["Trigger", "Flare", "Calm", "Risk ratio", "Conf."], header: true)
            ForEach(result.ranked) { stats in
                ResearchTableRow(cells: [
                    stats.name,
                    "\(stats.exposedFlareDays)/\(stats.flareDays) \(percent(stats.flareExposureRate))",
                    "\(stats.exposedCalmDays)/\(stats.calmDays) \(percent(stats.calmExposureRate))",
                    ratioText(stats.riskRatio),
                    "\(Int(stats.confidence))%"
                ])
            }
        } header: {
            Text("N-of-1 lag correlation (de-identified)")
        } footer: {
            Text("Exposure = food eaten 24 to 72 hours before a day's check-in. Flare = joint pain 6+ or RAPID3 12+. Confounded flare days are weighted 0.6.")
        }
        .listRowBackground(AppColors.appCard)

        biomarkerSection(result)

        Section("Export") {
            Button {
                let bundle = FhirExport.bundle(checkIns: flareStore.checkIns, rapid3: flareStore.rapid3, promis: flareStore.promis)
                fhirPreview = bundle
            } label: {
                Text("Export HL7 FHIR JSON").frame(maxWidth: .infinity, minHeight: target)
            }
            .buttonStyle(.borderedProminent)
            .tint(AppColors.calorie)
            .foregroundStyle(flareMode ? AppColors.flareInk : Color.white)
            .accessibilityIdentifier("radar.exportFhir")
        }
        .listRowBackground(AppColors.appCard)
    }

    @ViewBuilder
    private func biomarkerSection(_ result: TriggerAttributionEngine.Result) -> some View {
        let calendar = Calendar.current
        let flareDays = Set(result.days.filter(\.isFlare).map(\.day))
        let flareChecks = flareStore.checkIns.filter { flareDays.contains(calendar.startOfDay(for: $0.timestamp)) }
        let calmChecks = flareStore.checkIns.filter { !flareDays.contains(calendar.startOfDay(for: $0.timestamp)) }
        Section {
            Text("CRP mg/L: flare days \(mean(flareChecks.compactMap(\.crpMgL))), calm days \(mean(calmChecks.compactMap(\.crpMgL)))")
            Text("ESR mm/hr: flare days \(mean(flareChecks.compactMap(\.esrMmHr))), calm days \(mean(calmChecks.compactMap(\.esrMmHr)))")
            if let last = flareStore.checkIns.last(where: { $0.crpMgL != nil }) {
                Text("Latest CRP \(String(format: "%.1f", last.crpMgL ?? 0)) mg/L, ESR \(last.esrMmHr.map { String(Int($0)) } ?? "n/a") mm/hr")
                    .font(.footnote)
            }
            if let top = result.top {
                Text("Top exposure: \(top.name), before \(top.exposedFlareDays) of \(top.flareDays) flare days.").font(.footnote)
            }
            Text("Logged: \(flareStore.checkIns.count) check-ins, \(flareStore.rapid3.count) RAPID3, \(flareStore.promis.count) PROMIS-29.").font(.footnote)
        } header: {
            Text("Biomarkers alongside diet")
        }
        .listRowBackground(AppColors.appCard)
    }

    private func mean(_ values: [Double]) -> String {
        values.isEmpty ? "n/a" : String(format: "%.1f", values.reduce(0, +) / Double(values.count))
    }

    private func percent(_ rate: Double) -> String { "\(Int(rate * 100))%" }

    private func ratioText(_ ratio: Double?) -> String {
        guard let ratio else { return "n/a" }
        return ratio.isInfinite ? "inf" : String(format: "%.1f", ratio)
    }

    // MARK: - Exports

    private func exportBrief(_ result: TriggerAttributionEngine.Result) {
        let brief = ClinicianBrief.build(
            condition: flareStore.condition, attribution: result,
            checkIns: flareStore.checkIns, rapid3: flareStore.rapid3, promis: flareStore.promis
        )
        do {
            shareItem = ShareItem(url: try ClinicianBriefPDF.write(brief))
            status = "Brief ready."
        } catch {
            status = "Could not write the PDF."
        }
    }

    private var fhirSheet: some View {
        NavigationStack {
            ScrollView {
                Text(fhirPreviewText)
                    .font(.system(.caption2, design: .monospaced))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .navigationTitle("HL7 FHIR JSON")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { fhirPreview = nil }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Share") { shareFhir() }
                }
            }
        }
    }

    private var fhirPreviewText: String {
        guard let json = fhirPreview else { return "" }
        let limit = 2500
        return json.count > limit ? String(json.prefix(limit)) + "\n... (\(json.count) characters in the file)" : json
    }

    private func shareFhir() {
        guard let json = fhirPreview else { return }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("fhir-bundle.json")
        do {
            try json.write(to: url, atomically: true, encoding: .utf8)
            fhirPreview = nil
            shareItem = ShareItem(url: url)
        } catch {
            status = "Could not write the file."
        }
    }
}

private struct CulpritRow: View {
    let stats: TriggerAttributionEngine.TriggerStats

    private var color: Color {
        switch stats.verdict {
        case .likelyTrigger: triggerFlagColor(stats.id)
        case .possible: Color(hex: 0xD9962B)
        case .safe: Color(hex: 0x3FA37A)
        case .notTested: Color(hex: 0x7A7A7A)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(stats.name).font(.system(.headline, design: .rounded))
                Spacer()
                Text(stats.verdict == .safe ? "Safe" : "\(Int(stats.confidence))%")
                    .font(.system(.title3, design: .rounded, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(color)
            }
            Text(stats.verdict.label).font(.subheadline.weight(.semibold)).foregroundStyle(color)
            ProgressView(value: stats.confidence / 100).tint(color)
            Text("Before \(stats.exposedFlareDays) of \(stats.flareDays) flare days and \(stats.exposedCalmDays) of \(stats.calmDays) calm days.")
                .font(.caption)
                .foregroundStyle(.secondary)
            if stats.confounderAdjusted {
                Text("Confounder Adjusted (Sleep < 5.5h)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

/// A 72-hour bar ending at the flare. Left is 72 hours before, right is the flare.
private struct LagTimeline: View {
    let hoursBefore: [Double]
    let color: Color

    var body: some View {
        VStack(spacing: 4) {
            GeometryReader { proxy in
                let width = proxy.size.width
                let x = { (hours: Double) -> CGFloat in width * CGFloat(1 - hours / 72) }
                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 4).fill(Color.primary.opacity(0.10)).frame(height: 18)
                    RoundedRectangle(cornerRadius: 4).fill(color.opacity(0.18)).frame(width: x(24), height: 18)
                    ForEach(Array(hoursBefore.enumerated()), id: \.offset) { _, hours in
                        Circle().fill(color).frame(width: 18, height: 18).position(x: x(hours), y: proxy.size.height / 2)
                    }
                    Rectangle().fill(AppColors.flareError).frame(width: 4).position(x: width - 2, y: proxy.size.height / 2)
                        .frame(height: proxy.size.height)
                }
            }
            .frame(height: 36)
            HStack {
                Text("72 h before")
                Spacer()
                Text("24 h")
                Spacer()
                Text("Flare")
            }
            .font(.caption2)
            .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Timeline of \(hoursBefore.count) meals in the 72 hours before the flare")
    }
}

private struct ResearchTableRow: View {
    let cells: [String]
    var header = false

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
                Text(cell)
                    .font(.system(.caption, design: .rounded, weight: header ? .bold : .regular))
                    .monospacedDigit()
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .layoutPriority(index == 0 ? 1 : 0)
            }
        }
    }
}
