import SwiftUI

struct EditCourse: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var size
    @State private var draft: CourseDto
    @State private var confirmDelete = false
    @State private var deleting = false
    @State private var deleteError: String?
    private let course: CourseDto?
    private let onSaved: () async -> Void

    init(course: CourseDto?, onSaved: @escaping () async -> Void) {
        self.course = course
        self.onSaved = onSaved
        _draft = State(initialValue: course ?? CourseDto())
    }

    var body: some View {
        SchoolSheet(course == nil ? "Eigenen Unterricht eintragen" : "Unterricht bearbeiten",
                    submitLabel: course == nil ? "Eintragen" : "Speichern", submit: save) {
            text("Fach", "z. B. Russisch", $draft.subject)
            weekdays
            pair {
                CoursePicker(label: "Von", value: $draft.start, time: true)
                CoursePicker(label: "Bis", value: $draft.end, time: true)
            }
            text("Ort (optional)", "z. B. Andere Schule", $draft.place)
            pair {
                CoursePicker(label: "Gültig ab", value: $draft.from)
                CoursePicker(label: "Gültig bis", value: $draft.to)
            }
            Text("Beide leer: gilt immer").font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
            if let deleteError { SchoolNotice(deleteError, tone: .red) }
            if let course {
                SchoolButton("Löschen", small: true) { confirmDelete = true }
                    .confirmationDialog("Diesen Eintrag wirklich löschen?", isPresented: $confirmDelete,
                                        titleVisibility: .visible) {
                        Button("Löschen", role: .destructive) { remove(course) }
                        Button("Abbrechen", role: .cancel) {}
                    }
            }
        }
        .disabled(deleting)
        .interactiveDismissDisabled(deleting)
        .schoolForm()
    }

    private func pair<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        let layout = size.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        return layout { content() }
    }

    private func text(_ label: String, _ prompt: String, _ value: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            TextField(prompt, text: value)
                .padding(.trailing, 12)
                .schoolInput(focused: false)
                .accessibilityLabel(label)
                .onChange(of: value.wrappedValue) { _, text in
                    if text.count > 60 { value.wrappedValue = String(text.prefix(60)) }
                }
        }
    }

    private var weekdays: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Wochentage").font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: size.isAccessibilitySize ? 74 : 44), spacing: 8)]) {
                ForEach(0..<5, id: \.self) { day in
                    let selected = draft.weekdays.contains(day)
                    Button {
                        if selected { draft.weekdays.removeAll { $0 == day } }
                        else { draft.weekdays.append(day); draft.weekdays.sort() }
                    } label: {
                        Text(WEEKDAYS_SHORT[day + 1])
                            .font(SchoolFont.chip)
                            .foregroundStyle(selected ? SchoolColor.bg : SchoolColor.muted)
                            .frame(maxWidth: .infinity, minHeight: 40)
                            .background(selected ? SchoolColor.ink : SchoolColor.surface,
                                        in: RoundedRectangle(cornerRadius: SchoolRadius.control))
                            .overlay {
                                RoundedRectangle(cornerRadius: SchoolRadius.control)
                                    .strokeBorder(selected ? SchoolColor.ink : SchoolColor.borderStrong)
                            }
                    }
                    .buttonStyle(.plain)
                    .hoverEffect()
                    .accessibilityLabel(WEEKDAYS[day + 1])
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
    }

    private func save() async throws {
        guard !deleting else { throw CancellationError() }
        deleteError = nil
        let values = courseValues(draft).mapValues { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        for (key, label) in [("subject", "Fach"), ("weekdays", "Wochentage"), ("start", "Von"), ("end", "Bis")] {
            if values[key]?.isEmpty != false { throw ApiError(400, message: "\(label) fehlt.") }
        }
        var body: [String: Any] = values
        body["weekdays"] = parseWeekdays(values["weekdays"])
        let payload = try jsonBody(body)
        if let course {
            let _: CourseDto = try await model.api.put("/own/courses/" + timetablePathPart(course.id), body: payload)
        } else {
            let _: CourseDto = try await model.api.post("/own/courses", body: payload)
        }
        await onSaved()
        model.toast = SchoolToast(course == nil ? "Unterricht eingetragen" : "Unterricht gespeichert")
    }

    private func remove(_ existing: CourseDto) {
        guard !deleting else { return }
        deleting = true
        deleteError = nil
        Task { @MainActor in
            defer { deleting = false }
            do {
                let _: Ok = try await model.api.delete("/own/courses/" + timetablePathPart(existing.id))
                await onSaved()
                dismiss()
                model.toast = SchoolToast("Unterricht gelöscht")
            } catch is CancellationError {
                return
            } catch { deleteError = error.localizedDescription }
        }
    }
}

