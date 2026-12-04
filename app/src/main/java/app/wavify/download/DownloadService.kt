package app.wavify.download

import app.wavify.tr
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.wavify.WavifyApp
import app.wavify.R
import app.wavify.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano mientras hay descargas: Android no mata la app aunque la cierres
 * (por ejemplo, al compartir desde YouTube y volver a YouTube). Se para solo al terminar.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!started) {
            started = true
            ensureChannel()
            ServiceCompat.startForeground(this, NOTIFICATION_ID, build(0, 0, null), type())
            scope.launch {
                (application as WavifyApp).downloader.jobs.collectLatest { jobs ->
                    val active = jobs.filterNot { it.finished }
                    if (active.isEmpty()) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }
                    val current = active.firstOrNull { it.state == JobState.Downloading }
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, build(active.size, ((current?.progress ?: 0f) * 100).toInt(), current?.title))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun type() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

    private fun build(count: Int, percent: Int, title: String?) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle(if (count <= 1) tr("Descargando", "Downloading") else tr("Descargando $count canciones", "Downloading $count songs"))
        .setContentText(title ?: tr("Preparando…", "Preparing…"))
        .setProgress(100, percent, percent == 0)
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "downloads"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .build()

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Descargas", "Downloads"), NotificationManager.IMPORTANCE_LOW))
        }
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 42
    }
}
