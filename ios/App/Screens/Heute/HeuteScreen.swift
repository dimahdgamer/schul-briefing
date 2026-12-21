import SwiftUI

struct HeuteScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.schoolScroll) private var scroll
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var addCourse = false
    @State private var selectedLesson: LessonDto?
    @State private var forward = true
    @State private var lastDay: String?
    let route: HashRoute

    private var active: Bool {
        scenePhase == .active && model.navigation.selected == .heute && (model.navigation.paths[.heute] ?? []).isEmpty
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let message = model.overviewError {
                SchoolError(message: message) { Task { await model.refresh() } }
            } else if let data = model.overview, route["date"] == nil || route["date"] == data.day.date || !validDate {
                page(data)
                    .id(data.day.date)
                    .transition(reduced ? .opacity : .asymmetric(
                        insertion: .offset(x: forward ? 36 : -36, y: 0).combined(with: .opacity),
                        removal: .opacity
                    ))
            } else {
                SkeletonPage(rows: 5)
            }
        }
        .animation(reduced ? SchoolMotion.color : SchoolMotion.tabIndicator, value: model.overview?.day.date)
        .modifier(TimetableSwipe(step: step))
        .sheet(isPresented: $addCourse) {
            EditCourse(course: nil) { await model.dataChanged() }
        }
        .sheet(isPresented: Binding(get: { selectedLesson != nil }, set: { if !$0 { selectedLesson = nil } })) {
            if let lesson = selectedLesson {
                CancelCourse(lesson: lesson, date: lesson.date.isEmpty ? (model.overview?.day.date ?? "") : lesson.date)
            }
        }
    }

    private var validDate: Bool {
        guard let value = route["date"] else { return false }
        return value.count == 10 && parseDate(value) != nil
    }

    private func step(_ delta: Int) {
        guard active, let data = model.overview else { return }
        let target = delta < 0 ? data.prevSchoolDay : data.followingSchoolDay
        guard parseDate(target) != nil else { return }
        forward = delta > 0
        model.open(HashRoute("heute", ["date": target]))
    }

    private func page(_ data: OverviewDto) -> some View {
        let day = data.day
        let today = model.offline ? todayIso() : data.today
        let label = [relativeDay(day.date, today), classPart(data)].compactMap { $0 }.joined(separator: " ")
        return VStack(alignment: .leading, spacing: 0) {
            DayControls(tab: .heute, eyebrow: label, demo: data.status.demo,
                        reset: day.date != today ? "Zu heute" : nil,
                        previous: stepLabel("Vorheriger Schultag", data.prevSchoolDay),
                        next: stepLabel("Nächster Schultag", data.followingSchoolDay), onStep: step)
                .id("today-start")
            header(day)
            notices(data)
            if day.date == today && day.schoolDay {
                BusNotice(active: active, revision: model.refreshRevision)
            }
            if let holiday = day.brk, day.lessons.isEmpty {
                breakCard(holiday)
            }
            if !day.lessons.isEmpty {
                GlanceRow(day: day)
                DaySection(title: "Stunden") {
                    LessonsCard(day: day, active: active) { selectedLesson = $0 }
                }
                if !data.hasCourses {
                    CourseLink(tab: .heute) { addCourse = true }.padding(.top, 6)
                }
            }
            DayTasks(data: data)
            TodayFooter(data: data, today: today)
        }
        .task(id: active) {
            guard active else { return }
            if lastDay != day.date {
                lastDay = day.date
                await Task.yield()
                guard !Task.isCancelled else { return }
                scroll?.scrollTo("today-start", anchor: .top)
            }
            await prefetchNeighbours(data)
        }
        .task(id: "\(active)-\(day.end ?? "")-\(data.today)-\(route.hash)") {
            guard active, !validDate else { return }
            await watchDefaultDay(data)
        }
    }

    private func header(_ day: DayDto) -> some View {
        let (weekday, rest) = splitLabel(day.label)
        let intro = lede(day)
        return VStack(alignment: .leading, spacing: 10) {
            Group {
                if let rest {
                    let first = Text(weekday + ", ").font(SchoolFont.pageTitle)
                    let date = Text(rest).font(SchoolFont.pageTitleItalic).foregroundStyle(SchoolColor.muted)
                    Text("\(first)\(date)")
                } else {
                    Text(weekday).font(SchoolFont.pageTitle)
                }
            }
            .foregroundStyle(SchoolColor.ink)
            .tracking(-1.08)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
            if !intro.isEmpty {
                Text(intro).font(SchoolFont.lede).foregroundStyle(SchoolColor.muted)
                    .frame(maxWidth: 560, alignment: .leading)
            }
        }
        .padding(.bottom, 18)
    }

    @ViewBuilder private func notices(_ data: OverviewDto) -> some View {
        if let message = data.status.lastError, !message.isEmpty {
            SchoolNotice("Letzter Abruf fehlgeschlagen. " + message, tone: .red, symbol: "warning-circle")
                .padding(.bottom, 18)
        }
        if data.unexcusedAbsences > 0 {
            Button { model.open(HashRoute("aufgaben", ["tab": "fehlzeiten"])) } label: {
                HStack(spacing: 12) {
                    icon("warning-circle").resizable().frame(width: 20, height: 20)
                    Text(plural(data.unexcusedAbsences, "Fehlzeit", "Fehlzeiten") + " nicht entschuldigt")
                        .font(SchoolFont.sectionTitle)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    icon("caret-right").resizable().frame(width: 16, height: 16)
                }
                .padding(.vertical, 14)
                .padding(.horizontal, 16)
                .foregroundStyle(SchoolColor.yellow)
                .background(SchoolColor.yellowBg, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
            }
            .buttonStyle(.plain)
            .hoverEffect()
            .padding(.bottom, 12)
        }
        if showLeaves(data.day) {
            ForEach(Array(data.day.leaves.enumerated()), id: \.offset) { _, leave in
                let reason = leave.reason.isEmpty ? "" : " · " + leave.reason
                SchoolNotice("Beurlaubt · " + leaveSpan(leave) + reason, tone: .blue, symbol: "door-open")
                    .padding(.bottom, 12)
            }
        }
    }

    private func breakCard(_ holiday: BreakDto) -> some View {
        SchoolCard(padded: false) {
            VStack(alignment: .leading, spacing: 6) {
                Text(holiday.name)
                    .font(SchoolFont.breakTitle)
                    .foregroundStyle(SchoolColor.ink)
                if holiday.kind != "weekend", parseDate(holiday.until) != nil {
                    Text("Frei bis " + shortDate(holiday.until)).font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
                }
                SchoolButton("Ersten Schultag ansehen", symbol: "arrow-right") {
                    model.open(HashRoute("heute", ["date": holiday.back]))
                }
                .padding(.top, 12)
            }
            .padding(28)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(alignment: .topTrailing) {
                Circle().fill(SchoolColor.yellowBg).frame(width: 160, height: 160).offset(x: 40, y: -40)
            }
        }
    }

    private func prefetchNeighbours(_ data: OverviewDto) async {
        do { try await Task.sleep(for: .milliseconds(600)) } catch { return }
        for neighbour in [data.prevSchoolDay, data.followingSchoolDay] where parseDate(neighbour) != nil {
            guard !Task.isCancelled, !model.offline else { return }
            let path = "/overview?date=" + neighbour
            if let stored = await model.api.cachedAt(path), Date().timeIntervalSince(stored) < 60 { continue }
            let _: OverviewDto? = try? await model.api.get(path)
        }
    }

    // Only the undated route follows the server's 16:00 / last lesson cutoff.
    private func watchDefaultDay(_ data: OverviewDto) async {
        while !Task.isCancelled {
            let now = Date()
            let today = isoDate(now)
            let end = max(data.day.end ?? "", "16:00")
            let cutoff = parseTimestamp(today + "T" + end)
            guard var boundary = parseDate(addDays(today, 1)) else { return }
            if data.day.date == today, let cutoff, cutoff > now, cutoff < boundary { boundary = cutoff }
            do { try await Task.sleep(for: .seconds(boundary.timeIntervalSince(now) + 1)) } catch { return }
            guard active, !Task.isCancelled else { return }
            await model.refresh()
        }
    }
}

