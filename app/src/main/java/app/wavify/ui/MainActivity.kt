package app.wavify.ui

import app.wavify.tr
import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import app.wavify.Lang
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.wavify.WavifyApp
import app.wavify.download.LinkKind
import app.wavify.download.Links
import app.wavify.ui.theme.MusicTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val app get() = application as WavifyApp
    private val tab = MutableStateFlow(Tab.Home)
    /** Enlaces del portapapeles ya ofrecidos (no insistir con el mismo) */
    private val offered = mutableSetOf<String>()

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 13+: sin este permiso no se ven la notificación del reproductor ni la de descargas
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        handle(intent)
        // Al cambiar el idioma en Ajustes, se vuelve a crear la pantalla con los textos nuevos
        lifecycleScope.launch {
            app.settings.language.drop(1).collect {
                Lang.apply(it)
                recreate()
            }
        }
        setContent {
            MusicTheme { AppRoot(app, tab) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** «Compartir → Wavify» desde YouTube/SoundCloud/navegador, o la notificación de descargas */
    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_TAB)?.let { if (it == "downloads") tab.value = Tab.Downloads }
        if (intent.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            val url = Links.extract(text)
            val problem = app.submitLink(text.orEmpty())
            tab.value = Tab.Downloads
            // Las listas abren su propia hoja; las canciones avisan con un toast
            if (problem != null || url == null || (Links.kind(url) == LinkKind.Single && !Links.isShort(url))) {
                Toast.makeText(this, problem ?: tr("Descargando…", "Downloading…"), Toast.LENGTH_SHORT).show()
            }
            Links.extract(text)?.let(offered::add)
            intent.action = null // que no se repita al girar la pantalla
        }
    }

    /**
     * Al volver a la app, si hay un enlace compatible copiado, se ofrece descargarlo.
     * (Android solo deja leer el portapapeles con la ventana enfocada: por eso aquí.)
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !app.settings.clipboard.value) return
        val clip = getSystemService(ClipboardManager::class.java)?.primaryClip ?: return
        val text = clip.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        val url = Links.extract(text) ?: return
        if (!Links.isSupported(url) || url in offered) return
        if (app.library.findDuplicate(Links.canonical(url), null, null, null) != null) return
        offered += url
        app.clipboardLink.value = url
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
