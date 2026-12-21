import SwiftUI

@MainActor
@Observable
private final class WeekModel {
    private(set) var path = ""
    private(set) var week: WeekDto?
    private(set) var error: String?
    private var request = UUID()
    // The weeks that this view loaded. A change of the week is then immediate.
    @ObservationIgnored private var weeks: [String: WeekDto] = [:]

    func shown(_ target: String) -> WeekDto? {
        if path == target, let week { return week }
        guard let stored = weeks[target], stored.today == todayIso() else { return nil }
        return stored
    }

    func load(_ target: String, api: Api) async {
        let id = UUID()
        request = id
        if path != target || error != nil {
            let ready = shown(target)
            path = target
            error = nil
            week = ready
            if week == nil, let stored: WeekDto = await api.cached(target), stored.today == todayIso() {
                guard request == id, !Task.isCancelled else { return }
                week = stored
            }
        }
        do {
            let fresh: WeekDto = try await api.get(target)
            guard request == id, !Task.isCancelled else { return }
            weeks[target] = fresh
            if week != fresh { week = fresh }
        } catch is CancellationError {
            return
        } catch {
            if request == id && week == nil { self.error = error.localizedDescription }
        }
    }

    func prefetch(_ monday: String, api: Api) async {
        guard parseDate(monday) != nil else { return }
        let targets = [7, -7].map { "/week?start=" + addDays(monday, $0) }
        for target in targets where shown(target) == nil {
            if let stored: WeekDto = await api.cached(target), stored.today == todayIso() { weeks[target] = stored }
        }
        do { try await Task.sleep(for: .milliseconds(700)) } catch { return }
        for target in targets {
            guard !Task.isCancelled else { return }
            if let stored = await api.cachedAt(target), Date().timeIntervalSince(stored) < 120, shown(target) != nil { continue }
            if let fresh: WeekDto = try? await api.get(target) { weeks[target] = fresh }
        }
    }
}

struct WocheScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.schoolWidth) private var width
    @Environment(\.schoolScroll) private var scroll
    @Environment(\.dynamicTypeSize) private var size
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var state = WeekModel()
    @State private var pager = DayPager()
    @State private var addCourse = false
    @State private var jumped = false
    @State private var retry = 0
    let route: HashRoute

    private var active: Bool {
        model.navigation.selected == .woche && (model.navigation.paths[.woche] ?? []).isEmpty
    }

    private var wide: Bool { width >= SchoolSpacing.wideBreakpoint && size <= .xxLarge }

    private var path: String { "/week" + query(("start", route["start"])) }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let week = state.shown(path) {
                page(week)
                    .task(id: "\(week.monday)-\(active)") {
                        guard active, !model.offline else { return }
                        await state.prefetch(week.monday, api: model.api)
                    }
            } else if path == state.path, let error = state.error {
                SchoolError(message: error) { retry += 1 }
            } else {
                SkeletonPage(rows: 5)
            }
        }
        .modifier(PagerSwipe(pager: pager, canStep: { target($0) != nil }, step: step))
        .task(id: "\(path)-\(active)-\(model.refreshRevision)-\(retry)") {
            guard active else { return }
            if path != state.path { jumped = false }
            await state.load(path, api: model.api)
        }
        .sheet(isPresented: $addCourse) {
            EditCourse(course: nil) { await model.dataChanged() }
        }
    }

    private func page(_ week: WeekDto) -> some View {
        let today = model.offline ? todayIso() : week.today
        let thisMonday = today.isEmpty ? week.monday : mondayOf(today)
        let count = changesPart(weekChanges(week.days))
        let label = weekRange(week.monday) + (count.map { " " + $0 } ?? "")
        return VStack(alignment: .leading, spacing: 0) {
            DayControls(tab: .woche, eyebrow: label,
                        reset: week.monday == thisMonday ? nil : "Zu dieser Woche",
                        previous: "Vorherige Woche", next: "Nächste Woche", onStep: turn)
                .id("week-top")
            Text(weekHeading(week.monday, thisMonday))
                .font(SchoolFont.pageTitle)
                .tracking(-1.08)
                .foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
                .padding(.bottom, 18)
            if wide {
                timetable(week.days, today: today)
            } else {
                VStack(alignment: .leading, spacing: 18) {
                    ForEach(week.days, id: \.date) { day in
                        DayColumn(day: day, today: day.date == today)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .id("week-" + day.date)
                    }
                }
            }
            if !week.hasCourses {
                CourseLink(tab: .woche) { addCourse = true }.padding(.top, 14)
            }
        }
        .task(id: "\(week.monday)-\(today)-\(active)") {
            guard active, !wide, !jumped, let scroll, week.monday == thisMonday,
                  week.days.first?.date != today, week.days.contains(where: { $0.date == today }) else { return }
            await Task.yield()
            guard !Task.isCancelled else { return }
            jumped = true
            withAnimation(reduced ? nil : SchoolMotion.tabIndicator) {
                scroll.scrollTo("week-" + today, anchor: .top)
            }
        }
    }

    // Row 0: heading. Row 1: leaves. Then the periods. Last row: events.
    private func timetable(_ days: [WeekDayDto], today: String) -> some View {
        let grid = weekGrid(days)
        let periods = max(grid.rowCount, 1)
        let last = periods + 2
        return WeekLayout(columns: days.count, periods: 2...(periods + 1), rows: last + 1) {
            ForEach(days.indices, id: \.self) { column in
                WeekHeading(day: days[column], today: days[column].date == today, stacked: true)
                    .weekSlot(column, 0, 0)
                if let leaves = grid.leaves[column] {
                    WeekList(rows: leaves, wide: true).weekSlot(column, 1, 1)
                }
                if let note = grid.notes[column] {
                    WeekNote(message: note, fill: true).weekSlot(column, 2, periods + 1)
                }
                if let events = grid.events[column] {
                    WeekList(rows: events, wide: true).weekSlot(column, last, last)
                }
            }
            ForEach(Array(grid.blocks.enumerated()), id: \.offset) { _, block in
                WeekList(rows: block.rows, wide: true, fill: true)
                    .weekSlot(block.column, block.from + 2, block.to + 2)
            }
        }
    }

    private func target(_ delta: Int) -> String? {
        guard active, let monday = state.shown(path)?.monday, parseDate(monday) != nil else { return nil }
        return addDays(monday, 7 * delta)
    }

    private func step(_ delta: Int) {
        guard let monday = target(delta) else { return }
        model.open(HashRoute("woche", ["start": monday]))
        scroll?.scrollTo("week-top", anchor: .top)
    }

    private func turn(_ delta: Int) {
        guard target(delta) != nil else { return }
        pager.turn(delta, animated: !reduced, step: step)
    }
}

