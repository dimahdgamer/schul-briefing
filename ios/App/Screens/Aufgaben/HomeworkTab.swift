import SwiftUI

struct HomeworkTab: View {
    @Environment(AppModel.self) private var model
    let page: HomeworkPage
    @Bindable var state: AufgabenState

    var body: some View {
        let window = homeworkWindow(page.items, page.today)
        let visible = window.compactMap { original -> Homework? in
            var item = original
            if let checked = state.pending[item.id] { item.done = checked }
            if state.hideDone && item.done && !state.lingering.contains(item.id) { return nil }
            return item
        }
        let groups = homeworkGroups(visible, page.today)
        VStack(alignment: .leading, spacing: 28) {
            if groups.isEmpty {
                AufgabenEmpty(title: "Nichts zu tun", text: homeworkEmptyText(state.hideDone, window.count))
            }
            ForEach(groups, id: \.key) { group in
                if group.key == OLDER {
                    AufgabenDisclosure(group.label, count: group.items.count, open: $state.olderOpen) {
                        rows(group.items)
                    }
                } else {
                    AufgabenBlock(group.label, count: group.items.count) {
                        SchoolCard(padded: false) { rows(group.items) }
                    }
                }
            }
        }
    }

    private func rows(_ items: [Homework]) -> some View {
        ForEach(items, id: \.id) { item in
            if item.id != items.first?.id || item.due < page.today { SchoolDivider() }
            HomeworkRow(item: item, pending: state.pending[item.id] != nil) {
                state.toggle(item, model: model)
            } edit: {
                state.edit(.homework, id: item.id, model: model)
            }
        }
    }
}

private struct HomeworkRow: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.schoolWidth) private var width
    let item: Homework
    let pending: Bool
    let toggle: () -> Void
    let edit: () -> Void

    var body: some View {
        let wrap = typeSize.isAccessibilitySize || width < 400
        HStack(alignment: .top, spacing: 14) {
            check
            VStack(alignment: .leading, spacing: 4) {
                Text(item.subject).font(SchoolFont.rowTitle)
                    .foregroundStyle(item.done ? SchoolColor.faint : SchoolColor.ink)
                    .strikethrough(item.done)
                Text(item.text).font(SchoolFont.rowText).lineSpacing(3)
                    .foregroundStyle(item.done ? SchoolColor.faint : SchoolColor.text)
                    .strikethrough(item.done)
                if item.manual {
                    Text("selbst eingetragen").font(SchoolFont.groupMeta).foregroundStyle(SchoolColor.faint)
                }
                Text(homeworkSub(item)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                if item.eva { SchoolTag("EVA", tone: .violet) }
                if item.manual && wrap { AufgabenEditButton(perform: edit) }
            }
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            if item.manual && !wrap { AufgabenEditButton(perform: edit) }
        }
        .padding(.horizontal, 16).padding(.vertical, 14)
    }

    private var check: some View {
        Button(action: toggle) {
            let shape = RoundedRectangle(cornerRadius: SchoolRadius.control)
            shape.fill(item.done ? SchoolColor.ink : SchoolColor.surface)
                .frame(width: 22, height: 22)
                .overlay {
                    if item.done {
                        icon("check").resizable().frame(width: 14, height: 14).foregroundStyle(SchoolColor.bg)
                    } else {
                        shape.strokeBorder(SchoolColor.borderStrong, lineWidth: 1.5)
                    }
                }
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.pagerRow)
        .hoverEffect(.highlight)
        .padding(-11).padding(.top, 1)
        .accessibilityLabel(item.subject + " erledigt")
        .accessibilityAddTraits(item.done ? .isSelected : [])
        .disabled(pending)
        .sensoryFeedback(.impact(weight: .light), trigger: item.done) { _, value in value && pending }
    }
}
