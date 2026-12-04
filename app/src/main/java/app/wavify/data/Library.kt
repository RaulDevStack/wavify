package app.wavify.data

import app.wavify.tr
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * La biblioteca: canciones (`library.json`) y listas (`playlists.json`).
 * Para unos cientos o miles de canciones es de sobra y evita una base de datos.
 * Se escribe en un temporal y se renombra: si la app muere a mitad, el archivo no se corrompe.
 *
 * Todo vive en la carpeta de trabajo ([root], ver [Storage]); con [open] se cambia en marcha.
 */
class Library(root: File) {
    /** Carpeta de trabajo actual */
    var root: File = root
        private set
    private val file get() = File(root, "library.json")
    private val playlistsFile get() = File(root, "playlists.json")
    val musicDir: File get() = File(root, "music").apply { mkdirs() }
    val coversDir: File get() = File(root, "covers").apply { mkdirs() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    init {
        load()
    }

    /** Pasa a trabajar en otra carpeta (ya preparada y con los datos migrados) y la vuelve a leer */
    fun open(newRoot: File) {
        root = newRoot
        load()
    }

    private fun load() {
        val loaded = readArray(file) { Track.fromJson(it) }
        // Las rutas se guardan absolutas: si la carpeta de la app cambió (otro nombre de paquete,
        // restaurar una copia…), se buscan los archivos por su nombre en las carpetas actuales
        val rebased = loaded.map { t ->
            val audio = File(t.file).takeIf { it.exists() } ?: File(musicDir, File(t.file).name)
            val cover = t.cover?.let { c -> File(c).takeIf { it.exists() } ?: File(coversDir, File(c).name).takeIf { it.exists() } }
            t.copy(file = audio.absolutePath, cover = cover?.absolutePath)
        }
        _tracks.value = rebased.filter { File(it.file).exists() } // archivos borrados a mano
        if (rebased.zip(loaded).any { (a, b) -> a.file != b.file || a.cover != b.cover }) saveTracks()
        val ids = _tracks.value.mapTo(HashSet()) { it.id }
        _playlists.value = readArray(playlistsFile) { Playlist.fromJson(it) }
            .map { p -> p.copy(trackIds = p.trackIds.filter { it in ids }) }
    }

    private fun <T> readArray(f: File, parse: (JSONObject) -> T): List<T> = runCatching {
        if (!f.exists()) emptyList()
        else JSONArray(f.readText()).let { a -> List(a.length()) { parse(a.getJSONObject(it)) } }
    }.onFailure { Log.e("Library", "No se pudo leer ${f.name}", it) }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ canciones

    fun get(id: String): Track? = _tracks.value.firstOrNull { it.id == id }

    fun add(track: Track) {
        _tracks.update { listOf(track) + it.filterNot { t -> t.id == track.id } }
        saveTracks()
    }

    fun update(id: String, change: (Track) -> Track) {
        _tracks.update { list -> list.map { if (it.id == id) change(it) else it } }
        saveTracks()
    }

    fun remove(id: String) {
        val t = get(id) ?: return
        _tracks.update { list -> list.filterNot { it.id == id } }
        File(t.file).delete()
        t.cover?.let { File(it).delete() }
        saveTracks()
        if (_playlists.value.any { id in it.trackIds }) {
            _playlists.update { list -> list.map { p -> p.copy(trackIds = p.trackIds - id) } }
            savePlaylists()
        }
    }

    fun markPlayed(id: String) = update(id) { it.copy(lastPlayedAt = System.currentTimeMillis(), playCount = it.playCount + 1) }

    /** ¿Ya tenemos esta canción? (mismo enlace, o mismo artista + título limpio + duración parecida) */
    fun findDuplicate(sourceUrl: String?, title: String?, artist: String?, durationMs: Long?): Track? {
        val list = _tracks.value
        if (sourceUrl != null) list.firstOrNull { it.sourceUrl == sourceUrl }?.let { return it }
        if (title.isNullOrBlank() || artist.isNullOrBlank()) return null
        val t = songKey(title)
        val a = songKey(artist)
        return list.firstOrNull {
            songKey(it.title) == t &&
                songKey(it.artist).let { x -> x == a || x.contains(a) || a.contains(x) } &&
                (durationMs == null || durationMs <= 0 || it.durationMs <= 0 || kotlin.math.abs(it.durationMs - durationMs) <= 4000)
        }
    }

    /** Espacio que ocupan la música y las portadas, en bytes */
    fun storageBytes(): Long =
        (musicDir.listFiles().orEmpty().toList() + coversDir.listFiles().orEmpty().toList()).sumOf { f -> f.length() }

    // ------------------------------------------------------------------ listas

    fun playlist(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    fun createPlaylist(name: String, trackIds: List<String> = emptyList(), sourceUrl: String? = null): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifBlank { tr("Nueva lista", "New playlist") }, trackIds.distinct(), sourceUrl = sourceUrl)
        _playlists.update { listOf(p) + it }
        savePlaylists()
        return p
    }

    fun renamePlaylist(id: String, name: String) = changePlaylist(id) { it.copy(name = name.trim().ifBlank { it.name }) }

    fun deletePlaylist(id: String) {
        _playlists.update { list -> list.filterNot { it.id == id } }
        savePlaylists()
    }

    /** Añade al final las que no estén ya */
    fun addToPlaylist(id: String, trackIds: List<String>) = changePlaylist(id) { p ->
        p.copy(trackIds = p.trackIds + trackIds.filter { it !in p.trackIds }.distinct())
    }

    fun removeFromPlaylist(id: String, trackId: String) = changePlaylist(id) { it.copy(trackIds = it.trackIds - trackId) }

    /**
     * Coloca una canción justo detrás de [after] (o delante de [before]) para respetar el orden de
     * la lista original aunque las descargas terminen desordenadas.
     */
    fun placeInPlaylist(id: String, trackId: String, after: String?, before: String?) = changePlaylist(id) { p ->
        val list = (p.trackIds - trackId).toMutableList()
        val i = when {
            after != null && after in list -> list.indexOf(after) + 1
            before != null && before in list -> list.indexOf(before)
            else -> list.size
        }
        list.add(i, trackId)
        p.copy(trackIds = list)
    }

    private fun changePlaylist(id: String, change: (Playlist) -> Playlist) {
        _playlists.update { list -> list.map { if (it.id == id) change(it) else it } }
        savePlaylists()
    }

    // ------------------------------------------------------------------ guardado

    private fun saveTracks() = write(file) { JSONArray(_tracks.value.map { it.toJson() }) }
    private fun savePlaylists() = write(playlistsFile) { JSONArray(_playlists.value.map { it.toJson() }) }

    /** Siempre se escribe el estado más reciente (dentro del candado), así un guardado viejo no pisa uno nuevo */
    private fun write(target: File, json: () -> JSONArray) {
        scope.launch {
            writeLock.withLock {
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(json().toString())
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
            }
        }
    }
}

/** Título/artista comparables: sin tildes, sin "(Official Video)", sin "feat. …" */
fun songKey(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace(Regex("[(\\[][^)\\]]*?\\b(official|video|audio|lyrics?|letra|visuali[sz]er|hd|hq|4k|mv|explicit|clean)\\b[^)\\]]*[)\\]]"), " ")
    .replace(Regex("\\s(feat|ft|featuring)\\.?\\s.*$"), " ")
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()
