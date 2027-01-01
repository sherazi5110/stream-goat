// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import org.json.JSONObject

/**
 * "Tell me when it starts": a notification when a match begins, for the matches with the bell on and, when that's
 * switched on, for the teams you follow. Kept on the device; Android's alarm clock wakes it (a few minutes late at most
 * while the phone sleeps). Phones and tablets: TVs don't show notifications.
 */
object SportsAlerts {
    private const val CHANNEL = "sports"
    private val prefs get() = App.context.getSharedPreferences("sports_alerts", 0)
    /** Matches that will be told, by id. */
    var set by mutableStateOf(runCatching { prefs.getStringSet("ids", null)?.toSet() }.getOrNull() ?: emptySet())
        private set
    var forTeams by mutableStateOf(runCatching { prefs.getBoolean("teams", false) }.getOrDefault(false))
        private set

    fun toggle(m: Sports.Match): Boolean {
        val on = m.id !in set
        if (on) add(App.context, m) else remove(App.context, m.id)
        return on
    }

    fun forTeams(on: Boolean, matches: List<Sports.Match>, teams: Set<String>) {
        forTeams = on; prefs.edit().putBoolean("teams", on).apply()
        if (on) follow(matches, teams)
    }

    /** New matches came: the followed teams' get their reminder. One taken off by hand stays off. */
    fun follow(matches: List<Sports.Match>, teams: Set<String>) {
        // Those long over are forgotten.
        val now = System.currentTimeMillis()
        set.filter { id -> (runCatching { JSONObject(prefs.getString("m|$id", "{}")!!).optLong("at") }.getOrDefault(0L)) < now - 3600_000L }.forEach { remove(App.context, it, byHand = false) }
        if (!forTeams) return
        val off = prefs.getStringSet("off", null).orEmpty()
        matches.filter { m -> m.upcoming && m.start > now && m.id !in set && m.id !in off && m.sides.any { it.name in teams } }.take(60).forEach { add(App.context, it) }
    }

    private fun add(c: Context, m: Sports.Match) {
        val title = m.sides.take(2).joinToString(" – ") { it.name }.ifBlank { m.title }
        set = set + m.id
        prefs.edit().putStringSet("ids", set).putStringSet("off", prefs.getStringSet("off", null).orEmpty() - m.id)
            .putString("m|${m.id}", JSONObject().put("title", title).put("league", m.league).put("at", m.start).toString()).apply()
        schedule(c, m.id, m.start)
    }

    private fun remove(c: Context, id: String, byHand: Boolean = true) {
        set = set - id
        // The last forty taken off by hand are enough to remember.
        val off = if (byHand) (prefs.getStringSet("off", null).orEmpty().toList().takeLast(40) + id).toSet() else prefs.getStringSet("off", null).orEmpty()
        prefs.edit().putStringSet("ids", set).putStringSet("off", off).remove("m|$id").apply()
        runCatching { c.getSystemService(AlarmManager::class.java).cancel(intent(c, id)) }
    }

    private fun intent(c: Context, id: String) = PendingIntent.getBroadcast(c, id.hashCode(), Intent(c, SportsAlertReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(c: Context, id: String, at: Long) { runCatching { c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, id)) } }

    /** Android forgets alarms when it restarts and when the app is updated. */
    internal fun again(c: Context) {
        val p = c.getSharedPreferences("sports_alerts", 0)
        val now = System.currentTimeMillis()
        p.getStringSet("ids", null).orEmpty().forEach { id -> runCatching { JSONObject(p.getString("m|$id", "{}")!!).optLong("at") }.getOrDefault(0L).takeIf { it > now }?.let { schedule(c, id, it) } }
    }

    internal fun show(c: Context, id: String) {
        val p = c.getSharedPreferences("sports_alerts", 0)
        if (id !in p.getStringSet("ids", null).orEmpty()) return
        val o = runCatching { JSONObject(p.getString("m|$id", "{}")!!) }.getOrNull() ?: return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sports", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 71, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(id.hashCode(), NotificationCompat.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(o.optString("title")).setContentText("Starting now · " + o.optString("league"))
                .setAutoCancel(true).setContentIntent(open).build())
        }
    }
}

class SportsAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id")
        if (id != null) SportsAlerts.show(context, id)
    }
}
