import SwiftUI

/// One color per trigger category, so a flag reads the same on every card. Same values as Android.
func triggerFlagColor(_ id: String) -> Color {
    switch id {
    case "NIGHTSHADES": Color(hex: 0xD94F4F)
    case "GLUTEN": Color(hex: 0xD9962B)
    case "DAIRY": Color(hex: 0x4A90D9)
    case "ADDED_SUGAR": Color(hex: 0xD9578F)
    case "SEED_OILS": Color(hex: 0x8A6D3B)
    case "EMULSIFIERS": Color(hex: 0x8E5BD0)
    case "HIGH_FODMAP": Color(hex: 0x3FA37A)
    case "ALCOHOL": Color(hex: 0x8C2F4B)
    default: Color(hex: 0x7A7A7A)
    }
}

/// Pill badges for autoimmune trigger flags.
///
/// With `showsAll` false only the active `flags` show (diary rows). With it true every category
/// shows and the inactive ones are outlined, so a tap can add a flag the AI missed. A tap calls
/// `onToggle` with the category ID; with no `onToggle` the pills are display only.
struct TriggerFlagPills: View {
    let flags: [String]
    var showsAll = false
    var onToggle: ((String) -> Void)?

    @AppStorage(FlareStore.flareModeKey) private var flareMode = false

    private var ids: [String] {
        showsAll ? AutoimmuneTriggers.ids : AutoimmuneTriggers.ids.filter { flags.contains($0) }
    }

    var body: some View {
        if !ids.isEmpty {
            TriggerFlowLayout(spacing: 6) {
                ForEach(ids, id: \.self) { id in
                    pill(id)
                }
            }
        }
    }

    @ViewBuilder
    private func pill(_ id: String) -> some View {
        let active = flags.contains(id)
        let color = triggerFlagColor(id)
        let name = AutoimmuneTriggers.displayName(id)
        let label = Text(name)
            .font(.system(.caption, design: .rounded, weight: .semibold))
            .foregroundStyle(active ? Color.white : color)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(Capsule().fill(active ? color : Color.clear))
            .overlay(Capsule().strokeBorder(color.opacity(active ? 0 : 0.6), lineWidth: 1))
        if let onToggle {
            Button { onToggle(id) } label: {
                label
                    // 44 pt tall to tap (64 in Flare Mode) while the pill itself stays slim.
                    .frame(minHeight: flareMode ? 64 : 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(name) trigger flag")
            .accessibilityValue(active ? "On" : "Off")
            .accessibilityAddTraits(.isToggle)
            .accessibilityIdentifier("trigger.flag.\(id)")
        } else {
            label.accessibilityLabel("\(name) trigger flag on")
        }
    }
}

/// Lays its children out left to right and wraps to the next line.
struct TriggerFlowLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        arrange(in: proposal.width ?? .infinity, subviews: subviews).size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let result = arrange(in: bounds.width, subviews: subviews)
        for (index, frame) in result.frames.enumerated() {
            subviews[index].place(
                at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY),
                proposal: ProposedViewSize(frame.size)
            )
        }
    }

    private func arrange(in width: CGFloat, subviews: Subviews) -> (frames: [CGRect], size: CGSize) {
        var frames: [CGRect] = []
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0, x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            frames.append(CGRect(origin: CGPoint(x: x, y: y), size: size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
            maxX = max(maxX, x - spacing)
        }
        return (frames, CGSize(width: maxX, height: y + rowHeight))
    }
}
