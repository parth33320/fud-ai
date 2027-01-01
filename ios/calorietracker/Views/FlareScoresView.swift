import SwiftUI

/// Flare & Scores: the 15-second daily check-in, the RAPID3 and PROMIS-29 questionnaires, the
/// smartwatch recovery card, Trigger Radar and the Flare Mode switch. In Flare Mode every control
/// is at least 64 pt tall (44 pt otherwise) and the app turns to the low-glare dark theme.
struct FlareScoresView: View {
    @Environment(FlareStore.self) private var flareStore
    @Environment(FoodStore.self) private var foodStore
    @AppStorage(FlareStore.flareModeKey) private var flareMode = false

    @State private var pain = 0
    @State private var fatigue = 0
    @State private var gut = 0
    @State private var crpText = ""
    @State private var esrText = ""
    @State private var status: String?
    @State private var selectedTags: Set<String> = []
    @State private var spoken = ""
    @State private var dictation = NoteDictation()
    @State private var showsRadar = false

    private var target: CGFloat { flareMode ? 64 : 44 }

    var body: some View {
        NavigationStack {
            Form {
                flareModeSection
                conditionSection
                radarSection
                BiometricsCard()
                checkInSection
                Rapid3Section(target: target)
                PromisSection(target: target)
                demoSection
            }
            .settingsList()
            .navigationTitle("Flare & Scores")
            .navigationBarTitleDisplayMode(.large)
            .navigationDestination(isPresented: $showsRadar) { TriggerRadarView() }
        }
        .onAppear(perform: openRadarIfRequested)
        .onChange(of: flareStore.radarRequested) { _, _ in openRadarIfRequested() }
        .onChange(of: spoken) { _, text in applySpoken(text) }
        .onDisappear { dictation.discard() }
    }

    private func openRadarIfRequested() {
        guard flareStore.radarRequested else { return }
        flareStore.radarRequested = false
        showsRadar = true
    }

    // MARK: - Sections

    private var flareModeSection: some View {
        Section {
            Toggle(isOn: $flareMode) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Flare Mode").font(.system(.headline, design: .rounded))
                    Text("Low-glare dark theme, larger buttons and voice check-in")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .tint(AppColors.calorie)
            .frame(minHeight: target)
            .accessibilityIdentifier("flare.flareMode")
        }
        .listRowBackground(AppColors.appCard)
    }

    private var conditionSection: some View {
        Section("Primary condition") {
            Picker("Condition", selection: Binding(
                get: { flareStore.condition },
                set: { flareStore.setCondition($0) }
            )) {
                Text("Not selected").tag(AutoimmuneCondition?.none)
                ForEach(AutoimmuneCondition.allCases) { condition in
                    Text(condition.label).tag(AutoimmuneCondition?.some(condition))
                }
            }
            .frame(minHeight: target)
        }
        .listRowBackground(AppColors.appCard)
    }

    private var radarSection: some View {
        Section {
            NavigationLink {
                TriggerRadarView()
            } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Trigger Radar").font(.system(.headline, design: .rounded))
                    Text("See which foods came 24 to 72 hours before your flares.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                .frame(minHeight: target, alignment: .leading)
            }
            .accessibilityIdentifier("flare.openRadar")
        }
        .listRowBackground(AppColors.appCard)
    }

