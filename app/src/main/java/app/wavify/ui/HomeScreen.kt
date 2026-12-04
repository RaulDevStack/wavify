package app.wavify.ui

import app.wavify.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.ui.theme.C
import java.util.Calendar

@Composable
fun HomeScreen(app: WavifyApp, onGoTo: (Tab) -> Unit, onOpen: (Overlay) -> Unit) {
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    val state by app.player.state.collectAsStateWithLifecycle()
    val clip by app.clipboardLink.collectAsStateWithLifecycle()
    val recentlyPlayed = remember(tracks) {
        tracks.filter { it.lastPlayedAt > 0 }.sortedByDescending { it.lastPlayedAt }.take(4)
            .ifEmpty { tracks.take(4) }
    }
    val newest = remember(tracks) { tracks.sortedByDescending { it.addedAt }.take(6) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Wordmark()
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Rounded.Settings, tr("Ajustes", "Settings"), tint = C.muted,
                    modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f) { onOpen(Overlay.Settings) }.padding(10.dp).size(24.dp),
                )
            }
            Text(greeting(), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
        }

        clip?.let { url ->
            item {
                ClipboardBanner(
                    onDownload = {
                        app.submitLink(url)
                        app.clipboardLink.value = null
                        onGoTo(Tab.Downloads)
                    },
                    onDismiss = { app.clipboardLink.value = null },
                )
            }
        }

        if (tracks.isEmpty()) {
            item { EmptyHome(onGoTo) }
            return@LazyColumn
        }

        item { SectionTitle(if (tracks.any { it.lastPlayedAt > 0 }) tr("Seguir escuchando", "Keep listening") else tr("Para empezar", "To get started")) }
        // Cuadrícula de 2 columnas hecha a mano (dentro de una LazyColumn)
        items(recentlyPlayed.chunked(2)) { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t -> BigCard(t, Modifier.weight(1f)) { app.player.play(recentlyPlayed, t) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        if (playlists.isNotEmpty()) {
            item { SectionTitle(tr("Tus listas", "Your playlists")) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        Column(Modifier.width(120.dp).clip(RoundedCornerShape(12.dp)).pressable { onOpen(Overlay.PlaylistView(p.id)) }) {
                            PlaylistArt(p.trackIds.mapNotNull(byId::get), Modifier.size(120.dp), radius = 12.dp)
                            Text(p.name, color = C.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(countLabel(p.trackIds.size), color = C.muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item { SectionTitle(tr("Añadidas hace poco", "Recently added")) }
        items(newest, key = { it.id }) { t ->
            TrackRow(t, isCurrent = t.id == state.currentId, onClick = { app.player.play(newest, t) }, modifier = Modifier.animateItem())
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun BigCard(track: Track, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).pressable(onClick = onClick)) {
        Cover(track, Modifier.fillMaxWidth().aspectRatio(1f), radius = 12.dp)
        Text(track.title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(track.artist, color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ClipboardBanner(onDownload: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(C.accentSoft)
            .border(0.5.dp, C.accentLine, RoundedCornerShape(12.dp))
            .pressable(pressedScale = 0.97f, onClick = onDownload)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Link, null, tint = C.accentText, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(tr("Enlace copiado", "Link copied"), color = C.accentText, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(tr("Descargar", "Download"), color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Icon(
            Icons.Rounded.Close, tr("Descartar", "Dismiss"), tint = C.faint,
            modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(50)).clickable(onClick = onDismiss).padding(10.dp).size(16.dp),
        )
    }
}

@Composable
private fun EmptyHome(onGoTo: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.Start) {
        Text(tr("Tu música empieza aquí", "Your music starts here"), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(
            tr("Comparte una canción desde YouTube o SoundCloud con esta app, o pega el enlace en Descargar. Se guarda en tu móvil y suena sin conexión.", "Share a song from YouTube or SoundCloud with this app, or paste the link in Download. It's saved on your phone and plays offline."),
            color = C.muted, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            tr("Descargar una canción", "Download a song"),
            color = androidx.compose.ui.graphics.Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .padding(top = 22.dp)
                .clip(RoundedCornerShape(50))
                .background(C.accent)
                .pressable { onGoTo(Tab.Downloads) }
                .padding(horizontal = 22.dp, vertical = 12.dp),
        )
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 6..13 -> tr("Buenos días", "Good morning")
    in 14..20 -> tr("Buenas tardes", "Good afternoon")
    else -> tr("Buenas noches", "Good evening")
}