private struct CoursePicker: View {
    let label: String
    @Binding var value: String
    var time = false
    @State private var selection = Date()
    @State private var editing = false

    private var display: String {
        if time { return value.isEmpty ? "--:--" : value }
        guard parseDate(value) != nil else { return "TT.MM.JJJJ" }
        return ddmm(value) + String(value.prefix(4))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            HStack(spacing: 0) {
                Button {
                    if time {
                        let clock = value.isEmpty ? "08:00" : value
                        selection = parseTimestamp(todayIso() + "T" + clock) ?? Date()
                    } else { selection = parseDate(value) ?? Date() }
                    editing = true
                } label: {
                    Text(display)
                        .foregroundStyle(value.isEmpty ? SchoolColor.faint : SchoolColor.ink)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .hoverEffect()
                .accessibilityLabel(label)
                .accessibilityValue(display)
                if !time && !value.isEmpty {
                    Button { value = "" } label: {
                        icon("x").resizable().frame(width: 14, height: 14).frame(width: 36, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Leeren")
                }
            }
            .schoolInput(focused: editing)
        }
        .sheet(isPresented: $editing) {
            SchoolSheet(label, submitLabel: "Übernehmen", compact: true, submit: {
                if time {
                    let clock = Berlin.calendar.dateComponents([.hour, .minute], from: selection)
                    value = String(format: "%02d:%02d", clock.hour ?? 0, clock.minute ?? 0)
                } else { value = isoDate(selection) }
            }) {
                DatePicker(label, selection: $selection, displayedComponents: time ? .hourAndMinute : .date)
                    .datePickerStyle(.wheel)
                    .labelsHidden()
                    .environment(\.locale, Locale(identifier: "de_DE"))
                    .environment(\.timeZone, Berlin.timeZone)
                    .frame(maxWidth: .infinity)
            }
            .schoolForm()
        }
    }
}

struct CancelCourse: View {
    @Environment(AppModel.self) private var model
    let lesson: LessonDto
    let date: String

    var body: some View {
        SchoolSheet(lesson.subject, submitLabel: lesson.ownCancelled ? "Findet doch statt" : "Fällt aus",
                    compact: true, submit: toggle) {
            VStack(alignment: .leading, spacing: 4) {
                Text(details).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                Text(lesson.ownCancelled
                     ? "Ist als entfallen eingetragen. Findet der Termin doch statt?"
                     : "Trägt nur diesen Termin als entfallen ein. Alle anderen bleiben.")
                    .font(SchoolFont.bodySmall).foregroundStyle(SchoolColor.muted)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityIdentifier("cancel-course")
    }

    private var details: String {
        let time = lesson.start.isEmpty ? "" : lesson.start + (lesson.end.isEmpty ? "" : "–" + lesson.end) + " Uhr"
        return [longDate(date), time, lesson.room].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func toggle() async throws {
        let path = "/own/courses/" + (try timetablePathPart(lesson.courseId)) + "/cancel"
        let body = try jsonBody(["date": date, "cancelled": !lesson.ownCancelled])
        let _: CourseDto = try await model.api.post(path, body: body)
        await model.dataChanged()
        model.toast = SchoolToast(lesson.subject + (lesson.ownCancelled ? " findet statt" : " fällt aus"))
    }
}
