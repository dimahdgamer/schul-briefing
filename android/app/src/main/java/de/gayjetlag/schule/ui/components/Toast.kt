package de.gayjetlag.schule.ui.components

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ToastKind { Info, Error }

/** Toast queue. Use the top-level toast() function from anywhere (any thread). */
object Toasts {
    internal data class Item(val id: Long, val message: String, val kind: ToastKind, val ms: Long)

    internal val items = mutableStateListOf<Item>()
    private var next = 0L
    private val main = Handler(Looper.getMainLooper())

    fun show(message: String, kind: ToastKind = ToastKind.Info, ms: Long = 2800) {
        val add = { items.add(Item(next++, message, kind, ms)) }
        if (Looper.myLooper() == Looper.getMainLooper()) add() else main.post { add() }
    }

    internal fun remove(id: Long) {
        items.removeAll { it.id == id }
    }
}

/** Like ui.js toast(message, kind, ms): ink box at the bottom; ToastKind.Error is red. */
fun toast(message: String, kind: ToastKind = ToastKind.Info, ms: Long = 2800) = Toasts.show(message, kind, ms)

/**
 * Draws the toasts. The shell places it over everything; bottom = 64dp + nav bar + 16dp.
 */
@Composable
fun ToastHost(bottom: Dp, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().padding(bottom = bottom), contentAlignment = Alignment.BottomCenter) {
        val width = minOf(maxWidth * 0.92f, 420.dp)
        Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Toasts.items.forEach { item -> key(item.id) { ToastBox(item) } }
        }
    }
}

@Composable
private fun ToastBox(item: Toasts.Item) {
    val c = SchulTheme.colors
    val reduced = LocalReducedMotion.current
    val inAnim = remember { Animatable(if (reduced) 1f else 0f) }
    val outAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { inAnim.animateTo(1f, tween(if (reduced) 0 else Motion.TOAST_IN, easing = Motion.ease)) }
        delay(item.ms)
        outAnim.animateTo(1f, tween(if (reduced) 0 else Motion.TOAST_OUT, easing = Motion.cssEase))
        Toasts.remove(item.id)
    }
    val error = item.kind == ToastKind.Error
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val i = inAnim.value
                val o = outAnim.value
                alpha = i * (1f - o)
                translationY = ((1f - i) * 10f + o * 6f) * density
                val s = 0.98f + 0.02f * i
                scaleX = s
                scaleY = s
            }
            .shadow(28.dp, Radii.r10, ambientColor = Color(0x24000000), spotColor = Color(0x24000000))
            .background(if (error) c.red else c.ink, Radii.r10)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(item.message, style = SchulTheme.type.toast, color = if (error) SchulColors.White else c.bg)
    }
}
