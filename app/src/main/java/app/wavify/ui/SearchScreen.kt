package app.wavify.ui

import app.wavify.tr
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.PlaylistRequest
import app.wavify.download.Links
import app.wavify.download.OnlineSearch
import app.wavify.download.RemoteEntry
import app.wavify.playback.Streams
import app.wavify.ui.theme.C
import coil3.compose.AsyncImage

/**
 * Buscar en YouTube y escuchar al momento, sin descargar (yt-dlp, sin API ni claves).
 * Tocar un resultado lo pone a sonar con el resto de resultados detrás; el botón de la
 * derecha lo descarga. Las canciones que ya tienes suenan desde el móvil.
 */
@Composable
fun SearchScreen(app: WavifyApp) {
    val s by app.search.state.collectAsStateWithLifecycle()
    val recent by app.settings.recent.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val jobs by app.downloader.jobs.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var input by rememberSaveable { mutableStateOf(s.query) }
    val fluid = LocalFluid.current
    // Adelantar los primeros resultados: al tocarlos suenan casi al instante
    androidx.compose.runtime.LaunchedEffect(s.results) {
        if (!s.playlists) Streams.prefetch(app, s.results.filter { it.owned == null && !it.unavailable }.take(3).map { Links.canonical(it.url) })
    }

    fun go(q: String) {
        input = q
        focus.clearFocus()
        keyboard?.hide()
        app.search.search(q)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text(tr("Buscar", "Search"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))

        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = C.muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = TextStyle(color = C.text, fontSize = 15.sp),
                cursorBrush = SolidColor(C.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { go(input) }),
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                decorationBox = { inner ->
                    if (input.isEmpty()) Text(tr("Canción, artista o lista en YouTube", "Song, artist or playlist on YouTube"), color = C.faint, fontSize = 15.sp)
                    inner()
                },
            )
            if (input.isNotEmpty()) Icon(
                Icons.Rounded.Close, tr("Borrar", "Clear"), tint = C.faint,
                modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f) { input = ""; app.search.clear() }.padding(10.dp).size(18.dp),
            )
        }

        Row(Modifier.padding(top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tr("Canciones", "Songs"), !s.playlists) { app.search.setPlaylists(false) }
            FilterChip(tr("Listas", "Playlists"), s.playlists) { app.search.setPlaylists(true) }
        }

        val mode = when {
            s.loading -> "loading"
            s.error != null -> "error"
            s.searched && s.query.isNotBlank() -> "results"
            else -> "idle"
        }
        AnimatedContent(
            targetState = mode,
            transitionSpec = { fadeIn(Motion.fade(fluid)) togetherWith fadeOut(Motion.fade(fluid)) },
            label = "search",
            modifier = Modifier.weight(1f),
        ) { m ->
            when (m) {
                "loading" -> Placeholder()
                "error" -> Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
                    Text(tr("No se pudo buscar", "Search failed"), color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(s.error.orEmpty(), color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                    PillButton(tr("Reintentar", "Retry")) { app.search.search(s.query) }
                }
                "results" -> if (s.results.isEmpty()) {
                    Text(tr("Nada para «${s.query}».", "Nothing for “${s.query}”."), color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 24.dp))
                } else {
                    val byId = remember(tracks) { tracks.associateBy { it.id } }
                    val queue = remember(s.results, byId) {
                        s.results.filter { !it.unavailable }.map { e -> OnlineSearch.toTrack(e, e.owned?.let(byId::get)) }
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(s.results, key = { it.url }) { e ->
                            val canonical = Links.canonical(e.url)
                            if (s.playlists) {
                                PlaylistResult(e) { app.playlistRequest.value = PlaylistRequest(e.url, alsoSingle = false) }
                            } else {
                                val owned = e.owned?.let(byId::get) ?: app.library.findDuplicate(canonical, null, null, null)
                                val track = queue.firstOrNull { it.sourceUrl == canonical || it.id == owned?.id }
                                val downloading = jobs.any { !it.finished && Links.canonical(it.url) == canonical }
                                SongResult(
                                    e,
                                    playing = track != null && track.id == player.currentId,
                                    owned = owned != null,
                                    downloading = downloading,
                                    modifier = Modifier.animateItem(),
                                    onPlay = { if (track != null) app.player.play(queue, track) },
                                    onDownload = {
                                        val problem = app.downloader.add(canonical)
                                        Toast.makeText(context, problem ?: tr("Descargando «${e.title}»", "Downloading “${e.title}”"), Toast.LENGTH_SHORT).show()
                                    },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                    }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    if (recent.isNotEmpty()) {
                        SectionTitle(tr("Búsquedas recientes", "Recent searches"))
                        recent.forEach { q ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable(pressedScale = 0.97f) { go(q) }.padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.History, null, tint = C.faint, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(14.dp))
                                Text(q, color = C.text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(
                                    Icons.Rounded.Close, tr("Quitar", "Remove"), tint = C.faint,
                                    modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f) { app.settings.removeRecent(q) }.padding(6.dp).size(16.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            tr("Busca cualquier canción y escúchala al momento, sin descargarla. Si te gusta, pulsa la flecha para guardarla en tu móvil.", "Search for any song and play it instantly, without downloading it. If you like it, tap the arrow to save it on your phone."),
                            color = C.muted, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongResult(
    e: RemoteEntry,
    playing: Boolean,
    owned: Boolean,
    downloading: Boolean,
    modifier: Modifier,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .pressable(enabled = !e.unavailable, pressedScale = 0.97f, onClick = onPlay)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(C.surface2)) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (playing) EqualizerBadge(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.title, color = when { e.unavailable -> C.faint; playing -> C.accent; else -> C.text },
                fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(e.uploader, e.durationMs.takeIf { it > 0 }?.let(::formatTime)).joinToString(" · "),
                color = C.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            when {
                owned -> Icon(Icons.Rounded.CheckCircle, tr("Ya la tienes", "You have it"), tint = C.success, modifier = Modifier.size(22.dp))
                downloading -> CircularProgressIndicator(color = C.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                !e.unavailable -> Icon(
                    Icons.Rounded.Download, tr("Descargar", "Download"), tint = C.muted,
                    modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.8f, onClick = onDownload).padding(10.dp).size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistResult(e: RemoteEntry, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable(pressedScale = 0.97f, onClick = onOpen).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(C.accentSoft), contentAlignment = Alignment.Center) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = C.accentText)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(tr("Lista", "Playlist"), e.uploader).joinToString(" · "), color = C.muted, fontSize = 13.sp, maxLines = 1)
        }
        Icon(Icons.Rounded.Download, tr("Elegir canciones", "Choose songs"), tint = C.muted, modifier = Modifier.padding(10.dp).size(22.dp))
    }
}

/** Tres barritas que bailan sobre la miniatura de la que está sonando */
@Composable
private fun EqualizerBadge(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val bars = listOf(0, 180, 360).map { delay ->
        t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, delayMillis = delay), RepeatMode.Reverse), label = "bar")
    }
    Box(Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        Row(modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            bars.forEach { b ->
                Box(Modifier.width(3.dp).height(18.dp).graphicsLayer { scaleY = b.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }.background(C.accent))
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** Filas grises que «respiran» mientras llegan los resultados */
@Composable
private fun Placeholder() {
    val t = rememberInfiniteTransition(label = "ph")
    val a by t.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    Column(Modifier.fillMaxSize().padding(top = 8.dp).graphicsLayer { alpha = a }) {
        repeat(7) {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(C.surface2))
                Spacer(Modifier.width(12.dp))
                Column {
                    Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(C.surface2))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.4f).height(11.dp).clip(RoundedCornerShape(4.dp)).background(C.surface2))
                }
            }
        }
    }
}
