package app.wavify

import java.util.Locale

/**
 * Idioma de la interfaz: solo español e inglés.
 * - Ajuste «Sistema»: español si el móvil está en español; en cualquier otro idioma, inglés.
 * - Ajustes «English» / «Español»: fijo.
 *
 * Los textos llevan sus dos versiones junto al código: `tr("Descargar", "Download")`.
 * Al cambiar el idioma en Ajustes, la pantalla se vuelve a crear con los textos nuevos.
 */
object Lang {
    const val SYSTEM = "system"
    const val EN = "en"
    const val ES = "es"

    @Volatile
    var isSpanish: Boolean = false
        private set

    fun apply(setting: String) {
        isSpanish = when (setting) {
            ES -> true
            EN -> false
            else -> Locale.getDefault().language == "es"
        }
    }
}

/** El texto en el idioma actual */
fun tr(es: String, en: String): String = if (Lang.isSpanish) es else en