    private var checkInSection: some View {
        Section {
            NoteDictationBar(dictation: dictation, text: $spoken)
                .frame(minHeight: target)
            ScoreSlider(title: "Joint pain", value: $pain, target: target, flareAt: SymptomCheckIn.flarePain)
            ScoreSlider(title: "Fatigue", value: $fatigue, target: target)
            ScoreSlider(title: "Gut symptoms", value: $gut, target: target)
            if let active = flareStore.condition {
                VStack(alignment: .leading, spacing: 8) {
                    Text("\(active.label) symptoms today").font(.system(.subheadline, weight: .semibold))
                    ForEach(active.symptomTags) { tag in
                        let on = selectedTags.contains(tag.key)
                        Toggle(tag.label, isOn: Binding(
                            get: { on },
                            set: { if $0 { selectedTags.insert(tag.key) } else { selectedTags.remove(tag.key) } }
                        ))
                        .toggleStyle(.button)
                        .tint(AppColors.calorie)
                        .frame(minHeight: target)
                        .accessibilityIdentifier("flare.tag.\(tag.key)")
                    }
                }
            }
            DisclosureGroup("Biomarkers (optional)") {
                TextField("CRP mg/L", text: $crpText).keyboardType(.decimalPad).frame(minHeight: target)
                TextField("ESR mm/hr", text: $esrText).keyboardType(.decimalPad).frame(minHeight: target)
            }
            Button {
                saveCheckIn(pain: pain, fatigue: fatigue, gut: gut)
                crpText = ""
                esrText = ""
            } label: {
                Text("Save check-in")
                    .font(.system(.headline, design: .rounded))
                    .frame(maxWidth: .infinity, minHeight: target)
            }
            .buttonStyle(.borderedProminent)
            .tint(AppColors.calorie)
            .foregroundStyle(flareMode ? AppColors.flareInk : Color.white)
            .accessibilityIdentifier("flare.saveCheckIn")
            if let status {
                Text(status).font(.footnote).foregroundStyle(.secondary)
            }
            if let last = flareStore.checkIns.last {
                Text("Last: \(last.timestamp.formatted(date: .abbreviated, time: .shortened))  pain \(last.jointPain), fatigue \(last.fatigue), gut \(last.gutSymptoms)\(last.isPainFlare ? "  (flare day)" : "")")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        } header: {
            Text("Daily flare check-in")
        } footer: {
            Text("Tap the microphone and say, for example: pain 6, fatigue 7, gut 2.")
        }
        .listRowBackground(AppColors.appCard)
    }

    private var demoSection: some View {
        Section {
            if flareStore.checkIns.isEmpty {
                Button("Load 30-Day Synthetic Patient Cohort") {
                    flareStore.loadDemoCohort(into: foodStore)
                }
                .frame(minHeight: target)
            }
            if let message = flareStore.statusMessage {
                Text(message).font(.footnote).foregroundStyle(.secondary)
            }
        }
        .listRowBackground(AppColors.appCard)
    }

    // MARK: - Actions

    private func decimal(_ text: String) -> Double? {
        Double(text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: "."))
            .flatMap { $0 >= 0 ? $0 : nil }
    }

    private func saveCheckIn(pain: Int, fatigue: Int, gut: Int) {
        // Only the active condition's tags are kept, in the order they are offered.
        let tags = (flareStore.condition?.symptomTags ?? []).map(\.key).filter { selectedTags.contains($0) }
        flareStore.addCheckIn(SymptomCheckIn(
            jointPain: pain, fatigue: fatigue, gutSymptoms: gut,
            crpMgL: decimal(crpText), esrMmHr: decimal(esrText),
            conditionTags: tags
        ))
        selectedTags = []
        status = "Check-in saved"
    }

    /// Reads a spoken check-in. With Flare Mode on and all three numbers heard, it saves at once.
    private func applySpoken(_ text: String) {
        guard !text.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        let heard = VoiceCheckInParser.parse(text)
        spoken = ""
        if let value = heard.jointPain { pain = value }
        if let value = heard.fatigue { fatigue = value }
        if let value = heard.gut { gut = value }
        if heard.isEmpty {
            status = "Did not hear scores. Say for example: pain 6, fatigue 7, gut 2."
        } else if let p = heard.jointPain, let f = heard.fatigue, let g = heard.gut, flareMode {
            saveCheckIn(pain: p, fatigue: f, gut: g)
            status = "Heard pain \(p), fatigue \(f), gut \(g). Saved."
        } else {
            status = "Heard your scores. Check them and tap Save."
        }
    }
}

