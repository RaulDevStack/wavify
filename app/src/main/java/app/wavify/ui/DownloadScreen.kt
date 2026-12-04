package app.wavify.ui

import app.wavify.tr
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.download.DownloadJob
import app.wavify.download.JobState
import app.wavify.ui.theme.C
import coil3.compose.AsyncImage

@Composable
fun DownloadScreen(app: WavifyApp) {
    val jobs by app.downloader.jobs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    val expanded = remember { mutableStateListOf<String>() }

    fun submit(text: String) {
        val problem = app.submitLink(text)
        if (problem != null) Toast.makeText(context, problem, Toast.LENGTH_SHORT).show() else input = ""
    }

    // Las descargas de una misma lista se agrupan en una fila plegable
    val groups = remember(jobs) {
        val seen = LinkedHashMap<String, MutableList<DownloadJob>>()
        jobs.forEach { j -> seen.getOrPut(j.batchId ?: j.id) { mutableListOf() }.add(j) }
        seen.values.map { it.sortedBy { j -> j.order } }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text(tr("Descargar", "Download"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))

        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Link, null, tint = C.muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = TextStyle(color = C.text, fontSize = 15.sp),
                cursorBrush = SolidColor(C.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit(input) }),
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                decorationBox = { inner ->
                    if (input.isEmpty()) Text(tr("Pega un enlace de canción o lista", "Paste a song or playlist link"), color = C.faint, fontSize = 15.sp)
                    inner()
                },
            )
            AnimatedContent(
                targetState = input.isBlank(),
                transitionSpec = { fadeIn(Motion.fade(true)) togetherWith fadeOut(Motion.fade(true)) },
                label = "submit",
            ) { empty ->
                if (empty) {
                    // Pegar y descargar en un solo toque
                    Icon(
                        Icons.Rounded.ContentPaste, tr("Pegar", "Paste"), tint = C.accent,
                        modifier = Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f) {
                            val text = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                            if (text.isNullOrBlank()) Toast.makeText(context, tr("El portapapeles está vacío", "The clipboard is empty"), Toast.LENGTH_SHORT).show()
                            else submit(text)
                        }.padding(10.dp).size(20.dp),
                    )
                } else {
                    Text(
                        tr("Descargar", "Download"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(C.accent).pressable { submit(input) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Text(tr("YouTube · SoundCloud · Bandcamp · listas enteras también", "YouTube · SoundCloud · Bandcamp · whole playlists too"), color = C.faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

        if (jobs.isEmpty()) {
            Text(
                tr("Consejo: en YouTube o SoundCloud pulsa Compartir y elige esta app. Funciona con canciones y con listas: podrás elegir qué canciones bajar y en qué lista guardarlas.", "Tip: in YouTube or SoundCloud tap Share and choose this app. It works with songs and playlists: you can pick which songs to get and which playlist to save them to."),
                color = C.muted, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 28.dp),
            )
            return@Column
        }

        Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(tr("Descargas", "Downloads"), Modifier.weight(1f))
            if (jobs.any { it.finished }) {
                Text(tr("Limpiar", "Clear"), color = C.accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { app.downloader.clearFinished() }.padding(8.dp))
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            groups.forEach { group ->
                val first = group.first()
                if (first.batchId == null) {
                    item(key = first.id) {
                        JobRow(first, Modifier.animateItem(), onRetry = { app.downloader.retry(first.id) }, onCancel = { app.downloader.cancel(first.id) })
                    }
                } else {
                    val open = first.batchId in expanded
                    item(key = first.batchId) {
                        BatchRow(group, open, Modifier.animateItem(), onToggle = { if (open) expanded.remove(first.batchId) else expanded.add(first.batchId) }) {
                            app.downloader.cancelBatch(first.batchId)
                        }
                    }
                    if (open) items(group, key = { it.id }) { j ->
                        JobRow(j, Modifier.animateItem().padding(start = 18.dp), onRetry = { app.downloader.retry(j.id) }, onCancel = { app.downloader.cancel(j.id) })
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun BatchRow(jobs: List<DownloadJob>, open: Boolean, modifier: Modifier, onToggle: () -> Unit, onCancel: () -> Unit) {
    val done = jobs.count { it.state == JobState.Done || it.state == JobState.Duplicate }
    val failed = jobs.count { it.state == JobState.Failed }
    val active = jobs.any { !it.finished }
    val progress = (done + jobs.filter { it.state == JobState.Downloading }.sumOf { it.progress.toDouble() }.toFloat()) / jobs.size
    val shown by animateFloatAsState(progress, screenSpec(), label = "batch")
    val arrow by animateFloatAsState(if (open) 180f else 0f, bouncySpec(), label = "arrow")
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(pressedScale = 0.98f, onClick = onToggle).padding(vertical = 8.dp, horizontal = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(C.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = C.accentText)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(jobs.first().batchTitle ?: tr("Lista", "Playlist"), color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(tr("$done de ${jobs.size}", "$done of ${jobs.size}"))
                        if (failed > 0) append(tr(" · $failed con error", " · $failed failed"))
                        if (!active) append(tr(" · terminada", " · finished"))
                    },
                    color = if (!active && failed == 0) C.success else C.muted, fontSize = 13.sp,
                )
            }
            if (active) Icon(
                Icons.Rounded.Close, tr("Cancelar la lista", "Cancel playlist"), tint = C.faint,
                modifier = Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f, onClick = onCancel).padding(8.dp),
            )
            Icon(Icons.Rounded.ExpandMore, if (open) tr("Plegar", "Collapse") else tr("Ver canciones", "Show songs"), tint = C.muted, modifier = Modifier.padding(8.dp).graphicsLayer { rotationZ = arrow })
        }
        AnimatedVisibility(active, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            ProgressLine(shown)
        }
    }
}

@Composable
private fun ProgressLine(value: Float) {
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(C.line)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0.02f, 1f)).height(3.dp).background(C.accent))
    }
}

