package app.wavify.download

import app.wavify.tr
import app.wavify.data.Settings
import app.wavify.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Estado de la pestaña Buscar. Vive fuera de la pantalla para que los resultados sigan ahí
 * al cambiar de pestaña y volver.
 */
class OnlineSearch(private val downloader: Downloader, private val settings: Settings) {
    data class State(
        val query: String = "",
        val playlists: Boolean = false,
        val loading: Boolean = false,
        val results: List<RemoteEntry> = emptyList(),
        val error: String? = null,
        /** Ya se ha buscado algo (para distinguir «sin resultados» de «aún no has buscado») */
        val searched: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun search(query: String, playlists: Boolean = _state.value.playlists) {
        val q = query.trim()
        if (q.isBlank()) return
        job?.cancel()
        _state.update { it.copy(query = q, playlists = playlists, loading = true, error = null) }
        settings.addRecent(q)
        job = scope.launch {
            try {
                val results = downloader.search(q, playlists)
                _state.update { it.copy(loading = false, results = results, searched = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: tr("No se pudo buscar", "Search failed"), searched = true) }
            }
        }
    }

    /** Cambiar entre canciones y listas repite la búsqueda */
    fun setPlaylists(playlists: Boolean) {
        val s = _state.value
        if (s.playlists == playlists) return
        if (s.query.isNotBlank()) search(s.query, playlists) else _state.update { it.copy(playlists = playlists) }
    }

    fun clear() {
        job?.cancel()
        _state.value = State(playlists = _state.value.playlists)
    }

    companion object {
        /** Un resultado como canción en línea (o la de la biblioteca si ya la tienes) */
        fun toTrack(e: RemoteEntry, owned: Track?): Track = owned ?: Links.canonical(e.url).let { url ->
            Track(
                id = Track.streamId(url),
                title = e.title,
                artist = e.uploader ?: "YouTube",
                durationMs = e.durationMs,
                file = "",
                cover = e.thumbnail,
                sourceUrl = url,
            )
        }
    }
}
