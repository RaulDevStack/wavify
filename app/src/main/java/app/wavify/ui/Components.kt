package app.wavify.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wavify.data.Track
import app.wavify.playback.Pos
import app.wavify.ui.theme.C
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Portada (o un cuadrado con nota musical si no tiene) */
@Composable
fun Cover(track: Track?, modifier: Modifier = Modifier, radius: Dp = 8.dp) {
    Box(
        modifier.clip(RoundedCornerShape(radius)).background(C.surface2),
        contentAlignment = Alignment.Center,
    ) {
        if (track?.cover != null) {
            AsyncImage(
                model = if (track.cover.startsWith("http")) track.cover else File(track.cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = C.faint)
        }
    }
}

/** Portada de una lista: mosaico 2×2 con las primeras portadas (o una sola, o un degradado) */
@Composable
fun PlaylistArt(tracks: List<Track>, modifier: Modifier = Modifier, radius: Dp = 10.dp) {
    val covers = tracks.filter { it.cover != null }.distinctBy { it.cover }.take(4)
    Box(modifier.clip(RoundedCornerShape(radius)).background(Brush.linearGradient(listOf(C.accentLine, C.surface2)))) {
        when {
            covers.size >= 4 -> Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) {
                    for (c in 0..1) AsyncImage(
                        File(covers[r * 2 + c].cover!!), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
            covers.isNotEmpty() -> AsyncImage(File(covers[0].cover!!), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = C.accentText, modifier = Modifier.align(Alignment.Center).size(30.dp))
        }
    }
}

/**
 * Posición de la canción en ms, actualizada en CADA fotograma mientras suena (se extrapola
 * desde la última muestra del reproductor). Leerla solo dentro de un dibujo hace que se
 * redibuje la barra sin recomponer la pantalla.
 */
@Composable
fun rememberLivePosition(pos: Pos): State<Long> {
    val live = remember { mutableLongStateOf(pos.ms) }
    LaunchedEffect(pos) {
        live.longValue = pos.now()
        if (pos.playing) while (true) withFrameMillis { live.longValue = pos.now() }
    }
    return live
}

/**
 * La seña de la app: la forma de onda real de la canción hace de barra de progreso.
 *
 * - Avanza píxel a píxel (no barra a barra): lo escuchado se pinta recortando por la posición
 *   exacta, así la barra que está sonando se va llenando poco a poco.
 * - Los datos (240 valores) se interpolan al número de barras que caben.
 * - Al cambiar de canción, las barras «crecen» de izquierda a derecha.
 * - Con [onSeek] se toca o se arrastra (la onda sigue al dedo y la canción salta al soltar).
 */
@Composable
fun WaveformBar(
    peaks: List<Int>?,
    progress: () -> Float,
    seed: String,
    modifier: Modifier = Modifier,
    barWidth: Dp = 2.5.dp,
    gap: Dp = 1.5.dp,
    playedColor: Color = C.accent,
    restColor: Color = C.waveRest,
    onScrub: ((Float?) -> Unit)? = null,
    onSeek: ((Float) -> Unit)? = null,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    // Sin onda calculada (aún procesando): una onda suave inventada, estable para cada canción
    val data = remember(peaks, seed) { peaks?.map { it / 255f } ?: fakeWave(seed) }
    val fluid = LocalFluid.current
    val reveal = remember(seed) { Animatable(if (fluid) 0f else 1f) }
    LaunchedEffect(seed) { reveal.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 90f)) }
    val scrubAlpha = remember { Animatable(0f) }
    LaunchedEffect(drag != null) { scrubAlpha.animateTo(if (drag != null) 1f else 0f, spring(stiffness = 600f)) }

    val gestures = if (onSeek == null) Modifier else Modifier
        .pointerInput(onSeek) {
            detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
        }
        .pointerInput(onSeek) {
            detectHorizontalDragGestures(
                onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f); onScrub?.invoke(drag) },
                onDragEnd = { drag?.let(onSeek); drag = null; onScrub?.invoke(null) },
                onDragCancel = { drag = null; onScrub?.invoke(null) },
            ) { change, _ ->
                change.consume()
                drag = (change.position.x / size.width).coerceIn(0f, 1f)
                onScrub?.invoke(drag)
            }
        }

    Spacer(
        modifier.then(gestures).drawWithCache {
            val bw = barWidth.toPx()
            val g = gap.toPx()
            val n = ((size.width + g) / (bw + g)).toInt().coerceAtLeast(1)
            val heights = resample(data, n)
            val radius = CornerRadius(bw / 2f)
            onDrawBehind {
                val r = reveal.value
                fun DrawScope.bars(color: Color) {
                    for (i in 0 until n) {
                        // Crecen en ola de izquierda a derecha al llegar una canción nueva
                        val grow = ((r * 1.6f) - (i.toFloat() / n) * 0.6f).coerceIn(0f, 1f)
                        val h = max(size.height * heights[i] * grow, bw)
                        drawRoundRect(color, Offset(i * (bw + g), (size.height - h) / 2f), Size(bw, h), radius)
                    }
                }
                val shown = (drag ?: progress()).coerceIn(0f, 1f)
                val x = shown * size.width
                bars(restColor)
                clipRect(right = x) { bars(playedColor) }
                // Al arrastrar: una línea fina marca el punto exacto
                val a = scrubAlpha.value
                if (a > 0.01f) drawRect(playedColor.copy(alpha = a), Offset(x - 1.dp.toPx(), -2.dp.toPx()), Size(2.dp.toPx(), size.height + 4.dp.toPx()))
            }
        },
    )
}

