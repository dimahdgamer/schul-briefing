import SwiftUI

struct AbsencesTab: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.schoolWidth) private var width
    let data: Absences
    @Bindable var state: AufgabenState

    var body: some View {
        if data.available {
            let open = data.items.filter(\.unexcused)
            let late = data.items.filter { $0.late && !$0.unexcused }
            let done = data.items.filter { !$0.unexcused && !$0.late }
            VStack(alignment: .leading, spacing: 22) {
                totals
                if !data.hasList {
                    AufgabenHint("Deine Schule gibt nur die Statistik frei, keine Einzelliste.")
                } else if open.isEmpty {
                    SchoolNotice("Alle Fehlzeiten sind entschuldigt.", tone: .green, symbol: "check")
                } else {
                    AufgabenBlock("Noch nicht entschuldigt", count: open.count) { rows(open) }
                }
                if !state.onlyUnexcused && !late.isEmpty {
                    AufgabenBlock("Verspätungen", count: late.count) {
                        AufgabenHint("Unter 45 Minuten. Eine Verspätung lässt sich nicht entschuldigen.")
                            .padding(.vertical, 5)
                        rows(late)
                    }
                }
                if !state.onlyUnexcused && !done.isEmpty {
                    AufgabenBlock("Entschuldigt", count: done.count) { rows(done) }
                }
                if !data.bySubject.isEmpty {
                    AufgabenDisclosure("Fehlstunden nach Fach", open: $state.subjectTableOpen) {
                        subjectTable.padding(.horizontal, 16).padding(.bottom, 14)
                    }
                }
                AufgabenHint("Stand \(timeAgo(data.fetchedAt)), laut Klassenbuch.")
            }
        } else {
            AufgabenEmpty(title: "Keine Fehlzeiten", text: absenceReasonText(data.reason, data.error))
        }
    }

    private var totals: some View {
        let total = data.totals
        let absent = total.total == 0 ? "dieses Schuljahr" : "von \(total.total) Stunden"
        let unexcused = data.hasList ? plural(data.unexcusedEntries, "Eintrag", "Einträge") + " offen" : "Stunden"
        return AufgabenTiles(items: [
            ("Fehlstunden", String(total.absent), absent),
            ("Unentschuldigt", String(total.unexcused), unexcused)
        ])
    }

    private func rows(_ entries: [Absence]) -> some View {
        AufgabenRows(entries) { entry in
            HStack(alignment: .top, spacing: 14) {
                if entry.unexcused { AufgabenSymbol(name: "warning-circle", tone: .red) }
                else if entry.late { AufgabenSymbol(name: "clock-counter-clockwise", tone: .neutral) }
                else { AufgabenSymbol(name: "check", tone: .green) }
                VStack(alignment: .leading, spacing: 3) {
                    let date = Text(shortDate(entry.date)).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                    let span = Text(entry.span).font(SchoolFont.tableDate).foregroundStyle(SchoolColor.muted)
                    ViewThatFits(in: .horizontal) {
                        HStack(alignment: .firstTextBaseline, spacing: 8) { date.fixedSize(); span.fixedSize() }
                        VStack(alignment: .leading, spacing: 2) { date; span }
                    }
                    if !entry.info.isEmpty {
                        Text(entry.info.joined(separator: " · ")).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                    }
                    if !entry.marks.isEmpty {
                        ViewThatFits(in: .horizontal) {
                            HStack(spacing: 6) { marks(entry) }.fixedSize()
                            VStack(alignment: .leading, spacing: 6) { marks(entry) }
                        }.padding(.top, 5)
                    }
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 16).padding(.vertical, 14)
            .accessibilityElement(children: .combine)
        }
    }

    private func marks(_ entry: Absence) -> some View {
        ForEach(entry.marks.indices, id: \.self) { position in
            let mark = entry.marks[position]
            SchoolTag(mark, tone: mark == "Unentschuldigt" ? .red : (mark == "Verspätung" ? .neutral : .green))
        }
    }

    @ViewBuilder private var subjectTable: some View {
        if typeSize.isAccessibilitySize || width < 345 || (width < 400 && typeSize >= .xxLarge) {
            ForEach(data.bySubject.indices, id: \.self) { index in
                let row = data.bySubject[index]
                SchoolDivider()
                SchoolRow(title: row.subject,
                          subtitle: "Fehlstunden: \(row.absent) von \(row.total) · unentschuldigt: \(row.unexcused)")
            }
        } else {
            Grid(alignment: .leading, horizontalSpacing: 12, verticalSpacing: 8) {
                GridRow {
                    Text("FACH")
                    Text("FEHLSTUNDEN").gridColumnAlignment(.trailing)
                    Text("UNENTSCHULDIGT").gridColumnAlignment(.trailing)
                }
                .font(SchoolFont.tableHead).foregroundStyle(SchoolColor.faint)
                ForEach(data.bySubject.indices, id: \.self) { index in
                    let row = data.bySubject[index]
                    SchoolDivider().gridCellUnsizedAxes(.horizontal)
                    GridRow {
                        Text(row.subject).frame(maxWidth: .infinity, alignment: .leading)
                        Text("\(row.absent) von \(row.total)")
                        Text(String(row.unexcused))
                    }
                    .font(SchoolFont.tableCell).foregroundStyle(SchoolColor.text)
                    .accessibilityElement(children: .combine)
                }
                SchoolDivider().gridCellUnsizedAxes(.horizontal)
            }
        }
    }
}
