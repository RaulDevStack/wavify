package app.wavify.ui

import app.wavify.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Track
import app.wavify.ui.theme.C
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

enum class Tab(val icon: ImageVector) {
    Home(Icons.Rounded.Home),
    Library(Icons.Rounded.LibraryMusic),
    Search(Icons.Rounded.Search),
    Downloads(Icons.Rounded.Download),
    Stats(Icons.Rounded.Insights);

    val label: String
        get() = when (this) {
            Home -> tr("Inicio", "Home")
            Library -> tr("Biblioteca", "Library")
            Search -> tr("Buscar", "Search")
            Downloads -> tr("Descargar", "Download")
            Stats -> tr("Resumen", "Stats")
        }
}

/** Pantallas que se abren encima de las pestañas (entran deslizando desde la derecha) */
sealed interface Overlay {
    data object Settings : Overlay
    data class PlaylistView(val id: String) : Overlay
}

@Composable
fun AppRoot(app: WavifyApp, tabFlow: MutableStateFlow<Tab>) {
    val fluid by app.settings.fluid.flow.collectAsStateWithLifecycle()
    val haptics by app.settings.haptics.flow.collectAsStateWithLifecycle()
    val tick = rememberTick(haptics)
    val setup by app.needsStorageSetup.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalFluid provides fluid, LocalTick provides tick) {
        // Primera vez (o versión anterior): elegir la carpeta de trabajo antes de nada
        if (setup) StorageSetupScreen(app) else Root(app, tabFlow)
    }
}

/**
 *  ┌──────────────────────┐
 *  │  pantalla de la tab  │ ← las pestañas se deslizan con un fundido (slidefade)
 *  ├──────────────────────┤
 *  │  mini-reproductor    │ ← toca o desliza hacia arriba: reproductor · desliza a los lados: otra canción
 *  ├──────────────────────┤
 *  │ Inicio · Biblio · ⬇  │ ← la píldora azul viaja con rebote a la pestaña elegida
 *  └──────────────────────┘
 */
@Composable
private fun Root(app: WavifyApp, tabFlow: MutableStateFlow<Tab>) {
    val tab by tabFlow.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val state by app.player.state.collectAsStateWithLifecycle()
    val streams by app.player.streams.collectAsStateWithLifecycle()
    // La que suena: de la biblioteca o una en línea (buscada)
    val current = remember(tracks, streams, state.currentId) { tracks.firstOrNull { it.id == state.currentId } ?: streams[state.currentId] }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(state.error) { state.error?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val fluid = LocalFluid.current
    val scope = rememberCoroutineScope()

    // Reproductor completo: 0 = abierto, 1 = cerrado (fracción de la altura de la pantalla)
    val sheet = remember { Animatable(1f) }
    var heightPx by remember { mutableStateOf(1f) }
    val playerVisible by remember { derivedStateOf { sheet.value < 0.999f } }

    fun settle(velocity: Float = 0f, open: Boolean) = scope.launch {
        sheet.animateTo(if (open) 0f else 1f, Motion.screen(fluid), initialVelocity = velocity / heightPx)
    }
    fun sheetDrag(dy: Float) = scope.launch { sheet.snapTo((sheet.value + dy / heightPx).coerceIn(0f, 1f)) }
    fun sheetEnd(velocity: Float) = settle(velocity, open = if (abs(velocity) > 800f) velocity < 0 else sheet.value < 0.5f)

    LaunchedEffect(current == null) { if (current == null) sheet.snapTo(1f) }
    BackHandler(enabled = playerVisible) { settle(open = false) }
    BackHandler(enabled = !playerVisible && overlay != null) { overlay = null }

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg).onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }) {
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                // Al subir el reproductor, lo de detrás se aleja un poco (como una ventana que pasa a segundo plano)
                val o = (1f - sheet.value).coerceIn(0f, 1f)
                scaleX = 1f - 0.06f * o
                scaleY = 1f - 0.06f * o
                alpha = 1f - 0.5f * o
            },
        ) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                AnimatedContent(
                    targetState = overlay,
                    transitionSpec = { overlayTransition(forward = targetState != null, fluid = fluid) },
                    label = "overlay",
                ) { ov ->
                    when (ov) {
                        null -> TabsContent(app, tab, onGoTo = { tabFlow.value = it }, onOpen = { overlay = it })
                        Overlay.Settings -> SettingsScreen(app, onBack = { overlay = null })
                        is Overlay.PlaylistView -> PlaylistScreen(app, ov.id, onBack = { overlay = null })
                    }
                }
            }
            AnimatedVisibility(
                visible = current != null,
                enter = expandVertically(Motion.screen(fluid)) + fadeIn(Motion.fade(fluid)),
                exit = shrinkVertically(Motion.screen(fluid)) + fadeOut(Motion.fade(fluid)),
            ) {
                current?.let { MiniPlayer(app, it, onOpen = { settle(open = true) }, onSheetDrag = ::sheetDrag, onSheetEnd = ::sheetEnd) }
            }
            BottomNav(tab) {
                overlay = null
                tabFlow.value = it
            }
        }

        if (current != null && playerVisible) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = max(0f, sheet.value) * heightPx }) {
                PlayerScreen(app, current, onClose = { settle(open = false) }, onSheetDrag = ::sheetDrag, onSheetEnd = ::sheetEnd)
            }
        }

        // Hoja «Descargar lista» (llega desde Compartir, el portapapeles o el campo de enlace)
        val request by app.playlistRequest.collectAsStateWithLifecycle()
        request?.let { r ->
            PlaylistImportSheet(app, r, onDone = { app.playlistRequest.value = null }, onOpenDownloads = { overlay = null; tabFlow.value = Tab.Downloads })
        }
    }
}

