package app.wavify.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.BoolPref
import app.wavify.tr
import app.wavify.Lang
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import app.wavify.data.Storage
import app.wavify.ui.theme.C
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(app: WavifyApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    var storage by remember { mutableStateOf<Long?>(null) }
    var ytVersion by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tracks.size) { storage = withContext(Dispatchers.IO) { app.library.storageBytes() } }
    LaunchedEffect(Unit) {
        ytVersion = withContext(Dispatchers.IO) { runCatching { app.ytReady.await(); YoutubeDL.getInstance().versionName(context) }.getOrNull() }
    }
    var moveTo by remember { mutableStateOf<java.io.File?>(null) }
    val pickFolder = rememberFolderPicker { dir -> if (dir.absolutePath != app.library.root.absolutePath) moveTo = dir }
    moveTo?.let { dir -> MoveStorageDialog(app, dir) { moveTo = null } }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, tr("Atrás", "Back"), tint = C.text,
                modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f, onClick = onBack).padding(12.dp),
            )
            Text(tr("Ajustes", "Settings"), color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            SectionTitle(tr("Descargas", "Downloads"))
            ToggleRow(app.settings.wifiOnly, Icons.Rounded.Wifi, tr("Solo con Wi-Fi", "Wi-Fi only"), tr("Con datos móviles, las descargas esperan en cola a que haya Wi-Fi", "On mobile data, downloads wait in the queue until there's Wi-Fi"))
            ToggleRow(app.settings.clipboard, Icons.Rounded.ContentPaste, tr("Detectar enlaces copiados", "Detect copied links"), tr("Al abrir la app, ofrece descargar el enlace que tengas copiado", "When you open the app, offers to download the link you copied"))

            SectionTitle(tr("Reproducción", "Playback"))
            ToggleRow(app.settings.skipSilence, Icons.Rounded.GraphicEq, tr("Saltar silencios", "Skip silence"), tr("Se salta los silencios largos al principio, al final y dentro de las canciones", "Skips long silences at the start, the end and inside songs"))

            SectionTitle(tr("Interfaz", "Interface"))
            LanguageRow(app)
            ToggleRow(app.settings.fluid, Icons.Rounded.Animation, tr("Animaciones fluidas", "Fluid animations"), tr("Muelles, deslizamientos y rebotes. Desactívalo para transiciones cortas y sobrias", "Springs, slides and bounces. Turn it off for short, plain transitions"))
            ToggleRow(app.settings.haptics, Icons.Rounded.Vibration, tr("Vibración", "Vibration"), tr("Un toque suave al cambiar de canción deslizando y en las pulsaciones largas", "A light tap when swiping to another song and on long presses"))

            SectionTitle(tr("Almacenamiento", "Storage"))
            InfoRow(
                Icons.Rounded.Folder, tr("Carpeta de Wavify", "Wavify folder"),
                tr("${Storage.pretty(app.library.root)} · tus canciones, listas y estadísticas se guardan aquí y no se borran al desinstalar. Tócalo para cambiarla", "${Storage.pretty(app.library.root)} · your songs, playlists and stats are stored here and are kept if you uninstall. Tap to change it"),
                onClick = {
                    if (app.downloader.jobs.value.any { !it.finished }) {
                        android.widget.Toast.makeText(context, tr("Espera a que terminen las descargas", "Wait for the downloads to finish"), android.widget.Toast.LENGTH_SHORT).show()
                    } else pickFolder()
                },
            )
            InfoRow(
                Icons.Rounded.SdStorage, tr("Tu música", "Your music"),
                "${countLabel(tracks.size)} · ${playlists.size} ${if (playlists.size == 1) tr("lista", "playlist") else tr("listas", "playlists")}" + (storage?.let { " · ${formatBytes(it)}" } ?: ""),
            )
            InfoRow(
                Icons.Rounded.SystemUpdateAlt, tr("Actualizar el descargador", "Update the downloader"),
                updating ?: tr("yt-dlp ${ytVersion ?: "…"} · se actualiza solo si YouTube cambia algo; tócalo para buscar ya una versión nueva", "yt-dlp ${ytVersion ?: "…"} · updates itself when YouTube changes something; tap to check for a new version now"),
            ) {
                if (updating == tr("Buscando actualización…", "Checking for updates…")) return@InfoRow
                updating = tr("Buscando actualización…", "Checking for updates…")
                scope.launch {
                    updating = withContext(Dispatchers.IO) {
                        runCatching {
                            app.ytReady.await()
                            when (YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)) {
                                YoutubeDL.UpdateStatus.DONE -> tr("Actualizado a ${YoutubeDL.getInstance().versionName(context)}", "Updated to ${YoutubeDL.getInstance().versionName(context)}")
                                else -> tr("Ya tienes la última versión", "You already have the latest version")
                            }
                        }.getOrElse { tr("No se pudo actualizar. Revisa la conexión.", "Couldn't update. Check your connection.") }
                    }
                    ytVersion = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().versionName(context) }.getOrNull() }
                }
            }

            SectionTitle(tr("Acerca de", "About"))
            InfoRow(Icons.Rounded.Info, "Wavify $version", tr("Tu música, guardada solo en este móvil", "Your music, stored only on this phone"))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ToggleRow(pref: BoolPref, icon: ImageVector, title: String, subtitle: String) {
    val on by pref.flow.collectAsStateWithLifecycle()
    val tick = LocalTick.current
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .pressable(pressedScale = 0.98f) { pref.value = !on; tick() }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (on) C.accent else C.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = 15.sp)
            Text(subtitle, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = on,
            onCheckedChange = { pref.value = it; tick() },
            colors = SwitchDefaults.colors(
                checkedTrackColor = C.accent, checkedThumbColor = Color.White,
                uncheckedTrackColor = C.surface2, uncheckedThumbColor = C.muted, uncheckedBorderColor = C.line,
            ),
        )
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, subtitle: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = C.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = 15.sp)
            Text(subtitle, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

private fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
    else -> "%.0f KB".format(b / 1024.0)
}

/** Idioma: Sistema · English · Español */
@Composable
private fun LanguageRow(app: WavifyApp) {
    val current by app.settings.language.collectAsStateWithLifecycle()
    val tick = LocalTick.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Translate, null, tint = C.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Idioma", "Language"), color = C.text, fontSize = 15.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                listOf(Lang.SYSTEM to tr("Sistema", "System"), Lang.EN to "English", Lang.ES to "Español").forEach { (code, label) ->
                    val on = current == code
                    Text(
                        label,
                        color = if (on) Color.White else C.text,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                            .then(if (on) Modifier.background(C.accent) else Modifier.border(1.dp, C.line, androidx.compose.foundation.shape.RoundedCornerShape(50)))
                            .pressable(pressedScale = 0.93f) { if (!on) { tick(); app.settings.setLanguage(code) } }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}
