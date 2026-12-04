package app.wavify.playback

import app.wavify.tr
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.wavify.data.Library
import app.wavify.data.Listen
import app.wavify.data.ListenLog
import app.wavify.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Lo que la interfaz necesita saber del reproductor */
data class PlayerState(
    val currentId: String? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val nextTitle: String? = null,
    /** Cargando (p. ej. resolviendo una canción en línea) */
    val buffering: Boolean = false,
    /** Último error de reproducción, para avisar */
    val error: String? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Cómo se llegó a la canción actual: 1 = hacia delante, -1 = hacia atrás, 0 = lista nueva (para animar) */
    val direction: Int = 0,
)

/**
 * Posición conocida en un instante. La interfaz la extrapola en cada fotograma
 * (posición + tiempo transcurrido) para que la barra avance suave a 60-120 fps
 * sin pedirle la posición al reproductor constantemente.
 */
data class Pos(val ms: Long = 0, val durationMs: Long = 0, val at: Long = 0, val playing: Boolean = false) {
    fun now(t: Long = SystemClock.uptimeMillis()): Long =
        if (playing && durationMs > 0) (ms + (t - at)).coerceIn(0, durationMs) else ms
}

/**
 * Puente entre la interfaz y el [PlaybackService]: se conecta con un MediaController y
 * publica el estado como StateFlow.
 */
