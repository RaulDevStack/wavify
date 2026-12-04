package app.wavify.download

import android.net.Uri

/** Qué es un enlace: una canción, una lista entera, o una canción abierta dentro de una lista */
enum class LinkKind { Single, Playlist, SongInPlaylist }

/** Utilidades para enlaces compartidos o pegados */
object Links {
    private val URL = Regex("""https?://[^\s<>"']+""")

    /** El primer enlace dentro de un texto ("Mira esto: https://youtu.be/xyz" → el enlace) */
    fun extract(text: String?): String? = text?.let { URL.find(it)?.value?.trimEnd('.', ',', ')', ']') }

    /** ¿Es de una fuente que sabemos descargar? */
    fun isSupported(url: String): Boolean {
        val host = host(url) ?: return false
        return SUPPORTED.any { host == it || host.endsWith(".$it") }
    }

    /**
     * - YouTube: `playlist?list=…` → lista · `watch?v=…&list=…` → canción dentro de una lista
     *   (las «Mix» automáticas, `list=RD…`, son infinitas: se tratan como canción suelta).
     * - SoundCloud: `/artista/sets/…` y la página de un artista → lista.
     * - Bandcamp: `/album/…` → lista.
     */
    fun kind(url: String): LinkKind {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return LinkKind.Single
        val host = host(url) ?: return LinkKind.Single
        val segs = uri.pathSegments.orEmpty()
        return when {
            host.endsWith("youtube.com") || host == "youtu.be" -> {
                val list = uri.getQueryParameter("list")
                val hasVideo = host == "youtu.be" || uri.getQueryParameter("v") != null || uri.path?.startsWith("/shorts/") == true
                when {
                    list.isNullOrBlank() -> LinkKind.Single
                    list.startsWith("RD") -> if (hasVideo) LinkKind.Single else LinkKind.Playlist
                    hasVideo -> LinkKind.SongInPlaylist
                    else -> LinkKind.Playlist
                }
            }
            host in SHORTENERS -> LinkKind.Single
            host.endsWith("soundcloud.com") -> when {
                "sets" in segs -> LinkKind.Playlist
                segs.size == 1 -> LinkKind.Playlist
                segs.size == 2 && segs[1] in listOf("tracks", "popular-tracks", "albums", "likes", "reposts") -> LinkKind.Playlist
                else -> LinkKind.Single
            }
            host.endsWith("bandcamp.com") -> if (segs.firstOrNull() == "album") LinkKind.Playlist else LinkKind.Single
            else -> LinkKind.Single
        }
    }

    /** Acortadores que usan las apps al compartir: no dicen si es canción o lista hasta abrirlos */
    private val SHORTENERS = listOf("on.soundcloud.com", "soundcloud.app.goo.gl", "spotify.link", "spotify.app.link")

    fun isShort(url: String): Boolean = host(url) in SHORTENERS

    /**
     * Sigue las redirecciones de un enlace acortado hasta la dirección real
     * (on.soundcloud.com/AbC → soundcloud.com/artista/cancion). Bloquea: llamar fuera del hilo principal.
     */
    fun resolve(url: String): String {
        var current = url
        repeat(6) {
            val conn = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130 Mobile Safari/537.36")
            }
            try {
                val code = conn.responseCode
                val next = conn.getHeaderField("Location")
                if (code !in 300..399 || next.isNullOrBlank()) return current
                current = java.net.URL(java.net.URL(current), next).toString()
                if (!isShort(current)) return current
            } finally {
                conn.disconnect()
            }
        }
        return current
    }

    /** Canción de Spotify (open.spotify.com/track/… o /intl-es/track/…) */
    fun isSpotifyTrack(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        return host(url) == "open.spotify.com" && "track" in uri.pathSegments.orEmpty()
    }

    /** De `watch?v=X&list=Y` saca solo la lista: `playlist?list=Y` */
    fun playlistOnly(url: String): String {
        val list = runCatching { Uri.parse(url).getQueryParameter("list") }.getOrNull() ?: return url
        return "https://www.youtube.com/playlist?list=$list"
    }

    /**
     * Forma canónica para detectar duplicados: el mismo vídeo de YouTube puede llegar como
     * youtu.be/ID, m.youtube.com/watch?v=ID&t=30, music.youtube.com/…, shorts/ID…
     */
    fun canonical(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url.trim()
        val host = host(url) ?: return url.trim()
        val youtubeId = when {
            host == "youtu.be" -> uri.pathSegments.firstOrNull()
            host.endsWith("youtube.com") && uri.path?.startsWith("/shorts/") == true -> uri.pathSegments.getOrNull(1)
            host.endsWith("youtube.com") -> uri.getQueryParameter("v")
            else -> null
        }
        if (youtubeId != null) return "https://www.youtube.com/watch?v=$youtubeId"
        // Resto: sin parámetros de seguimiento ni barra final
        return "https://$host${uri.path?.trimEnd('/') ?: ""}"
    }

    private fun host(url: String) = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull()
        ?.removePrefix("www.")?.removePrefix("m.")

    private val SUPPORTED = listOf("youtube.com", "youtu.be", "soundcloud.com", "bandcamp.com", "vimeo.com", "mixcloud.com", "open.spotify.com")
}
