package app.wavify.download

import app.wavify.tr
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.util.Log
import androidx.core.content.ContextCompat
import app.wavify.data.Library
import app.wavify.data.Settings
import app.wavify.data.Track
import app.wavify.data.Waveform
import app.wavify.data.songKey
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.util.UUID

enum class JobState { Queued, Reading, Downloading, Processing, Done, Duplicate, Failed }

data class DownloadJob(
    val id: String,
    val url: String,
    val state: JobState = JobState.Queued,
    val progress: Float = 0f,
    val title: String? = null,
    val artist: String? = null,
    val thumbnail: String? = null,
    val message: String? = null,
    val trackId: String? = null,
    /** Descarga de una lista: a qué lista de la app va, a qué tanda pertenece y su posición */
    val playlistId: String? = null,
    val batchId: String? = null,
    val batchTitle: String? = null,
    val order: Int = 0,
    /** Enlace original si tenía DRM y se está descargando una alternativa de YouTube */
    val altFrom: String? = null,
) {
    val finished get() = state == JobState.Done || state == JobState.Duplicate || state == JobState.Failed
}

/**
 * Cola de descargas con yt-dlp (empaquetado con Python y ffmpeg por youtubedl-android).
 *
 *   enlace → metadatos (-J) → ¿ya la tengo? → audio M4A → portada → forma de onda → biblioteca
 *
 * - 2 descargas a la vez como mucho.
 * - Fallos pasajeros (red, 429, 5xx…) → hasta 3 intentos con espera creciente.
 * - Si YouTube cambió algo (403, nsig…) → se actualiza yt-dlp una vez y se reintenta.
 * - Si falla a medias, se borran los restos.
 */
