import SwiftUI

struct MoodleCourseView: View {
    let detail: MoodleCourseDetail
    let split: Bool
    @Environment(AppModel.self) private var model

    var body: some View {
        let course = detail.course
        VStack(alignment: .leading, spacing: 0) {
            if !split {
                SchoolButton("Kurse", kind: .ghost, symbol: "arrow-left", small: true) {
                    model.open(HashRoute("moodle", ["tab": "kurse"]))
                }
                .padding(.leading, -12)
                .padding(.bottom, 6)
            }
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) {
                    MoodleTitle(title: course.name, course: true).fixedSize()
                    Spacer(minLength: 0)
                    actions.fixedSize()
                }
                VStack(alignment: .leading, spacing: 8) {
                    MoodleTitle(title: course.name, course: true)
                    actions
                }
            }
            .padding(.bottom, 22)
            Text(courseStateLine(course.selected, detail.checkedAt))
                .font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
                .lineSpacing(4).fixedSize(horizontal: false, vertical: true)
            if detail.sections.isEmpty {
                MoodleEmpty(title: "Leer", text: "In diesem Kurs ist nichts sichtbar.")
            }
            ForEach(detail.sections.indices, id: \.self) { index in
                let section = detail.sections[index]
                MoodleSectionView(title: section.name) {
                    MoodleText(text: section.summary, collapse: true, muted: true)
                    if !section.modules.isEmpty || !section.links.isEmpty {
                        SchoolCard(padded: false) {
                            MoodleModuleList(course: course.id, modules: section.modules, links: section.links)
                        }
                    }
                }
                .padding(.top, 28)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var actions: some View {
        HStack(spacing: 8) {
            MoodleRefresh(course: detail.course)
            MoodlePin(course: detail.course)
        }
    }
}

private struct MoodleModuleList: View {
    let course: Int64
    let modules: [MoodleModule]
    let links: [MoodleLink]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(modules.indices, id: \.self) { index in
                if index > 0 { SchoolDivider() }
                MoodleModuleView(course: course, module: modules[index]).id(modules[index].id)
            }
            MoodleResources(course: course, files: [], links: links, dividerBefore: !modules.isEmpty)
        }
    }
}

private struct MoodleModuleView: View {
    let course: Int64
    let module: MoodleModule
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var size
    @State private var expanded = true

    var body: some View {
        switch moduleKind(module) {
        case .subsection:
            subsection
        case .plain:
            if module.text?.isEmpty == false {
                MoodleText(text: module.text).padding(.horizontal, 16).padding(.vertical, 14)
            }
            MoodleResources(course: course, files: module.files, links: module.links,
                            dividerBefore: module.text?.isEmpty == false)
        case .assign:
            Button {
                model.open(HashRoute.parse(assignHash(course, module.id)))
            } label: {
                HStack(alignment: .top, spacing: 14) {
                    MoodleSymbol(name: "notebook")
                    VStack(alignment: .leading, spacing: 3) {
                        Text(module.name).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                        Text(assignRowSub(module)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    icon("caret-right").resizable().frame(width: 16, height: 16)
                        .foregroundStyle(SchoolColor.text)
                }
                .padding(.horizontal, 16).padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .hoverEffect()
        case .singleFile:
            MoodleResources(course: course, files: module.files, links: module.links)
        case .generic:
            if showHead(module) { heading }
            MoodleResources(course: course, files: module.files, links: module.links,
                            dividerBefore: showHead(module))
        }
    }

    private var subsection: some View {
        VStack(alignment: .leading, spacing: 0) {
            MoodleDisclosure(label: module.name, expanded: $expanded, subsection: true)
                .padding(.horizontal, 12)
            if expanded {
                if module.text?.isEmpty == false {
                    MoodleText(text: module.text, muted: true)
                        .padding(.horizontal, 12).padding(.bottom, 8)
                }
                if !module.modules.isEmpty || !module.links.isEmpty {
                    MoodleModuleList(course: course, modules: module.modules, links: module.links)
                        .background(SchoolColor.surface)
                        .clipShape(RoundedRectangle(cornerRadius: 7))
                        .overlay {
                            RoundedRectangle(cornerRadius: 7).strokeBorder(SchoolColor.border, lineWidth: 1)
                        }
                }
            }
        }
        .padding(4)
    }

    private var heading: some View {
        let resources = !module.files.isEmpty || !module.links.isEmpty
        return HStack(alignment: .top, spacing: 14) {
            MoodleSymbol(name: headIcon(module.type))
            VStack(alignment: .leading, spacing: 3) {
                Text(module.name).font(resources ? SchoolFont.miniSubject : SchoolFont.rowTitle)
                    .foregroundStyle(resources ? SchoolColor.muted : SchoolColor.ink)
                if let sub = headSub(module) {
                    Text(sub).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                }
                if module.text?.isEmpty == false {
                    MoodleText(text: module.text, collapse: true).padding(.top, 3)
                }
                if size.isAccessibilitySize { external }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !size.isAccessibilitySize { external }
        }
        .padding(.horizontal, 16).padding(.top, 14)
        .padding(.bottom, resources ? 0 : 14)
    }

    @ViewBuilder private var external: some View {
        let url = openUrl(module)
        if !url.isEmpty {
            SchoolButton(module.link?.isEmpty == false ? "Öffnen" : "In Moodle", kind: .ghost, small: true) {
                model.openExternal(url)
            }
            .hoverEffect()
        }
    }
}
