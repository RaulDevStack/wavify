package app.wavify.data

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
import org.json.JSONObject
import java.io.File

/**
 * Un trozo de escucha. Una «escucha» ([sid]) puede tener varios trozos si pausas y sigues.
 * Se guardan título, artista y portada para que las estadísticas sigan teniendo sentido aunque
 * borres la canción o fuera una canción en línea.
 */
data class Listen(
    val sid: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val cover: String?,
    /** Cuándo empezó la escucha (ms desde 1970) */
    val at: Long,
    /** Cuánto tiempo sonó este trozo */
    val ms: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("sid", sid); put("id", trackId); put("t", title); put("a", artist); put("c", cover); put("at", at); put("ms", ms)
    }

    companion object {
        fun fromJson(o: JSONObject) = Listen(
            sid = o.getString("sid"),
            trackId = o.getString("id"),
            title = o.optString("t"),
            artist = o.optString("a"),
            cover = o.optString("c").takeIf { it.isNotBlank() && it != "null" },
            at = o.getLong("at"),
            ms = o.getLong("ms"),
        )
    }
}

/**
 * Historial de escucha para la pestaña Resumen. Se guarda solo en el móvil, una línea JSON por
 * trozo (`files/listens.jsonl`): añadir es barato y nunca hay que reescribir el archivo.
 */
class ListenLog(root: File) {
    private var file = File(root, "listens.jsonl")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _items = MutableStateFlow<List<Listen>>(emptyList())
    val items: StateFlow<List<Listen>> = _items.asStateFlow()

    init {
        load()
    }

    /** Pasa a la nueva carpeta de trabajo y relee el historial */
    fun open(root: File) {
        file = File(root, "listens.jsonl")
        _items.value = emptyList()
        load()
    }

    private fun load() {
        val f = file
        scope.launch {
            val loaded = runCatching {
                if (!f.exists()) emptyList()
                else f.readLines().mapNotNull { line -> runCatching { Listen.fromJson(JSONObject(line)) }.getOrNull() }
            }.onFailure { Log.e("ListenLog", "No se pudo leer el historial", it) }.getOrDefault(emptyList())
            if (f == file) _items.update { loaded + it }
        }
    }

    fun add(l: Listen) {
        _items.update { it + l }
        scope.launch { lock.withLock { file.appendText(l.toJson().toString() + "\n") } }
    }
}