/// A 0-10 slider with minus and plus buttons, for a hand that cannot drag a thumb precisely.
/// With `flareAt`, a value at or above it shows as an amber "Flare day" badge straight away.
struct ScoreSlider: View {
    let title: String
    @Binding var value: Int
    let target: CGFloat
    var flareAt: Int? = nil

    private var isFlare: Bool { flareAt.map { value >= $0 } ?? false }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title)
                Spacer()
                Text(flareAt.map { SymptomCheckIn.painReading(value, flareAt: $0) } ?? "\(value) / 10")
                    .font(.system(.title3, design: .rounded, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(isFlare ? AppColors.flareInk : Color.primary)
                    .padding(.horizontal, isFlare ? 12 : 0)
                    .padding(.vertical, isFlare ? 4 : 0)
                    .background(Capsule().fill(isFlare ? Color(red: 1, green: 180 / 255, blue: 84 / 255) : Color.clear))
                    .accessibilityIdentifier(isFlare ? "flare.painBadge" : "flare.score.\(title)")
            }
            HStack(spacing: 4) {
                Button { value = max(0, value - 1) } label: {
                    Image(systemName: "minus")
                        .frame(width: target, height: target)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.bordered)
                .accessibilityLabel("Decrease \(title)")
                Slider(
                    value: Binding(get: { Double(value) }, set: { value = Int($0.rounded()) }),
                    in: 0...10, step: 1
                )
                .frame(minHeight: target)
                .accessibilityLabel("\(title), 0 to 10")
                Button { value = min(10, value + 1) } label: {
                    Image(systemName: "plus")
                        .frame(width: target, height: target)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.bordered)
                .accessibilityLabel("Increase \(title)")
            }
            .buttonStyle(.bordered)
        }
        .padding(.vertical, 2)
    }
}

// MARK: - RAPID3

private struct Rapid3Section: View {
    let target: CGFloat
    @Environment(FlareStore.self) private var flareStore
    @State private var expanded = false
    @State private var items = Array(repeating: 0, count: Rapid3.functionItemCount)
    @State private var pain = 0
    @State private var global = 0

    private var function: Double { Rapid3.functionScore(items) ?? 0 }
    private var live: Double { Rapid3.score(functionScore: function, pain: Double(pain), global: Double(global)) ?? 0 }

    var body: some View {
        Section {
            if let last = flareStore.rapid3.last {
                Text("Last: \(last.score, specifier: "%.1f") / 30, \(last.category.label)\(last.isFlare ? " (flare)" : "")  \(last.timestamp.formatted(date: .abbreviated, time: .omitted))")
            } else {
                Text("No RAPID3 yet").foregroundStyle(.secondary)
            }
            Button(expanded ? "Hide questionnaire" : "Fill in RAPID3") { expanded.toggle() }
                .frame(minHeight: target)
            if expanded {
                Text("How hard is each activity today? 0 = no difficulty, 1 = some, 2 = much, 3 = unable.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                ForEach(Rapid3.functionItems.indices, id: \.self) { index in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(Rapid3.functionItems[index]).font(.subheadline)
                        Picker(Rapid3.functionItems[index], selection: $items[index]) {
                            ForEach(0...Rapid3.functionItemMax, id: \.self) { Text("\($0)").tag($0) }
                        }
                        .pickerStyle(.segmented)
                        .frame(minHeight: target)
                    }
                }
                ScoreSlider(title: "Pain today", value: $pain, target: target)
                ScoreSlider(title: "Overall, how are you doing? (0 = very well, 10 = very badly)", value: $global, target: target)
                Text("Function \(function, specifier: "%.1f") + pain \(pain) + global \(global) = \(live, specifier: "%.1f") / 30 (\(Rapid3.category(live).label))")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .monospacedDigit()
                Button {
                    if let entry = Rapid3.entry(functionItems: items, pain: Double(pain), global: Double(global)) {
                        flareStore.addRapid3(entry)
                    }
                } label: {
                    Text("Save RAPID3").frame(maxWidth: .infinity, minHeight: target)
                }
                .buttonStyle(.borderedProminent)
                .tint(AppColors.calorie)
            }
        } header: {
            Text("RAPID3")
        }
        .listRowBackground(AppColors.appCard)
    }
}

