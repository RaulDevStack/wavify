package app.wavify.ui

import app.wavify.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.data.songKey
import app.wavify.ui.theme.C
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Biblioteca en dos páginas que se deslizan con el dedo:
 *  1. Canciones: todo lo descargado, con buscador.
 *  2. Listas: tus listas de reproducción.
 */
@Composable
fun LibraryScreen(app: WavifyApp, onOpenPlaylist: (String) -> Unit) {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val fluid = LocalFluid.current

    Column(Modifier.fillMaxSize()) {
        Text(
            tr("Biblioteca", "Library"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 18.dp, top = 14.dp),
        )

        // Selector con píldora que sigue al dedo mientras deslizas entre páginas
        BoxWithConstraints(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp).fillMaxWidth().height(40.dp)
                .clip(RoundedCornerShape(50)).background(C.surface),
        ) {
            val half = maxWidth / 2
            val f = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            Box(Modifier.offset(x = half * f).padding(4.dp).size(half - 8.dp, 32.dp).clip(RoundedCornerShape(50)).background(C.accent))
            Row(Modifier.fillMaxSize()) {
                listOf(tr("Canciones", "Songs"), tr("Listas", "Playlists")).forEachIndexed { i, label ->
                    val near = 1f - abs(f - i).coerceIn(0f, 1f)
                    Box(
                        Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(50))
                            .pressable(pressedScale = 0.96f) {
                                scope.launch { if (fluid) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = lerp(C.muted, androidx.compose.ui.graphics.Color.White, near), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1) { page ->
            if (page == 0) SongsPage(app) else PlaylistsPage(app, onOpenPlaylist)
        }
    }
}

@Composable
private fun SongsPage(app: WavifyApp) {
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val state by app.player.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<Track?>(null) }

    val shown = remember(tracks, query) {
        val q = songKey(query)
        tracks.sortedByDescending { it.addedAt }
            .filter { q.isBlank() || songKey("${it.title} ${it.artist}").contains(q) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        SearchField(query, { query = it })
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(countLabel(tracks.size), color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (shown.size > 1) Row(
                Modifier.clip(RoundedCornerShape(50)).pressable { app.player.playShuffled(shown) }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Shuffle, null, tint = C.accent, modifier = Modifier.size(18.dp))
                Text(tr(" Aleatorio", " Shuffle"), color = C.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.id }) { t ->
                TrackRow(
                    t,
                    isCurrent = t.id == state.currentId,
                    onClick = { app.player.play(shown, t) },
                    onLongClick = { menuFor = t },
                    modifier = Modifier.animateItem(),
                )
            }
            if (shown.isEmpty()) item {
                Text(
                    if (tracks.isEmpty()) tr("Aún no tienes canciones. Descarga alguna desde la pestaña Descargar.", "No songs yet. Download some from the Download tab.") else tr("Nada coincide con «$query».", "Nothing matches “$query”."),
                    color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 24.dp),
                )
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
    menuFor?.let { t -> TrackActionsSheet(app, t, onDismiss = { menuFor = null }) }
}

@Composable
private fun PlaylistsPage(app: WavifyApp, onOpen: (String) -> Unit) {
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    var creating by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "new") {
            Column(Modifier.clip(RoundedCornerShape(12.dp)).pressable { creating = true }) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(C.surface),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Add, null, tint = C.accent, modifier = Modifier.size(40.dp)) }
                Text(tr("Nueva lista", "New playlist"), color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                Text(tr("Vacía o con lo que elijas", "Empty or with what you choose"), color = C.muted, fontSize = 12.sp)
            }
        }
        items(playlists, key = { it.id }) { p ->
            Column(Modifier.animateItem().clip(RoundedCornerShape(12.dp)).pressable { onOpen(p.id) }) {
                PlaylistArt(p.trackIds.mapNotNull(byId::get), Modifier.fillMaxWidth().aspectRatio(1f), radius = 12.dp)
                Text(p.name, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Text(countLabel(p.trackIds.size), color = C.muted, fontSize = 12.sp)
            }
        }
        if (playlists.isEmpty()) item(span = { GridItemSpan(2) }) {
            Text(
                tr("Crea listas aquí, desde una canción (mantenla pulsada) o descargando una lista entera de YouTube o SoundCloud.", "Create playlists here, from a song (long-press it) or by downloading a whole playlist from YouTube or SoundCloud."),
                color = C.muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (creating) NameDialog(tr("Nueva lista", "New playlist"), newName(app), tr("Crear", "Create"), onConfirm = {
        val p = app.library.createPlaylist(it)
        creating = false
        onOpen(p.id)
    }, onDismiss = { creating = false })
}
