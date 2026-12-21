import SwiftUI

struct ExamsTab: View {
    @Environment(AppModel.self) private var model
    let page: ExamsPage
    let state: AufgabenState

    var body: some View {
        let upcoming = upcomingExams(page.items, page.today)
        let past = pastExams(page.items, page.today)
        VStack(alignment: .leading, spacing: 28) {
            if upcoming.isEmpty && past.isEmpty {
                AufgabenEmpty(title: "Keine Arbeiten", text: "Noch nichts eingetragen.")
            } else if upcoming.isEmpty {
                AufgabenEmpty(title: "Nichts in Sicht", text: "Keine kommenden Arbeiten.")
            } else {
                AufgabenRows(upcoming) { exam in
                    ExamCard(exam: exam, today: page.today) { state.edit(.exams, id: exam.id, model: model) }
                }
            }
            if !past.isEmpty {
                AufgabenBlock("Zuletzt geschrieben") {
                    AufgabenRows(past) { exam in
                        HStack(alignment: .top, spacing: 14) {
                            AufgabenSymbol(name: "check", tone: .neutral)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(examTitle(exam)).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                                Text(exam.type + " · " + shortDate(exam.date))
                                    .font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                                if exam.manual {
                                    AufgabenEditButton { state.edit(.exams, id: exam.id, model: model) }
                                }
                            }
                        }
                        .padding(.horizontal, 16).padding(.vertical, 14)
                    }
                }
            }
        }
    }
}

private struct ExamCard: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let exam: Exam
    let today: String
    let edit: () -> Void

    var body: some View {
        let days = daysBetween(today, exam.date)
        let soon = days <= 3
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 12))
                                                  : AnyLayout(HStackLayout(spacing: 16))
        layout {
            VStack(spacing: 4) {
                Text(String(days)).font(SchoolFont.examCountN).foregroundStyle(soon ? SchoolColor.red : SchoolColor.ink)
                Text(dayUnit(days).uppercased()).font(SchoolFont.examCountU)
                    .foregroundStyle(soon ? SchoolColor.red : SchoolColor.muted)
            }
            .padding(6)
            .frame(minWidth: 76, minHeight: 70)
            .background(soon ? SchoolColor.redBg : SchoolColor.sunken,
                        in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            .accessibilityElement(children: .ignore).accessibilityLabel(inDays(exam.date, today))
            VStack(alignment: .leading, spacing: 4) {
                Text(examTitle(exam)).font(SchoolFont.examSubject).foregroundStyle(SchoolColor.ink)
                let tag = SchoolTag(exam.type, tone: soon ? .red : .neutral)
                let date = Text(examWhen(exam)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .top, spacing: 6) {
                        tag.fixedSize()
                        date.fixedSize()
                    }
                    VStack(alignment: .leading, spacing: 4) { tag; date }
                }
                if !exam.comment.isEmpty {
                    Text(exam.comment).font(SchoolFont.rowText).foregroundStyle(SchoolColor.text)
                }
                if exam.manual {
                    layout {
                        Text("selbst eingetragen").font(SchoolFont.groupMeta).foregroundStyle(SchoolColor.faint)
                        AufgabenEditButton(perform: edit)
                    }.padding(.top, 4)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(16)
    }
}

struct LeavesTab: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var typeSize
    let own: OwnData
    let state: AufgabenState

    var body: some View {
        let upcoming = upcomingLeaves(own.leaves, own.today)
        let past = pastLeaves(own.leaves, own.today)
        VStack(alignment: .leading, spacing: 28) {
            if upcoming.isEmpty && past.isEmpty {
                AufgabenEmpty(title: "Keine Beurlaubungen",
                              text: "Trage ein, wenn die Schule dich freistellt. Dann gibt es an diesen Tagen kein Briefing.")
            } else if upcoming.isEmpty {
                AufgabenEmpty(title: "Nichts geplant", text: "Keine kommende Beurlaubung.")
            } else {
                rows(upcoming)
            }
            if !past.isEmpty {
                AufgabenBlock("Vergangene") { rows(past) }
            }
        }
    }

    private func rows(_ items: [Leave]) -> some View {
        AufgabenRows(items) { leave in
            HStack(alignment: .top, spacing: 14) {
                AufgabenSymbol(name: "door-open", tone: .blue)
                VStack(alignment: .leading, spacing: 2) {
                    Text(leaveDates(leave)).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                    Text(leaveSub(leave)).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                    let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading))
                                                              : AnyLayout(HStackLayout())
                    layout {
                        let aside = leaveAside(leave, own.today)
                        if !aside.isEmpty {
                            Text(aside).font(SchoolFont.rowAside).foregroundStyle(SchoolColor.faint)
                        }
                        if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
                        AufgabenEditButton { state.edit(.leaves, id: leave.id, model: model) }
                    }
                    .padding(.top, 6)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 16).padding(.vertical, 14)
        }
    }
}
