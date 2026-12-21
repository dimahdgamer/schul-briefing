import SwiftUI

struct EvaTab: View {
    @Environment(AppModel.self) private var model
    let loaded: EvaStats
    let comparison: EvaCompare
    let state: AufgabenState

    private var data: EvaStats {
        loaded.periods.first { $0.id == state.evaPeriod }?.stats ?? loaded
    }

    var body: some View {
        let totals = data.totals
        let since = shortDate(data.since)
        VStack(alignment: .leading, spacing: totals.evaHours == 0 ? 28 : 22) {
            if totals.evaHours == 0 {
                let planned = data.upcomingEva == 0 ? "" : " Geplant: " + plural(data.upcomingEva, "Stunde", "Stunden") + "."
                AufgabenEmpty(title: "Noch keine EVA", text: "Seit \(since) gab es keine EVA-Stunde." + planned)
            } else {
                tiles(totals, since: since)
                breakdown
            }
            compareSection
            if totals.evaHours != 0 && data.upcomingEva != 0 {
                AufgabenHint("Dazu geplant: " + plural(data.upcomingEva, "EVA-Stunde", "EVA-Stunden") + ".")
            }
        }
    }

    private func tiles(_ totals: EvaTotals, since: String) -> some View {
        let estimate = data.estimatedUntil == nil ? "" : " (teils hochgerechnet)"
        let weeks = plural(totals.weeks, "Woche", "Wochen")
        return AufgabenTiles(items: [
            ("EVA-Stunden", String(totals.evaHours), "seit \(since)"),
            ("Anteil am Unterricht", jsNum(totals.evaPercent) + " %", "von \(totals.plannedHours) Stunden" + estimate),
            ("Ø pro Woche", jsNum(totals.avgPerWeek), "in \(weeks) mit Unterricht"),
            ("Tage mit EVA", String(totals.evaDays),
             "von \(totals.schoolDays) Schultagen · Ø \(jsNum(totals.avgPerEvaDay)) Std pro EVA-Tag")
        ])
    }

    private var breakdown: some View {
        let subjects = data.bySubject
        let days = data.byWeekday
        let months = data.byMonth
        let extra = data.estimatedUntil.map {
            " Die übrigen Stunden vor dem \(shortDate($0)) sind aus deinem aktuellen Stundenplan hochgerechnet, "
                + "weil Schulmanager alte Wochen nicht mehr liefert."
        } ?? ""
        return Group {
            AufgabenBlock("Nach Fach", count: subjects.count) {
                AufgabenHint("Prozent: Anteil der EVA an allen Stunden des Fachs." + extra).padding(.vertical, 5)
                bars(subjects.map { ($0.subject, $0.eva, $0.percentOfSubject) })
            }
            AufgabenBlock("Nach Wochentag") {
                bars(days.map { ($0.label, $0.eva, $0.percent) })
            }
            AufgabenBlock("Nach Monat") {
                bars(months.map { (monthName($0.month), $0.eva, $0.percent) })
            }
        }
    }

    private func bars(_ rows: [(String, Int, Double)]) -> some View {
        let largest = Double(rows.map { $0.1 }.max() ?? 0)
        return ForEach(rows.indices, id: \.self) { index in
            let row = rows[index]
            EvaBar(label: row.0, percent: barPercent(Double(row.1), largest), value: "\(row.1) Std · \(jsNum(row.2)) %")
        }
    }

    private var compareSection: some View {
        let maximum = max(1.0, comparison.items.map(\.evaPercent).max() ?? 1)
        return AufgabenBlock("Vergleich", count: comparison.enabled ? comparison.items.count : nil) {
            if comparison.enabled {
                AufgabenHint("Nur das laufende Halbjahr, sortiert nach Anteil der EVA. Jeder wird ab seinem eigenen Start gezählt, vor dem Start der Zählung teils hochgerechnet. Der Vergleich ist deshalb nur ungefähr.")
                    .padding(.vertical, 5)
                ForEach(comparison.items.indices, id: \.self) { index in
                    let item = comparison.items[index]
                    EvaBar(label: item.name + (item.me ? " (du)" : ""),
                           percent: barPercent(item.evaPercent, maximum, hasValue: item.evaHours != 0),
                           value: "\(jsNum(item.evaPercent)) % · \(item.evaHours) Std · Ø \(jsNum(item.avgPerWeek))/Woche")
                }
                SchoolButton("Nicht mehr mitmachen", kind: .ghost, small: true) {
                    state.compare(false, model: model)
                }.disabled(state.changingComparison).hoverEffect(.highlight)
            } else {
                AufgabenHint("Du kannst deine EVA-Zahlen mit anderen vergleichen. Dafür siehst du die Zahlen der anderen, die mitmachen, und sie sehen deinen Namen und deine Zahlen. Das ist freiwillig, du kannst jederzeit aufhören.")
                    .padding(.vertical, 6)
                SchoolButton("Mit anderen vergleichen", small: true) {
                    state.compare(true, model: model)
                }.disabled(state.changingComparison).hoverEffect(.highlight)
            }
        }
    }
}

private struct EvaBar: View {
    @Environment(\.schoolWidth) private var width
    @Environment(\.dynamicTypeSize) private var typeSize
    let label: String
    let percent: Int
    let value: String

    var body: some View {
        let title = Text(label).font(SchoolFont.evaLabel).foregroundStyle(SchoolColor.ink)
        let number = Text(value).font(SchoolFont.evaNum).foregroundStyle(SchoolColor.muted)
        Group {
            if width > 480 && typeSize <= .xLarge {
                HStack(spacing: 12) {
                    title.frame(width: width * 0.28, alignment: .leading)
                    track
                    number.fixedSize(horizontal: true, vertical: false)
                }
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) { title.fixedSize(); Spacer(minLength: 0); number.fixedSize() }
                        VStack(alignment: .leading, spacing: 4) { title; number }
                    }
                    track
                }
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var track: some View {
        GeometryReader { frame in
            Capsule().fill(SchoolColor.sunken)
                .overlay(alignment: .leading) {
                    Capsule().fill(SchoolColor.violet)
                        .frame(width: frame.size.width * CGFloat(min(100, max(0, percent))) / 100)
                }
        }
        .frame(height: 8)
        .accessibilityHidden(true)
    }
}
