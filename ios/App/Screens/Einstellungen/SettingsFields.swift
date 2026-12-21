import SwiftUI

struct SettingsField<Content: View>: View {
    var divided = true
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if divided { SchoolDivider() }
            VStack(alignment: .leading, spacing: 14) { content() }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
        }
    }
}

struct FieldLabel: View {
    let title: String
    init(_ title: String) { self.title = title }
    var body: some View {
        Text(title).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct FieldHelp: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
            .lineSpacing(3).fixedSize(horizontal: false, vertical: true)
    }
}

struct SettingsSegments: View {
    let parts: [Seg]
    var body: some View {
        Text(attributed).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
            .lineSpacing(3).fixedSize(horizontal: false, vertical: true)
    }

    private var attributed: AttributedString {
        var result = AttributedString()
        for part in parts {
            var value = AttributedString(part.text)
            if part.mono { value.font = SchoolFont.chip }
            if part.faint { value.foregroundColor = SchoolColor.faint }
            if part.bold { value.font = SchoolFont.buttonSmall }
            result.append(value)
        }
        return result
    }
}

struct SettingsPair<Label: View, Control: View>: View {
    @Environment(\.dynamicTypeSize) private var size
    var wrap = false
    @ViewBuilder var label: () -> Label
    @ViewBuilder var control: () -> Control

    var body: some View {
        SettingsPairLayout(stack: size.isAccessibilitySize, wrap: wrap) {
            label()
            control()
        }
    }
}

// Let the description wrap while keeping a legible minimum width beside the control.
private struct SettingsPairLayout: Layout {
    let stack: Bool
    let wrap: Bool

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        arrange(proposal.width, subviews).size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let items = arrange(bounds.width, subviews).items
        for (view, item) in zip(subviews, items) {
            view.place(at: CGPoint(x: bounds.minX + item.minX, y: bounds.minY + item.minY),
                       anchor: .topLeading, proposal: ProposedViewSize(item.size))
        }
    }

    private func arrange(_ available: CGFloat?, _ subviews: Subviews) -> (size: CGSize, items: [CGRect]) {
        guard subviews.count == 2 else { return (.zero, []) }
        let natural = subviews[0].sizeThatFits(.unspecified)
        let control = subviews[1].sizeThatFits(.unspecified)
        let ideal = natural.width + 12 + control.width
        let width = available.flatMap { $0.isFinite ? $0 : nil } ?? ideal
        let room = width - control.width - 12
        if !stack && room >= (wrap ? natural.width : min(natural.width, 110)) {
            let label = subviews[0].sizeThatFits(ProposedViewSize(width: room, height: nil))
            let height = max(label.height, control.height)
            let left = CGRect(x: 0, y: (height - label.height) / 2, width: room, height: label.height)
            let right = CGRect(x: width - control.width, y: (height - control.height) / 2,
                               width: control.width, height: control.height)
            return (CGSize(width: width, height: height), [left, right])
        }
        let proposal = ProposedViewSize(width: width, height: nil)
        let label = subviews[0].sizeThatFits(proposal)
        let below = subviews[1].sizeThatFits(proposal)
        let top = CGRect(x: 0, y: 0, width: width, height: label.height)
        let bottom = CGRect(x: 0, y: label.height + 10, width: below.width, height: below.height)
        return (CGSize(width: width, height: bottom.maxY), [top, bottom])
    }
}

struct SettingRow<Control: View>: View {
    let label: String
    let help: String?
    let wrap: Bool
    let control: () -> Control

    init(_ label: String, _ help: String? = nil, wrap: Bool = false, @ViewBuilder control: @escaping () -> Control) {
        self.label = label
        self.help = help
        self.wrap = wrap
        self.control = control
    }

    var body: some View {
        SettingsField {
            SettingsPair(wrap: wrap) {
                VStack(alignment: .leading, spacing: 3) {
                    FieldLabel(label)
                    if let help { FieldHelp(help) }
                }
            } control: {
                control()
            }
        }
    }
}

struct SettingToggle: View {
    @Environment(SettingsStore.self) private var store
    let key: String
    let value: Bool
    let title: String
    let help: String?
    let accessibility: String

    init(_ key: String, _ value: Bool, _ title: String, _ help: String? = nil, accessibility: String? = nil) {
        self.key = key
        self.value = value
        self.title = title
        self.help = help
        self.accessibility = accessibility ?? title
    }

    var body: some View {
        SettingsField {
            Toggle(isOn: Binding(get: { value }, set: { store.save([key: $0]) })) {
                VStack(alignment: .leading, spacing: 3) {
                    FieldLabel(title)
                    if let help { FieldHelp(help) }
                }
            }
            .tint(SchoolColor.primary)
            .accessibilityLabel(accessibility)
            .accessibilityHint(help ?? "")
        }
    }
}

