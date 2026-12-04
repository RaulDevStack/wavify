package app.wavify.ui

import app.wavify.tr
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wavify.WavifyApp
import app.wavify.data.Storage
import app.wavify.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Abre el selector de carpetas del sistema (empieza en Música) */
@Composable
fun rememberFolderPicker(onPicked: (File) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val dir = Storage.fromTreeUri(uri)
        if (dir == null) Toast.makeText(context, tr("No se puede usar esa carpeta", "That folder can't be used"), Toast.LENGTH_SHORT).show() else onPicked(dir)
    }
    return { launcher.launch(Storage.initialPickerUri()) }
}

/** Pide el permiso de almacenamiento: pantalla «Acceso a todos los archivos» (11+) o el permiso clásico */
@Composable
fun rememberStoragePermission(onResult: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onResult() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult() }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) settings.launch(Storage.permissionIntent(context))
        else legacy.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}

/**
 * Bienvenida: elegir la carpeta de trabajo. Aparece la primera vez, al actualizar desde una
 * versión que guardaba todo dentro de la app (y entonces lo mueve solo) o si se retiró el permiso.
 */
@Composable
fun StorageSetupScreen(app: WavifyApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val migrating by app.migration.collectAsStateWithLifecycle()
    var dir by remember { mutableStateOf(app.settings.storagePath?.let(::File) ?: Storage.defaultRoot()) }
    var granted by remember { mutableStateOf(Storage.hasPermission(context)) }
    var found by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        granted = Storage.hasPermission(context)
        found = if (granted) Storage.trackCount(dir) else 0
    }
    LifecycleResumeEffect(dir) {
        refresh()
        onPauseOrDispose { }
    }
    val pick = rememberFolderPicker { dir = it; refresh() }
    val askPermission = rememberStoragePermission { refresh() }
    // Lo que hay ahora dentro de la app (versiones anteriores) y se moverá a la carpeta
    val local = if (app.library.root == context.filesDir) tracks.size else 0

    Column(
        Modifier.fillMaxSize().background(C.bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        Wordmark(size = 30)
        Text(tr("Elige dónde guardar tu música", "Choose where to keep your music"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp, modifier = Modifier.padding(top = 24.dp))
        Text(
            tr("Wavify guarda tus canciones, portadas, listas y estadísticas en una carpeta de tu móvil. Si algún día desinstalas la app, todo seguirá ahí: al reinstalarla, elige la misma carpeta y lo recordará todo.", "Wavify keeps your songs, covers, playlists and stats in a folder on your phone. If you ever uninstall the app, everything stays there: reinstall it, choose the same folder and it will remember it all."),
            color = C.muted, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 10.dp),
        )

        // Carpeta elegida
        Row(
            Modifier.padding(top = 28.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface)
                .pressable(pressedScale = 0.98f, enabled = migrating == null, onClick = pick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Folder, null, tint = C.accentText)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(Storage.pretty(dir), color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(if (dir == Storage.defaultRoot()) tr("Carpeta recomendada", "Recommended folder") else tr("Carpeta elegida", "Chosen folder"), color = C.muted, fontSize = 13.sp)
            }
            Text(tr("Cambiar", "Change"), color = C.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }

        // Qué va a pasar
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (found > 0) Note(tr("Hay una biblioteca de Wavify en esta carpeta: ${countLabel(found)}. Se recuperará.", "There's a Wavify library in this folder: ${countLabel(found)}. It will be restored."))
            if (local > 0) Note(tr("Tus ${countLabel(local)} actuales se moverán a esta carpeta.", "Your current ${countLabel(local)} will be moved to this folder."))
            if (!granted) Text(
                tr("Android te pedirá el permiso «Acceso a todos los archivos». Es necesario para que Wavify pueda guardar en una carpeta normal de tu móvil.", "Android will ask for the “All files access” permission. Wavify needs it to save to a regular folder on your phone."),
                color = C.faint, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }

        error?.let { Text(it, color = C.danger, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp)) }

        Spacer(Modifier.height(32.dp))
        migrating?.let { p ->
            Text(tr("Moviendo tu música… ${(p * 100).toInt()} %", "Moving your music… ${(p * 100).toInt()} %"), color = C.muted, fontSize = 14.sp)
            LinearProgressIndicator(progress = { p }, color = C.accent, trackColor = C.line, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp))
        } ?: PillButton(
            when {
                !granted -> tr("Dar permiso", "Grant permission")
                local > 0 -> tr("Mover mi música y empezar", "Move my music and start")
                found > 0 -> tr("Recuperar mi biblioteca", "Restore my library")
                else -> tr("Empezar", "Start")
            },
            Modifier.fillMaxWidth().padding(bottom = 24.dp),
        ) {
            error = null
            if (!granted) askPermission()
            else scope.launch {
                runCatching { app.useStorage(dir) }.onFailure { error = it.message ?: tr("No se pudo usar esa carpeta", "That folder couldn't be used") }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.CheckCircle, null, tint = C.success, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = C.text, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** Ajustes → cambiar de carpeta: confirma, mueve todo y avisa */
@Composable
fun MoveStorageDialog(app: WavifyApp, target: File, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val migrating by app.migration.collectAsStateWithLifecycle()
    var found by remember { mutableStateOf<Int?>(null) }
    androidx.compose.runtime.LaunchedEffect(target) { found = withContext(Dispatchers.IO) { Storage.trackCount(target) } }
    AlertDialog(
        onDismissRequest = { if (migrating == null) onDone() },
        title = { Text(if (migrating != null) tr("Moviendo tu música…", "Moving your music…") else tr("¿Mover tu música a ${Storage.pretty(target)}?", "Move your music to ${Storage.pretty(target)}?")) },
        text = {
            Column {
                migrating?.let { p ->
                    LinearProgressIndicator(progress = { p }, color = C.accent, trackColor = C.line, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text("${(p * 100).toInt()} %", color = C.muted, modifier = Modifier.padding(top = 8.dp))
                } ?: Text(
                    buildString {
                        append(tr("Se moverán todas tus canciones, portadas, listas y estadísticas. La música que esté sonando se detendrá.", "All your songs, covers, playlists and stats will be moved. Whatever is playing will stop."))
                        if ((found ?: 0) > 0) append(tr(" En esa carpeta ya hay una biblioteca (${countLabel(found!!)}): se unirá con la tuya.", " That folder already has a library (${countLabel(found!!)}): it will be merged with yours."))
                    },
                    color = C.muted,
                )
            }
        },
        confirmButton = {
            if (migrating == null) TextButton(onClick = {
                scope.launch {
                    runCatching { app.useStorage(target) }
                        .onSuccess { Toast.makeText(context, tr("Tu música está ahora en ${Storage.pretty(target)}", "Your music is now in ${Storage.pretty(target)}"), Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: tr("No se pudo mover", "Couldn't move it"), Toast.LENGTH_LONG).show() }
                    onDone()
                }
            }) { Text(tr("Mover", "Move")) }
        },
        dismissButton = { if (migrating == null) TextButton(onClick = onDone) { Text(tr("Cancelar", "Cancel")) } },
        containerColor = C.surface,
    )
}
