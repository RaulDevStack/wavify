package app.wavify.data

import app.wavify.tr
import org.json.JSONArray
import org.json.JSONObject

/**
 * Una canción descargada. Todo vive en el almacenamiento privado de la app:
 * el audio en `files/music`, la portada en `files/covers`.
 *
 * `waveform`: picos de la forma de onda (0..255), calculados una sola vez al descargar.
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val file: String,
    val cover: String? = null,
    val sourceUrl: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0,
    val playCount: Int = 0,
    val waveform: List<Int>? = null,
) {
    /** Canción en línea (buscada, sin descargar): sin archivo, la portada es una URL */
    val isStream: Boolean get() = file.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("durationMs", durationMs)
        put("file", file)
        put("cover", cover)
        put("sourceUrl", sourceUrl)
        put("addedAt", addedAt)
        put("lastPlayedAt", lastPlayedAt)
        put("playCount", playCount)
        waveform?.let { put("waveform", JSONArray(it)) }
    }

    companion object {
        fun streamId(pageUrl: String) = "stream:" + pageUrl

        fun fromJson(o: JSONObject): Track = Track(
            id = o.getString("id"),
            title = o.optString("title", tr("Sin título", "Untitled")),
            artist = o.optString("artist", tr("Artista desconocido", "Unknown artist")),
            durationMs = o.optLong("durationMs"),
            file = o.getString("file"),
            cover = o.optString("cover").takeIf { it.isNotBlank() && it != "null" },
            sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() && it != "null" },
            addedAt = o.optLong("addedAt"),
            lastPlayedAt = o.optLong("lastPlayedAt"),
            playCount = o.optInt("playCount"),
            waveform = o.optJSONArray("waveform")?.let { a -> List(a.length()) { a.getInt(it) } },
        )
    }
}
