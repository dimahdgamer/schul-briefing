package de.gayjetlag.schule.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.isDarkTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One choice of the settings: its name, a short explanation, and the change of the widget state. */
private class Choice(val title: String, val sub: String?, val selected: Boolean, val value: String?)

/**
 * "Settings" of a placed widget. The launcher opens it (long press on the widget).
 * - Tagesplan: the automatic day, or always tomorrow.
 * - Hausaufgaben: all subjects, or one subject.
 * A tap on a choice saves it and closes the page.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        // Back without a choice: the launcher does not place a new widget.
        setResult(RESULT_CANCELED, result)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider
        val homework = when (provider?.className) {
            HausaufgabenWidgetReceiver::class.java.name -> true
            TagesplanWidgetReceiver::class.java.name -> false
            else -> return finish()
        }
        val widget: SchoolWidget = if (homework) HausaufgabenWidget() else TagesplanWidget()
        lifecycleScope.launch {
            val id = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
            val state = widget.getAppWidgetState<Preferences>(this@WidgetConfigActivity, id)
            val mode = AppContainer.prefs.theme.first()
            val choices = if (homework) subjectChoices(state[WidgetState.SUBJECT]) else dayChoices(state[WidgetState.TOMORROW] == true)
            setContent {
                val dark = isDarkTheme(mode)
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
                SchulTheme(dark) {
                    ConfigPage(if (homework) "Hausaufgaben" else "Tagesplan", choices) { choice ->
                        lifecycleScope.launch {
                            save(id, homework, choice.value)
                            setResult(RESULT_OK, result)
                            finish()
                        }
                    }
                }
            }
        }
    }

    private suspend fun save(id: GlanceId, homework: Boolean, value: String?) {
        updateAppWidgetState(this, id) { state ->
            if (!homework) state[WidgetState.TOMORROW] = value != null
            else if (value == null) state.remove(WidgetState.SUBJECT)
            else state[WidgetState.SUBJECT] = value
        }
        // This also loads the other day, if necessary.
        WidgetRefresh.poke(this)
    }

    private fun dayChoices(tomorrow: Boolean) = listOf(
        Choice("Automatisch", "Heute, nach Schulschluss der nächste Schultag", !tomorrow, null),
        Choice("Immer morgen", null, tomorrow, "tomorrow"),
    )

    private fun subjectChoices(current: String?): List<Choice> {
        val subjects = WidgetView().homework?.items.orEmpty().map { it.subject } + listOfNotNull(current)
        return listOf(Choice("Alle Fächer", null, current == null, null)) +
            subjects.filter { it.isNotEmpty() }.distinct().sorted().map { Choice(it, null, it == current, it) }
    }
}

@Composable
private fun ConfigPage(title: String, choices: List<Choice>, onChoose: (Choice) -> Unit) {
    val c = SchulTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Widget $title", style = SchulTheme.type.sectionTitle, color = c.ink)
        ListGroup {
            choices.forEach { choice ->
                ListRow(
                    choice.title,
                    sub = choice.sub,
                    onClick = { onChoose(choice) },
                    trailing = if (choice.selected) ({ Icon("check", contentDescription = "Ausgewählt") }) else null,
                )
            }
        }
    }
}
