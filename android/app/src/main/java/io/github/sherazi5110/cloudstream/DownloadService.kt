package io.github.sherazi5110.cloudstream

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps the app alive while downloads run (the work itself is in [Downloads]) and shows their
 * progress in a notification. It stops by itself when nothing is left to download.
 */
class DownloadService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var off: (() -> Unit)? = null
    private var pending = false
    /** Android ended the service's time ([onTimeout]): no more notification updates from it. */
    private var ended = false
    /**
     * A foreground service keeps the app alive but not the processor awake or Wi-Fi at full speed: with the screen off
     * (or a TV dimmed) Wi-Fi went to power saving and downloads slowed to a crawl. Held while the service runs.
     */
    private var wake: android.os.PowerManager.WakeLock? = null
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    private fun hold() = runCatching {
        wake = getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "StreamGoat:downloads").apply { setReferenceCounted(false); acquire(6 * 60 * 60_000L) }
        @Suppress("DEPRECATION")
        wifi = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
            .createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "StreamGoat:downloads").apply { setReferenceCounted(false); acquire() }
    }

    private fun letGo() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }; wake = null
        runCatching { wifi?.takeIf { it.isHeld }?.release() }; wifi = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        channel(this)
        val n = build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, n)
        hold()
        off = Downloads.onChange {
            if (pending) return@onChange
            pending = true
            main.postDelayed({ pending = false; refresh() }, 700)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE_ALL) Downloads.active().forEach { Downloads.pause(it.id) }
        refresh()
        return START_NOT_STICKY
    }

    private fun refresh() {
        if (ended) return
        if (Downloads.active().isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).notify(ID, build())
    }

    private fun build(): Notification {
        val active = Downloads.active()
        val current = active.firstOrNull { it.state == Downloads.State.RUNNING } ?: active.firstOrNull()
        val title = current?.let { listOfNotNull(it.title, it.label).joinToString(" · ") } ?: "Downloads"
        val progress = current?.progress ?: -1.0
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pause = PendingIntent.getService(this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (active.size > 1) "${active.size} downloads" else if (progress >= 0) "${(progress * 100).toInt()}%" else "Starting…")
            .setProgress(100, if (progress >= 0) (progress * 100).toInt() else 0, progress < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Pause all", pause)
            .build()
    }

    /**
     * Android 15+: background downloads get 6 hours a day. When they're used up Android asks the service to stop, and
     * the app was closed with an error when it didn't. It stops now (the notification goes); the downloads carry on
     * while Android lets the app run, and continue from what's saved when it's opened again.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ended = true
        timedOut = true
        letGo()
        off?.invoke(); off = null
        main.removeCallbacksAndMessages(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        letGo()
        off?.invoke()
        // A notification update still waiting would put the notification back after the service is gone.
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private fun onScreen(): Boolean = runCatching {
            android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }.importance <=
                android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }.getOrDefault(true)

        private const val CHANNEL = "downloads"
        private const val ID = 4201
        private const val ACTION_PAUSE_ALL = "pause_all"
        @Volatile private var running = false
        /** The day's time ran out ([onTimeout]): started again only once the app is on screen (Android allows it then). */
        @Volatile private var timedOut = false

        private fun channel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW).apply { description = "Progress of movies and episodes downloading" })
            }
        }

        /** Starts the service when downloads are running and it isn't. */
        fun ensure(context: Context) {
            if (running || Downloads.active().isEmpty()) return
            if (timedOut && !onScreen()) return
            timedOut = false
            running = true
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
                .onFailure { running = false; android.util.Log.w("downloads", "Couldn't start the download service: $it") }
        }
    }
}