// MARK: - PROMIS-29

private struct PromisSection: View {
    let target: CGFloat
    @Environment(FlareStore.self) private var flareStore
    @State private var expanded = false
    @State private var answers: [String: Int] = [:]
    @State private var painIntensity = 0

    private var total: Int { Promis29.Domain.allCases.count * Promis29.itemsPerDomain }

    private func key(_ domain: Promis29.Domain, _ index: Int) -> String { "\(domain.rawValue)#\(index)" }

    var body: some View {
        Section {
            let latest = flareStore.promis.last
            let previous = flareStore.promis.count >= 2 ? flareStore.promis[flareStore.promis.count - 2] : nil
            if let latest {
                Text(latest.timestamp.formatted(date: .abbreviated, time: .omitted)).font(.caption)
                ForEach(Promis29.Domain.allCases) { domain in
                    if let t = latest.tScores[domain.rawValue] {
                        let before = previous?.tScores[domain.rawValue]
                        let flagged = before.map { Promis29.isMeaningfulWorsening(domain, previous: $0, current: t) } ?? false
                        HStack {
                            Text(domain.label)
                            Spacer()
                            Text("T \(String(format: "%.1f", t))\(flagged ? "  worse: meaningful" : "")")
                                .monospacedDigit()
                                .fontWeight(flagged ? .bold : .regular)
                                .foregroundStyle(flagged ? AppColors.flareError : Color.primary)
                        }
                    }
                }
                Text("T-scores are estimated from a linear approximation, not the licensed HealthMeasures tables. 50 is the population average. A worsening of \(Int(Promis29.meaningfulChange)) points or more is flagged.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                Text("No PROMIS-29 yet").foregroundStyle(.secondary)
            }
            Button(expanded ? "Hide questionnaire" : "Fill in PROMIS-29") { expanded.toggle() }
                .frame(minHeight: target)
            if expanded {
                Text("Answer for the past 7 days. Each item is 1 to 5.").font(.footnote).foregroundStyle(.secondary)
                ForEach(Promis29.Domain.allCases) { domain in
                    VStack(alignment: .leading, spacing: 6) {
                        Text(domain.label).font(.system(.headline, design: .rounded))
                        Text(domain.scaleHint).font(.caption).foregroundStyle(.secondary)
                        ForEach(domain.items.indices, id: \.self) { index in
                            Text(domain.items[index]).font(.subheadline)
                            Picker(domain.items[index], selection: Binding(
                                get: { answers[key(domain, index)] ?? 0 },
                                set: { answers[key(domain, index)] = $0 }
                            )) {
                                ForEach(Promis29.itemMin...Promis29.itemMax, id: \.self) { Text("\($0)").tag($0) }
                            }
                            .pickerStyle(.segmented)
                            .frame(minHeight: target)
                        }
                    }
                }
                ScoreSlider(title: "Pain intensity (0 = none, 10 = worst)", value: $painIntensity, target: target)
                Text("\(answers.count) of \(total) answered").monospacedDigit()
                Button {
                    save()
                } label: {
                    Text("Save PROMIS-29").frame(maxWidth: .infinity, minHeight: target)
                }
                .buttonStyle(.borderedProminent)
                .tint(AppColors.calorie)
                .disabled(answers.count != total)
            }
        } header: {
            Text("PROMIS-29 profile")
        }
        .listRowBackground(AppColors.appCard)
    }

    private func save() {
        var byDomain: [Promis29.Domain: [Int]] = [:]
        for domain in Promis29.Domain.allCases {
            byDomain[domain] = (0..<Promis29.itemsPerDomain).map { answers[key(domain, $0)] ?? 0 }
        }
        guard let entry = Promis29.entry(answers: byDomain, painIntensity: painIntensity) else { return }
        flareStore.addPromis(entry)
        answers = [:]
        painIntensity = 0
        expanded = false
    }
}
