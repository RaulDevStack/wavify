package app.wavify.data

import app.wavify.tr
import org.json.JSONArray
import org.json.JSONObject

/** Una lista de reproducción: solo guarda los ids de las canciones, en orden. */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    /** Enlace de la lista original si se importó de YouTube/SoundCloud */
    val sourceUrl: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("trackIds", JSONArray(trackIds))
        put("createdAt", createdAt)
        put("sourceUrl", sourceUrl)
    }

    companion object {
        fun fromJson(o: JSONObject) = Playlist(
            id = o.getString("id"),
            name = o.optString("name", tr("Lista", "Playlist")),
            trackIds = o.optJSONArray("trackIds")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            createdAt = o.optLong("createdAt"),
            sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}