class PlayerConnection(private val context: Context, private val library: Library, private val listens: ListenLog) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    private val _position = MutableStateFlow(Pos())
    val position: StateFlow<Pos> = _position.asStateFlow()

    private var countedId: String? = null

    /** Canciones en línea que están en la cola (no están en la biblioteca) */
    private val _streams = MutableStateFlow<Map<String, Track>>(emptyMap())
    val streams: StateFlow<Map<String, Track>> = _streams.asStateFlow()
    /** Dirección de la próxima transición (la fija quien la provoca: siguiente, anterior, lista nueva) */
    private var nextDirection = 1

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) =
                    publish(player, newPlay = events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
            })
            publish(c)
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: pending.add(action)
    }

    private fun snapshot(p: Player) = Pos(
        ms = p.currentPosition,
        durationMs = p.duration.coerceAtLeast(0),
        at = SystemClock.uptimeMillis(),
        playing = p.isPlaying,
    )

    // ------------------------------------------------------------------ historial (pestaña Resumen)

    private var sessionId: String? = null
    private var sessionTrack: String? = null
    private var sessionStart = 0L
    private var playingSince = 0L

    /**
     * Cuenta el tiempo que suena cada canción. Cada vez que se pausa o cambia, se guarda el trozo
     * escuchado; varios trozos de la misma escucha comparten [sessionId].
     */
    private fun trackListening(p: Player, newPlay: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val id = p.currentMediaItem?.mediaId
        if (id != sessionTrack || newPlay) {
            flushListening(now)
            sessionTrack = id
            sessionId = id?.let { java.util.UUID.randomUUID().toString() }
            sessionStart = System.currentTimeMillis()
            playingSince = if (p.isPlaying && id != null) now else 0
            return
        }
        if (p.isPlaying && playingSince == 0L) playingSince = now
        else if (!p.isPlaying && playingSince != 0L) flushListening(now)
    }

    private fun flushListening(now: Long) {
        val id = sessionTrack ?: return
        val sid = sessionId ?: return
        if (playingSince == 0L) return
        val ms = now - playingSince
        playingSince = 0
        if (ms < 1000) return
        val t = library.get(id) ?: _streams.value[id]
        val meta = controller?.currentMediaItem?.takeIf { it.mediaId == id }?.mediaMetadata
        listens.add(
            Listen(
                sid = sid,
                trackId = id,
                title = t?.title ?: meta?.title?.toString() ?: tr("Sin título", "Untitled"),
                artist = t?.artist ?: meta?.artist?.toString() ?: tr("Artista desconocido", "Unknown artist"),
                cover = t?.cover,
                at = sessionStart,
                ms = ms,
            ),
        )
    }

    private fun publish(p: Player, newPlay: Boolean = false) {
        trackListening(p, newPlay)
        val next = if (p.hasNextMediaItem()) p.getMediaItemAt(p.nextMediaItemIndex).mediaMetadata.title?.toString() else null
        val id = p.currentMediaItem?.mediaId
        val old = _state.value
        val direction = if (id != old.currentId) nextDirection.also { nextDirection = 1 } else old.direction
        if (id != old.currentId) prefetchUpcoming(p)
        _state.value = PlayerState(
            currentId = id,
            isPlaying = p.isPlaying,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            nextTitle = next,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            error = p.playerError?.let { tr("No se pudo reproducir: ", "Couldn't play: ") + (it.cause?.message?.lineSequence()?.lastOrNull { l -> l.isNotBlank() }?.removePrefix("ERROR: ")?.take(120) ?: tr("error de conexión", "connection error")) },
            hasNext = p.hasNextMediaItem(),
            hasPrevious = p.hasPreviousMediaItem(),
            direction = direction,
        )
        _position.value = snapshot(p)
        // Cuenta como escuchada al empezar a sonar (alimenta «Seguir escuchando»)
        if (id != null && p.isPlaying && id != countedId) {
            countedId = id
            if (library.get(id) != null) library.markPlayed(id)
        }
        // La interfaz interpola entre muestras: basta con corregir la deriva una vez por segundo
        if (p.isPlaying && ticker?.isActive != true) {
            ticker = scope.launch {
                var n = 0
                while (isActive) {
                    delay(1000)
                    controller?.let { _position.value = snapshot(it) }
                    // Guardar lo escuchado cada minuto (por si Android cierra la app a mitad de canción)
                    if (++n % 60 == 0 && playingSince != 0L) {
                        val now = SystemClock.elapsedRealtime()
                        flushListening(now)
                        playingSince = now
                    }
                }
            }
        } else if (!p.isPlaying) ticker?.cancel()
    }

    /** Las dos siguientes de la cola, si son en línea, se van resolviendo ya */
    private fun prefetchUpcoming(p: Player) {
        if (p.mediaItemCount == 0) return
        val urls = mutableListOf<String>()
        var i = p.currentMediaItemIndex
        repeat(2) {
            i = p.currentTimeline.takeIf { !it.isEmpty }?.getNextWindowIndex(i, p.repeatMode.coerceAtMost(Player.REPEAT_MODE_ALL).let { if (it == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else it }, p.shuffleModeEnabled) ?: return@repeat
            if (i < 0) return@repeat
            val id = p.getMediaItemAt(i).mediaId
            _streams.value[id]?.sourceUrl?.let(urls::add)
        }
        if (urls.isNotEmpty()) Streams.prefetch(context.applicationContext as app.wavify.WavifyApp, urls)
    }

    // ------------------------------------------------------------------ acciones

    /** Reproduce una lista empezando por [start] */
    fun play(tracks: List<Track>, start: Track, shuffle: Boolean? = null) = withController { c ->
        val index = tracks.indexOfFirst { it.id == start.id }.coerceAtLeast(0)
        nextDirection = 0
        remember(tracks)
        shuffle?.let { c.shuffleModeEnabled = it }
        c.setMediaItems(tracks.map(::toItem), index, 0)
        c.prepare()
        c.play()
    }

    /** Toda la lista en aleatorio, empezando por una al azar */
    fun playShuffled(tracks: List<Track>) {
        if (tracks.isNotEmpty()) play(tracks, tracks.random(), shuffle = true)
    }

    /** Recuerda las canciones en línea para poder mostrarlas mientras suenan */
    private fun remember(tracks: List<Track>) {
        val online = tracks.filter { it.isStream }
        if (online.isNotEmpty()) _streams.value = _streams.value + online.associateBy { it.id }
    }

    fun playNext(track: Track) = withController { c ->
        remember(listOf(track))
        if (c.mediaItemCount == 0) return@withController play(listOf(track), track)
        c.addMediaItem(c.currentMediaItemIndex + 1, toItem(track))
    }

    fun addToQueue(track: Track) = withController { c ->
        remember(listOf(track))
        if (c.mediaItemCount == 0) return@withController play(listOf(track), track)
        c.addMediaItem(toItem(track))
    }

    fun toggle() = withController { if (it.isPlaying) it.pause() else it.play() }

    /** Para y vacía la cola (al mover la música de carpeta, las rutas de la cola dejan de valer) */
    fun stopAndClear() = withController { it.stop(); it.clearMediaItems() }

    fun next() = withController { nextDirection = 1; it.seekToNext() }

    /** Botón «anterior»: si ya lleva unos segundos, vuelve al principio de la canción */
    fun previous() = withController { nextDirection = -1; it.seekToPrevious() }

    /** Deslizar la portada: siempre cambia de canción */
    fun skipTo(direction: Int) = withController {
        nextDirection = direction
        if (direction > 0) it.seekToNextMediaItem() else it.seekToPreviousMediaItem()
    }

    fun seekTo(fraction: Float) = withController { c ->
        if (c.duration > 0) {
            c.seekTo((c.duration * fraction).toLong())
            _position.value = snapshot(c)
        }
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun toItem(t: Track) = MediaItem.Builder()
        .setMediaId(t.id)
        .setUri(if (t.isStream) Streams.uriFor(t.sourceUrl!!) else Uri.fromFile(File(t.file)))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(t.title)
                .setArtist(t.artist)
                .setArtworkUri(t.cover?.let { if (it.startsWith("http")) Uri.parse(it) else Uri.fromFile(File(it)) })
                .build(),
        )
        .build()
}
