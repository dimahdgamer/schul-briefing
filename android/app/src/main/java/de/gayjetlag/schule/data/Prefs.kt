package de.gayjetlag.schule.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.gayjetlag.schule.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Exactly one DataStore per file: this top-level delegate is the only one.
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "prefs")

/**
 * UI preferences, like localStorage on the web (theme, hideDone, onlyUnexcused).
 * Get it with AppContainer.prefs.
 */
class Prefs(context: Context) {
    private val store = context.applicationContext.dataStore

    val theme: Flow<ThemeMode> = store.data.map { ThemeMode.of(it[THEME]) }

    suspend fun setTheme(mode: ThemeMode) {
        store.edit { it[THEME] = mode.key }
    }

    fun bool(key: String, default: Boolean = false): Flow<Boolean> =
        store.data.map { it[booleanPreferencesKey(key)] ?: default }

    suspend fun setBool(key: String, value: Boolean) {
        store.edit { it[booleanPreferencesKey(key)] = value }
    }

    fun string(key: String): Flow<String?> = store.data.map { it[stringPreferencesKey(key)] }

    suspend fun setString(key: String, value: String?) {
        store.edit { if (value == null) it.remove(stringPreferencesKey(key)) else it[stringPreferencesKey(key)] = value }
    }

    companion object {
        private val THEME = stringPreferencesKey("theme")
        /** Aufgaben: "Erledigte ausblenden". */
        const val HIDE_DONE = "hideDone"
        /** Fehlzeiten: only unexcused. */
        const val ONLY_UNEXCUSED = "onlyUnexcused"
        /** Benachrichtigungen: "Laufende Stunde" (only on this device). */
        const val LIVE_LESSON = "liveLesson"
        /** Now Bar of Samsung phones: on by default (only on this device). Off = a usual notification. */
        const val NOW_BAR = "nowBar"
        /** The app showed the question about the Now Bar (NowBarGuide). */
        const val NOW_BAR_SEEN = "nowBarSeen"
    }
}