class Downloader(
    private val context: Context,
    private val library: Library,
    private val settings: Settings,
    private val ready: CompletableDeferred<Unit>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(2)
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()
    private var updatedYtDlp = false

    /** Añade un enlace. Devuelve un aviso para mostrar si no se añade (no es un enlace, ya está…). */
    fun add(raw: String): String? {
        val url = Links.extract(raw) ?: return tr("Eso no parece un enlace", "That doesn't look like a link")
        val canonical = Links.canonical(url)
        if (_jobs.value.any { !it.finished && Links.canonical(it.url) == canonical }) return tr("Ya se está descargando", "Already downloading")
        library.findDuplicate(canonical, null, null, null)?.let { return tr("«${it.title}» ya está en tu biblioteca", "“${it.title}” is already in your library") }

        val job = DownloadJob(id = UUID.randomUUID().toString(), url = url)
        _jobs.update { listOf(job) + it }
        startService()
        scope.launch { slots.withPermit { process(job.id) } }
        return null
    }

    fun retry(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id && it.state == JobState.Failed } ?: return
        set(job.id) { it.copy(state = JobState.Queued, progress = 0f, message = null) }
        startService()
        scope.launch { slots.withPermit { process(job.id) } }
    }

    fun cancel(id: String) {
        YoutubeDL.getInstance().destroyProcessById(id)
        set(id) { it.copy(state = JobState.Failed, message = tr("Cancelada", "Cancelled")) }
    }

    /**
     * Lee una lista (YouTube, SoundCloud, Bandcamp…) sin descargar nada: solo títulos y enlaces
     * (`--flat-playlist`: unos segundos aunque tenga cientos de canciones).
     */
    suspend fun readPlaylist(url: String): RemotePlaylist = withContext(Dispatchers.IO) {
        val o = flat(url)
        val entries = o.optJSONArray("entries") ?: throw NotAPlaylist()
        RemotePlaylist(
            title = Meta.clean(o.optString("title").ifBlank { tr("Lista importada", "Imported playlist") }),
            url = url,
            entries = parseEntries(entries),
        )
    }

    /**
     * Busca en YouTube sin API ni claves: yt-dlp lee la página de resultados como un navegador.
     * [playlists] = buscar listas en vez de canciones (filtro de YouTube «Listas de reproducción»).
     */
    suspend fun search(query: String, playlists: Boolean): List<RemoteEntry> = withContext(Dispatchers.IO) {
        val target = if (playlists) {
            "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, "UTF-8") + "&sp=EgIQAw%253D%253D"
        } else {
            "ytsearch25:$query"
        }
        val o = flat(target, "--playlist-end", "25")
        parseEntries(o.optJSONArray("entries") ?: return@withContext emptyList())
    }

    /** `yt-dlp -J --flat-playlist`: si YouTube cambió algo, actualiza yt-dlp una vez y reintenta */
    private suspend fun flat(url: String, vararg extra: String): JSONObject {
        ready.await()
        val request = YoutubeDLRequest(url).apply {
            addOption("-J")
            addOption("--flat-playlist")
            addOption("--no-warnings")
            extra.toList().chunked(2).forEach { (k, v) -> addOption(k, v) }
        }
        val out = try {
            YoutubeDL.getInstance().execute(request, "flat-" + UUID.randomUUID()).out
        } catch (e: Exception) {
            if (!needsUpdate(e.message.orEmpty()) || updatedYtDlp) throw IllegalStateException(explain(e.message.orEmpty()))
            updatedYtDlp = true
            runCatching { YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE) }
            YoutubeDL.getInstance().execute(request, "flat-" + UUID.randomUUID()).out
        }
        return JSONObject(out)
    }

    private fun parseEntries(entries: org.json.JSONArray): List<RemoteEntry> = (0 until entries.length()).mapNotNull { i ->
        val e = entries.optJSONObject(i) ?: return@mapNotNull null
        val link = e.optString("url").takeIf { it.startsWith("http") }
            ?: e.optString("webpage_url").takeIf { it.startsWith("http") }
            ?: e.optString("id").takeIf { it.isNotBlank() && e.optString("ie_key") == "Youtube" }?.let { "https://www.youtube.com/watch?v=$it" }
            ?: return@mapNotNull null
        val rawTitle = e.optString("title").ifBlank { tr("Sin título", "Untitled") }
        val unavailable = rawTitle.matches(Regex("""\[(private|deleted|unavailable).*\]""", RegexOption.IGNORE_CASE))
        val thumbs = e.optJSONArray("thumbnails")
        RemoteEntry(
            url = link,
            title = Meta.clean(rawTitle),
            uploader = (e.optString("channel").ifBlank { e.optString("uploader") })
                .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "").takeIf { it.isNotBlank() },
            durationMs = (e.optDouble("duration", 0.0).takeIf { !it.isNaN() } ?: 0.0).times(1000).toLong(),
            // En YouTube, mqdefault (16:9 sin bandas negras): se recorta bien a cuadrado
            thumbnail = Links.canonical(link).substringAfter("watch?v=", "").takeIf { it.isNotBlank() && "youtube.com" in link }?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
                ?: thumbs?.let { a ->
                val urls = (0 until a.length()).mapNotNull { k -> a.optJSONObject(k)?.optString("url")?.takeIf { u -> u.startsWith("http") } }
                urls.firstOrNull { "hqdefault" in it } ?: urls.lastOrNull()
            } ?: e.optString("thumbnail").takeIf { it.startsWith("http") },
            owned = library.findDuplicate(Links.canonical(link), null, null, null)?.id,
            unavailable = unavailable,
        )
    }

    /**
     * Descarga las canciones elegidas de una lista. Las que ya están en la biblioteca no se bajan
     * otra vez: solo se meten en la lista de destino. Devuelve cuántas se van a descargar.
     */
    fun addBatch(playlist: RemotePlaylist, chosen: List<RemoteEntry>, target: PlaylistTarget): Int {
        val pid = when (target) {
            is PlaylistTarget.New -> library.createPlaylist(target.name, sourceUrl = playlist.url).id
            is PlaylistTarget.Existing -> target.id
            PlaylistTarget.None -> null
        }
        val batch = UUID.randomUUID().toString()
        val active = _jobs.value.filterNot { it.finished }.mapTo(HashSet()) { Links.canonical(it.url) }
        val newJobs = mutableListOf<DownloadJob>()
        chosen.forEachIndexed { i, e ->
            val owned = e.owned ?: library.findDuplicate(Links.canonical(e.url), null, null, null)?.id
            if (owned != null) {
                if (pid != null) place(pid, batch, i, owned)
                return@forEachIndexed
            }
            if (!active.add(Links.canonical(e.url))) return@forEachIndexed // ya se está bajando
            newJobs += DownloadJob(
                id = UUID.randomUUID().toString(), url = e.url, title = e.title, artist = e.uploader, thumbnail = e.thumbnail,
                playlistId = pid, batchId = batch, batchTitle = playlist.title, order = i,
            )
        }
        if (newJobs.isEmpty()) return 0
        _jobs.update { newJobs + it }
        startService()
        newJobs.forEach { job -> scope.launch { slots.withPermit { process(job.id) } } }
        return newJobs.size
    }

    /** Orden de cada tanda: posición en la lista original → id de la canción ya resuelta */
    private val batchOrder = HashMap<String, java.util.TreeMap<Int, String>>()

    private fun place(playlistId: String, batch: String, order: Int, trackId: String) = synchronized(batchOrder) {
        val done = batchOrder.getOrPut(batch) { java.util.TreeMap() }
        done[order] = trackId
        library.placeInPlaylist(
            playlistId, trackId,
            after = done.lowerEntry(order)?.value,
            before = done.higherEntry(order)?.value,
        )
    }

    fun cancelBatch(batch: String) = _jobs.value.filter { it.batchId == batch && !it.finished }.forEach { cancel(it.id) }

    fun clearFinished() = _jobs.update { list -> list.filterNot { it.finished } }

    private fun set(id: String, change: (DownloadJob) -> DownloadJob) =
        _jobs.update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun job(id: String) = _jobs.value.first { it.id == id }

    private fun startService() {
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
    }

    // ------------------------------------------------------------------ proceso

    private fun cancelled(id: String) = job(id).let { it.state == JobState.Failed && it.message == tr("Cancelada", "Cancelled") }

    private fun onWifi(): Boolean = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false

    private suspend fun process(id: String) {
        if (cancelled(id)) return
        // Ajuste «Solo con Wi-Fi»: la descarga espera en cola hasta tener una red sin límite de datos
        if (settings.wifiOnly.value && !onWifi()) {
            set(id) { it.copy(message = tr("Esperando Wi-Fi…", "Waiting for Wi-Fi…")) }
            while (settings.wifiOnly.value && !onWifi()) {
                delay(4000)
                if (cancelled(id)) return
            }
            set(id) { it.copy(message = null) }
        }
        ready.await() // yt-dlp se prepara al abrir la app (la primera vez tarda unos segundos)
        for (attempt in 1..MAX_ATTEMPTS) {
            if (cancelled(id)) return
            try {
                runOnce(id)
                val j = job(id)
                if (j.playlistId != null && j.batchId != null && j.trackId != null) place(j.playlistId, j.batchId, j.order, j.trackId)
                return
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                Log.w(TAG, "Intento $attempt falló: $msg")
                if (job(id).message == tr("Cancelada", "Cancelled")) return
                // Con DRM (o de Spotify): se busca la misma canción en YouTube y se descarga esa
                if ((e is DrmException || "drm" in msg.lowercase()) && job(id).altFrom == null) {
                    val j = job(id)
                    val drm = e as? DrmException
                    val title = drm?.title ?: j.title
                    val artist = drm?.artist ?: j.artist
                    set(id) { it.copy(state = JobState.Reading, message = tr("Tiene DRM: buscando la canción en YouTube…", "Protected (DRM): looking for the song on YouTube…")) }
                    val alt = if (title.isNullOrBlank()) null else runCatching { findAlternative(title, artist, drm?.durationMs ?: 0) }.getOrNull()
                    if (alt == null) {
                        set(id) { it.copy(state = JobState.Failed, message = tr("Tiene DRM y no encontré la misma canción en YouTube.", "Protected (DRM) and the same song wasn't found on YouTube.")) }
                        return
                    }
                    Log.i(TAG, "DRM en ${j.url} → alternativa ${alt.url} («${alt.title}»)")
                    set(id) { it.copy(url = alt.url, altFrom = j.url, thumbnail = it.thumbnail ?: alt.thumbnail) }
                    continue
                }
                if (needsUpdate(msg) && !updatedYtDlp && attempt < MAX_ATTEMPTS) {
                    updatedYtDlp = true
                    set(id) { it.copy(state = JobState.Reading, message = tr("Actualizando yt-dlp y reintentando…", "Updating yt-dlp and retrying…")) }
                    runCatching { YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE) }
                    continue
                }
                if (isTransient(msg) && attempt < MAX_ATTEMPTS) {
                    set(id) { it.copy(message = tr("Fallo de conexión. Reintentando (${attempt + 1}/$MAX_ATTEMPTS)…", "Connection problem. Retrying (${attempt + 1}/$MAX_ATTEMPTS)…")) }
                    delay(2500L * attempt)
                    continue
                }
                set(id) { it.copy(state = JobState.Failed, message = explain(msg)) }
                return
            }
        }
    }

    private suspend fun runOnce(id: String) {
        val url = job(id).url
        val canonical = Links.canonical(url)

        val alt = job(id).altFrom != null
        // Spotify no se puede descargar (todo tiene DRM): se lee el título y se busca en YouTube
        if (!alt && Links.isSpotifyTrack(url)) throw spotifyMeta(id, url)

        // 1) Metadatos (aunque no haya formatos descargables: así sabemos título y artista si hay DRM)
        set(id) { it.copy(state = JobState.Reading, message = if (alt) tr("Versión de YouTube (el original tiene DRM)", "YouTube version (the original is DRM-protected)") else null) }
        val info = JSONObject(
            YoutubeDL.getInstance().execute(
                YoutubeDLRequest(url).apply {
                    addOption("-J")
                    addOption("--skip-download")
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--ignore-no-formats-error")
                },
                id,
            ).out,
        )
        val meta = Meta.from(info)
        set(id) { it.copy(title = meta.title, artist = meta.artist, thumbnail = meta.thumbnail) }
        if (!alt && hasDrm(info)) throw DrmException(meta.title, meta.artist, meta.durationMs)

        // 2) ¿Ya la tengo? (misma canción desde otro enlace)
        library.findDuplicate(canonical, meta.title, meta.artist, meta.durationMs)?.let { dup ->
            set(id) { it.copy(state = JobState.Duplicate, progress = 1f, trackId = dup.id, message = tr("Ya estaba en tu biblioteca", "Already in your library")) }
            return
        }

        // 3) Audio
        val trackId = UUID.randomUUID().toString()
        set(id) { it.copy(state = JobState.Downloading, progress = 0f) }
        var filePath: String? = null
        try {
            val response = YoutubeDL.getInstance().execute(
                YoutubeDLRequest(url).apply {
                    addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                    addOption("-x")
                    addOption("--audio-format", "m4a")
                    addOption("--audio-quality", "0")
                    // Título y artista dentro del archivo: se ven bien desde otros reproductores (carpeta Música/wavify)
                    addOption("--embed-metadata")
                    addOption("--no-playlist")
                    addOption("--no-mtime")
                    addOption("--no-warnings")
                    addOption("--retries", "5")
                    addOption("--fragment-retries", "5")
                    addOption("-o", "${library.musicDir.absolutePath}/$trackId.%(ext)s")
                    addOption("--print", "after_move:QFILE %(filepath)s")
                    addOption("--no-simulate")
                },
                id,
            ) { progress, _, _ ->
                set(id) { it.copy(progress = (progress / 100f).coerceIn(0f, 1f)) }
            }
            filePath = response.out.lineSequence().firstOrNull { it.startsWith("QFILE ") }?.removePrefix("QFILE ")?.trim()
                ?: library.musicDir.listFiles { f -> f.name.startsWith("$trackId.") && f.extension == "m4a" }?.firstOrNull()?.absolutePath
            val file = filePath?.let(::File)?.takeIf { it.exists() && it.length() > 0 }
                ?: throw IllegalStateException(tr("yt-dlp terminó pero no encuentro el archivo", "yt-dlp finished but the file is missing"))

            // 4) Portada y forma de onda
            set(id) { it.copy(state = JobState.Processing, progress = 1f) }
            val cover = meta.thumbnail?.let { downloadCover(it, File(library.coversDir, "$trackId.jpg")) }
            val waveform = Waveform.compute(file)

            library.add(
                Track(
                    id = trackId,
                    title = meta.title,
                    artist = meta.artist,
                    durationMs = meta.durationMs,
                    file = file.absolutePath,
                    cover = cover,
                    sourceUrl = canonical,
                    waveform = waveform,
                ),
            )
            set(id) { it.copy(state = JobState.Done, trackId = trackId, message = if (alt) tr("Lista · versión de YouTube (el original tenía DRM)", "Ready · YouTube version (the original was DRM-protected)") else null) }
        } catch (e: Exception) {
            // Restos a medias: .part, .webm antes de convertir, el m4a incompleto…
            library.musicDir.listFiles { f -> f.name.startsWith("$trackId.") }?.forEach { it.delete() }
            throw e
        }
    }

    /** ¿Todo el audio de esta página tiene DRM? (SoundCloud Go+, Apple Music, algunos de YouTube Music…) */
    private fun hasDrm(o: JSONObject): Boolean {
        if (o.optBoolean("has_drm")) return true
        val formats = o.optJSONArray("formats") ?: return false
        if (formats.length() == 0) return false
        return (0 until formats.length()).all { formats.optJSONObject(it)?.optBoolean("has_drm") == true }
    }

    /**
     * La misma canción en YouTube: se buscan «artista - título» y se puntúan los resultados
     * (título y artista parecidos, duración similar, sin versiones en directo, covers, remixes…).
     */
    private suspend fun findAlternative(title: String, artist: String?, durationMs: Long): RemoteEntry? {
        val query = listOfNotNull(artist?.takeIf { it.isNotBlank() && it != tr("Artista desconocido", "Unknown artist") && it != "Unknown artist" }, title).joinToString(" - ")
        val results = search(query, playlists = false).take(8)
        val t = songKey(title)
        val a = artist?.let(::songKey).orEmpty()
        val original = "$t $a"
        val bad = listOf("live", "en vivo", "directo", "cover", "remix", "karaoke", "8d", "sped up", "slowed", "nightcore", "reverb", "instrumental", "tutorial", "reaction")
        return results.filter { !it.unavailable }.map { e ->
            val et = songKey(e.title)
            val eu = e.uploader?.let(::songKey).orEmpty()
            var score = 0
            if (t.isNotBlank() && t in et) score += 3
            if (a.isNotBlank() && (a in et || a in eu || eu in a && eu.isNotBlank())) score += 2
            if ("official" in et || "audio" in et || "topic" in eu) score += 1
            bad.forEach { w -> if (w in et && w !in original) score -= 3 }
            if (durationMs > 0 && e.durationMs > 0) {
                val diff = kotlin.math.abs(e.durationMs - durationMs)
                score += when { diff <= 5_000 -> 3; diff <= 15_000 -> 1; diff <= 45_000 -> -1; else -> -6 }
            }
            e to score
        }.filter { it.second >= 3 }.maxByOrNull { it.second }?.first
    }

    /** Título, artista y duración de una canción de Spotify leyendo su página pública */
    private suspend fun spotifyMeta(id: String, url: String): DrmException = withContext(Dispatchers.IO) {
        val html = runCatching {
            (URL(url).openConnection() as java.net.HttpURLConnection).run {
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                connectTimeout = 10_000
                readTimeout = 10_000
                inputStream.bufferedReader().use { it.readText() }
            }
        }.getOrElse { throw IllegalStateException(tr("No se pudo leer la página de Spotify", "Couldn't read the Spotify page")) }
        fun meta(prop: String) = Regex("""<meta[^>]+(?:property|name)="$prop"[^>]+content="([^"]*)"""").find(html)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&#x27;", "'")?.replace("&quot;", "\"")
        val title = meta("og:title") ?: throw IllegalStateException(tr("No encuentro la canción en Spotify", "Couldn't find the song on Spotify"))
        // og:description: «Artista · Álbum · Canción · 2024»
        val artist = meta("og:description")?.split(" · ")?.firstOrNull()?.trim()
        val seconds = meta("music:duration")?.toLongOrNull() ?: 0
        set(id) { it.copy(title = title, artist = artist) }
        DrmException(title, artist, seconds * 1000)
    }

    private suspend fun downloadCover(url: String, dest: File): String? = withContext(Dispatchers.IO) {
        runCatching {
            URL(url).openStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
            dest.absolutePath
        }.getOrNull()
    }

    companion object {
        private const val TAG = "Downloader"
        private const val MAX_ATTEMPTS = 3

        fun isTransient(m: String): Boolean = listOf(
            "timed out", "connection reset", "connection refused", "temporary failure", "network is unreachable",
            "http error 429", "too many requests", "http error 500", "http error 502", "http error 503", "http error 504",
            "unable to download webpage", "remote end closed", "incomplete", "ssl",
        ).any { m.lowercase().contains(it) }

        fun needsUpdate(m: String): Boolean = listOf("http error 403", "unable to extract", "nsig", "signature", "player response")
            .any { m.lowercase().contains(it) }

        fun explain(m: String): String {
            val l = m.lowercase()
            return when {
                "drm" in l -> tr("Tiene DRM: no se puede descargar.", "Protected (DRM): it can't be downloaded.")
                "private video" in l -> tr("Es un vídeo privado.", "It's a private video.")
                "confirm your age" in l || "age-restricted" in l -> tr("Tiene restricción de edad.", "It's age-restricted.")
                "not a bot" in l || "sign in to confirm" in l -> tr("YouTube pide verificación anti-bots. Prueba más tarde.", "YouTube is asking for a bot check. Try again later.")
                "unavailable" in l || "not available" in l || "removed" in l -> tr("No está disponible (borrado o bloqueado en tu país).", "Not available (removed or blocked in your country).")
                "unsupported url" in l -> tr("Ese enlace no es de una página compatible.", "That link is not from a supported site.")
                isTransient(l) -> tr("Problema de conexión. Reintenta.", "Connection problem. Try again.")
                needsUpdate(l) -> tr("YouTube ha cambiado algo. Reintenta en un rato.", "YouTube changed something. Try again in a while.")
                else -> m.lineSequence().lastOrNull { it.isNotBlank() }?.removePrefix("ERROR: ")?.take(160) ?: tr("Error desconocido", "Unknown error")
            }
        }
    }
}