struct SettingTime: View {
    @Environment(SettingsStore.self) private var store
    let key: String
    let value: String
    let label: String
    let hour: String?

    init(_ key: String, _ value: String, _ label: String, hour: String? = nil) {
        self.key = key
        self.value = value
        self.label = label
        self.hour = hour
    }

    // Use a winter date without a DST transition, even on the day clocks change.
    private var time: Binding<Date> {
        Binding {
            let minutes = minutesOf(value) ?? 0
            let components = DateComponents(year: 2026, month: 1, day: 15, hour: minutes / 60, minute: minutes % 60)
            return Berlin.calendar.date(from: components) ?? Date()
        } set: { date in
            let parts = Berlin.calendar.dateComponents([.hour, .minute], from: date)
            let clock = String(format: "%02d:%02d", parts.hour ?? 0, parts.minute ?? 0)
            if let hour { store.save([key: [hour: clock]]) }
            else { store.save([key: clock]) }
        }
    }

    var body: some View {
        DatePicker(label, selection: time, displayedComponents: .hourAndMinute)
            .labelsHidden()
            .datePickerStyle(.compact)
            .environment(\.locale, Locale(identifier: "de_DE"))
            .environment(\.timeZone, Berlin.timeZone)
            .accessibilityLabel(label)
    }
}

struct SettingSelect<Option: Hashable>: View {
    @Environment(SettingsStore.self) private var store
    let key: String
    let value: Option
    let options: [Option]
    let label: String
    let format: (Option) -> String

    init(_ key: String, _ value: Option, _ options: [Option], _ label: String, _ format: @escaping (Option) -> String) {
        self.key = key
        self.value = value
        self.options = options
        self.label = label
        self.format = format
    }

    var body: some View {
        Menu {
            Picker(label, selection: Binding(get: { value }, set: { store.save([key: $0]) })) {
                ForEach(options, id: \.self) { item in Text(format(item)).tag(item) }
            }
        } label: {
            HStack(spacing: 8) {
                Text(format(value)).font(SchoolFont.bodySmall).fixedSize(horizontal: false, vertical: true)
                icon("caret-right").resizable().frame(width: 14, height: 14).rotationEffect(.degrees(90))
            }
            .foregroundStyle(SchoolColor.ink)
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .frame(minHeight: 40)
            .overlay(RoundedRectangle(cornerRadius: SchoolRadius.control).strokeBorder(SchoolColor.borderStrong))
        }
        .accessibilityLabel(label)
        .accessibilityValue(format(value))
    }
}

// Fit whole chips on each line. Large labels may wrap inside a single chip.
struct SettingsFlow: Layout {
    var gap: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        arrange(proposal.width ?? .infinity, subviews).size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let items = arrange(bounds.width, subviews).items
        for (view, item) in zip(subviews, items) {
            view.place(at: CGPoint(x: bounds.minX + item.minX, y: bounds.minY + item.minY),
                       anchor: .topLeading, proposal: ProposedViewSize(item.size))
        }
    }

    private func arrange(_ width: CGFloat, _ subviews: Subviews) -> (size: CGSize, items: [CGRect]) {
        var items: [CGRect] = []
        var x: CGFloat = 0
        var y: CGFloat = 0
        var height: CGFloat = 0
        var usedWidth: CGFloat = 0
        for view in subviews {
            var size = view.sizeThatFits(.unspecified)
            if size.width > width { size = view.sizeThatFits(ProposedViewSize(width: width, height: nil)) }
            if x > 0 && x + size.width > width {
                x = 0
                y += height + gap
                height = 0
            }
            let frame = CGRect(origin: CGPoint(x: x, y: y), size: size)
            items.append(frame)
            x = frame.maxX + gap
            height = max(height, size.height)
            usedWidth = max(usedWidth, frame.maxX)
        }
        return (CGSize(width: usedWidth, height: y + height), items)
    }
}

struct SettingSegments: View {
    let labels: [(String, String)]
    let value: String
    let title: String
    let action: (String) -> Void

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 1) { options }.fixedSize()
            VStack(alignment: .leading, spacing: 1) { options }
        }
        .padding(4)
        .background(SchoolColor.sunken, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }

    private var options: some View {
        ForEach(labels.indices, id: \.self) { index in
            let item = labels[index]
            Button { action(item.0) } label: {
                Text(item.1).font(SchoolFont.segmented)
                    .foregroundStyle(item.0 == value ? SchoolColor.ink : SchoolColor.muted)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(item.0 == value ? SchoolColor.surface : Color.clear,
                                in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(item.0 == value ? .isSelected : [])
        }
    }
}
