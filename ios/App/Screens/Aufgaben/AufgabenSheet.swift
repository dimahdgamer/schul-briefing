import SwiftUI
import UIKit

struct AufgabenSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var draft: AufgabenDraft
    @State private var busy = false
    @State private var message = ""
    @State private var invalid = ""
    @State private var confirmingDelete = false
    @State private var picker: AufgabenPicker?
    @State private var detent: PresentationDetent
    @FocusState private var focused: String?

    init(draft: AufgabenDraft) {
        _draft = State(initialValue: draft)
        _detent = State(initialValue: draft.kind == .exams ? .large : .medium)
    }

    var body: some View {
        ScrollViewReader { reader in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    heading.id("header")
                    if !message.isEmpty { SchoolNotice(message, tone: .red) }
                    switch draft.kind {
                    case .homework: homework
                    case .exams: exam
                    case .leaves: leave
                    }
                    footer
                }
                .disabled(busy)
                .padding(.horizontal, 18)
                .padding(.top, 26)
                .padding(.bottom, 18)
                .frame(maxWidth: 520, alignment: .leading)
                .frame(maxWidth: .infinity)
                .onChange(of: message) { _, value in
                    guard !value.isEmpty else { return }
                    reader.scrollTo("header", anchor: .top)
                    UIAccessibility.post(notification: .announcement, argument: value)
                }
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .onAppear { if typeSize.isAccessibilitySize { detent = .large } }
        .presentationDetents([.medium, .large], selection: $detent)
        .presentationBackground(SchoolColor.surface)
        .presentationCornerRadius(SchoolRadius.sheet)
        .interactiveDismissDisabled(busy)
        .alert("Diesen Eintrag wirklich löschen?", isPresented: $confirmingDelete) {
            Button("Abbrechen", role: .cancel) {}
            Button("OK", role: .destructive) { save(delete: true) }
        }
        .sheet(item: $picker) { selection in
            AufgabenDatePicker(selection: selection) { value in
                set(selection.id, value)
            }.schoolForm()
        }
    }

    private var heading: some View {
        let title = Text(draft.title).font(SchoolFont.sheetTitle)
            .foregroundStyle(SchoolColor.ink).accessibilityAddTraits(.isHeader)
        let cancel = SchoolButton("Abbrechen", kind: .ghost, small: true) { dismiss() }
            .hoverEffect(.highlight)
        return ViewThatFits(in: .horizontal) {
            HStack(spacing: 8) { title.fixedSize(); Spacer(minLength: 0); cancel.fixedSize() }
            VStack(alignment: .leading, spacing: 4) {
                title
                cancel.frame(maxWidth: .infinity, alignment: .trailing)
            }
        }
    }

    private var footer: some View {
        pair {
            if draft.existingID != nil {
                Button(role: .destructive) { confirmingDelete = true } label: {
                    Text("Löschen").font(SchoolFont.button).foregroundStyle(SchoolColor.red)
                        .padding(.horizontal, 12).frame(minHeight: 44)
                }.hoverEffect(.highlight)
            }
            SchoolButton(draft.existingID == nil ? "Eintragen" : "Speichern", kind: .primary) {
                save(delete: false)
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
            .hoverEffect(.highlight)
        }
    }

    private var subject: some View {
        input("subject", "Fach", limit: 60, placeholder: "z. B. Mathematik", options: draft.own.subjects)
    }

    @ViewBuilder private var homework: some View {
        subject
        input("text", "Aufgabe", limit: 500, placeholder: "z. B. Seite 42, Nr. 3")
        dateField("due", "Fällig am (optional)", optional: true,
                  help: "Leer lassen: fällig in der nächsten Stunde des Fachs.")
    }

    @ViewBuilder private var exam: some View {
        subject
        dateField("date", "Datum")
        pair {
            dateField("start", "Von", time: true)
            dateField("end", "Bis", time: true)
        }
        input("type", "Art", limit: 30, options: EXAM_TYPES)
        input("comment", "Notiz (optional)", limit: 200, placeholder: "z. B. Raum")
    }

    @ViewBuilder private var leave: some View {
        pair {
            dateField("from", "Von")
            dateField("to", "Bis", optional: true, help: "Leer lassen für einen einzelnen Tag")
        }
        if singleDay(draft.values) {
            pair {
                hours("hour_from", "Ab", fullDay: true)
                if !(draft.values["hour_from"] ?? "").isEmpty {
                    hours("hour_to", "Bis einschließlich", fullDay: false)
                }
            }
        }
        input("reason", "Grund (optional)", limit: 200, placeholder: "z. B. Arzttermin")
    }

    private func pair<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        let layout = typeSize >= .xxLarge ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14))
                                          : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        return layout { content() }
    }

    private func label(_ title: String) -> some View {
        Text(title).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink).accessibilityHidden(true)
    }

    private func binding(_ name: String, limit: Int? = nil) -> Binding<String> {
        Binding(get: { draft.values[name] ?? "" }, set: { value in
            set(name, String(value.prefix(limit ?? value.count)))
        })
    }

    private func set(_ field: String, _ value: String) {
        draft.set(field, value)
        if invalid == field { invalid = ""; message = "" }
    }

    private func input(
        _ name: String, _ title: String, limit: Int, placeholder: String = "", options: [String] = []
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            label(title)
            HStack(spacing: 0) {
                TextField(placeholder, text: binding(name, limit: limit), axis: .vertical)
                    .lineLimit(1...6)
                    .padding(.vertical, 8)
                    .padding(.trailing, options.isEmpty ? 12 : 0)
                    .focused($focused, equals: name)
                    .accessibilityLabel(title)
                if !options.isEmpty {
                    Menu {
                        ForEach(options.indices, id: \.self) { position in
                            Button(options[position]) {
                                focused = nil
                                set(name, String(options[position].prefix(limit)))
                            }
                        }
                    } label: {
                        icon("caret-right").resizable().frame(width: 14, height: 14)
                            .rotationEffect(.degrees(90))
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel(title)
                    .hoverEffect(.highlight)
                }
            }.schoolInput(focused: focused == name, invalid: invalid == name)
        }
    }

    private func hours(_ name: String, _ title: String, fullDay: Bool) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            label(title)
            Picker(title, selection: binding(name)) {
                if fullDay { Text("Ganzer Tag").tag("") }
                ForEach(draft.own.hours, id: \.hour) { hour in
                    Text(hour.hour + ". Stunde").tag(hour.hour)
                }
            }
            .labelsHidden()
            .pickerStyle(.menu)
            .frame(maxWidth: .infinity, alignment: .leading)
            .schoolInput(focused: false)
        }
    }

    private func dateField(
        _ name: String, _ title: String, time: Bool = false, optional: Bool = false, help: String? = nil
    ) -> some View {
        let value = draft.values[name] ?? ""
        let placeholder = time ? "--:--" : "tt.mm.jjjj"
        let display = time ? value : value.split(separator: "-").reversed().joined(separator: ".")
        return VStack(alignment: .leading, spacing: 6) {
            label(title)
            HStack(spacing: 0) {
                Button {
                    focused = nil
                    picker = AufgabenPicker(id: name, title: title, time: time, value: value, today: draft.own.today)
                } label: {
                    HStack(spacing: 4) {
                        Text(value.isEmpty ? placeholder : display)
                            .foregroundStyle(value.isEmpty ? SchoolColor.faint : SchoolColor.ink)
                        Spacer(minLength: 0)
                        if !optional || value.isEmpty {
                            icon(time ? "clock-counter-clockwise" : "calendar-dots")
                                .resizable().frame(width: 17, height: 17).padding(.trailing, 12)
                        }
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(title)
                .accessibilityValue(display)
                .hoverEffect(.highlight)
                if optional && !value.isEmpty {
                    Button { set(name, "") } label: {
                        icon("x").resizable().frame(width: 16, height: 16).frame(width: 40, height: 44)
                    }
                    .accessibilityLabel(title + " löschen")
                    .hoverEffect(.highlight)
                }
            }.schoolInput(focused: false, invalid: invalid == name)
            if let help { Text(help).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func save(delete: Bool) {
        guard !busy else { return }
        busy = true
        focused = nil
        message = ""
        invalid = ""
        Task {
            defer { busy = false }
            do {
                let success = try await draft.apply(delete: delete, api: model.api)
                dismiss()
                model.toast = SchoolToast(success)
                await model.dataChanged()
            } catch is CancellationError {
                return
            } catch let problem as AufgabenDraft.Invalid {
                invalid = problem.field
                message = problem.message
            } catch {
                message = error.localizedDescription
            }
        }
    }
}

private struct AufgabenPicker: Identifiable {
    let id: String
    let title: String
    let time: Bool
    let value: String
    let today: String

    var initial: Date {
        if !time { return parseDate(value) ?? parseDate(today) ?? Date() }
        // Keep the clock independent of daylight saving transitions.
        let minutes = minutesOf(value) ?? 480
        return Berlin.calendar.date(from: DateComponents(year: 2001, month: 1, day: 1,
                                                          hour: minutes / 60, minute: minutes % 60)) ?? Date()
    }
}

private struct AufgabenDatePicker: View {
    @Environment(\.dismiss) private var dismiss
    @State private var date: Date
    let selection: AufgabenPicker
    let accept: (String) -> Void

    init(selection: AufgabenPicker, accept: @escaping (String) -> Void) {
        self.selection = selection
        self.accept = accept
        _date = State(initialValue: selection.initial)
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                Text(selection.title).font(SchoolFont.sheetTitle).accessibilityAddTraits(.isHeader)
                if selection.time {
                    DatePicker(selection.title, selection: $date, displayedComponents: .hourAndMinute)
                        .labelsHidden().datePickerStyle(.wheel)
                } else {
                    DatePicker(selection.title, selection: $date, displayedComponents: .date)
                        .labelsHidden().datePickerStyle(.graphical)
                }
                HStack {
                    SchoolButton("Abbrechen", kind: .ghost) { dismiss() }
                    Spacer()
                    SchoolButton("OK", kind: .primary) {
                        let time = Berlin.calendar.dateComponents([.hour, .minute], from: date)
                        accept(selection.time ? String(format: "%02d:%02d", time.hour ?? 0, time.minute ?? 0) : isoDate(date))
                        dismiss()
                    }
                }
            }.padding(16)
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(SchoolColor.surface)
    }
}
