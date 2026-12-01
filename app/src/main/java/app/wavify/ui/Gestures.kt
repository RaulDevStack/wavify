package app.wavify.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import app.wavify.WavifyApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Arrastre que decide el eje al superar el umbral: horizontal (cambiar de canción) o
 * vertical (subir/bajar el reproductor). Los toques normales siguen llegando a los hijos.
 */
fun Modifier.axisDrag(
    onDrag: (horizontal: Boolean, delta: Float) -> Unit,
    onEnd: (horizontal: Boolean, velocity: Float) -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var horizontal: Boolean? = null
        var acc = Offset.Zero
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            val d = change.positionChange()
            tracker.addPosition(change.uptimeMillis, change.position)
            if (horizontal == null) {
                if (change.isConsumed) break // otro gesto (p. ej. la onda) se lo quedó
                acc += d
                if (acc.getDistance() < viewConfiguration.touchSlop) continue
                horizontal = abs(acc.x) > abs(acc.y)
            }
            change.consume()
            onDrag(horizontal, if (horizontal) d.x else d.y)
        }
        horizontal?.let { h ->
            val v = tracker.calculateVelocity()
            onEnd(h, if (h) v.x else v.y)
        }
    }
}

/**
 * Deslizar para cambiar de canción: la portada sigue al dedo, al soltar sale disparada y la
 * siguiente entra por el lado contrario. Sin canción en esa dirección, ofrece resistencia.
 */
@Stable
class SkipSwipe(private val scope: CoroutineScope, private val app: WavifyApp, private val tick: () -> Unit) {
    val offset = Animatable(0f)
    var width = 1f
    /** ≠ 0 mientras se espera a la canción nueva tras soltar (la transición entra sin salida) */
    var pending by mutableIntStateOf(0)
        private set
    private var fallback: Job? = null

    fun drag(dx: Float) {
        val s = app.player.state.value
        scope.launch {
            val next = offset.value + dx
            val allowed = (next > 0 && s.hasPrevious) || (next < 0 && s.hasNext)
            offset.snapTo(if (allowed) next else offset.value + dx * 0.25f)
        }
    }

    fun end(velocity: Float) {
        val s = app.player.state.value
        scope.launch {
            val x = offset.value
            val dir = when {
                x < 0 && s.hasNext && (x < -width * 0.28f || velocity < -900f) -> 1
                x > 0 && s.hasPrevious && (x > width * 0.28f || velocity > 900f) -> -1
                else -> 0
            }
            if (dir == 0) {
                offset.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f), initialVelocity = velocity)
                return@launch
            }
            tick()
            pending = dir
            offset.animateTo(-dir * width * 1.1f, spring(dampingRatio = 1f, stiffness = 900f), initialVelocity = velocity)
            app.player.skipTo(dir)
            // Por si la canción no llega a cambiar: vuelve a su sitio
            fallback = scope.launch {
                delay(900)
                if (pending != 0) {
                    pending = 0
                    offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 400f))
                }
            }
        }
    }

    /** Llamar cuando cambia la canción: la nueva entra por su lado (la vieja ya salió) */
    suspend fun onTrackChanged() {
        if (pending == 0) return
        fallback?.cancel()
        offset.snapTo(0f)
        pending = 0
    }
}

@Composable
fun rememberSkipSwipe(app: WavifyApp): SkipSwipe {
    val scope = rememberCoroutineScope()
    val tick = LocalTick.current
    return remember(app, tick) { SkipSwipe(scope, app, tick) }
}
