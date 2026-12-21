import SwiftUI

struct LessonsCard: View {
    @Environment(\.schoolWidth) private var width
    @Environment(\.dynamicTypeSize) private var size
    let day: DayDto
    let active: Bool
    let select: (LessonDto) -> Void

    var body: some View {
        let rows = lessonItems(day.lessons)
        SchoolCard(padded: false) {
            ForEach(Array(rows.enumerated()), id: \.offset) { index, item in
                if index > 0 { SchoolDivider() }
                switch item {
                case let .gap(message):
                    Text(message)
                        .font(SchoolFont.gapRow)
                        .foregroundStyle(SchoolColor.faint)
                        .padding(.leading, size.isAccessibilitySize ? 14 : (width < 380 ? 70 : 82))
                        .padding(.trailing, 16)
                        .padding(.vertical, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(SchoolColor.sunken)
                case let .lesson(lesson, _):
                    if lesson.courseId.isEmpty {
                        row(lesson)
                    } else {
                        Button { select(lesson) } label: { row(lesson).contentShape(Rectangle()) }
                            .buttonStyle(.pagerRow)
                            .hoverEffect()
                            .accessibilityLabel(lesson.subject + (lesson.ownCancelled ? ": findet doch statt?" : ": ausfallen lassen?"))
                            .accessibilityValue("\(lesson.start)–\(lesson.end) Uhr")
                    }
                }
            }
        }
    }

    @ViewBuilder private func row(_ lesson: LessonDto) -> some View {
        if active && day.date == todayIso() && !isFree(lesson) {
            TimelineView(.everyMinute) { minute in
                if lessonCountdown(lesson, on: day.date, at: minute.date) != nil {
                    TimelineView(.periodic(from: minute.date, by: 1)) { instant in
                        LessonLine(lesson: lesson, now: lessonCountdown(lesson, on: day.date, at: instant.date))
                    }
                } else {
                    LessonLine(lesson: lesson, now: nil)
                }
            }
        } else {
            LessonLine(lesson: lesson, now: nil)
        }
    }
}

private struct LessonLine: View {
    @Environment(\.schoolWidth) private var width
    @Environment(\.dynamicTypeSize) private var size
    let lesson: LessonDto
    let now: LessonCountdown?

    private var stripe: Color {
        if now != nil { return SchoolColor.amber }
        switch lesson.state {
        case "cancelled": return SchoolColor.red.opacity(0.55)
        case "substitution": return SchoolColor.yellow.opacity(0.7)
        case "eva": return SchoolColor.violet.opacity(0.6)
        case "exam": return SchoolColor.red.opacity(0.7)
        case "leave", "room-change", "extra": return SchoolColor.blue.opacity(0.6)
        case "external": return SchoolColor.muted.opacity(0.5)
        default: return .clear
        }
    }

    private var hourColor: Color {
        if now != nil { return SchoolColor.ink }
        if isFree(lesson) { return SchoolColor.faint }
        return lesson.state == "exam" ? SchoolColor.red : SchoolColor.ink
    }

    private var subjectColor: Color {
        if lesson.state == "eva" { return SchoolColor.muted }
        return isFree(lesson) ? SchoolColor.faint : SchoolColor.ink
    }

    var body: some View {
        let stacked = size.isAccessibilitySize
        let gap: CGFloat = width < 380 ? 10 : 14
        let column: CGFloat = width < 380 ? 46 : 54
        let layout = stacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 6))
            : AnyLayout(HStackLayout(alignment: .center, spacing: gap))
        VStack(alignment: .leading, spacing: 8) {
            layout {
                clock.frame(width: stacked ? nil : column, alignment: .leading)
                VStack(alignment: .leading, spacing: 3) {
                    Text(lesson.subject).font(SchoolFont.lessonSubject)
                        .strikethrough(lesson.state == "cancelled")
                        .foregroundStyle(subjectColor)
                    if !metadata.characters.isEmpty {
                        Text(metadata).font(SchoolFont.lessonMeta).foregroundStyle(SchoolColor.muted)
                            .lineSpacing(3)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                tag.layoutPriority(1)
            }
            if !lesson.comment.isEmpty {
                Text(lesson.comment).font(SchoolFont.lessonMeta).foregroundStyle(SchoolColor.muted)
                    .padding(.leading, stacked ? 0 : column + gap)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.vertical, 14)
        .padding(.leading, 14)
        .padding(.trailing, 16)
        .frame(maxWidth: .infinity, minHeight: 72, alignment: .leading)
        .background(now == nil ? Color.clear : SchoolColor.nowFill)
        .overlay(alignment: .leading) {
            UnevenRoundedRectangle(bottomTrailingRadius: 3, topTrailingRadius: 3)
                .fill(stripe).frame(width: 3).padding(.vertical, 12)
        }
        .overlay(alignment: .bottomLeading) {
            if let now {
                SchoolColor.amber.frame(height: 2)
                    .scaleEffect(x: CGFloat(now.progress), y: 1, anchor: .leading)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var clock: some View {
        let layout = size.isAccessibilitySize ? AnyLayout(HStackLayout(spacing: 10))
            : AnyLayout(VStackLayout(alignment: .leading, spacing: 1))
        return layout {
            Text(lessonHour(lesson)).font(SchoolFont.lessonHour).foregroundStyle(hourColor)
            if !lesson.start.isEmpty {
                Text(lesson.start).font(SchoolFont.lessonClock).foregroundStyle(SchoolColor.faint)
            }
        }
        .lineLimit(1).minimumScaleFactor(0.75)
    }

    private var metadata: AttributedString {
        var line = AttributedString()
        for item in lessonMeta(lesson) {
            if !line.characters.isEmpty { line += AttributedString("  ·  ") }
            var part = AttributedString(item.text)
            if item.mono { part.font = SchoolFont.chip }
            if item.faint { part.foregroundColor = SchoolColor.faint }
            line += part
            if let was = item.was {
                var old = AttributedString(" " + was)
                old.foregroundColor = SchoolColor.faint
                line += old
            }
        }
        return line
    }

    @ViewBuilder private var tag: some View {
        if let now {
            SchoolTag(now.text).monospacedDigit()
        } else if lesson.state == "exam" {
            SchoolTag(lesson.examType.isEmpty ? "Klausur" : lesson.examType, tone: .red)
        } else {
            StateTag(state: lesson.state)
        }
    }
}
