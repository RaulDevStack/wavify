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
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, "Atrás", tint = C.text,
                modifier = Modifier.clip(CircleShape).pressable(pressedScale = 0.85f, onClick = onBack).padding(12.dp),
            )
            Text("Ajustes", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            SectionTitle("Descargas")
            ToggleRow(app.settings.wifiOnly, Icons.Rounded.Wifi, "Solo con Wi-Fi", "Con datos móviles, las descargas esperan en cola a que haya Wi-Fi")
            ToggleRow(app.settings.clipboard, Icons.Rounded.ContentPaste, "Detectar enlaces copiados", "Al abrir la app, ofrece descargar el enlace que tengas copiado")

            SectionTitle("Reproducción")
            ToggleRow(app.settings.skipSilence, Icons.Rounded.GraphicEq, "Saltar silencios", "Se salta los silencios largos al principio, al final y dentro de las canciones")

            SectionTitle("Interfaz")
            ToggleRow(app.settings.fluid, Icons.Rounded.Animation, "Animaciones fluidas", "Muelles, deslizamientos y rebotes. Desactívalo para transiciones cortas y sobrias")
            ToggleRow(app.settings.haptics, Icons.Rounded.Vibration, "Vibración", "Un toque suave al cambiar de canción deslizando y en las pulsaciones largas")

            SectionTitle("Almacenamiento")
            InfoRow(
                Icons.Rounded.SdStorage, "Tu música",
                "${countLabel(tracks.size)} · ${playlists.size} ${if (playlists.size == 1) "lista" else "listas"}" + (storage?.let { " · ${formatBytes(it)}" } ?: ""),
            )
            InfoRow(
                Icons.Rounded.SystemUpdateAlt, "Actualizar el descargador",
                updating ?: "yt-dlp ${ytVersion ?: "…"} · se actualiza solo si YouTube cambia algo; tócalo para buscar ya una versión nueva",
            ) {
                if (updating == "Buscando actualización…") return@InfoRow
                updating = "Buscando actualización…"
                scope.launch {
                    updating = withContext(Dispatchers.IO) {
                        runCatching {
                            app.ytReady.await()
                            when (YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)) {
                                YoutubeDL.UpdateStatus.DONE -> "Actualizado a ${YoutubeDL.getInstance().versionName(context)}"
                                else -> "Ya tienes la última versión"
                            }
                        }.getOrElse { "No se pudo actualizar. Revisa la conexión." }
                    }
                    ytVersion = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().versionName(context) }.getOrNull() }
                }
            }

            SectionTitle("Acerca de")
            InfoRow(Icons.Rounded.Info, "Wavify $version", "Tu música, guardada solo en este móvil")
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
