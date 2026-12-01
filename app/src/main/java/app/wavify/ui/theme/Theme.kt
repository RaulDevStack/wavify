package app.wavify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Paleta de la app: casi negro azulado + un único azul de marca */
object C {
    val bg = Color(0xFF0B0C12)
    val surface = Color(0xFF161827)
    val surface2 = Color(0xFF1D2030)
    val line = Color(0xFF222433)
    val text = Color(0xFFECEEF6)
    val muted = Color(0xFF8B8FA6)
    val faint = Color(0xFF5A5E75)
    val accent = Color(0xFF3D5CFF) // azul de la marca
    val accentSoft = Color(0xFF151A33)
    val accentLine = Color(0xFF2C3A8A)
    val accentText = Color(0xFFA9B6FF)
    val waveRest = Color(0xFF3A3D52)
    val success = Color(0xFF5DCAA5)
    val danger = Color(0xFFFF6B8B)
}

@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.accent,
            onPrimary = Color.White,
            background = C.bg,
            onBackground = C.text,
            surface = C.surface,
            onSurface = C.text,
            surfaceVariant = C.surface2,
            onSurfaceVariant = C.muted,
            outline = C.line,
            error = C.danger,
        ),
        content = content,
    )
}
