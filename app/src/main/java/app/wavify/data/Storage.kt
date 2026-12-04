package app.wavify.data

import app.wavify.tr
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings as AndroidSettings
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * La carpeta de trabajo de Wavify: música, portadas, listas e historial viven en una carpeta
 * normal del móvil (por defecto Música/wavify), no en el almacenamiento privado de la app.
 * Así, si desinstalas Wavify no se pierde nada; al reinstalarla y elegir la misma carpeta,
 * lo recuerda todo.
 *
 * Contenido de la carpeta:
 *   music/          audio (.m4a)
 *   covers/         portadas (.jpg, con .nomedia para que no salgan en la galería)
 *   library.json · playlists.json · listens.jsonl
 *
 * El motor de descargas escribe archivos con rutas normales, así que se usa el permiso
 * «Acceso a todos los archivos» (Android 11+) o el de almacenamiento (Android 8-10).
 */
object Storage {
    private const val TAG = "Storage"

    fun defaultRoot(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "wavify")

    fun hasPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Pantalla del sistema para dar «Acceso a todos los archivos» a Wavify (Android 11+) */
    fun permissionIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))

    /** Carpeta elegida con el selector del sistema → ruta normal (memoria interna o tarjeta SD) */
    fun fromTreeUri(uri: Uri): File? = runCatching {
        val id = DocumentsContract.getTreeDocumentId(uri) // «primary:Music/wavify» o «1234-5678:Musica»
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        val base = if (volume.equals("primary", ignoreCase = true)) Environment.getExternalStorageDirectory() else File("/storage/$volume")
        if (path.isBlank()) base else File(base, path)
    }.getOrNull()

    /** Dónde abrir el selector de carpetas: en Música */
    fun initialPickerUri(): Uri =
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${Environment.DIRECTORY_MUSIC}")

    /** Ruta para mostrar: «Música/wavify» en vez de /storage/emulated/0/Music/wavify */
    fun pretty(dir: File): String {
        val ext = Environment.getExternalStorageDirectory().absolutePath
        return dir.absolutePath.removePrefix(ext).trimStart('/').ifBlank { tr("Memoria interna", "Internal storage") }
            .let { if (app.wavify.Lang.isSpanish) it.replaceFirst(Regex("^Music(?=/|$)"), "Música") else it }
    }

    /** ¿Hay una biblioteca de Wavify en esa carpeta? (nº de canciones, o 0) */
    fun trackCount(dir: File): Int = runCatching {
        val f = File(dir, "library.json")
        if (f.exists()) JSONArray(f.readText()).length() else 0
    }.getOrDefault(0)

    fun hasData(dir: File) = File(dir, "library.json").exists()

    /** Prepara la carpeta: subcarpetas y .nomedia en las portadas. Devuelve false si no se puede escribir. */
    fun prepare(dir: File): Boolean = runCatching {
        File(dir, "music").mkdirs()
        File(dir, "covers").mkdirs()
        File(dir, "covers/.nomedia").let { if (!it.exists()) it.createNewFile() }
        val probe = File(dir, ".wavify-probe")
        probe.writeText("ok")
        probe.delete()
    }.onFailure { Log.w(TAG, "No se puede escribir en $dir", it) }.isSuccess

    /**
     * Lleva los datos de [from] a [to] y los une con lo que ya hubiera allí (por si eliges una
     * carpeta con una biblioteca anterior). Con [moveFiles] borra los originales al terminar.
     * [progress] recibe de 0 a 1.
     */
    fun migrate(from: File, to: File, moveFiles: Boolean, progress: (Float) -> Unit = {}) {
        if (from.canonicalPath == to.canonicalPath) return
        check(prepare(to)) { tr("No se puede escribir en ${pretty(to)}", "Can't write to ${pretty(to)}") }
        val files = listOf("music", "covers").flatMap { sub ->
            File(from, sub).listFiles().orEmpty().filter { it.isFile && it.name != ".nomedia" }.map { it to File(to, "$sub/${it.name}") }
        }
        files.forEachIndexed { i, (src, dst) ->
            if (!dst.exists() || dst.length() != src.length()) {
                val tmp = File(dst.parentFile, dst.name + ".part")
                src.copyTo(tmp, overwrite = true)
                if (!tmp.renameTo(dst)) { dst.delete(); tmp.renameTo(dst) }
            }
            progress((i + 1f) / (files.size + 3))
        }
        mergeJsonArray(File(from, "library.json"), File(to, "library.json")) { a, b ->
            if (a.optInt("playCount") >= b.optInt("playCount")) a else b
        }
        progress((files.size + 1f) / (files.size + 3))
        mergeJsonArray(File(from, "playlists.json"), File(to, "playlists.json")) { a, b ->
            // Misma lista en los dos sitios: se queda con todas sus canciones
            val ids = LinkedHashSet<String>()
            listOf(b, a).forEach { o -> o.optJSONArray("trackIds")?.let { arr -> for (k in 0 until arr.length()) ids += arr.getString(k) } }
            JSONObject(b.toString()).put("trackIds", JSONArray(ids.toList()))
        }
        mergeLines(File(from, "listens.jsonl"), File(to, "listens.jsonl"))
        progress(1f)
        if (moveFiles) {
            files.forEach { (src, _) -> src.delete() }
            listOf("library.json", "playlists.json", "listens.jsonl").forEach { File(from, it).delete() }
            listOf("music", "covers").forEach { sub -> File(from, "$sub/.nomedia").delete(); File(from, sub).delete() }
        }
    }

    /** Une dos listas JSON de objetos con «id» (lo de [into] gana salvo que [pick] diga otra cosa) */
    private fun mergeJsonArray(src: File, into: File, pick: (JSONObject, JSONObject) -> JSONObject) {
        if (!src.exists()) return
        val byId = LinkedHashMap<String, JSONObject>()
        fun read(f: File) = runCatching { JSONArray(f.readText()) }.getOrNull()
        read(src)?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { byId[it.optString("id")] = it } }
        read(into)?.let { a ->
            for (k in 0 until a.length()) a.optJSONObject(k)?.let { o ->
                val id = o.optString("id")
                byId[id] = byId[id]?.let { pick(it, o) } ?: o
            }
        }
        val tmp = File(into.parentFile, into.name + ".tmp")
        tmp.writeText(JSONArray(byId.values.toList()).toString())
        if (!tmp.renameTo(into)) { into.delete(); tmp.renameTo(into) }
    }

    /** Une dos historiales sin repetir líneas */
    private fun mergeLines(src: File, into: File) {
        if (!src.exists()) return
        val have = if (into.exists()) into.readLines().toHashSet() else HashSet()
        val extra = src.readLines().filter { it.isNotBlank() && it !in have }
        if (extra.isNotEmpty()) into.appendText(extra.joinToString("\n", postfix = "\n"))
    }
}
