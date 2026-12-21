import SwiftUI

struct MoodleList: View {
    let data: MoodleOverview
    let courses: Bool
    var selectedCourse: Int64? = nil
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page
    @State private var disconnect = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) {
                    MoodleTitle(title: "Moodle").fixedSize()
                    Spacer(minLength: 0)
                    MoodleRefresh().fixedSize()
                }
                VStack(alignment: .leading, spacing: 8) {
                    MoodleTitle(title: "Moodle")
                    MoodleRefresh()
                }
            }
            .padding(.vertical, 5)
            tabs.padding(.top, 5).padding(.bottom, 28)
            if courses {
                courseList
                footer
            } else {
                deadlines
            }
        }
    }

    private var tabs: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 16) {
                tab("Fristen", isCourse: false, count: data.deadlines.count)
                tab("Kurse", isCourse: true, count: 0)
            }
        }
        .overlay(alignment: .bottom) { SchoolDivider().allowsHitTesting(false) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Ansicht")
    }

    private func tab(_ label: String, isCourse: Bool, count: Int) -> some View {
        let active = isCourse == courses
        return Button {
            guard !active else { return }
            let target = isCourse ? HashRoute("moodle", ["tab": "kurse"]) : HashRoute("moodle")
            if selectedCourse != nil { model.open(target) }
            else { model.navigation.setRoot(target) }
        } label: {
            HStack(spacing: 6) {
                Text(label).font(SchoolFont.underlineTab).foregroundStyle(active ? SchoolColor.ink : SchoolColor.muted)
                if count > 0 {
                    Text("\(count)").font(SchoolFont.tabCount).foregroundStyle(SchoolColor.violet)
                        .padding(.horizontal, 6).padding(.vertical, 2).background(SchoolColor.violetBg, in: Capsule())
                }
            }
            .frame(minHeight: 46).contentShape(Rectangle())
            .overlay(alignment: .bottom) { if active { SchoolColor.ink.frame(height: 2) } }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
        .hoverEffect()
    }

    @ViewBuilder private var deadlines: some View {
        if data.deadlines.isEmpty {
            MoodleEmpty(title: "Nichts offen", text: "In Moodle ist gerade keine Abgabe fällig.")
        } else {
            let groups = groupDeadlines(data.deadlines, data.today)
            VStack(alignment: .leading, spacing: 28) {
                ForEach(groups.indices, id: \.self) { index in
                    let group = groups[index]
                    MoodleSectionView(title: groupLabel(group.key, data.today)) {
                        SchoolCard(padded: false) {
                            ForEach(group.items.indices, id: \.self) { row in
                                if row > 0 { SchoolDivider() }
                                MoodleDeadlineRow(deadline: group.items[row], group: group.key, today: data.today)
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder private var courseList: some View {
        if data.courses.isEmpty {
            MoodleEmpty(title: "Keine Kurse", text: "Du bist in Moodle in keinem Kurs eingeschrieben.")
        } else {
            let pinned = data.courses.filter(\.selected)
            let rest = data.courses.filter { !$0.selected }
            MoodleSectionView(title: "Automatisch aktualisiert", aside: "\(pinned.count) von \(data.status.maxSelected)") {
                if pinned.isEmpty {
                    muted("Tippe bei einem Kurs auf die Nadel. Die App lädt dann alle Dateien des Kurses auf den Server, prüft ihn alle paar Minuten und meldet neue Dateien.")
                } else {
                    rows(pinned)
                }
            }
            if !rest.isEmpty {
                MoodleSectionView(title: "Weitere Kurse", aside: "\(rest.count)") {
                    muted("Werden erst beim Öffnen geladen.")
                    rows(rest)
                }
                .padding(.top, 28)
            }
        }
    }

    private func muted(_ value: String) -> some View {
        Text(value).font(SchoolFont.body).lineSpacing(4)
            .foregroundStyle(SchoolColor.muted).fixedSize(horizontal: false, vertical: true)
    }

    private func rows(_ list: [MoodleCourse]) -> some View {
        SchoolCard(padded: false) {
            ForEach(list.indices, id: \.self) { index in
                let course = list[index]
                let selected = course.id == selectedCourse
                if index > 0 { SchoolDivider() }
                HStack(spacing: 12) {
                    Button {
                        guard !selected else { return }
                        model.open(HashRoute("moodle", ["course": String(course.id)]))
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(course.name).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                            let subtitle = courseSub(course)
                            if !subtitle.isEmpty {
                                Text(subtitle).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                            }
                        }
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                    .hoverEffect()
                    MoodlePin(course: course)
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(selected ? SchoolColor.sunken : Color.clear)
            }
        }
    }

    private var footer: some View {
        VStack(alignment: .leading, spacing: 10) {
            muted(footerLines(data.status).joined(separator: "\n"))
            SchoolButton("Moodle trennen", kind: .ghost, small: true) { disconnect = true }
                .disabled(page.updating || !page.pendingPins.isEmpty)
        }
        .padding(.top, 24)
        .alert("Moodle trennen? Die Auswahl und alle offline gespeicherten Dateien werden gelöscht.",
               isPresented: $disconnect) {
            Button("Abbrechen", role: .cancel) {}
            Button("Moodle trennen", role: .destructive) { page.update(model: model, disconnect: true) }
        }
    }
}

private struct MoodleDeadlineRow: View {
    let deadline: MoodleDeadline
    let group: String
    let today: String
    @Environment(AppModel.self) private var model
    @Environment(\.displayScale) private var scale

    var body: some View {
        let local = opensInApp(deadline)
        let active = local || deadline.url?.isEmpty == false
        let tone = SchoolTone(rawValue: deadlineTone(group, deadline, today).rawValue) ?? .neutral
        let action = deadline.action ?? ""
        Button {
            if local {
                model.open(HashRoute.parse(assignHash(deadline.courseId, deadline.cmid)))
            } else if let url = deadline.url {
                model.openExternal(url)
            }
        } label: {
            HStack(alignment: .top, spacing: 14) {
                MoodleSymbol(name: deadlineIcon(deadline.module), tone: tone, size: 20)
                VStack(alignment: .leading, spacing: 3) {
                    Text(deadline.name).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                    Text(deadlineSub(deadline)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                    if active {
                        Text(local ? (action.isEmpty ? "Öffnen" : action) : "In Moodle öffnen")
                            .font(SchoolFont.buttonSmall).foregroundStyle(SchoolColor.ink)
                            .padding(.horizontal, 12).padding(.vertical, 6).frame(minHeight: 34)
                            .overlay {
                                if local {
                                    RoundedRectangle(cornerRadius: 6).strokeBorder(SchoolColor.borderStrong, lineWidth: 1 / scale)
                                }
                            }
                            .padding(.top, 7)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 16).padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!active)
        .hoverEffect()
    }
}
