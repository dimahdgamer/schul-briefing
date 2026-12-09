package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.EvaCompare
import de.gayjetlag.schule.net.dto.EvaStats
import de.gayjetlag.schule.ui.components.Bento
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.EvaBar
import de.gayjetlag.schule.ui.components.Segmented
import de.gayjetlag.schule.ui.components.Tile
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.shortDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** Gap between all blocks of .eva. */
private val EVA_GAP = 22.dp

/** The chosen period of the EVA tab, null = the current half year (aufgaben.js evaPeriod). Kept while the app runs. */
private var evaPeriod by mutableStateOf<String?>(null)

/** One row of an EVA bar list. */
private data class BarRow(val label: String, val percent: Int, val value: String)

@Composable
internal fun EvaTab(loaded: EvaStats, compare: EvaCompare, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    // The top level holds the current half year, periods the other choices
    val chosen = loaded.periods.firstOrNull { it.id == evaPeriod }
    val data = chosen?.stats ?: loaded
    val t = data.totals
    val since = runCatching { shortDate(data.since) }.getOrDefault(data.since)
    val switch: (@Composable RowScope.() -> Unit)? = if (loaded.periods.isEmpty()) null else {
        {
            Segmented(
                loaded.periods.map { it.id to it.label },
                chosen?.id ?: loaded.period,
                { id -> evaPeriod = if (id == loaded.period) null else id },
            )
        }
    }
    AufgabenFrame("eva", nav, actions = switch) {
        if (t.eva_hours == 0) {
            val planned = if (data.upcoming_eva != 0) " Geplant: ${plural(data.upcoming_eva, "Stunde", "Stunden")}." else ""
            EmptyState("Noch keine EVA", Modifier.reveal(0), text = "Seit $since gab es keine EVA-Stunde.$planned")
            CompareSection(compare, 28.dp, nav, scope)
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EVA_GAP)) {
                Bento(Modifier.reveal(0)) {
                    Tile("EVA-Stunden", t.eva_hours.toString(), note = "seit $since")
                    Tile(
                        "Anteil am Unterricht", "${jsNum(t.eva_percent)} %",
                        note = "von ${t.planned_hours} Stunden" + if (data.estimated_until != null) " (teils hochgerechnet)" else "",
                    )
                    Tile("Ø pro Woche", jsNum(t.avg_per_week), note = "in ${plural(t.weeks, "Woche", "Wochen")} mit Unterricht")
                    Tile(
                        "Tage mit EVA", t.eva_days.toString(),
                        note = "von ${t.school_days} Schultagen · Ø ${jsNum(t.avg_per_eva_day)} Std pro EVA-Tag",
                    )
                }
                val subjectMax = data.by_subject.maxOfOrNull { it.eva } ?: 0
                val dayMax = data.by_weekday.maxOfOrNull { it.eva } ?: 0
                val monthMax = data.by_month.maxOfOrNull { it.eva } ?: 0
                Block("Nach Fach", Modifier.reveal(0), aside = data.by_subject.size.toString()) {
                    val extra = data.estimated_until?.let {
                        val until = runCatching { shortDate(it) }.getOrDefault(it)
                        " Die übrigen Stunden vor dem $until sind aus deinem aktuellen Stundenplan hochgerechnet, " +
                            "weil Schulmanager alte Wochen nicht mehr liefert."
                    } ?: ""
                    MutedText("Prozent: Anteil der EVA an allen Stunden des Fachs.$extra", Modifier.padding(top = 5.dp))
                    BarList(data.by_subject.map { evaRow(it.subject, it.eva, it.percent_of_subject, subjectMax) }, 15.dp)
                }
                Block("Nach Wochentag", Modifier.reveal(0)) {
                    BarList(data.by_weekday.map { evaRow(it.label, it.eva, it.percent, dayMax) }, 2.dp)
                }
                Block("Nach Monat", Modifier.reveal(0)) {
                    BarList(data.by_month.map { evaRow(monthName(it.month), it.eva, it.percent, monthMax) }, 2.dp)
                }
                CompareSection(compare, 0.dp, nav, scope)
                if (data.upcoming_eva != 0) MutedText("Dazu geplant: ${plural(data.upcoming_eva, "EVA-Stunde", "EVA-Stunden")}.")
            }
        }
    }
}

private fun evaRow(label: String, eva: Int, percent: Double, max: Int) =
    BarRow(label, barPercent(eva.toDouble(), max.toDouble()), "$eva Std · ${jsNum(percent)} %")

/** .eva-list: rows with 10dp gap. top = the space after the element above (margins collapse). */
@Composable
private fun BarList(rows: List<BarRow>, top: Dp) {
    Column(Modifier.fillMaxWidth().padding(top = top), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { EvaBar(it.label, it.percent / 100f, it.value) }
    }
}

/** "Vergleich": opt in, or the list of everyone who takes part and the opt-out button. */
@Composable
private fun CompareSection(compare: EvaCompare, top: Dp, nav: AppNavigator, scope: CoroutineScope) {
    fun set(enabled: Boolean) {
        scope.launch {
            try {
                AppContainer.api.put<JsonElement>("/eva/compare", body("enabled" to enabled))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: e.toString(), ToastKind.Error)
            }
            nav.rerender()
        }
    }
    if (!compare.enabled) {
        Block("Vergleich", Modifier.reveal(0), top = top) {
            MutedText(
                "Du kannst deine EVA-Zahlen mit anderen vergleichen. Dafür siehst du die Zahlen der anderen, " +
                    "die mitmachen, und sie sehen deinen Namen und deine Zahlen. Das ist freiwillig, " +
                    "du kannst jederzeit aufhören.",
                Modifier.padding(top = 5.dp, bottom = 15.dp),
            )
            Button("Mit anderen vergleichen", { set(true) }, small = true)
        }
        return
    }
    val max = maxOf(1.0, compare.items.maxOfOrNull { it.eva_percent } ?: 1.0)
    Block("Vergleich", Modifier.reveal(0), top = top, aside = compare.items.size.toString()) {
        MutedText(
            "Nur das laufende Halbjahr, sortiert nach Anteil der EVA. Jeder wird ab seinem eigenen Start gezählt, vor dem Start der Zählung " +
                "teils hochgerechnet. Der Vergleich ist deshalb nur ungefähr.",
            Modifier.padding(top = 5.dp),
        )
        BarList(
            compare.items.map {
                BarRow(
                    it.name + if (it.me) " (du)" else "",
                    barPercent(it.eva_percent, max, hasValue = it.eva_hours != 0),
                    "${jsNum(it.eva_percent)} % · ${it.eva_hours} Std · Ø ${jsNum(it.avg_per_week)}/Woche",
                )
            },
            15.dp,
        )
        Button("Nicht mehr mitmachen", { set(false) }, kind = ButtonKind.Ghost, small = true)
    }
}
