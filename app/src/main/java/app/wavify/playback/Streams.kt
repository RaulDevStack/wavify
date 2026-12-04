package app.wavify.playback

import app.wavify.tr
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import app.wavify.WavifyApp
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Escuchar sin descargar. Las canciones en línea van a la cola con una dirección propia
 * (`stream://play?u=<enlace de YouTube>`) y el reproductor la cambia por la del audio real
 * justo cuando la va a cargar (ResolvingDataSource en PlaybackService).
 *
 * Resolver una canción con yt-dlp tarda varios segundos, así que se adelanta trabajo:
 * los primeros resultados de cada búsqueda y la siguiente de la cola se resuelven en segundo
 * plano ([prefetch]); al tocarlas, la dirección ya está en caché y suenan casi al instante.
 */
object Streams {
    const val SCHEME = "stream"

    data class Resolved(val url: String, val headers: Map<String, String>, val at: Long)

    private val cache = ConcurrentHashMap<String, Resolved>()
    /** Un candado por canción: si el reproductor la pide mientras se adelanta, espera a ese resultado */
    private val locks = ConcurrentHashMap<String, Any>()
    /** Las direcciones de YouTube caducan a las ~6 h; renovamos antes */
    private const val TTL = 3 * 60 * 60 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchSlots = Semaphore(2)

    fun uriFor(pageUrl: String): Uri = Uri.Builder().scheme(SCHEME).authority("play").appendQueryParameter("u", pageUrl).build()

    private fun cached(pageUrl: String) = cache[pageUrl]?.takeIf { System.currentTimeMillis() - it.at < TTL }

    /** Resolver en segundo plano (sin bloquear) para que suene al instante cuando se pida */
    fun prefetch(app: WavifyApp, pageUrls: List<String>) {
        pageUrls.filter { cached(it) == null }.forEach { url ->
            scope.launch { prefetchSlots.withPermit { runCatching { resolve(app, url) }.onFailure { Log.w("Streams", "No se pudo adelantar $url: ${it.message?.takeLast(400)}") } } }
        }
    }

    private fun extract(app: WavifyApp, pageUrl: String, args: String): String {
        val out = YoutubeDL.getInstance().execute(
            YoutubeDLRequest(pageUrl).apply {
                addOption("-J")
                addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--extractor-args", args)
                addOption("--cache-dir", java.io.File(app.cacheDir, "yt-dlp").absolutePath)
            },
            "stream-" + UUID.randomUUID(),
        ).out
        val o = JSONObject(out)
        val fmt = o.optJSONArray("requested_formats")?.optJSONObject(0) ?: o
        check(fmt.optString("url").startsWith("http")) { tr("Sin audio", "No audio") }
        return out
    }

    /** Se llama en el hilo de carga del reproductor: puede bloquear unos segundos */
    fun resolve(app: WavifyApp, pageUrl: String): Resolved {
        cached(pageUrl)?.let { return it }
        synchronized(locks.getOrPut(pageUrl) { Any() }) {
            cached(pageUrl)?.let { return it }
            val t0 = SystemClock.elapsedRealtime()
            runBlocking { app.ytReady.await() }
            // Primero un cliente de YouTube que da el audio sin descifrar firmas (mucho más rápido en el móvil);
            // si no sirve para esa canción, el modo normal de yt-dlp
            // Clientes por defecto de yt-dlp (otros más rápidos dan 403 a partir del primer MB sin token).
            // La caché guarda el descifrado del reproductor de YouTube entre canciones.
            val out = extract(app, pageUrl, "youtube:skip=hls,dash,translated_subs")
            val o = JSONObject(out)
            // Con un solo formato elegido, yt-dlp pone su dirección arriba del todo
            val fmt = o.optJSONArray("requested_formats")?.optJSONObject(0) ?: o
            val url = fmt.optString("url").takeIf { it.startsWith("http") } ?: throw IllegalStateException(tr("Sin audio", "No audio"))
            val headers = fmt.optJSONObject("http_headers") ?: o.optJSONObject("http_headers")
            val map = headers?.keys()?.asSequence()?.associateWith { headers.getString(it) } ?: emptyMap()
            Log.d("Streams", "Resuelto en ${SystemClock.elapsedRealtime() - t0} ms: $pageUrl")
            return Resolved(url, map, System.currentTimeMillis()).also { cache[pageUrl] = it }
        }
    }
}
