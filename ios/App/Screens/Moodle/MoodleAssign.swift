import SwiftUI
import UniformTypeIdentifiers

struct MoodleAssignView: View {
    let assignment: MoodleAssignment
    let today: String
    let form: MoodleAssignForm
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var size
    @Environment(\.schoolWidth) private var width

    var body: some View {
        VStack(alignment: .leading, spacing: 28) {
            VStack(alignment: .leading, spacing: 10) {
                SchoolButton(assignment.course.name, kind: .ghost, symbol: "arrow-left", small: true) {
                    model.open(HashRoute("moodle", ["course": String(assignment.course.id)]))
                }
                .padding(.leading, -12)
                MoodleTitle(title: assignment.name, course: true)
                tiles.padding(.top, 4)
            }
            if assignment.text?.isEmpty == false || !assignment.files.isEmpty || !assignment.links.isEmpty {
                MoodleSectionView(title: "Aufgabe") {
                    MoodleText(text: assignment.text)
                    if !assignment.files.isEmpty || !assignment.links.isEmpty {
                        SchoolCard(padded: false) {
                            MoodleResources(course: assignment.course.id, files: assignment.files, links: assignment.links)
                        }
                    }
                }
            }
            if assignment.feedback?.isEmpty == false {
                MoodleSectionView(title: "Feedback") { MoodleText(text: assignment.feedback) }
            }
            if !assignment.submittedFiles.isEmpty { submittedFiles }
            if !assignment.canEdit {
                if assignment.submittedText?.isEmpty == false {
                    MoodleSectionView(title: "Dein Text") { MoodleText(text: assignment.submittedText) }
                }
                Text("Die Abgabe lässt sich nicht mehr ändern.")
                    .font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
            } else if !assignment.assign.nosubmissions {
                MoodleSubmissionView(assignment: assignment, form: form)
            }
            if let url = assignment.url, !url.isEmpty {
                SchoolButton("In Moodle öffnen", kind: .ghost, small: true) { model.openExternal(url) }
                    .hoverEffect()
            }
        }
        .sensoryFeedback(.success, trigger: form.completed)
    }