private struct WeekSlot: LayoutValueKey {
    static let defaultValue = [0, 0, 0]
}

private extension View {
    func weekSlot(_ column: Int, _ from: Int, _ to: Int) -> some View { layoutValue(key: WeekSlot.self, value: [column, from, to]) }
}

// A timetable with equal columns. Each row is as high as its highest entry in all columns.
private struct WeekLayout: Layout {
    let columns: Int
    let periods: ClosedRange<Int>
    let rows: Int
    private let gap: CGFloat = 5
    private let columnGap: CGFloat = 12
    private let minimum: CGFloat = 38

    init(columns: Int, periods: ClosedRange<Int>, rows: Int) {
        self.columns = max(columns, 1)
        self.periods = periods
        self.rows = rows
    }

    struct Cache {
        var width: CGFloat = -1
        var heights: [CGFloat] = []
    }

    func makeCache(subviews: Subviews) -> Cache { Cache() }
    func updateCache(_ cache: inout Cache, subviews: Subviews) { cache = Cache() }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Cache) -> CGSize {
        let width = proposal.width.flatMap { $0.isFinite ? $0 : nil } ?? 900
        measure(width, subviews, &cache)
        return CGSize(width: width, height: extent(cache.heights, 0, rows - 1))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Cache) {
        measure(bounds.width, subviews, &cache)
        let width = columnWidth(bounds.width)
        for view in subviews {
            let slot = view[WeekSlot.self]
            let top = slot[1] == 0 ? 0 : extent(cache.heights, 0, slot[1] - 1) + (cache.heights[slot[1]] > 0 ? gap : 0)
            let height = extent(cache.heights, slot[1], slot[2])
            view.place(at: CGPoint(x: bounds.minX + CGFloat(slot[0]) * (width + columnGap), y: bounds.minY + top),
                       anchor: .topLeading, proposal: ProposedViewSize(width: width, height: height))
        }
    }

    private func columnWidth(_ width: CGFloat) -> CGFloat {
        max((width - columnGap * CGFloat(columns - 1)) / CGFloat(columns), 1)
    }

    // An empty row uses no space and no gap.
    private func extent(_ heights: [CGFloat], _ from: Int, _ to: Int) -> CGFloat {
        let used = heights[from...to].filter { $0 > 0 }
        return used.reduce(0, +) + gap * CGFloat(max(used.count - 1, 0))
    }

    private func measure(_ width: CGFloat, _ subviews: Subviews, _ cache: inout Cache) {
        guard cache.width != width else { return }
        var heights = Array(repeating: CGFloat(0), count: rows)
        for row in periods { heights[row] = minimum }
        let proposal = ProposedViewSize(width: columnWidth(width), height: nil)
        let items = subviews.map { view in (slot: view[WeekSlot.self], height: view.sizeThatFits(proposal).height) }
        for item in items.sorted(by: { $0.slot[2] - $0.slot[1] < $1.slot[2] - $1.slot[1] }) {
            let (from, to) = (item.slot[1], item.slot[2])
            if from == to {
                heights[from] = max(heights[from], item.height)
            } else {
                let missing = item.height - extent(heights, from, to)
                if missing > 0 { for row in from...to { heights[row] += missing / CGFloat(to - from + 1) } }
            }
        }
        cache.width = width
        cache.heights = heights
    }
}