private struct BusNotice: View {
    @Environment(AppModel.self) private var model
    @State private var bus: BusDto?
    let active: Bool
    let revision: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let bus, busVisible(bus) {
                let stop = bus.stop.isEmpty ? "" : " (\(bus.stop))"
                let tone = SchoolTone(rawValue: busTone(bus.state).rawValue) ?? .blue
                SchoolNotice(busHead(bus.state) + " · " + bus.text + stop, tone: tone, symbol: "map-pin")
                    .padding(.bottom, 12)
            }
        }
        .task(id: "\(active)-\(revision)") {
            guard active else { return }
            while !Task.isCancelled {
                let fresh: BusDto? = try? await model.api.get("/bus")
                guard !Task.isCancelled else { return }
                bus = fresh
                do { try await Task.sleep(for: .seconds(60)) } catch { return }
            }
        }
    }
}

private struct GlanceRow: View {
    @Environment(\.dynamicTypeSize) private var size
    @Environment(\.displayScale) private var scale
    let day: DayDto

    var body: some View {
        let vertical = size.isAccessibilitySize
        let layout = vertical ? AnyLayout(VStackLayout(spacing: 0)) : AnyLayout(HStackLayout(alignment: .top, spacing: 0))
        SchoolCard(padded: false) {
            layout {
                ForEach(Array(glanceItems(day).enumerated()), id: \.offset) { index, item in
                    if index > 0 {
                        SchoolColor.border
                            .frame(width: vertical ? nil : 1 / scale, height: vertical ? 1 / scale : nil)
                            .accessibilityHidden(true)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text(item.value)
                            .font(SchoolFont.glanceValue)
                            .tracking(-0.84)
                            .minimumScaleFactor(0.65)
                            .lineLimit(1)
                            .foregroundStyle(item.alert ? SchoolColor.yellow : SchoolColor.ink)
                        Text(item.key).font(SchoolFont.glanceKey).foregroundStyle(SchoolColor.muted)
                            .lineLimit(1).minimumScaleFactor(0.7)
                        if let note = item.note {
                            Text(note).font(SchoolFont.glanceKey).foregroundStyle(SchoolColor.faint)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    .accessibilityElement(children: .combine)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }
}