    private var tiles: some View {
        let layout = size.isAccessibilitySize || width < 345
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 10))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 10))
        return layout {
            MoodleTile(label: "Fällig", value: dueValue(assignment, today), note: dueNote(assignment, today))
            MoodleTile(label: "Status", value: statusLabel(assignment.status), note: statusNote(assignment, today))
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private var submittedFiles: some View {
        MoodleSectionView(title: "Deine Abgabe") {
            if assignment.canEdit {
                Text("Haken weg: die Datei wird beim nächsten Abgeben entfernt.")
                    .font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
                    .lineSpacing(4).padding(.bottom, 6)
            }
            SchoolCard(padded: false) {
                ForEach(assignment.submittedFiles.indices, id: \.self) { index in
                    let file = assignment.submittedFiles[index]
                    if index > 0 { SchoolDivider() }
                    HStack(alignment: .top, spacing: 4) {
                        if assignment.canEdit {
                            MoodleCheck(label: "\(file.name) in der Abgabe behalten",
                                        checked: !form.removed.contains(file.id)) {
                                if !form.removed.insert(file.id).inserted { form.removed.remove(file.id) }
                            }
                            .disabled(form.busy)
                            .padding(.leading, -10)
                        }
                        MoodleFileRow(course: assignment.course.id, file: file, submitted: true)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                }
            }
        }
    }
}

private struct MoodleTile: View {
    let label: String
    let value: String
    let note: String?

    var body: some View {
        SchoolCard(padded: false) {
            VStack(alignment: .leading, spacing: 0) {
                Text(label).font(SchoolFont.tileLabel).foregroundStyle(SchoolColor.muted)
                Spacer(minLength: 10)
                Text(value)
                    .font(SchoolFont.moodleTile)
                    .foregroundStyle(SchoolColor.ink)
                    .fixedSize(horizontal: false, vertical: true)
                if let note, !note.isEmpty {
                    Spacer(minLength: 10)
                    Text(note).font(SchoolFont.tileNote).foregroundStyle(SchoolColor.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .padding(.horizontal, 18).padding(.vertical, 16)
            .frame(maxWidth: .infinity, minHeight: 104, maxHeight: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
    }
}

private struct MoodleCheck: View {
    let label: String
    let checked: Bool
    var showLabel = false
    let toggle: () -> Void

    var body: some View {
        Button(action: toggle) {
            HStack(alignment: .top, spacing: 0) {
                RoundedRectangle(cornerRadius: 6)
                    .fill(checked ? SchoolColor.primary : SchoolColor.surface)
                    .overlay {
                        if checked {
                            icon("check").resizable().frame(width: 14, height: 14).foregroundStyle(SchoolColor.onPrimary)
                        } else {
                            RoundedRectangle(cornerRadius: 6).strokeBorder(SchoolColor.borderStrong, lineWidth: 1)
                        }
                    }
                    .frame(width: 22, height: 22)
                    .frame(width: 44, height: 44)
                if showLabel {
                    Text(label).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.text)
                        .multilineTextAlignment(.leading).padding(.vertical, 10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityValue(checked ? "angehakt" : "nicht angehakt")
        .hoverEffect()
    }
}

private struct MoodleSubmissionView: View {
    let assignment: MoodleAssignment
    let form: MoodleAssignForm
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page
    @FocusState private var writing: Bool
    @State private var choosing = false

    private var info: MoodleAssignInfo { assignment.assign }
    private var tooLong: Bool {
        info.textEnabled && (form.text ?? assignment.submittedText ?? "").unicodeScalars.count > 20_000
    }

    private var confirming: Binding<Bool> {
        Binding(get: { form.pending != nil }, set: { if !$0 { form.pending = nil } })
    }

    var body: some View {
        MoodleSectionView(title: assignment.status == "submitted" ? "Abgabe ändern" : "Abgeben") {
            SchoolCard {
                VStack(alignment: .leading, spacing: 8) {
                    if info.fileEnabled { picker }
                    if info.textEnabled { editor }
                    if !info.statement.isEmpty {
                        MoodleCheck(label: info.statement, checked: form.accepted, showLabel: true) {
                            form.accepted.toggle()
                        }
                        .padding(.leading, -10)
                    }
                    Text(form.error)
                        .font(SchoolFont.formError).foregroundStyle(SchoolColor.red)
                        .frame(minHeight: 20).accessibilityHidden(form.error.isEmpty)
                    SchoolButton(form.progress ?? (info.drafts ? "Abgeben" : "Speichern und abgeben"),
                                 kind: .primary, fullWidth: true) {
                        writing = false
                        form.prepare(assignment, final: true)
                    }
                    .disabled(tooLong)
                    if info.drafts {
                        SchoolButton("Nur als Entwurf speichern", kind: .ghost, small: true, fullWidth: true) {
                            writing = false
                            form.prepare(assignment, final: false)
                        }
                        .disabled(tooLong)
                    }
                }
                .disabled(form.busy)
                .foregroundStyle(SchoolColor.ink)
            }
        }
        .fileImporter(isPresented: $choosing, allowedContentTypes: MoodlePickedFile.pickerTypes(info.types),
                      allowsMultipleSelection: true) { result in
            form.select(result)
        }
        .alert(assignment.name, isPresented: confirming, presenting: form.pending) { submission in
            Button("Abbrechen", role: .cancel) {}
            Button(submission.final ? "Abgeben" : "Nur als Entwurf speichern") {
                form.send(submission, model: model, page: page)
            }
        } message: { submission in
            Text(submission.question)
        }
    }

    private var picker: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Dateien hinzufügen").font(SchoolFont.fieldLabel)
            Button {
                writing = false
                choosing = true
            } label: {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) { pickerLabels }.fixedSize()
                    VStack(alignment: .leading, spacing: 4) { pickerLabels }
                }
                .multilineTextAlignment(.leading)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .overlay {
                    RoundedRectangle(cornerRadius: 6).strokeBorder(SchoolColor.borderStrong, lineWidth: 1)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .hoverEffect()
            ForEach(form.picked.indices, id: \.self) { index in
                let file = form.picked[index]
                Text([file.name, mdlSize(file.size)].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(SchoolFont.rowSub).foregroundStyle(SchoolColor.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
            let limits = limitsLine(info)
            if !limits.isEmpty {
                Text(limits).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    @ViewBuilder private var pickerLabels: some View {
        Text("Dateien auswählen").font(SchoolFont.buttonSmall)
        Text(form.picked.isEmpty ? "Keine Datei ausgewählt" : plural(form.picked.count, "Datei", "Dateien"))
            .font(SchoolFont.input).foregroundStyle(SchoolColor.muted)
    }

    private var editor: some View {
        let text = Binding<String>(
            get: { form.text ?? assignment.submittedText ?? "" },
            set: { form.text = $0 }
        )
        return VStack(alignment: .leading, spacing: 8) {
            Text("Text").font(SchoolFont.fieldLabel)
            TextEditor(text: text)
                .focused($writing)
                .scrollContentBackground(.hidden)
                .frame(minHeight: 120)
                .padding(.trailing, 10)
                .schoolInput(focused: writing, invalid: tooLong)
                .accessibilityLabel("Text")
            if tooLong {
                Text("\(text.wrappedValue.unicodeScalars.count) / 20000")
                    .font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.red)
            }
        }
    }
}