/** Remuestrea la onda a [n] barras: máximo del tramo si sobran datos, interpolación si faltan */
private fun resample(data: List<Float>, n: Int): FloatArray {
    val out = FloatArray(n)
    if (data.isEmpty()) return out
    val step = data.size.toFloat() / n
    for (i in 0 until n) {
        if (step >= 1f) {
            val from = (i * step).toInt().coerceIn(0, data.lastIndex)
            val to = ((i + 1) * step).toInt().coerceIn(from + 1, data.size)
            var v = 0f
            for (k in from until to) v = max(v, data[k])
            out[i] = v
        } else {
            val p = (i + 0.5f) * step - 0.5f
            val a = floor(p).toInt().coerceIn(0, data.lastIndex)
            val b = min(a + 1, data.lastIndex)
            val t = (p - a).coerceIn(0f, 1f)
            out[i] = data[a] + (data[b] - data[a]) * t
        }
    }
    return out
}

private fun fakeWave(seed: String): List<Float> {
    var s = seed.hashCode().toLong() and 0xffffffffL
    return List(120) { i ->
        s = (s * 1103515245 + 12345) and 0x7fffffff
        val env = 0.45f + 0.55f * kotlin.math.sin(i / 120f * Math.PI.toFloat())
        (env * (0.35f + (s % 1000) / 1000f * 0.5f)).coerceIn(0.12f, 1f)
    }
}

@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .pressable(pressedScale = 0.97f, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track, Modifier.size(46.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (isCurrent) C.accent else C.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${track.artist} · ${formatTime(track.durationMs)}",
                color = C.muted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

/** Círculo de selección (listas con casillas) */
@Composable
fun CheckDot(checked: Boolean, modifier: Modifier = Modifier) {
    val fill = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked) { fill.animateTo(if (checked) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 700f)) }
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (checked) C.accent else C.faint, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val s = fill.value
        if (s > 0.01f) Box(
            Modifier.size(24.dp * s.coerceIn(0f, 1.1f)).clip(CircleShape).background(C.accent),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        color = C.muted,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        modifier = modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

/** Logotipo: «wavify» en minúsculas, todo en el azul de la marca */
@Composable
fun Wordmark(size: Int = 24) {
    Text("wavify", color = C.accent, fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
}

/** Botón píldora (azul relleno o con borde) */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, filled: Boolean = true, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .then(if (filled) Modifier.background(C.accent) else Modifier.border(1.dp, C.line, RoundedCornerShape(50)))
            .pressable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        icon?.let { Icon(it, null, tint = if (filled) Color.White else C.text, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (filled) Color.White else C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

fun formatTotal(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" // igual en los dos idiomas
}
