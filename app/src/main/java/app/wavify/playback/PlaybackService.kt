package app.wavify.playback

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.wavify.WavifyApp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * El reproductor vive aquí, no en la pantalla: sigue sonando con la app cerrada y Media3 se
 * encarga solo de la notificación, la pantalla de bloqueo, los auriculares y el Bluetooth.
 * Reproduce archivos del móvil y canciones en línea (ver [Streams]).
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = MainScope()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as WavifyApp
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        // stream://play?u=… → dirección real del audio, resuelta con yt-dlp al cargarla
        val resolving = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            if (spec.uri.scheme != Streams.SCHEME) return@Factory spec
            val page = spec.uri.getQueryParameter("u") ?: return@Factory spec
            val r = Streams.resolve(app, page)
            spec.withUri(Uri.parse(r.url)).withAdditionalHeaders(r.headers)
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true, // pausa si entra una llamada u otra app reproduce audio
            )
            .setHandleAudioBecomingNoisy(true) // pausa al desconectar los auriculares
            .build()
        // Si una canción falla (sin conexión, vídeo bloqueado…), salta a la siguiente
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Log.w("Playback", "Error al reproducir", error)
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })
        session = MediaSession.Builder(this, player).build()
        // Ajuste «Saltar silencios»
        scope.launch { app.settings.skipSilence.flow.collect { player.skipSilenceEnabled = it } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Si quitas la app de recientes sin nada sonando, el servicio se cierra */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