@Composable
private fun JobRow(job: DownloadJob, modifier: Modifier, onRetry: () -> Unit, onCancel: () -> Unit) {
    val progress by animateFloatAsState(job.progress, screenSpec(), label = "job")
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(C.surface2)) {
                if (job.thumbnail != null) AsyncImage(job.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(job.title ?: job.url, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    status(job),
                    color = when (job.state) { JobState.Failed -> C.danger; JobState.Done, JobState.Duplicate -> C.success; else -> C.muted },
                    fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            when (job.state) {
                JobState.Done, JobState.Duplicate -> Icon(Icons.Rounded.Check, null, tint = C.success, modifier = Modifier.padding(8.dp))
                JobState.Failed -> Icon(
                    Icons.Rounded.Refresh, tr("Reintentar", "Retry"), tint = C.accent,
                    modifier = Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f, onClick = onRetry).padding(8.dp),
                )
                else -> Icon(
                    Icons.Rounded.Close, tr("Cancelar", "Cancel"), tint = C.faint,
                    modifier = Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f, onClick = onCancel).padding(8.dp),
                )
            }
        }
        if (job.state == JobState.Downloading) ProgressLine(progress)
    }
}

private fun status(job: DownloadJob): String = job.message ?: when (job.state) {
    JobState.Queued -> tr("En cola", "Queued")
    JobState.Reading -> tr("Leyendo el enlace…", "Reading the link…")
    JobState.Downloading -> tr("Descargando · ${(job.progress * 100).toInt()} %", "Downloading · ${(job.progress * 100).toInt()} %")
    JobState.Processing -> tr("Preparando portada y onda…", "Preparing cover and waveform…")
    JobState.Done -> tr("Lista para escuchar", "Ready to play")
    JobState.Duplicate -> tr("Ya estaba en tu biblioteca", "Already in your library")
    JobState.Failed -> tr("No se pudo descargar", "Download failed")
}
