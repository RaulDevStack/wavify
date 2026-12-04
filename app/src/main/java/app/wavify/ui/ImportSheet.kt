package app.wavify.ui

import app.wavify.tr
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.PlaylistRequest
import app.wavify.download.Links
import app.wavify.download.PlaylistTarget
import app.wavify.download.RemotePlaylist
import app.wavify.ui.theme.C
import coil3.compose.AsyncImage

private sealed interface ImportStep {
    data object Choose : ImportStep
    data object Loading : ImportStep
    data class Failed(val message: String) : ImportStep
    data class Ready(val playlist: RemotePlaylist) : ImportStep
}

/**
 * «Descargar lista»: lee la lista, deja elegir qué canciones bajar y dónde guardarlas
 * (lista nueva con el nombre original, una lista existente, o ninguna).
 * Si el enlace es una canción abierta dentro de una lista, primero pregunta qué quieres.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistImportSheet(app: WavifyApp, request: PlaylistRequest, onDone: () -> Unit, onOpenDownloads: () -> Unit) {
    val context = LocalContext.current
    var step by remember(request) { mutableStateOf<ImportStep>(if (request.alsoSingle) ImportStep.Choose else ImportStep.Loading) }
    val listUrl = remember(request) { if (request.alsoSingle) Links.playlistOnly(request.url) else request.url }

    LaunchedEffect(step == ImportStep.Loading) {
        if (step != ImportStep.Loading) return@LaunchedEffect
        step = try {
            val p = app.downloader.readPlaylist(listUrl)
            if (p.entries.isEmpty()) ImportStep.Failed(tr("La lista está vacía o es privada.", "The playlist is empty or private.")) else ImportStep.Ready(p)
        } catch (e: Exception) {
            // Parecía una lista pero es una canción: se descarga como canción sin preguntar
            if (e is app.wavify.download.NotAPlaylist) {
                val problem = app.downloader.add(listUrl)
                Toast.makeText(context, problem ?: tr("Descargando…", "Downloading…"), Toast.LENGTH_SHORT).show()
                onOpenDownloads()
                onDone()
                return@LaunchedEffect
            }
            ImportStep.Failed(e.message ?: tr("No se pudo leer la lista", "Couldn't read the playlist"))
        }
    }

    ModalBottomSheet(onDismissRequest = onDone, containerColor = C.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AnimatedContent(
            targetState = step,
            contentKey = { it::class },
            transitionSpec = { fadeIn(Motion.fade(true)) togetherWith fadeOut(Motion.fade(true)) },
            label = "import",
        ) { s ->
            when (s) {
                ImportStep.Choose -> Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                    Text(tr("Este enlace es de una canción dentro de una lista", "This link is a song inside a playlist"), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(tr("¿Qué quieres descargar?", "What do you want to download?"), color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                    ActionRow(Icons.Rounded.MusicNote, tr("Solo esta canción", "Just this song")) {
                        val problem = app.downloader.add(Links.canonical(request.url))
                        Toast.makeText(context, problem ?: tr("Descargando…", "Downloading…"), Toast.LENGTH_SHORT).show()
                        onOpenDownloads()
                        onDone()
                    }
                    ActionRow(Icons.AutoMirrored.Rounded.QueueMusic, tr("Toda la lista", "The whole playlist"), accent = true) { step = ImportStep.Loading }
                }
                ImportStep.Loading -> Column(
                    Modifier.fillMaxWidth().height(260.dp).navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = C.accent, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                    Text(tr("Leyendo la lista…", "Reading the playlist…"), color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                }
                is ImportStep.Failed -> Column(Modifier.navigationBarsPadding().padding(20.dp)) {
                    Text(tr("No se pudo leer la lista", "Couldn't read the playlist"), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(s.message, color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(tr("Reintentar", "Retry")) { step = ImportStep.Loading }
                        PillButton(tr("Cerrar", "Close"), filled = false, onClick = onDone)
                    }
                }
                is ImportStep.Ready -> ChooseSongs(app, s.playlist, onConfirm = { chosen, target ->
                    val n = app.downloader.addBatch(s.playlist, chosen, target)
                    val inList = target != PlaylistTarget.None
                    Toast.makeText(
                        context,
                        when {
                            n > 0 -> tr("Descargando ${countLabel(n)}", "Downloading ${countLabel(n)}")
                            inList -> tr("Ya las tenías todas: añadidas a la lista", "You already had them all: added to the playlist")
                            else -> tr("Ya las tenías todas", "You already had them all")
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                    if (n > 0) onOpenDownloads()
                    onDone()
                })
            }
        }
    }
}

@Composable
private fun ChooseSongs(app: WavifyApp, playlist: RemotePlaylist, onConfirm: (List<app.wavify.download.RemoteEntry>, PlaylistTarget) -> Unit) {
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val selectable = remember(playlist) { playlist.entries.indices.filter { !playlist.entries[it].unavailable } }
    val chosen = remember(playlist) { mutableStateListOf<Int>().apply { addAll(selectable) } }
    // Destino: "new" · id de una lista existente · "none"
    var target by remember { mutableStateOf("new") }
    var name by remember(playlist) { mutableStateOf(playlist.title) }
    val owned = chosen.count { playlist.entries[it].owned != null }
    val toDownload = chosen.size - owned

    Column(Modifier.fillMaxHeight(0.92f).navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(playlist.title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(countLabel(playlist.entries.size))
                    val have = playlist.entries.count { it.owned != null }
                    if (have > 0) append(tr(" · ya tienes $have", " · you have $have"))
                },
                color = C.muted, fontSize = 13.sp,
            )
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("${chosen.size} elegidas", "${chosen.size} selected"), color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            val all = chosen.size == selectable.size
            Text(
                if (all) tr("Quitar todas", "Select none") else tr("Elegir todas", "Select all"), color = C.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(50)).pressable {
                    chosen.clear()
                    if (!all) chosen.addAll(selectable)
                }.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            itemsIndexed(playlist.entries, key = { i, _ -> i }) { i, e ->
                val on = i in chosen
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .pressable(enabled = !e.unavailable, pressedScale = 0.97f) { if (on) chosen.remove(i) else chosen.add(i) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(C.surface2)) {
                        if (e.thumbnail != null) AsyncImage(e.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = if (e.unavailable) C.faint else C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                e.unavailable -> tr("No disponible", "Unavailable")
                                e.owned != null -> tr("Ya la tienes", "You have it")
                                else -> listOfNotNull(e.uploader, e.durationMs.takeIf { it > 0 }?.let(::formatTime)).joinToString(" · ")
                            },
                            color = if (e.owned != null) C.success else C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!e.unavailable) CheckDot(on, Modifier.padding(start = 8.dp))
                }
            }
        }

        // Destino
        Column(Modifier.fillMaxWidth().background(C.surface2).padding(top = 12.dp, bottom = 12.dp)) {
            Text(tr("GUARDAR EN", "SAVE TO"), color = C.muted, fontSize = 11.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(horizontal = 20.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip(tr("Lista nueva", "New playlist"), target == "new") { target = "new" }
                playlists.forEach { p -> Chip(p.name, target == p.id) { target = p.id } }
                Chip(tr("Ninguna lista", "No playlist"), target == "none") { target = "none" }
            }
            AnimatedContent(targetState = target == "new", label = "name") { isNew ->
                if (isNew) Row(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.surface).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(tr("Nombre: ", "Name: "), color = C.muted, fontSize = 14.sp)
                    BasicTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        textStyle = TextStyle(color = C.text, fontSize = 14.sp), cursorBrush = SolidColor(C.accent),
                        modifier = Modifier.weight(1f),
                    )
                } else Spacer(Modifier.height(0.dp))
            }
            PillButton(
                when {
                    chosen.isEmpty() -> tr("Elige alguna canción", "Pick some songs")
                    toDownload == 0 -> tr("Añadir a la lista", "Add to playlist")
                    else -> tr("Descargar ${countLabel(toDownload)}", "Download ${countLabel(toDownload)}")
                },
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
            ) {
                if (chosen.isEmpty()) return@PillButton
                val t = when (target) {
                    "new" -> PlaylistTarget.New(name.ifBlank { playlist.title })
                    "none" -> PlaylistTarget.None
                    else -> PlaylistTarget.Existing(target)
                }
                onConfirm(chosen.sorted().map { playlist.entries[it] }, t)
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) androidx.compose.ui.graphics.Color.White else C.text,
        fontSize = 13.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(if (selected) Modifier.background(C.accent) else Modifier.border(1.dp, C.line, RoundedCornerShape(50)))
            .pressable(pressedScale = 0.93f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