private struct WeekNote: View {
    let message: String
    var fill = false

    var body: some View {
        Text(hyphenated(message))
            .font(SchoolFont.mini)
            .foregroundStyle(SchoolColor.muted)
            .padding(14)
            .frame(maxWidth: .infinity, maxHeight: fill ? .infinity : nil, alignment: .topLeading)
            .overlay {
                RoundedRectangle(cornerRadius: SchoolRadius.small)
                    .strokeBorder(SchoolColor.borderStrong, style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
            }
    }
}

private struct WeekHeading: View {
    @Environment(AppModel.self) private var model
    let day: WeekDayDto
    let today: Bool
    let stacked: Bool

    var body: some View {
        let layout = stacked ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
                             : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 6))
        Button {
            model.open(HashRoute("heute", ["date": day.date]))
        } label: {
            layout {
                Text(splitLabel(day.label).0)
                    .font(stacked ? SchoolFont.brandName : SchoolFont.weekDayTitle)
                    .foregroundStyle(SchoolColor.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                if !stacked { Spacer(minLength: 0) }
                HStack(spacing: 5) {
                    if today {
                        Text("HEUTE").tracking(0.72).foregroundStyle(SchoolColor.blue)
                    }
                    Text(dayNumber(day.short)).foregroundStyle(SchoolColor.faint)
                }
                .font(SchoolFont.weekDayMeta)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.pagerRow)
        .hoverEffect()
    }
}

private struct DayColumn: View {
    @Environment(\.dynamicTypeSize) private var size
    let day: WeekDayDto
    let today: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            WeekHeading(day: day, today: today, stacked: size.isAccessibilitySize).padding(.bottom, 8)
            switch dayBody(day) {
            case let .note(message): WeekNote(message: message)
            case let .timeline(rows, events):
                if !rows.isEmpty { WeekList(rows: rows, wide: false) }
                if !events.isEmpty { WeekList(rows: events, wide: false).padding(.top, 12) }
            }
        }
    }
}

private struct WeekList: View {
    let rows: [MiniRow]
    let wide: Bool
    var fill = false

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.small)
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                if index > 0 { SchoolDivider() }
                miniRow(row)
            }
        }
        .frame(maxHeight: fill ? .infinity : nil, alignment: .top)
        .background(SchoolColor.surface)
        .clipShape(shape)
        .overlay { shape.strokeBorder(SchoolColor.border, lineWidth: 0.5) }
    }

    @ViewBuilder private func miniRow(_ row: MiniRow) -> some View {
        switch row {
        case let .leave(hours):
            MiniWeekRow(wide: wide, fill: fill, subject: "Beurlaubt", right: hours, state: "leave", symbol: "door-open")
        case let .lesson(lesson, right):
            MiniWeekRow(wide: wide, fill: fill, hour: lesson.hour, subject: lesson.subject, right: right, state: lesson.state)
        case let .exam(hours, subject, right):
            MiniWeekRow(wide: wide, fill: fill, hour: hours, subject: subject, right: right, state: "exam")
        case let .event(title, time):
            MiniWeekRow(wide: wide, fill: fill, subject: title, right: time, state: "event", symbol: "calendar-dots")
        }
    }
}

