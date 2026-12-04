package app.wavify.ui

import app.wavify.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.data.songKey
import app.wavify.ui.theme.C

/**
 * Acciones de una canción (pulsación larga), en una hoja que sube desde abajo.
 * [inPlaylist]: si se abre desde una lista, ofrece «Quitar de esta lista».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsSheet(app: WavifyApp, track: Track, inPlaylist: String? = null, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf("menu") } // menu · lists
    var confirming by remember { mutableStateOf(false) }
    if (confirming) ConfirmDeleteDialog(track, onConfirm = { confirming = false; app.library.remove(track.id); onDismiss() }, onDismiss = { confirming = false })
    var naming by remember { mutableStateOf(false) }
    if (naming) NameDialog(tr("Nueva lista", "New playlist"), newName(app), tr("Crear", "Create"), onConfirm = { app.library.createPlaylist(it, listOf(track.id)); naming = false; onDismiss() }, onDismiss = { naming = false })
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(52.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = C.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(10.dp))
            when (step) {
                "menu" -> {
                    ActionRow(Icons.Rounded.SkipNext, tr("Reproducir a continuación", "Play next")) { app.player.playNext(track); onDismiss() }
                    ActionRow(Icons.AutoMirrored.Rounded.QueueMusic, tr("Añadir a la cola", "Add to queue")) { app.player.addToQueue(track); onDismiss() }
                    ActionRow(Icons.AutoMirrored.Rounded.PlaylistAdd, tr("Añadir a una lista…", "Add to playlist…")) { step = "lists" }
                    if (inPlaylist != null) ActionRow(Icons.Rounded.RemoveCircleOutline, tr("Quitar de esta lista", "Remove from this playlist")) {
                        app.library.removeFromPlaylist(inPlaylist, track.id); onDismiss()
                    }
                    ActionRow(Icons.Rounded.DeleteOutline, tr("Eliminar del móvil", "Delete from phone"), danger = true) { confirming = true }
                }
                "lists" -> PlaylistPicker(app, exclude = inPlaylist) { id ->
                    if (id == null) naming = true else {
                        app.library.addToPlaylist(id, listOf(track.id))
                        onDismiss()
                    }
                }
            }
        }
    }
}

/** Nombre libre para una lista nueva («Mi lista», «Mi lista 2»…) */
fun newName(app: WavifyApp): String {
    val names = app.library.playlists.value.mapTo(HashSet()) { it.name }
    val base = tr("Mi lista", "My playlist")
    if (base !in names) return base
    return (2..999).first { "$base $it" !in names }.let { "$base $it" }
}

/** Elegir una lista (o crear una nueva: id = null) */
@Composable
fun PlaylistPicker(app: WavifyApp, exclude: String? = null, onPick: (String?) -> Unit) {
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
        item { ActionRow(Icons.Rounded.Add, tr("Nueva lista", "New playlist"), accent = true) { onPick(null) } }
        items(playlists.filter { it.id != exclude }, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().pressable(pressedScale = 0.97f) { onPick(p.id) }.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistArt(p.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }, Modifier.size(44.dp), radius = 8.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(p.name, color = C.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(countLabel(p.trackIds.size), color = C.muted, fontSize = 13.sp)
                }
            }
        }
    }
}

fun countLabel(n: Int) = if (n == 1) tr("1 canción", "1 song") else tr("$n canciones", "$n songs")

@Composable
fun ActionRow(icon: ImageVector, label: String, danger: Boolean = false, accent: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.97f, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = when { danger -> C.danger; accent -> C.accent; else -> C.text }
        Icon(icon, null, tint = if (danger || accent) tint else C.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = tint, fontSize = 15.sp)
    }
}

/** Diálogo con un campo de texto (crear o renombrar lista) */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.accent, cursorColor = C.accent),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
        containerColor = C.surface,
    )
}

/** Elegir canciones de la biblioteca para añadirlas a una lista */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsSheet(app: WavifyApp, playlistId: String, onDismiss: () -> Unit) {
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val already = playlists.firstOrNull { it.id == playlistId }?.trackIds.orEmpty().toSet()
    val chosen = remember { mutableStateListOf<String>() }
    var query by remember { mutableStateOf("") }
    val shown = remember(tracks, query, already) {
        val q = songKey(query)
        tracks.filter { it.id !in already && (q.isBlank() || songKey("${it.title} ${it.artist}").contains(q)) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.9f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text(tr("Añadir canciones", "Add songs"), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
            SearchField(query, { query = it }, Modifier.padding(top = 12.dp, bottom = 6.dp), background = C.surface2)
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { t ->
                    val on = t.id in chosen
                    TrackRow(t, isCurrent = false, onClick = { if (on) chosen.remove(t.id) else chosen.add(t.id) }, modifier = Modifier.animateItem()) {
                        CheckDot(on, Modifier.padding(end = 6.dp))
                    }
                }
                if (shown.isEmpty()) item {
                    Text(if (tracks.size == already.size) tr("Ya están todas tus canciones en esta lista.", "All your songs are already in this playlist.") else tr("Nada coincide.", "Nothing matches."), color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                }
            }
            PillButton(
                if (chosen.isEmpty()) tr("Elige canciones", "Choose songs") else tr("Añadir ${countLabel(chosen.size)}", "Add ${countLabel(chosen.size)}"),
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) {
                if (chosen.isNotEmpty()) {
                    app.library.addToPlaylist(playlistId, chosen.toList())
                    onDismiss()
                }
            }
        }
    }
}

/** Campo de búsqueda redondeado */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, background: androidx.compose.ui.graphics.Color = C.surface, hint: String = tr("Buscar canción o artista", "Search song or artist")) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(background).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = C.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = C.text, fontSize = 15.sp),
            cursorBrush = SolidColor(C.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (query.isEmpty()) Text(hint, color = C.faint, fontSize = 15.sp)
                inner()
            },
        )
    }
}

/**
 * Confirmación de borrado en un diálogo aparte (no en el mismo sitio donde estaba el botón) y con
 * «Eliminar» inactivo el primer medio segundo: un toque doble o rebotado no puede borrar nada.
 */
@Composable
fun ConfirmDeleteDialog(track: Track, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(500); armed = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("¿Eliminar «${track.title}»?", "Delete “${track.title}”?")) },
        text = { Text(tr("Se borra el archivo de tu móvil y desaparece de todas tus listas. No se puede deshacer.", "The file is deleted from your phone and removed from all your playlists. This can't be undone."), color = C.muted) },
        confirmButton = { TextButton(onClick = onConfirm, enabled = armed) { Text(tr("Eliminar", "Delete"), color = if (armed) C.danger else C.faint) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
        containerColor = C.surface,
    )
}
