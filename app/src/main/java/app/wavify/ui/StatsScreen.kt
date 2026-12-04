package app.wavify.ui

import app.wavify.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Period
import app.wavify.data.Stats
import app.wavify.data.StatsSummary
import app.wavify.data.TopTrack
import app.wavify.ui.theme.C
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.roundToInt

/**
 * Resumen: tus estadísticas de escucha, siempre al día (no solo una vez al año).
 * Todo se calcula en el móvil con el historial local; nada sale del dispositivo.
 */
@Composable
fun StatsScreen(app: WavifyApp) {
    val listens by app.listens.items.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf(Period.Week) }
    // Las escuchas en línea de una canción que luego descargaste cuentan para esa misma canción
    val unified = remember(listens, tracks) { Stats.unify(listens, tracks) }
    val stats = remember(unified, period) { Stats.compute(unified, period) }
    val fluid = LocalFluid.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Text(tr("Resumen", "Stats"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Period.entries.forEach { p -> PeriodChip(p.label, p == period) { period = p } }
        }

        AnimatedContent(
            targetState = stats,
            contentKey = { it.period },
            transitionSpec = { fadeIn(Motion.fade(fluid)) togetherWith fadeOut(Motion.fade(fluid)) },
            label = "stats",
        ) { s ->
            if (s.totalMs == 0L) EmptyStats(s.period) else Column {
                Hero(s)
                ChartCard(s)
                s.topTracks.firstOrNull()?.let { SongOfPeriod(it, s.period, tracks.firstOrNull { t -> t.id == it.trackId }) { tr -> app.player.play(listOf(tr), tr) } }
                if (s.topTracks.size > 1) {
                    SectionTitle(tr("Más escuchadas", "Most played"))
                    s.topTracks.drop(1).take(9).forEachIndexed { i, t -> RankRow(i + 2, t) }
                }
                if (s.topArtists.isNotEmpty()) {
                    SectionTitle(tr("Tus artistas", "Your artists"))
                    val max = s.topArtists.maxOf { it.ms }.coerceAtLeast(1)
                    s.topArtists.forEachIndexed { i, a -> ArtistBar(i + 1, a.name, a.ms, a.ms.toFloat() / max) }
                }
                SectionTitle(tr("Datos curiosos", "Fun facts"))
                Tiles(s)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

private fun periodWord(p: Period) = when (p) {
    Period.Week -> tr("esta semana", "this week")
    Period.Month -> tr("este mes", "this month")
    Period.Year -> tr("este año", "this year")
    Period.All -> tr("en total", "in total")
}

private fun previousWord(p: Period) = when (p) {
    Period.Week -> tr("la semana pasada", "last week")
    Period.Month -> tr("el mes pasado", "last month")
    Period.Year -> tr("el año pasado", "last year")
    Period.All -> ""
}

/** «12 h 34 min», «45 min», «30 s» */
fun formatListen(ms: Long): String {
    val min = ms / 60_000
    return when {
        min >= 60 -> "${min / 60} h ${min % 60} min"
        min >= 1 -> "$min min"
        else -> "${ms / 1000} s"
    }
}

/** Tarjeta grande con degradado azul: el tiempo escuchado y la comparación */
@Composable
private fun Hero(s: StatsSummary) {
    // El número «cuenta» hasta su valor al aparecer
    val anim = remember(s.period) { Animatable(0f) }
    LaunchedEffect(s.period, s.totalMs) { anim.animateTo(1f, spring(dampingRatio = 1f, stiffness = 60f)) }
    Column(
        Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(C.accent, Color(0xFF1B2A8C), Color(0xFF0E1440))))
            .padding(20.dp),
    ) {
        Text(tr("Has escuchado ${periodWord(s.period)}", "You've listened ${periodWord(s.period)}"), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        Text(
            formatListen((s.totalMs * anim.value).toLong()),
            color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text("${s.plays} ${if (s.plays == 1) tr("reproducción", "play") else tr("reproducciones", "plays")} · ${s.distinctSongs} ${if (s.distinctSongs == 1) tr("canción", "song") else tr("canciones", "songs")}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        s.previousMs?.let { prev ->
            val text = when {
                prev == 0L -> tr("Nada ${previousWord(s.period)} a estas alturas", "Nothing ${previousWord(s.period)} by this point")
                else -> {
                    val pct = ((s.totalMs - prev) * 100.0 / prev).roundToInt()
                    if (pct >= 0) tr("▲ $pct % más que ${previousWord(s.period)}", "▲ $pct % more than ${previousWord(s.period)}") else tr("▼ ${-pct} % menos que ${previousWord(s.period)}", "▼ ${-pct} % less than ${previousWord(s.period)}")
                }
            }
            Text(
                text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

/** Barras por día/mes que crecen con un muelle al cambiar de periodo */
@Composable
private fun ChartCard(s: StatsSummary) {
    val max = s.buckets.maxOf { it.ms }.coerceAtLeast(1)
    val grow = remember(s.period) { Animatable(0f) }
    LaunchedEffect(s.period) { grow.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 120f)) }
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).padding(16.dp)) {
        val best = s.buckets.withIndex().maxBy { it.value.ms }
        Text(
            when (s.period) {
                Period.Week -> tr("Por día", "By day")
                Period.Month -> tr("Por día del mes", "By day of the month")
                Period.Year -> tr("Por mes", "By month")
                Period.All -> tr("Últimos 12 meses", "Last 12 months")
            },
            color = C.muted, fontSize = 13.sp,
        )
        Row(
            Modifier.padding(top = 12.dp).fillMaxWidth().height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(if (s.buckets.size > 12) 2.dp else 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            s.buckets.forEachIndexed { i, b ->
                val f = b.ms.toFloat() / max
                Box(
                    Modifier.weight(1f).fillMaxHeight((f * grow.value).coerceIn(0.03f, 1f))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (i == best.index && b.ms > 0) C.accent else if (b.current) C.accentText.copy(alpha = 0.5f) else C.accentLine),
                )
            }
        }
        Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (s.buckets.size > 12) 2.dp else 6.dp)) {
            s.buckets.forEach { b ->
                Text(b.label, color = if (b.current) C.text else C.faint, fontSize = 11.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        if (best.value.ms > 0) Text(
            tr("Tu mejor ${if (s.period == Period.Week || s.period == Period.Month) "día" else "mes"}: ${formatListen(best.value.ms)}", "Your best ${if (s.period == Period.Week || s.period == Period.Month) "day" else "month"}: ${formatListen(best.value.ms)}"),
            color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun SongOfPeriod(t: TopTrack, period: Period, local: app.wavify.data.Track?, onPlay: (app.wavify.data.Track) -> Unit) {
    SectionTitle(
        when (period) {
            Period.Week -> tr("Tu canción de la semana", "Your song of the week")
            Period.Month -> tr("Tu canción del mes", "Your song of the month")
            Period.Year -> tr("Tu canción del año", "Your song of the year")
            Period.All -> tr("Tu canción favorita", "Your favourite song")
        },
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface)
            .then(if (local != null) Modifier.pressable(pressedScale = 0.98f) { onPlay(local) } else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(t.cover, Modifier.size(96.dp), 12)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = C.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${t.plays} ${if (t.plays == 1) tr("vez", "play") else tr("veces", "plays")} · ${formatListen(t.ms)}",
                color = C.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun RankRow(rank: Int, t: TopTrack) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", color = C.faint, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(28.dp))
        Art(t.cover, Modifier.size(44.dp), 8)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = C.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${t.plays}×", color = C.muted, fontSize = 13.sp)
    }
}

@Composable
private fun ArtistBar(rank: Int, name: String, ms: Long, fraction: Float) {
    val w by animateFloatAsState(fraction, spring(dampingRatio = 0.8f, stiffness = 120f), label = "artist")
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$rank", color = C.faint, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(28.dp))
            Text(name, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(formatListen(ms), color = C.muted, fontSize = 13.sp)
        }
        Box(Modifier.padding(start = 28.dp, top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.line)) {
            Box(Modifier.fillMaxWidth(w.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(if (rank == 1) C.accent else C.accentLine))
        }
    }
}

@Composable
private fun Tiles(s: StatsSummary) {
    val hour = s.favoriteHour?.let { h ->
        val moment = when (h) { in 6..11 -> tr("por la mañana", "in the morning"); in 12..15 -> tr("a mediodía", "at midday"); in 16..20 -> tr("por la tarde", "in the afternoon"); else -> tr("por la noche", "at night") }
        "%02d–%02d h".format(h, (h + 1) % 24) to moment
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("${s.streakDays} ${if (s.streakDays == 1) tr("día", "day") else tr("días", "days")}", tr("de racha escuchando", "listening streak"), Modifier.weight(1f))
            Tile("${s.discovered}", if (s.discovered == 1) tr("canción nueva para ti", "new song for you") else tr("canciones nuevas para ti", "new songs for you"), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(hour?.first ?: "—", hour?.let { tr("tu hora favorita, ${it.second}", "your favourite time, ${it.second}") } ?: tr("tu hora favorita", "your favourite time"), Modifier.weight(1f))
            val avg = if (s.plays > 0) s.totalMs / s.plays else 0
            Tile(formatListen(avg), tr("de media por canción", "average per song"), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(C.surface).padding(14.dp)) {
        Text(value, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Art(cover: String?, modifier: Modifier, radius: Int) {
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(C.surface2), contentAlignment = Alignment.Center) {
        if (cover != null) AsyncImage(if (cover.startsWith("http")) cover else File(cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.MusicNote, null, tint = C.faint)
    }
}

@Composable
private fun EmptyStats(period: Period) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(C.accentSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Insights, null, tint = C.accentText, modifier = Modifier.size(36.dp))
        }
        Text(tr("Aún no hay nada ${periodWord(period)}", "Nothing yet ${periodWord(period)}"), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
        Text(
            tr("Pon música y aquí verás cuánto escuchas, tus canciones y artistas favoritos y más. Todo se calcula en tu móvil.", "Play some music and you'll see how much you listen, your favourite songs and artists and more. Everything is calculated on your phone."),
            color = C.muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.White else C.text,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(if (selected) Modifier.background(C.accent) else Modifier.border(1.dp, C.line, RoundedCornerShape(50)))
            .pressable(pressedScale = 0.93f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}