/** Título y artista "limpios" a partir de los metadatos de yt-dlp */
private data class Meta(val title: String, val artist: String, val durationMs: Long, val thumbnail: String?) {
    companion object {
        private val NOISE = Regex(
            """\s*[(\[]\s*(official\s*(music\s*)?(video|audio|lyric(s)?\s*video|visualizer)?|music\s*video|lyrics?(\s*video)?|letra|audio(\s*oficial)?|v[ií]deo\s*oficial|hd|hq|4k|mv|visuali[sz]er|explicit|official)\s*[)\]]""",
            RegexOption.IGNORE_CASE,
        )

        fun clean(s: String) = s.split(Regex("""\s+[|｜]\s+""")).first().replace(NOISE, "").replace(Regex("\\s{2,}"), " ").trim()

        fun from(o: JSONObject): Meta {
            val raw = o.optString("title").ifBlank { tr("Sin título", "Untitled") }
            var title = o.optString("track").takeIf { it.isNotBlank() }
            var artist = o.optJSONArray("artists")?.optString(0)?.takeIf { it.isNotBlank() }
                ?: o.optString("artist").takeIf { it.isNotBlank() }
                ?: o.optString("creator").takeIf { it.isNotBlank() }
            if (title == null || artist == null) {
                Regex("""^(.+?)\s+[-–—]\s+(.+)$""").find(clean(raw))?.let { m ->
                    artist = artist ?: m.groupValues[1].trim()
                    title = title ?: m.groupValues[2].trim()
                }
            }
            val channel = (o.optString("channel").ifBlank { o.optString("uploader") })
                .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""vevo$""", RegexOption.IGNORE_CASE), "")
                .trim()
            return Meta(
                title = clean(title ?: raw),
                artist = (artist ?: channel.ifBlank { tr("Artista desconocido", "Unknown artist") }).split(",").first().trim(),
                durationMs = (o.optDouble("duration", 0.0) * 1000).toLong(),
                thumbnail = o.optString("thumbnail").takeIf { it.startsWith("http") },
            )
        }
    }
}

/** Una canción de una lista remota, antes de descargarla */
data class RemoteEntry(
    val url: String,
    val title: String,
    val uploader: String?,
    val durationMs: Long,
    val thumbnail: String?,
    /** Id de la canción si ya está en la biblioteca */
    val owned: String?,
    /** Vídeo privado o borrado */
    val unavailable: Boolean,
)

data class RemotePlaylist(val title: String, val url: String, val entries: List<RemoteEntry>)

/** Dónde van las canciones de una lista descargada */
sealed interface PlaylistTarget {
    data class New(val name: String) : PlaylistTarget
    data class Existing(val id: String) : PlaylistTarget
    data object None : PlaylistTarget
}

/** La canción tiene DRM (o es de Spotify): con estos datos se busca la misma en YouTube */
class DrmException(val title: String, val artist: String?, val durationMs: Long) : Exception("DRM")

/** El enlace parecía una lista pero es una sola canción */
class NotAPlaylist : Exception(tr("Ese enlace no es una lista", "That link is not a playlist"))
