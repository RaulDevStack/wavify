package app.wavify.ui

import app.wavify.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.download.Links
import app.wavify.ui.theme.C
import kotlin.math.abs

/**
 * Reproductor a pantalla completa.
 * - Desliza la portada a los lados: otra canción. Desliza hacia abajo (o la flecha): se cierra.
 * - La onda hace de barra de progreso y avanza suave en cada fotograma.
 * - En pausa la portada se encoge un poco.
 */
@Composable
fun PlayerScreen(
    app: WavifyApp,
    track: Track,
    onClose: () -> Unit,
    onSheetDrag: (Float) -> Unit,
    onSheetEnd: (Float) -> Unit,
) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val pos by app.player.position.collectAsStateWithLifecycle()
    val live = rememberLivePosition(pos)
    var scrub by remember { mutableStateOf<Float?>(null) } // mientras se arrastra la onda
    val duration = if (pos.durationMs > 0) pos.durationMs else track.durationMs
    val seconds by remember(duration) { derivedStateOf { live.value / 1000 } }
    val shownMs = scrub?.let { (it * duration).toLong() } ?: (seconds * 1000)
    val swipe = rememberSkipSwipe(app)
    val fluid = LocalFluid.current
    LaunchedEffect(track.id) { swipe.onTrackChanged() }
    val coverScale by animateFloatAsState(if (state.isPlaying || !fluid) 1f else 0.88f, bouncySpec(), label = "coverScale")

    Column(
        Modifier
            .fillMaxSize()
            .background(C.bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // que los toques no atraviesen
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp),
    ) {
        // Zona superior: arrastrar hacia abajo cierra; a los lados cambia de canción
        Column(
            Modifier
                .weight(1f)
                .onSizeChanged { swipe.width = it.width.toFloat() }
                .axisDrag(
                    onDrag = { h, d -> if (h) swipe.drag(d) else onSheetDrag(d) },
                    onEnd = { h, v -> if (h) swipe.end(v) else onSheetEnd(v) },
                ),
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.KeyboardArrowDown, tr("Cerrar", "Close"), tint = C.text,
                    modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f, onClick = onClose).padding(10.dp).size(28.dp),
                )
                Text(if (track.isStream) tr("En línea", "Online") else tr("Sonando", "Now playing"), color = if (track.isStream) C.accentText else C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                if (track.isStream) StreamDownloadButton(app, track) else Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.weight(1f).graphicsLayer {
                    val x = swipe.offset.value
                    translationX = x
                    rotationZ = x / swipe.width * 5f
                    alpha = 1f - (abs(x) / swipe.width).coerceIn(0f, 0.6f)
                },
            ) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    transitionSpec = { songTransition(if (swipe.pending != 0) swipe.pending else state.direction, swipe.pending != 0, fluid) },
                    label = "song",
                    modifier = Modifier.fillMaxSize(),
                ) { t ->
                    // La portada ocupa lo que quede libre (cuadrada, sin empujar título ni onda)
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Cover(
                                t,
                                Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).graphicsLayer { scaleX = coverScale; scaleY = coverScale },
                                radius = 16.dp,
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Text(t.title, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = C.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }

        WaveformBar(
            peaks = track.waveform,
            progress = { if (duration > 0) live.value.toFloat() / duration else 0f },
            seed = track.id,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            onScrub = { scrub = it },
            onSeek = app.player::seekTo,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(shownMs), color = if (scrub != null) C.accent else C.text, fontSize = 12.sp)
            Text(formatTime(duration), color = C.muted, fontSize = 12.sp)
        }

        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(onClick = app.player::toggleShuffle) {
                Icon(Icons.Rounded.Shuffle, tr("Aleatorio", "Shuffle"), tint = if (state.shuffle) C.accent else C.muted)
            }
            RoundIcon(onClick = app.player::previous, size = 56) {
                Icon(Icons.Rounded.SkipPrevious, tr("Anterior", "Previous"), tint = C.text, modifier = Modifier.size(34.dp))
            }
            Box(
                Modifier.size(70.dp).clip(CircleShape).background(C.accent).pressable(pressedScale = 0.88f, onClick = app.player::toggle),
                contentAlignment = Alignment.Center,
            ) {
                PlayPauseIcon(state.isPlaying, size = 38, tint = Color.White)
                // Cargando (p. ej. preparando una canción en línea): un aro gira alrededor
                androidx.compose.animation.AnimatedVisibility(state.buffering, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                    androidx.compose.material3.CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp, modifier = Modifier.size(70.dp))
                }
            }
            RoundIcon(onClick = app.player::next, size = 56) {
                Icon(Icons.Rounded.SkipNext, tr("Siguiente", "Next"), tint = C.text, modifier = Modifier.size(34.dp))
            }
            RoundIcon(onClick = app.player::cycleRepeat) {
                Icon(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    tr("Repetir", "Repeat"),
                    tint = if (state.repeat != Player.REPEAT_MODE_OFF) C.accent else C.muted,
                )
            }
        }

        Spacer(Modifier.height(26.dp))
        AnimatedContent(
            targetState = state.nextTitle,
            transitionSpec = {
                (slideInVertically(Motion.screen(fluid)) { it / 2 } + fadeIn(Motion.fade(fluid))) togetherWith
                    (slideOutVertically(Motion.screen(fluid)) { -it / 2 } + fadeOut(Motion.fade(fluid)))
            },
            label = "next",
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        ) { next ->
            Text(
                next?.let { tr("A continuación: $it", "Up next: $it") } ?: tr("Es la última de la lista", "This is the last one"),
                color = C.faint,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RoundIcon(onClick: () -> Unit, size: Int = 48, content: @Composable () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).pressable(pressedScale = 0.82f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Canción en línea: botón para guardarla en el móvil (con su estado: descargando, ya la tienes) */
@Composable
private fun StreamDownloadButton(app: WavifyApp, track: Track) {
    val jobs by app.downloader.jobs.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val url = track.sourceUrl ?: return
    val owned = remember(tracks, url) { app.library.findDuplicate(url, null, null, null) != null }
    val downloading = jobs.any { !it.finished && Links.canonical(it.url) == url }
    Box(Modifier.size(48.dp).clip(CircleShape).pressable(enabled = !owned && !downloading, pressedScale = 0.85f) {
        val problem = app.downloader.add(url)
        android.widget.Toast.makeText(context, problem ?: tr("Descargando «${track.title}»", "Downloading “${track.title}”"), android.widget.Toast.LENGTH_SHORT).show()
    }, contentAlignment = Alignment.Center) {
        when {
            owned -> Icon(androidx.compose.material.icons.Icons.Rounded.CheckCircle, tr("Ya la tienes", "You have it"), tint = C.success)
            downloading -> androidx.compose.material3.CircularProgressIndicator(color = C.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else -> Icon(androidx.compose.material.icons.Icons.Rounded.Download, tr("Descargar", "Download"), tint = C.text)
        }
    }
}
