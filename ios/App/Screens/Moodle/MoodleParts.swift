import SwiftUI

struct MoodleTitle: View {
    let title: String
    var course = false
    var body: some View {
        Text(title)
            .font(course ? SchoolFont.courseTitle : SchoolFont.pageTitle)
            .tracking(course ? -0.84 : -1.08)
            .foregroundStyle(SchoolColor.ink)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }
}

struct MoodleEmpty: View {
    let title: String
    let text: String
    var body: some View {
        VStack(spacing: 8) {
            Text(title).font(SchoolFont.emptyTitle).foregroundStyle(SchoolColor.ink)
            Text(text).font(SchoolFont.empty).foregroundStyle(SchoolColor.muted)
        }
        .multilineTextAlignment(.center).padding(.vertical, 40)
        .frame(maxWidth: .infinity)
    }
}

struct MoodleSectionView<Content: View>: View {
    let title: String?
    var aside: String?
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let title, !title.isEmpty {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(title).font(SchoolFont.sectionTitle)
                        .foregroundStyle(SchoolColor.ink).accessibilityAddTraits(.isHeader)
                    if let aside {
                        Spacer(minLength: 0)
                        Text(aside).font(SchoolFont.sectionAside).foregroundStyle(SchoolColor.muted)
                    }
                }
            }
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .fixedSize(horizontal: false, vertical: true)
    }
}

struct MoodleSymbol: View {
    let name: String
    var tone: SchoolTone = .neutral
    var size: CGFloat = 16
    var body: some View {
        icon(name).resizable().frame(width: size, height: size)
            .foregroundStyle(tone.foreground)
            .frame(width: 34, height: 34)
            .background(tone.background, in: RoundedRectangle(cornerRadius: 6))
    }
}

struct MoodleRefresh: View {
    var course: MoodleCourse? = nil
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page

    var body: some View {
        SchoolButton("Aktualisieren", symbol: "arrows-clockwise", small: true) {
            page.update(model: model, course: course)
        }
        .disabled(page.updating || !page.pendingPins.isEmpty)
        .hoverEffect()
    }
}

struct MoodlePin: View {
    let course: MoodleCourse
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page

    var body: some View {
        Button {
            page.togglePin(course, model: model)
        } label: {
            icon("push-pin").resizable().frame(width: 20, height: 20)
                .foregroundStyle(course.selected ? SchoolColor.violet : SchoolColor.muted)
                .frame(width: 40, height: 40)
                .background(course.selected ? SchoolColor.violetBg : Color.clear,
                            in: RoundedRectangle(cornerRadius: 6))
                .frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(pinLabel(course.selected)): \(course.name)")
        .accessibilityValue(course.selected ? "an" : "aus")
        .disabled(page.updating || page.pendingPins.contains(course.id))
        .hoverEffect()
    }
}

struct MoodleDisclosure: View {
    let label: String
    @Binding var expanded: Bool
    var subsection = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Button {
            withAnimation(reduceMotion ? nil : SchoolMotion.color) { expanded.toggle() }
        } label: {
            HStack(spacing: 6) {
                icon("caret-right").resizable().frame(width: 12, height: 12)
                    .rotationEffect(.degrees(expanded ? 90 : 0))
                Text(label).font(subsection ? SchoolFont.sectionTitle : SchoolFont.rowSub)
                    .multilineTextAlignment(.leading)
            }
            .foregroundStyle(subsection ? SchoolColor.ink : SchoolColor.muted)
            .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(expanded ? "ausgeklappt" : "eingeklappt")
        .hoverEffect()
    }
}

struct MoodleText: View {
    let text: String?
    var collapse = false
    var muted = false
    @State private var expanded = false

    var body: some View {
        if let text, !text.isEmpty {
            let disclosure = collapse && text.utf16.count > COLLAPSE_CHARS
            VStack(alignment: .leading, spacing: 6) {
                if disclosure { MoodleDisclosure(label: "Text anzeigen", expanded: $expanded) }
                if !disclosure || expanded {
                    Text(text).font(SchoolFont.bodySmall)
                        .foregroundStyle(muted ? SchoolColor.muted : SchoolColor.text)
                        .lineSpacing(4)
                        .textSelection(.enabled)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }
}

struct MoodleLinkRow: View {
    let link: MoodleLink
    @Environment(AppModel.self) private var model

    var body: some View {
        Button {
            model.openExternal(link.url)
        } label: {
            VStack(alignment: .leading, spacing: 3) {
                Text(link.label).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                HStack(spacing: 4) {
                    icon("link").resizable().frame(width: 16, height: 16)
                    Text(host(link.url)).font(SchoolFont.rowSub)
                }
                .foregroundStyle(SchoolColor.muted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16).padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect()
        .accessibilityAddTraits(.isLink)
    }
}

struct MoodleFileRow: View {
    let course: Int64
    let file: MoodleFile
    var submitted = false
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Button {
                page.openFile(file, course: course, download: false, model: model)
            } label: {
                VStack(alignment: .leading, spacing: 4) {
                    Text(file.name).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                    if submitted {
                        Text(mdlSize(file.size)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                    } else {
                        ViewThatFits(in: .horizontal) {
                            HStack(spacing: 5) { metadata }.fixedSize()
                            VStack(alignment: .leading, spacing: 4) { metadata }
                        }
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .hoverEffect()
            if !submitted {
                Button {
                    page.openFile(file, course: course, download: true, model: model)
                } label: {
                    icon("download-simple").resizable().frame(width: 20, height: 20)
                        .foregroundStyle(SchoolColor.text)
                        .frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .accessibilityLabel("\(file.name) speichern")
                .buttonStyle(.plain)
                .hoverEffect()
            }
        }
        .disabled(page.fetchingFile)
        .padding(.horizontal, submitted ? 0 : 16)
        .padding(.vertical, submitted ? 0 : 12)
    }

    @ViewBuilder private var metadata: some View {
        let meta = fileMeta(file)
        if !meta.isEmpty {
            Text(meta).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
        }
        if file.stored {
            SchoolTag("offline", tone: .green)
        } else if let reason = file.skip, !reason.isEmpty {
            SchoolTag(reason)
        }
    }
}

struct MoodleResources: View {
    let course: Int64
    let files: [MoodleFile]
    let links: [MoodleLink]
    var dividerBefore = false

    var body: some View {
        ForEach(files.indices, id: \.self) { index in
            if dividerBefore || index > 0 { SchoolDivider() }
            MoodleFileRow(course: course, file: files[index])
        }
        ForEach(links.indices, id: \.self) { index in
            if dividerBefore || !files.isEmpty || index > 0 { SchoolDivider() }
            MoodleLinkRow(link: links[index])
        }
    }
}
