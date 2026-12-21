import SwiftUI
import WidgetKit

struct TagesplanView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    @ScaledMetric(relativeTo: .caption) private var rowHeight: CGFloat = 26
    var ink = WidgetInk()

    var body: some View {
        if let day = entry.day {
            let rows = WidgetPlanRow.rows(day)
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Text(entry.daysName).font(SchoolFont.sectionTitle)
                    Spacer(minLength: 0)
                    Text(entry.timeSpan).font(SchoolFont.sectionAside).foregroundStyle(ink.muted)
                    if entry.lesson.live { LiveLessonButton() }
                }
                if rows.isEmpty {
                    Spacer(minLength: 0)
                    Text(day.brk?.name ?? "Kein Unterricht").font(SchoolFont.breakTitle).lineLimit(2)
                    if let holiday = day.brk, !holiday.back.isEmpty {
                        Text("Wieder ab " + shortDate(holiday.back))
                            .font(SchoolFont.rowSub).foregroundStyle(ink.muted)
                    }
                    Spacer(minLength: 0)
                } else {
                    GeometryReader { geometry in
                        let capacity = max(1, Int(geometry.size.height / rowHeight))
                        let shown = rows.count > capacity ? max(0, capacity - 1) : rows.count
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(0..<shown, id: \.self) { index in
                                switch rows[index] {
                                case .gap:
                                    Text("Freistunde").font(SchoolFont.gapRow)
                                        .foregroundStyle(ink.muted)
                                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                                case .lesson(let lesson):
                                    Link(destination: WidgetLinks.day(day.date)) {
                                        row(lesson, date: day.date)
                                    }
                                }
                            }
                            if rows.count > shown {
                                Text("+\(rows.count - shown) weitere").font(SchoolFont.tileLabel)
                                    .foregroundStyle(ink.muted).frame(maxHeight: .infinity)
                            }
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    }
                }
            }
        }
    }

    private func row(_ lesson: LessonDto, date: String) -> some View {
        let start = minutesOf(lesson.start) ?? MIDNIGHT
        let end = minutesOf(lesson.end) ?? MIDNIGHT
        let past = date < entry.today || (date == entry.today && end <= entry.minutes)
        let free = ["cancelled", "eva", "leave"].contains(lesson.state)
        let running = !free && date == entry.today && start <= entry.minutes && entry.minutes < end
        let changed = ["substitution", "room-change"].contains(lesson.state)
        let title = STATE_LABEL[lesson.state]?.label ?? ""
        return HStack(spacing: 6) {
            Text(lesson.hour.isEmpty ? "–" : lesson.hour)
                .font(SchoolFont.miniHour).frame(width: 24, alignment: .leading)
            Text(lesson.start).font(SchoolFont.lessonClock)
            Text(shortSubject(lesson.subject))
                .font(SchoolFont.miniSubject).strikethrough(free)
                .frame(maxWidth: .infinity, alignment: .leading)
            if family == .systemExtraLarge && !lesson.teacher.isEmpty {
                Text(lesson.teacher).font(SchoolFont.tileLabel).foregroundStyle(ink.muted)
            }
            if !lesson.room.isEmpty {
                Text(lesson.room).font(SchoolFont.miniRoom)
                    .foregroundStyle(past || free ? ink.muted : (changed ? ink.yellow : ink.primary))
            }
            if !title.isEmpty {
                Text(title).font(SchoolFont.badge)
                    .foregroundStyle(past ? ink.muted : (changed ? ink.yellow : ink.tag(lesson.state)))
            }
        }
        .foregroundStyle(past || free ? ink.muted : ink.primary)
        .padding(.horizontal, 4)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(running ? ink.nowFill : Color.clear, in: RoundedRectangle(cornerRadius: 5))
        .overlay(alignment: .leading) {
            if running { Capsule().fill(ink.amber).frame(width: 2).widgetAccentable() }
        }
        .accessibilityElement(children: .combine)
    }
}

struct WocheWidgetView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        if let week = entry.data.week {
            let grid = WidgetWeek(week)
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Woche").font(SchoolFont.sectionTitle)
                    Spacer()
                    Text("KW \(isoWeek(week.monday)) · " + shortDate(week.monday))
                        .font(SchoolFont.sectionAside).foregroundStyle(ink.muted)
                }
                GeometryReader { area in
                    let count = CGFloat(max(1, grid.hours.count))
                    let height = max(1, (area.size.height - 19 - count * 3) / count)
                    HStack(alignment: .top, spacing: 3) {
                        VStack(spacing: 3) {
                            Color.clear.frame(height: 19)
                            ForEach(grid.hours, id: \.self) { hour in
                                Text(hour).font(SchoolFont.miniHour).frame(height: height)
                            }
                        }
                        .frame(width: 19)
                        .foregroundStyle(ink.muted)
                        ForEach(grid.columns, id: \.day.date) { column in
                            dayColumn(column, hours: grid.hours, rowHeight: height)
                        }
                    }
                }
            }
        }
    }

    private func dayColumn(_ column: WidgetWeek.Column, hours: [String], rowHeight: CGFloat) -> some View {
        let day = column.day
        let today = day.date == entry.today
        let date = shortDate(day.date)
        return VStack(spacing: 3) {
            Text(family == .systemExtraLarge ? date : String(date.prefix(2)))
                .font(SchoolFont.tileLabel).foregroundStyle(today ? ink.amber : ink.primary)
                .widgetAccentable(today).frame(height: 19)
            if let holiday = day.holiday, !holiday.isEmpty {
                Text(holiday)
                    .font(SchoolFont.tableHead).multilineTextAlignment(.center).lineLimit(5)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(ink.sunken, in: RoundedRectangle(cornerRadius: 6))
            } else {
                ForEach(hours, id: \.self) { hour in
                    cell(column.cells[hour]).frame(height: rowHeight)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    private func cell(_ lesson: LessonDto?) -> some View {
        let state = lesson?.state ?? "regular"
        let fill = state == "exam" ? ink.violetBg : (state == "regular" ? ink.sunken : ink.yellowBg)
        let free = ["cancelled", "eva", "leave"].contains(state)
        return VStack(spacing: 0) {
            if let lesson {
                Text(shortSubject(lesson.subject)).font(SchoolFont.tableHead).strikethrough(free)
                    .foregroundStyle(free ? ink.muted : ink.primary)
                if !lesson.room.isEmpty { Text(lesson.room).font(SchoolFont.badge).foregroundStyle(ink.muted) }
                if family == .systemExtraLarge && !lesson.teacher.isEmpty {
                    Text(lesson.teacher).font(SchoolFont.badge).foregroundStyle(ink.muted)
                }
            } else {
                Color.clear
            }
        }
        .padding(.horizontal, 1)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(lesson == nil ? Color.clear : fill, in: RoundedRectangle(cornerRadius: 4))
        .accessibilityElement(children: .combine)
    }
}
