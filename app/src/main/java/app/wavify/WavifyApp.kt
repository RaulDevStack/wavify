package app.wavify

import android.app.Application
import android.util.Log
import app.wavify.data.Library
import app.wavify.data.ListenLog
import app.wavify.data.Settings
import app.wavify.data.Storage
import app.wavify.data.Waveform
import app.wavify.download.Downloader
import app.wavify.download.LinkKind
import app.wavify.download.Links
import app.wavify.download.OnlineSearch
import app.wavify.playback.PlayerConnection
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Petición de importar una lista (se muestra la hoja de elegir canciones y destino) */
data class PlaylistRequest(val url: String, val alsoSingle: Boolean)

/** Punto de entrada: crea las piezas compartidas (biblioteca, descargas, reproductor, ajustes). */
class WavifyApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var library: Library
        private set
    lateinit var listens: ListenLog
        private set
    lateinit var downloader: Downloader
        private set
    lateinit var player: PlayerConnection
        private set
    lateinit var search: OnlineSearch
        private set

    /** Se completa cuando yt-dlp está listo (la primera vez descomprime Python: unos segundos) */
    val ytReady = CompletableDeferred<Unit>()

    /** Enlace copiado al portapapeles que aún no se ha descargado (para el aviso de Inicio) */
    val clipboardLink = MutableStateFlow<String?>(null)

    /** Enlace de lista pendiente de confirmar (hoja «Descargar lista») */
    val playlistRequest = MutableStateFlow<PlaylistRequest?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * true mientras falte elegir la carpeta de trabajo (primera vez, versión anterior sin esta
     * función, o se retiró el permiso): la interfaz muestra la pantalla de bienvenida.
     */
    val needsStorageSetup = MutableStateFlow(false)

    /** Progreso de una migración de carpeta en curso (0..1), o null */
    val migration = MutableStateFlow<Float?>(null)

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        Lang.apply(settings.language.value)
        // Carpeta de trabajo: la elegida si sigue accesible; si no, la interna (versiones antiguas)
        // hasta que se elija una en la pantalla de bienvenida
        val chosen = settings.storagePath?.let(::File)?.takeIf { Storage.hasPermission(this) && Storage.prepare(it) }
        needsStorageSetup.value = chosen == null
        val root = chosen ?: filesDir
        library = Library(root)
        downloader = Downloader(this, library, settings, ytReady)
        listens = ListenLog(root)
        player = PlayerConnection(this, library, listens)
        search = OnlineSearch(downloader, settings)

        scope.launch {
            try {
                YoutubeDL.getInstance().init(this@WavifyApp)
                FFmpeg.getInstance().init(this@WavifyApp)
                ytReady.complete(Unit)
            } catch (e: Exception) {
                Log.e("WavifyApp", "No se pudo preparar yt-dlp", e)
                ytReady.completeExceptionally(e)
            }
        }
        // Canciones con la onda antigua (menos detalle) o sin onda: se recalcula en segundo plano
        scope.launch {
            library.tracks.value.filter { it.waveform?.size != Waveform.BINS }.forEach { t ->
                Waveform.compute(File(t.file))?.let { w -> library.update(t.id) { it.copy(waveform = w) } }
            }
        }
    }

    /** Si el idioma del móvil cambia con la app abierta (ajuste «Sistema») */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Lang.apply(settings.language.value)
    }

    /**
     * Pasa a trabajar en [dir]: copia ahí lo que hubiera en la carpeta actual (y lo une con una
     * biblioteca que ya existiera en [dir]), borra los originales y lo vuelve a leer todo.
     */
    suspend fun useStorage(dir: File) {
        val from = library.root
        migration.value = 0f
        try {
            kotlinx.coroutines.withContext(Dispatchers.Main) { player.stopAndClear() }
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                check(Storage.prepare(dir)) { tr("No se puede escribir en ${Storage.pretty(dir)}", "Can't write to ${Storage.pretty(dir)}") }
                Storage.migrate(from, dir, moveFiles = true) { migration.value = it }
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                settings.storagePath = dir.absolutePath
                library.open(dir)
                listens.open(dir)
                needsStorageSetup.value = false
            }
        } finally {
            migration.value = null
        }
    }

    /**
     * Un enlace pegado, compartido o copiado. Si es una lista, abre la hoja para elegir qué bajar
     * y dónde guardarlo; si es una canción, la pone a descargar.
     * Devuelve un aviso para mostrar, o null si todo va bien.
     */
    fun submitLink(raw: String): String? {
        val url = Links.extract(raw) ?: return tr("Eso no parece un enlace", "That doesn't look like a link")
        // Enlace acortado (al compartir desde la app de SoundCloud, Spotify…): primero se abre
        // para saber si es una canción o una lista; sin esto, un acortador parecía una lista
        if (Links.isShort(url)) {
            scope.launch {
                val real = runCatching { Links.resolve(url) }.getOrDefault(url)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    route(real)?.let { android.widget.Toast.makeText(this@WavifyApp, it, android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
            return null
        }
        return route(url)
    }

    private fun route(url: String): String? {
        return when (Links.kind(url)) {
            LinkKind.Playlist -> { playlistRequest.value = PlaylistRequest(url, alsoSingle = false); null }
            LinkKind.SongInPlaylist -> { playlistRequest.value = PlaylistRequest(url, alsoSingle = true); null }
            LinkKind.Single -> downloader.add(url)
        }
    }
}
