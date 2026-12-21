import SwiftUI
import UIKit

struct DaySection<Content: View>: View {
    @Environment(AppModel.self) private var model
    let title: String
    var showAll = false
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: SchoolSpacing.sectionTitleGap) {
            HStack(spacing: 8) {
                Text(title)
                    .font(SchoolFont.sectionTitle).foregroundStyle(SchoolColor.ink)
                    .accessibilityAddTraits(.isHeader)
                if showAll {
                    Spacer()
                    Button("Alle") { model.open(HashRoute("aufgaben")) }
                        .buttonStyle(.pagerRow)
                        .font(SchoolFont.sectionLink).foregroundStyle(SchoolColor.muted)
                        .hoverEffect()
                }
            }
            content()
        }
        .padding(.top, SchoolSpacing.sectionGap)
    }
}

struct DayTasks: View {
    @Environment(AppModel.self) private var model
    @State private var overrides: [String: Bool] = [:]
    @State private var pending: Set<String> = []
    let data: OverviewDto

    var body: some View {
        let day = data.day
        let homework = homeworkDue(day)
        let exams = examsToShow(day, data.nextExam)
        VStack(alignment: .leading, spacing: 0) {
            if !day.eva.isEmpty {
                DaySection(title: "EVA-Aufgaben", showAll: true) {
                    SchoolCard(padded: false) {
                        ForEach(Array(day.eva.enumerated()), id: \.offset) { index, entry in
                            if index > 0 { SchoolDivider() }
                            if entry.tasks.isEmpty {
                                DayTaggedRow(title: entry.subject, subtitle: "Noch keine Aufgaben eingestellt",
                                             symbol: "notebook", tone: .violet, tag: evaTag(entry.hour))
                            } else {
                                taskRows(entry.tasks, tag: evaTag(entry.hour))
                            }
                        }
                    }
                }
            }
            if !exams.today.isEmpty || !exams.upcoming.isEmpty {
                DaySection(title: "Klassenarbeiten") {
                    SchoolCard(padded: false) {
                        let list = exams.today + exams.upcoming
                        ForEach(Array(list.enumerated()), id: \.offset) { index, exam in
                            if index > 0 { SchoolDivider() }
                            Button { model.open(HashRoute("aufgaben", ["tab": "klausuren"])) } label: {
                                DayTaggedRow(title: examTitle(exam), subtitle: examSub(exam), symbol: "exam",
                                             tone: index < exams.today.count ? .red : .neutral,
                                             tag: exam.type, aside: examAside(exam, day.date))
                            }
                            .buttonStyle(.pagerRow)
                            .hoverEffect()
                        }
                    }
                }
            }
            if !homework.isEmpty {
                DaySection(title: "Hausaufgaben", showAll: true) {
                    SchoolCard(padded: false) { taskRows(homework) }
                }
            }
            if !day.events.isEmpty {
                DaySection(title: "Termine") {
                    SchoolCard(padded: false) {
                        ForEach(Array(day.events.enumerated()), id: \.offset) { index, event in
                            if index > 0 { SchoolDivider() }
                            SchoolRow(title: event.title, subtitle: eventSub(event), symbol: "calendar-dots", tone: .green)
                        }
                    }
                }
            }
            if model.isOwner, let text = inboxText(data.unreadLetters, data.unreadMessages) {
                Button { model.open(HashRoute("post")) } label: {
                    SchoolCard(padded: false) {
                        HStack(spacing: 0) {
                            SchoolRow(title: text, symbol: "envelope-simple", tone: .blue)
                            icon("caret-right").resizable().frame(width: 16, height: 16).foregroundStyle(SchoolColor.ink)
                        }
                        .padding(.vertical, 6)
                        .padding(.trailing, 20)
                        .contentShape(Rectangle())
                    }
                }
                .buttonStyle(.pagerRow)
                .hoverEffect()
                .padding(.top, SchoolSpacing.sectionGap)
            }
        }
        .onChange(of: model.refreshRevision) { _, _ in
            overrides = overrides.filter { pending.contains($0.key) }
        }
    }

