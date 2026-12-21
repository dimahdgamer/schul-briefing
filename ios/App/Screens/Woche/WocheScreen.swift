import SwiftUI

@MainActor
@Observable
private final class WeekModel {
    private(set) var path = ""
    private(set) var week: WeekDto?
    private(set) var error: String?
    private var request = UUID()

    func load(_ target: String, api: Api) async {
        let id = UUID()
        request = id
        if path != target || error != nil {
            path = target
            error = nil
            week = nil
            if let stored: WeekDto = await api.cached(target), stored.today == todayIso() {
                guard request == id, !Task.isCancelled else { return }
                week = stored
            }
        }
        do {
            let fresh: WeekDto = try await api.get(target)
            guard request == id, !Task.isCancelled else { return }
            week = fresh
        } catch is CancellationError {
            return
        } catch {
            if request == id && week == nil { self.error = error.localizedDescription }
        }
    }

    func prefetch(_ monday: String, api: Api) async {
        guard parseDate(monday) != nil else { return }
        do { try await Task.sleep(for: .milliseconds(600)) } catch { return }
        for change in [-7, 7] {
            guard !Task.isCancelled else { return }
            let target = "/week?start=" + addDays(monday, change)
            if let stored = await api.cachedAt(target), Date().timeIntervalSince(stored) < 60 { continue }
            let _: WeekDto? = try? await api.get(target)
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
            if path == state.path, let week = state.week {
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
        .modifier(TimetableSwipe(step: step))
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
                        previous: "Vorherige Woche", next: "Nächste Woche", onStep: step)
            Text(weekHeading(week.monday, thisMonday))
                .font(SchoolFont.pageTitle)
                .tracking(-1.08)
                .foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
                .padding(.bottom, 18)
            if wide {
                weekGrid(week.days, today: today)
            } else {
                VStack(alignment: .leading, spacing: 18) {
                    ForEach(week.days, id: \.date) { day in
                        DayColumn(day: day, today: day.date == today, wide: false)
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

    private func weekGrid(_ days: [WeekDayDto], today: String) -> some View {
        let rows = weekGridRows(days)
        return Grid(alignment: .topLeading, horizontalSpacing: 12, verticalSpacing: 5) {
            GridRow(alignment: .top) {
                ForEach(days, id: \.date) { day in
                    DayColumn(day: day, today: day.date == today, wide: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            ForEach(rows.indices, id: \.self) { row in
                GridRow(alignment: .top) {
                    ForEach(days.indices, id: \.self) { index in
                        DayColumn(day: days[index], today: days[index].date == today,
                                  wide: true, cell: rows[row][index])
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
        }
    }

    private func step(_ delta: Int) {
        guard active, let monday = state.week?.monday, parseDate(monday) != nil else { return }
        model.open(HashRoute("woche", ["start": addDays(monday, 7 * delta)]))
    }
}

private struct DayColumn: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var size
    let day: WeekDayDto
    let today: Bool
    let wide: Bool
    var cell: WeekGridCell? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let cell {
                switch cell {
                case .empty: Color.clear.frame(height: 1).accessibilityHidden(true)
                case let .note(message): note(message)
                case let .items(items): miniList(items)
                }
            } else {
                heading.padding(.bottom, wide ? 3 : 8)
                if !wide {
                    switch dayBody(day) {
                    case let .note(message): note(message)
                    case let .timeline(rows, events):
                        if !rows.isEmpty { miniList(rows) }
                        if !events.isEmpty { miniList(events).padding(.top, 12) }
                    }
                }
            }
        }
    }

    private func note(_ message: String) -> some View {
        Text(message)
            .font(SchoolFont.mini)
            .foregroundStyle(SchoolColor.muted)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .overlay {
                RoundedRectangle(cornerRadius: SchoolRadius.small)
                    .strokeBorder(SchoolColor.borderStrong, style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
            }
    }

    private var heading: some View {
        let stacked = wide || size.isAccessibilitySize
        let layout = stacked ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
                             : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 6))
        return Button {
            model.open(HashRoute("heute", ["date": day.date]))
        } label: {
            layout {
                Text(splitLabel(day.label).0)
                    .font(wide ? SchoolFont.brandName : SchoolFont.weekDayTitle)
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
        .buttonStyle(.plain)
        .hoverEffect()
    }

    private func miniList(_ rows: [MiniRow]) -> some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.small)
        return VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                if index > 0 { SchoolDivider() }
                miniRow(row)
            }
        }
        .background(SchoolColor.surface)
        .clipShape(shape)
        .overlay { shape.strokeBorder(SchoolColor.border, lineWidth: 0.5) }
    }

    @ViewBuilder private func miniRow(_ row: MiniRow) -> some View {
        switch row {
        case let .leave(hours):
            MiniWeekRow(wide: wide, subject: "Beurlaubt", right: hours, state: "leave", symbol: "door-open")
        case let .lesson(lesson, right):
            MiniWeekRow(wide: wide, hour: lesson.hour, subject: lesson.subject, right: right, state: lesson.state)
        case let .exam(hours, subject, right):
            MiniWeekRow(wide: wide, hour: hours, subject: subject, right: right, state: "exam")
        case let .event(title, time):
            MiniWeekRow(wide: wide, subject: title, right: time, state: "event", symbol: "calendar-dots")
        }
    }
}

private struct MiniWeekRow: View {
    @Environment(\.dynamicTypeSize) private var size
    let wide: Bool
    var hour: String = ""
    let subject: String
    let right: String
    let state: String
    var symbol: String? = nil

    private var fill: Color {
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
        let stacked = wide || size > .large
        HStack(alignment: stacked ? .top : .center, spacing: 8) {
            Group {
                if let symbol {
                    icon(symbol).resizable().frame(width: 16, height: 16)
                } else {
                    Text(hour).font(SchoolFont.miniHour)
                }
            }
            .foregroundStyle(SchoolColor.faint)
            .frame(width: wide ? 28 : (size.isAccessibilitySize ? 55 : 40), alignment: .leading)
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
        .padding(.horizontal, wide ? 9 : 12)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
        .background(fill)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var detail: some View {
        if !right.isEmpty {
            Text(right).font(SchoolFont.miniRoom).foregroundStyle(SchoolColor.muted)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}
