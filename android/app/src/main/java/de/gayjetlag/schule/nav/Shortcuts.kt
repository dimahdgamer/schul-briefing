package de.gayjetlag.schule.nav

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import de.gayjetlag.schule.R

/** Launcher shortcuts like the web manifest: Woche, Aufgaben, and Post for the owner only. */
object Shortcuts {
    fun update(context: Context, owner: Boolean) {
        val list = buildList {
            add(shortcut(context, "woche", "Woche", "/#/woche", R.drawable.ic_calendar_dots))
            add(shortcut(context, "aufgaben", "Aufgaben", "/#/aufgaben", R.drawable.ic_notebook))
            if (owner) add(shortcut(context, "post", "Post", "/#/post", R.drawable.ic_envelope_simple))
        }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list) }
    }

    fun clear(context: Context) {
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
    }

    private fun shortcut(context: Context, id: String, label: String, url: String, icon: Int) =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(DeepLinks.intent(context, url))
            .build()
}