    private func taskRows(_ tasks: [HomeworkDto], tag: String? = nil) -> some View {
        ForEach(Array(tasks.enumerated()), id: \.offset) { index, task in
            if index > 0 { SchoolDivider() }
            let done = overrides[task.id] ?? task.done
            Button { toggle(task, to: !done) } label: {
                HStack(alignment: .top, spacing: 14) {
                    RoundedRectangle(cornerRadius: SchoolRadius.control)
                        .fill(done ? SchoolColor.ink : SchoolColor.surface)
                        .overlay {
                            RoundedRectangle(cornerRadius: SchoolRadius.control)
                                .strokeBorder(done ? SchoolColor.ink : SchoolColor.borderStrong)
                            if done {
                                icon("check").resizable().frame(width: 15, height: 15).foregroundStyle(SchoolColor.bg)
                            }
                        }
                        .frame(width: 22, height: 22)
                    VStack(alignment: .leading, spacing: 4) {
                        DayTaggedTitle(title: task.subject, tag: tag, tone: .violet, done: done)
                        Text(task.text).font(SchoolFont.rowText).strikethrough(done)
                            .lineSpacing(4).foregroundStyle(done ? SchoolColor.faint : SchoolColor.text)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .multilineTextAlignment(.leading)
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(.pagerRow)
            .hoverEffect()
            .disabled(pending.contains(task.id))
            .accessibilityLabel(task.subject + " erledigt")
            .accessibilityValue([tag, task.text].compactMap { $0 }.joined(separator: ", "))
            .accessibilityAddTraits(done ? .isSelected : [])
        }
    }

    private func toggle(_ task: HomeworkDto, to done: Bool) {
        guard !task.id.isEmpty, pending.insert(task.id).inserted else { return }
        overrides[task.id] = done
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        Task { @MainActor in
            defer {
                pending.remove(task.id)
                overrides[task.id] = nil
            }
            do {
                let result: Ok = try await model.api.post("/homework/" + timetablePathPart(task.id), body: ["done": done])
                guard result.ok else { throw ApiError(500) }
                if var homework: HomeworkPage = await model.api.cached("/homework"),
                   let index = homework.items.firstIndex(where: { $0.id == task.id }) {
                    homework.items[index].done = done
                    await model.api.storeCached("/homework", value: homework)
                }
                await model.dataChanged()
            } catch is CancellationError {
                return
            } catch { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }
}

private struct DayTaggedTitle: View {
    let title: String
    let tag: String?
    let tone: SchoolTone
    var done = false

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 6) { parts }.fixedSize()
            VStack(alignment: .leading, spacing: 3) { parts }
        }
    }

    @ViewBuilder private var parts: some View {
        Text(title).font(SchoolFont.rowTitle).strikethrough(done).foregroundStyle(done ? SchoolColor.faint : SchoolColor.ink)
        if let tag, !tag.isEmpty { SchoolTag(tag, tone: tone) }
    }
}

private struct DayTaggedRow: View {
    @Environment(\.dynamicTypeSize) private var size
    let title: String
    let subtitle: String
    let symbol: String
    let tone: SchoolTone
    let tag: String
    var aside: String? = nil

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            icon(symbol).resizable().frame(width: 20, height: 20)
                .foregroundStyle(tone.foreground)
                .frame(width: 34, height: 34)
                .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            VStack(alignment: .leading, spacing: 3) {
                DayTaggedTitle(title: title, tag: tag, tone: tone)
                if !subtitle.isEmpty {
                    Text(subtitle).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                }
                if size.isAccessibilitySize { asideLabel }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !size.isAccessibilitySize { asideLabel }
        }
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var asideLabel: some View {
        if let aside {
            Text(aside).font(SchoolFont.rowAside).foregroundStyle(SchoolColor.faint)
        }
    }
}

struct TodayFooter: View {
    @Environment(AppModel.self) private var model
    @State private var syncing = false
    let data: OverviewDto
    let today: String

    var body: some View {
        let holiday = holidayLine(data.holidays, today)
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 14) {
                controls
                if let holiday { Text(holiday) }
            }.fixedSize()
            VStack(spacing: 8) {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 14) { controls }.fixedSize()
                    VStack(spacing: 8) { controls }
                }
                if let holiday { Text(holiday) }
            }
        }
        .font(SchoolFont.footStatus).foregroundStyle(SchoolColor.faint)
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(.top, 40)
    }

    @ViewBuilder private var controls: some View {
        TimelineView(.everyMinute) { clock in
            Text("Stand " + timeAgo(data.status.lastSuccess, clock.date))
        }
        Button(action: sync) {
            Text(syncing ? "Wird abgerufen …" : "Jetzt abrufen")
                .underline().foregroundStyle(syncing ? SchoolColor.faint : SchoolColor.muted)
        }
        .buttonStyle(.pagerRow)
        .hoverEffect()
        .disabled(syncing)
    }

    private func sync() {
        guard !syncing else { return }
        syncing = true
        Task { @MainActor in
            defer { syncing = false }
            do {
                let result: SyncResultDto = try await model.api.post("/sync")
                let notice = syncToast(result)
                model.toast = SchoolToast(notice.text, error: notice.error)
                await model.dataChanged()
            } catch is CancellationError {
                return
            } catch { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }
}