private fun abs(v: Float) = kotlin.math.abs(v)

private fun overlayTransition(forward: Boolean, fluid: Boolean): ContentTransform {
    return ((slideInHorizontally(Motion.screen(fluid)) { w -> if (forward) w else -w / 4 } + fadeIn(Motion.fade(fluid))) togetherWith
        (slideOutHorizontally(Motion.screen(fluid)) { w -> if (forward) -w / 4 else w } + fadeOut(Motion.fade(fluid)))).apply {
        // Al volver, la pantalla que se va queda por encima mientras sale por la derecha
        targetContentZIndex = if (forward) 1f else -1f
    }
}

/** Pestañas: se deslizan un 20 % con fundido; cada una conserva su estado (scroll, búsqueda…) */
@Composable
private fun TabsContent(app: WavifyApp, tab: Tab, onGoTo: (Tab) -> Unit, onOpen: (Overlay) -> Unit) {
    val holder = rememberSaveableStateHolder()
    val fluid = LocalFluid.current
    AnimatedContent(
        targetState = tab,
        transitionSpec = {
            val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInHorizontally(Motion.screen(fluid)) { w -> dir * w / 5 } + fadeIn(Motion.fade(fluid))) togetherWith
                (slideOutHorizontally(Motion.screen(fluid)) { w -> -dir * w / 5 } + fadeOut(Motion.fade(fluid)))
        },
        label = "tabs",
    ) { t ->
        holder.SaveableStateProvider(t.name) {
            when (t) {
                Tab.Home -> HomeScreen(app, onGoTo = onGoTo, onOpen = onOpen)
                Tab.Search -> SearchScreen(app)
                Tab.Library -> LibraryScreen(app, onOpenPlaylist = { onOpen(Overlay.PlaylistView(it)) })
                Tab.Downloads -> DownloadScreen(app)
                Tab.Stats -> StatsScreen(app)
            }
        }
    }
}

