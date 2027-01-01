package io.github.sherazi5110.cloudstream

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Settings → Phone remote: keeps the app (and the remote's web page) running while Stream Goat is in the
 * background, so the phone can bring it back and control it. Shows a quiet notification while it runs.
 */
class RemoteService : Service() {
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        channel(this)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call_forward)
            .setContentTitle("Phone remote is on")
            .setContentText("Your phone can control Stream Goat. Turn it off in Settings → Phone remote.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(ID, n)
        }.onFailure { stopSelf(); return }
        // Wi-Fi stays awake enough to answer the phone with the TV idle.
        runCatching {
            @Suppress("DEPRECATION")
            wifi = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                .createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL, "StreamGoat:remote").apply { setReferenceCounted(false); acquire() }
        }
        PhoneRemote.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.phoneRemote) { stopSelf(); return START_NOT_STICKY }
        PhoneRemote.start()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { wifi?.takeIf { it.isHeld }?.release() }; wifi = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "phone_remote"
        private const val ID = 4301

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, RemoteService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, RemoteService::class.java)) }
        }

        private fun channel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Phone remote", NotificationManager.IMPORTANCE_MIN))
        }
    }
}

/** After the TV starts: the phone remote is back on if it was on. */
class RemoteBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON" && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        SportsAlerts.again(context.applicationContext)
        if (Settings.phoneRemote) RemoteService.start(context.applicationContext)
    }
}