private struct MiniWeekRow: View {
    @Environment(\.dynamicTypeSize) private var size
    let wide: Bool
    var fill = false
    var hour: String = ""
    let subject: String
    let right: String
    let state: String
    var symbol: String? = nil

    private var tint: Color {
        switch state {
        case "exam", "external": return SchoolColor.surface2
        case "cancelled": return SchoolColor.redBg
        case "substitution": return SchoolColor.yellowBg
        case "eva": return SchoolColor.violetBg
        case "leave", "room-change", "extra": return SchoolColor.blueBg
        default: return .clear
        }
    }

    private var color: Color {
        switch state {
        case "cancelled": return SchoolColor.faint
        case "eva", "leave": return SchoolColor.muted
        default: return SchoolColor.ink
        }
    }

    var body: some View {
        Group {
            if wide { narrowCell } else { listRow }
        }
        .background(tint)
        .accessibilityElement(children: .combine)
    }

    // A column on the iPad is narrow. The subject gets the full width below the hour and the room.
    private var narrowCell: some View {
        VStack(alignment: .leading, spacing: 4) {
            if symbol == nil {
                // A long room name gets its own line when the column is narrow.
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        hourText
                        Spacer(minLength: 0)
                        roomText.fixedSize()
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        hourText
                        roomText.minimumScaleFactor(0.8)
                    }
                }
            }
            HStack(alignment: .top, spacing: 6) {
                if let symbol {
                    icon(symbol).resizable().frame(width: 16, height: 16).foregroundStyle(SchoolColor.faint)
                } else if state == "exam" {
                    icon("exam").resizable().frame(width: 16, height: 16)
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(hyphenated(subject)).font(SchoolFont.miniSubject)
                        .strikethrough(state == "cancelled")
                        .fixedSize(horizontal: false, vertical: true)
                    if symbol != nil { detail }
                }
            }
            .foregroundStyle(color)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, maxHeight: fill ? .infinity : nil, alignment: .topLeading)
    }

    private var hourText: some View {
        Text(hour).font(SchoolFont.miniHour).foregroundStyle(SchoolColor.faint).fixedSize()
    }

    private var roomText: some View {
        Text(right).font(SchoolFont.miniRoom).foregroundStyle(SchoolColor.muted).lineLimit(1)
    }

    private var listRow: some View {
        let stacked = size > .large
        return HStack(alignment: stacked ? .top : .center, spacing: 8) {
            Group {
                if let symbol {
                    icon(symbol).resizable().frame(width: 16, height: 16)
                } else {
                    Text(hour).font(SchoolFont.miniHour)
                }
            }
            .foregroundStyle(SchoolColor.faint)
            .frame(width: size.isAccessibilitySize ? 55 : 40, alignment: .leading)
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .top, spacing: 4) {
                    if state == "exam" { icon("exam").resizable().frame(width: 16, height: 16) }
                    Text(subject)
                        .font(SchoolFont.miniSubject)
                        .strikethrough(state == "cancelled")
                        .fixedSize(horizontal: false, vertical: true)
                }
                .foregroundStyle(color)
                if stacked { detail }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !stacked { detail }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
    }

    @ViewBuilder private var detail: some View {
        if !right.isEmpty {
            Text(right).font(SchoolFont.miniRoom).foregroundStyle(SchoolColor.muted)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

// Text does not break a long German word. Add soft hyphens at the correct positions.
private func hyphenated(_ text: String) -> String {
    let locale = Locale(identifier: "de_DE") as CFLocale
    guard CFStringIsHyphenationAvailableForLocale(locale) else { return text }
    return text.split(separator: " ", omittingEmptySubsequences: false).map { part -> String in
        guard part.count > 11, !part.contains("-") else { return String(part) }
        let word = NSMutableString(string: String(part))
        let whole = CFRange(location: 0, length: word.length)
        let source = String(part) as CFString
        var position = CFStringGetHyphenationLocationBeforeIndex(source, word.length - 3, whole, 0, locale, nil)
        while position != kCFNotFound, position > 2 {
            word.insert("\u{AD}", at: position)
            position = CFStringGetHyphenationLocationBeforeIndex(source, position, whole, 0, locale, nil)
        }
        return word as String
    }.joined(separator: " ")
}