@Composable
private fun MiniPlayer(
    app: WavifyApp,
    track: Track,
    onOpen: () -> Unit,
    onSheetDrag: (Float) -> Unit,
    onSheetEnd: (Float) -> Unit,
) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val pos by app.player.position.collectAsStateWithLifecycle()
    val live = rememberLivePosition(pos)
    val swipe = rememberSkipSwipe(app)
    val fluid = LocalFluid.current
    LaunchedEffect(track.id) { swipe.onTrackChanged() }

    Column(
        Modifier
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(C.surface)
            .onSizeChanged { swipe.width = it.width.toFloat() }
            .axisDrag(
                onDrag = { h, d -> if (h) swipe.drag(d) else onSheetDrag(d) },
                onEnd = { h, v -> if (h) swipe.end(v) else onSheetEnd(v) },
            )
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).graphicsLayer { translationX = swipe.offset.value; alpha = 1f - (kotlin.math.abs(swipe.offset.value) / swipe.width).coerceIn(0f, 0.7f) }) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    transitionSpec = { songTransition(if (swipe.pending != 0) swipe.pending else state.direction, swipe.pending != 0, fluid) },
                    label = "mini",
                ) { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(contentAlignment = Alignment.Center) {
                            Cover(t, Modifier.size(40.dp), radius = 7.dp)
                            // Preparando una canción en línea
                            if (state.buffering && t.id == state.currentId) androidx.compose.material3.CircularProgressIndicator(
                                color = androidx.compose.ui.graphics.Color.White, strokeWidth = 2.dp,
                                modifier = Modifier.size(40.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f), RoundedCornerShape(7.dp)).padding(9.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            PlayPauseIcon(state.isPlaying, Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f, onClick = app.player::toggle).padding(10.dp), size = 26)
            Icon(
                Icons.Rounded.SkipNext, tr("Siguiente", "Next"), tint = C.muted,
                modifier = Modifier.clip(RoundedCornerShape(50)).pressable(pressedScale = 0.85f, onClick = app.player::next).padding(10.dp).size(24.dp),
            )
        }
        // La misma onda en miniatura hace de barra de progreso
        val dur = if (pos.durationMs > 0) pos.durationMs else track.durationMs
        WaveformBar(
            peaks = track.waveform,
            progress = { if (dur > 0) live.value.toFloat() / dur else 0f },
            seed = track.id,
            barWidth = 1.5.dp,
            gap = 1.dp,
            modifier = Modifier.fillMaxWidth().height(10.dp).padding(end = 6.dp, top = 4.dp),
        )
    }
}

/** Transición entre canciones: entra por el lado al que se avanza; tras deslizar, sin salida (ya salió) */
fun songTransition(direction: Int, afterSwipe: Boolean, fluid: Boolean): ContentTransform {
    if (!fluid) return fadeIn(Motion.fade(false)) togetherWith fadeOut(Motion.fade(false))
    if (direction == 0) {
        return (fadeIn(Motion.fade(true)) + scaleIn(Motion.screen(true), initialScale = 0.92f)) togetherWith
            (fadeOut(Motion.fade(true)) + scaleOut(Motion.screen(true), targetScale = 1.04f))
    }
    val enter = slideInHorizontally(Motion.screen(true)) { w -> direction * w } + fadeIn(Motion.fade(true))
    val exit = if (afterSwipe) fadeOut(snap()) else slideOutHorizontally(Motion.screen(true)) { w -> -direction * w } + fadeOut(Motion.fade(true))
    return (enter togetherWith exit)
}

/** Icono de reproducir/pausar que cambia con un pequeño giro y escala */
@Composable
fun PlayPauseIcon(playing: Boolean, modifier: Modifier = Modifier, size: Int = 26, tint: androidx.compose.ui.graphics.Color = C.text) {
    val fluid = LocalFluid.current
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (scaleIn(Motion.bouncy(fluid), initialScale = 0.5f) + fadeIn(Motion.fade(fluid))) togetherWith
                (scaleOut(Motion.bouncy(fluid), targetScale = 0.5f) + fadeOut(Motion.fade(fluid)))
        },
        modifier = modifier,
        label = "playpause",
    ) { p ->
        Icon(if (p) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, tr("Reproducir o pausar", "Play or pause"), tint = tint, modifier = Modifier.size(size.dp))
    }
}

@Composable
private fun BottomNav(selected: Tab, onSelect: (Tab) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .background(C.bg)
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 6.dp),
    ) {
        val w = maxWidth / Tab.entries.size
        val x by animateDpAsState(w * selected.ordinal, bouncySpec(), label = "navPill")
        // Píldora que viaja de una pestaña a otra
        Box(
            Modifier
                .offset(x = x + (w - 60.dp) / 2, y = 2.dp)
                .size(60.dp, 32.dp)
                .clip(RoundedCornerShape(50))
                .background(C.accentSoft),
        )
        Row(Modifier.fillMaxWidth()) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val tint by animateColorAsState(if (on) C.accent else C.faint, fadeSpec(), label = "navTint")
                val labelTint by animateColorAsState(if (on) C.text else C.faint, fadeSpec(), label = "navLabel")
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .pressable(pressedScale = 0.9f) { onSelect(t) }
                        .padding(top = 6.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    Text(t.label, color = labelTint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
