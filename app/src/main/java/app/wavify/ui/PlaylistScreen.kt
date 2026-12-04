package app.wavify.ui

import app.wavify.tr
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.ui.theme.C

/** Una lista: portada en mosaico, Reproducir / Aleatorio, y sus canciones */
@Composable
fun PlaylistScreen(app: WavifyApp, id: String, onBack: () -> Unit) {
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val state by app.player.state.collectAsStateWithLifecycle()
    val playlist = playlists.firstOrNull { it.id == id }
    LaunchedEffect(playlist == null) { if (playlist == null) onBack() } // la han borrado
    if (playlist == null) return
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    val songs = remember(playlist, byId) { playlist.trackIds.mapNotNull(byId::get) }

    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Track?>(null) }
    val list = rememberLazyListState()
    // La cabecera se encoge y desvanece al desplazar (parallax)
    val headerShift by remember { derivedStateOf { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / 600f).coerceIn(0f, 1f) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, tr("Atrás", "Back"), tint = C.text,
                modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f, onClick = onBack).padding(12.dp),
            )
            Text(
                playlist.name, color = C.text.copy(alpha = headerShift), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            Box {
                Icon(
                    Icons.Rounded.MoreVert, tr("Más", "More"), tint = C.text,
                    modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f) { menu = true }.padding(12.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = C.surface2) {
                    DropdownMenuItem(text = { Text(tr("Añadir canciones", "Add songs")) }, leadingIcon = { Icon(Icons.Rounded.Add, null) }, onClick = { menu = false; adding = true })
                    DropdownMenuItem(text = { Text(tr("Cambiar nombre", "Rename")) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(
                        text = { Text(tr("Eliminar lista", "Delete playlist"), color = C.danger) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = C.danger) },
                        onClick = { menu = false; deleting = true },
                    )
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), state = list) {
            item(key = "header") {
                Column(
                    Modifier.fillMaxWidth().graphicsLayer {
                        val s = 1f - 0.15f * headerShift
                        scaleX = s; scaleY = s
                        alpha = 1f - headerShift * 0.8f
                        translationY = headerShift * 80f
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaylistArt(songs, Modifier.size(200.dp), radius = 16.dp)
                    Text(
                        playlist.name, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        if (songs.isEmpty()) tr("Vacía", "Empty") else "${countLabel(songs.size)} · ${formatTotal(songs.sumOf { it.durationMs })}",
                        color = C.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp),
                    )
                    Row(Modifier.padding(top = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (songs.isNotEmpty()) {
                            PillButton(tr("Reproducir", "Play"), icon = Icons.Rounded.PlayArrow) { app.player.play(songs, songs.first(), shuffle = false) }
                            PillButton(tr("Aleatorio", "Shuffle"), filled = false, icon = Icons.Rounded.Shuffle) { app.player.playShuffled(songs) }
                        } else {
                            PillButton(tr("Añadir canciones", "Add songs"), icon = Icons.Rounded.Add) { adding = true }
                        }
                    }
                }
            }
            items(songs, key = { it.id }) { t ->
                TrackRow(
                    t,
                    isCurrent = t.id == state.currentId,
                    onClick = { app.player.play(songs, t) },
                    onLongClick = { actionsFor = t },
                    modifier = Modifier.animateItem(),
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionsFor?.let { t -> TrackActionsSheet(app, t, inPlaylist = id, onDismiss = { actionsFor = null }) }
    if (adding) AddSongsSheet(app, id, onDismiss = { adding = false })
    if (renaming) NameDialog(tr("Cambiar nombre", "Rename"), playlist.name, tr("Guardar", "Save"), onConfirm = { app.library.renamePlaylist(id, it); renaming = false }, onDismiss = { renaming = false })
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(tr("¿Eliminar «${playlist.name}»?", "Delete “${playlist.name}”?")) },
        text = { Text(tr("Se borra la lista, no las canciones: siguen en tu biblioteca.", "Only the playlist is deleted, not the songs: they stay in your library."), color = C.muted) },
        confirmButton = { TextButton(onClick = { deleting = false; app.library.deletePlaylist(id) }) { Text(tr("Eliminar", "Delete"), color = C.danger) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(tr("Cancelar", "Cancel")) } },
        containerColor = C.surface,
    )
}
