import SwiftUI

struct AufgabenScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.schoolWidth) private var width
    @Environment(\.schoolScroll) private var scroll
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var state = AufgabenState()
    @State private var retry = 0
    @State private var forward = true
    @GestureState private var drag: CGFloat = 0
    @Namespace private var marking
    let route: HashRoute

    private var tab: String { tabOf(route["tab"]) }
    private var index: Int { TABS.firstIndex(of: tab) ?? 0 }
    private var transition: AnyTransition {
        if reduceMotion { return .opacity }
        return .asymmetric(insertion: .move(edge: forward ? .trailing : .leading),
                           removal: .move(edge: forward ? .leading : .trailing)).combined(with: .opacity)
    }

    var body: some View {
        @Bindable var bound = state
        VStack(alignment: .leading, spacing: 0) {
            header.id("aufgabenHeader")
            tabs
            ZStack(alignment: .topLeading) {
                tabContent
                    .frame(maxWidth: .infinity, minHeight: 100, alignment: .topLeading)
                    .id(tab)
                    .transition(transition)
            }
            .padding(.top, tab == "hausaufgaben" ? 28 : 18)
            .offset(x: reduceMotion ? 0 : drag)
            .contentShape(Rectangle())
            .simultaneousGesture(swipe)
            .clipped()
        }
        .onChange(of: tab) { _, _ in
            scroll?.scrollTo("aufgabenHeader", anchor: .top)
        }
        .task(id: "\(tab)-\(model.refreshRevision)-\(retry)") {
            await state.load(tab, model: model)
        }
        .sheet(item: $bound.editor) { draft in
            AufgabenSheet(draft: draft).schoolForm()
        }
    }

    @ViewBuilder private var tabContent: some View {
        if let message = state.failure {
            SchoolError(message: message) { retry += 1 }
        } else {
            switch tab {
            case "klausuren":
                if let exams = state.exams { ExamsTab(page: exams, state: state) }
                else { SkeletonPage() }
            case "beurlaubung":
                if let own = state.own { LeavesTab(own: own, state: state) }
                else { SkeletonPage() }
            case "fehlzeiten":
                if let absences = state.absences { AbsencesTab(data: absences, state: state) }
                else { SkeletonPage() }
            case "eva":
                if let eva = state.eva, let comparison = state.comparison {
                    EvaTab(loaded: eva, comparison: comparison, state: state)
                } else { SkeletonPage() }
            default:
                if let homework = state.homework { HomeworkTab(page: homework, state: state) }
                else { SkeletonPage() }
            }
        }
    }

    private var header: some View {
        let vertical = typeSize.isAccessibilitySize || typeSize >= .xxLarge
            || (width < 340 && (tab == "fehlzeiten" || tab == "eva"))
        let layout = vertical ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                              : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            Text("Aufgaben").font(SchoolFont.pageTitle).tracking(-1.08)
                .foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
            if !vertical { Spacer(minLength: 0) }
            if let kind = AufgabenKind(rawValue: tab) {
                HStack(spacing: 4) {
                    if model.navigation.visibleRoute == .aufgaben {
                        createButton(kind).keyboardShortcut("n", modifiers: .command)
                    } else { createButton(kind) }
                    if kind == .homework {
                        headButton(state.hideDone ? "eye" : "eye-slash",
                                   state.hideDone ? "Erledigte zeigen" : "Erledigte ausblenden") {
                            state.hideDone.toggle()
                            state.lingering.removeAll()
                            model.prefs.hideDone = state.hideDone
                        }
                    }
                }
            } else if tab == "fehlzeiten", let data = state.absences, data.hasList, data.available {
                segments("Anzeige", [("all", "Alle"), ("open", "Offene")],
                         selected: state.onlyUnexcused ? "open" : "all") { value in
                    state.onlyUnexcused = value == "open"
                    model.prefs.onlyUnexcused = state.onlyUnexcused
                }
            } else if tab == "eva", let data = state.eva, !data.periods.isEmpty {
                let selected = data.periods.first { $0.id == state.evaPeriod }?.id ?? data.period
                segments("Zeitraum", data.periods.map { ($0.id, $0.label) }, selected: selected) { value in
                    state.evaPeriod = value == data.period ? nil : value
                }
            }
        }
        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
        .padding(.top, 6)
        .padding(.bottom, 14)
    }

    private func createButton(_ kind: AufgabenKind) -> some View {
        headButton("plus", kind.title + " eintragen") { state.edit(kind, model: model) }
            .disabled(state.preparingEditor || state.editor != nil)
    }

    private func headButton(_ image: String, _ label: String, perform: @escaping () -> Void) -> some View {
        Button(action: perform) {
            let shape = RoundedRectangle(cornerRadius: SchoolRadius.header)
            icon(image).resizable().frame(width: 20, height: 20).foregroundStyle(SchoolColor.ink)
                .frame(width: 40, height: 40).background(SchoolColor.surface, in: shape)
                .overlay { shape.strokeBorder(SchoolColor.borderStrong, lineWidth: 0.75) }
                .frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .hoverEffect(.highlight)
    }

    private func segments(
        _ title: String, _ choices: [(String, String)], selected: String, select: @escaping (String) -> Void
    ) -> some View {
        let layout = typeSize.isAccessibilitySize && choices.count > 2
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2)) : AnyLayout(HStackLayout(spacing: 2))
        return layout {
            ForEach(choices.indices, id: \.self) { position in
                let choice = choices[position]
                let active = choice.0 == selected
                Button {
                    select(choice.0)
                } label: {
                    Text(choice.1)
                        .font(SchoolFont.segmented)
                        .foregroundStyle(active ? SchoolColor.ink : SchoolColor.muted)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 14).padding(.vertical, 7)
                        .background(active ? SchoolColor.surface : .clear, in: RoundedRectangle(cornerRadius: 5))
                }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(3)
        .background(SchoolColor.sunken, in: RoundedRectangle(cornerRadius: 9))
        .overlay { RoundedRectangle(cornerRadius: 9).strokeBorder(SchoolColor.border, lineWidth: 0.75) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }

    private var tabs: some View {
        let inset: CGFloat = width < 600 ? 16 : 0
        return ScrollViewReader { reader in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 16) {
                    ForEach(TABS, id: \.self) { name in
                        Button {
                            select(name)
                        } label: {
                            Text(TAB_LABELS[name] ?? name)
                                .font(SchoolFont.underlineTab)
                                .foregroundStyle(name == tab ? SchoolColor.ink : SchoolColor.muted)
                                .fixedSize()
                                .frame(minHeight: 44)
                                .overlay(alignment: .bottom) {
                                    if name == tab {
                                        Capsule().fill(SchoolColor.ink).frame(height: 2)
                                            .matchedGeometryEffect(id: "line", in: marking)
                                    }
                                }
                        }
                        .buttonStyle(.plain)
                        .hoverEffect(.highlight)
                        .accessibilityAddTraits(name == tab ? .isSelected : [])
                        .id(name)
                    }
                }.padding(.horizontal, inset)
            }
            .background(alignment: .bottom) { SchoolDivider() }
            .padding(.horizontal, -inset)
            .onChange(of: tab, initial: true) { _, selected in
                reader.scrollTo(selected, anchor: .center)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Ansicht")
    }

    private var swipe: some Gesture {
        DragGesture(minimumDistance: 18)
            .updating($drag) { value, offset, _ in
                let distance = value.translation.width
                guard abs(distance) > abs(value.translation.height) * 1.4 else { return }
                let edge = (distance > 0 && index == 0) || (distance < 0 && index == TABS.count - 1)
                offset = distance * (edge ? 0.25 : 0.5)
            }
            .onEnded { value in
                let distance = value.translation.width
                guard abs(distance) > abs(value.translation.height) * 1.4,
                      abs(distance) > 72 || abs(value.velocity.width) > 1200 else { return }
                let next = index + (distance < 0 ? 1 : -1)
                if TABS.indices.contains(next) { select(TABS[next]) }
            }
    }

    private func select(_ name: String) {
        guard name != tab else { return }
        forward = (TABS.firstIndex(of: name) ?? 0) > index
        state.failure = nil
        withAnimation(reduceMotion ? .easeOut(duration: 0.15) : .timingCurve(0.16, 1, 0.3, 1, duration: 0.32)) {
            model.navigation.setRoot(HashRoute.parse(tabHash(name)))
        }
    }
}
