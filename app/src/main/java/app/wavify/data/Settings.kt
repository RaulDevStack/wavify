package app.wavify.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Un ajuste sí/no guardado en SharedPreferences y observable desde la interfaz y los servicios */
class BoolPref(private val prefs: SharedPreferences, private val key: String, default: Boolean) {
    private val _flow = MutableStateFlow(prefs.getBoolean(key, default))
    val flow: StateFlow<Boolean> = _flow.asStateFlow()
    var value: Boolean
        get() = _flow.value
        set(v) {
            _flow.value = v
            prefs.edit().putBoolean(key, v).apply()
        }
}

/** Ajustes de la app (pantalla Ajustes) */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Idioma: Lang.SYSTEM, Lang.EN o Lang.ES */
    private val _language = MutableStateFlow(prefs.getString("language", "system") ?: "system")
    val language: StateFlow<String> = _language.asStateFlow()
    fun setLanguage(v: String) {
        _language.value = v
        prefs.edit().putString("language", v).apply()
    }

    /** Descargas: esperar a tener Wi-Fi (no gastar datos) */
    val wifiOnly = BoolPref(prefs, "wifiOnly", false)
    /** Ofrecer descargar el enlace copiado al abrir la app */
    val clipboard = BoolPref(prefs, "clipboard", true)
    /** Saltar los silencios del principio/final y dentro de las canciones */
    val skipSilence = BoolPref(prefs, "skipSilence", false)
    /** Animaciones con muelle y deslizamientos (si no, transiciones cortas y sobrias) */
    val fluid = BoolPref(prefs, "fluid", true)
    /** Carpeta de trabajo (música, portadas, listas, historial). null = aún sin elegir */
    var storagePath: String?
        get() = prefs.getString("storagePath", null)
        set(v) { prefs.edit().putString("storagePath", v).apply() }

    /** Vibración suave al pasar de canción deslizando, pulsaciones largas… */
    val haptics = BoolPref(prefs, "haptics", true)

    /** Búsquedas recientes (pestaña Buscar), la más nueva primero */
    private val _recent = MutableStateFlow(prefs.getString("recent", "").orEmpty().split('\n').filter { it.isNotBlank() })
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    fun addRecent(query: String) = setRecent((listOf(query.trim()) + _recent.value.filterNot { it.equals(query.trim(), ignoreCase = true) }).take(8))
    fun removeRecent(query: String) = setRecent(_recent.value - query)

    private fun setRecent(list: List<String>) {
        _recent.value = list
        prefs.edit().putString("recent", list.joinToString("\n")).apply()
    }
}
