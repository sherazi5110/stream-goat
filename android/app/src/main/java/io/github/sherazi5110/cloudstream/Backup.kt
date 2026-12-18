package io.github.sherazi5110.cloudstream

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Back up and restore: every settings store (app settings, profiles, library and history, repositories, the
 * list of installed extensions, extension settings, Live TV sources, Stremio add-ons) as one JSON file.
 * The file works on both apps (Linux and Android). Extensions themselves aren't in it: after a restore,
 * the ones that are missing are downloaded again from their repositories.
 */
object Backup {
    const val FORMAT = "cloudstream-linxdroid-backup"

    /**
     * Settings stores that hold nothing worth moving (caches, this device's paths), or that belong to this device
     * only: its Google Drive sign-in (cloud_backup) and its last crash report (crash).
     */
    private val skip = Regex("^(WebView|androidx|com\\.google)|cache|^(cloud_backup|crash|ai_translate)$", RegexOption.IGNORE_CASE)

    private fun names(): List<String> = File(App.context.applicationInfo.dataDir, "shared_prefs").listFiles { f -> f.name.endsWith(".xml") }
        ?.map { it.name.removeSuffix(".xml") }.orEmpty().filterNot { skip.containsMatchIn(it) }.sorted()

    private fun prefs(name: String): SharedPreferences = App.context.getSharedPreferences(name, 0)

    /**
     * Sign-ins (WeTrakr; AniList, MyAnimeList and Simkl, per profile; the debrid service): left out of backup files,
     * which get shared and kept around. The Google Drive sync still takes [export] with them (as before: WeTrakr
     * stays on each device).
     */
    private val signIns = Regex("^(wetrakr|trackers)(@.*)?$|^debrid$", RegexOption.IGNORE_CASE)

    private val version get() = runCatching { App.context.packageManager.getPackageInfo(App.context.packageName, 0).versionName }.getOrNull() ?: "?"

    /** One settings store as a backup file holds it (key → typed value). */
    private fun values(name: String): JSONObject {
        val values = JSONObject()
        prefs(name).all.forEach { (k, v) ->
            values.put(k, when (v) {
                is String -> JSONObject().put("s", v)
                is Boolean -> JSONObject().put("b", v)
                is Int -> JSONObject().put("i", v)
                is Long -> JSONObject().put("l", v)
                is Float -> JSONObject().put("f", v.toDouble())
                is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
                else -> return@forEach
            })
        }
        return values
    }

    fun export(withSignIns: Boolean = false): String {
        val stores = JSONObject()
        for (name in names()) {
            if (!withSignIns && signIns.containsMatchIn(name)) continue
            val store = values(name)
            if (store.length() > 0) stores.put(name, store)
        }
        return JSONObject().put("format", FORMAT).put("version", 1).put("app", version)
            .put("created", System.currentTimeMillis()).put("stores", stores).toString(1)
    }

    /** Replaces the settings stores found in [json]. Returns how many stores were restored. */
    fun import(json: String): Int {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "This isn't a Stream Goat backup file" }
        val stores = root.getJSONObject("stores")
        var n = 0
        for (name in stores.keys()) {
            if (skip.containsMatchIn(name)) continue
            val was = prefs(name).all
            val edit = prefs(name).edit().clear()
            putAll(edit, stores.getJSONObject(name), was)
            edit.commit()
            n++
        }
        return n
    }

    /** [was]: the store's values before; a whole number saved as a Long there stays a Long (a copy from the desktop
     *  app writes small numbers as plain whole numbers, and reading one back as a Long crashed: Music). */
    private fun putAll(edit: SharedPreferences.Editor, values: JSONObject, was: Map<String, *> = emptyMap<String, Any>()) {
        for (k in values.keys()) {
            val o = values.getJSONObject(k)
            when {
                o.has("s") -> edit.putString(k, o.getString("s"))
                o.has("b") -> edit.putBoolean(k, o.getBoolean("b"))
                o.has("i") -> if (was[k] is Long) edit.putLong(k, o.getLong("i")) else edit.putInt(k, o.getInt("i"))
                o.has("l") -> edit.putLong(k, o.getLong("l"))
                o.has("f") -> edit.putFloat(k, o.getDouble("f").toFloat())
                o.has("set") -> o.getJSONArray("set").let { a -> edit.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
            }
        }
    }

    /** The settings stores of a backup file (name → key → value). */
    fun stores(json: String): JSONObject {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "This isn't a Stream Goat backup file" }
        return root.getJSONObject("stores")
    }

    /** A backup file holding [stores] (the shared Google Drive backup: content only, see BackupMerge). */
    fun document(stores: JSONObject): String = JSONObject().put("format", FORMAT).put("version", 1).put("app", version)
        .put("created", System.currentTimeMillis()).put("stores", stores).toString(1)

    /**
     * Writes the synced stores of [merged] that differ from [current] (both content only, see BackupMerge); a
     * store gone from [merged] is emptied. This device's own settings are never touched. Returns the changed stores.
     * A store that changed here since [current] was read is left as it is and added to [skipped].
     */
    fun applyContent(merged: JSONObject, current: JSONObject, skipped: MutableSet<String>? = null): Set<String> {
        val changed = mutableSetOf<String>()
        for (name in (merged.keys().asSequence() + current.keys().asSequence()).toSet()) {
            if (skip.containsMatchIn(name)) continue
            val device = BackupMerge.deviceOnly.containsMatchIn(name)
            val keys = if (device) BackupMerge.sharedKeys(name) ?: continue else null
            val m = merged.optJSONObject(name)
            val c = current.optJSONObject(name)
            if (m != null && c != null && BackupMerge.canon(m) == BackupMerge.canon(c)) continue
            if (m == null && c == null) continue
            // Changed here while the sync downloaded and merged (the player saved your place): writing the merged
            // copy over it lost that. It's left for the next sync instead.
            val now = BackupMerge.content(JSONObject().put(name, values(name))).optJSONObject(name)
            if (BackupMerge.canon(now ?: JSONObject()) != BackupMerge.canon(c ?: JSONObject())) { skipped?.add(name); continue }
            val was = prefs(name).all
            val edit = if (keys == null) prefs(name).edit().clear() else prefs(name).edit().also { e ->
                // A device's own store: only its shared settings (keys, theme) change; the rest stays this device's.
                c?.keys()?.asSequence()?.filter { keys.containsMatchIn(it) && m?.has(it) != true }?.forEach { e.remove(it) }
            }
            if (m != null) putAll(edit, m, was)
            edit.commit()
            changed += name
        }
        return changed
    }

    fun fileName(): String = "cloudstream-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".json"
}
