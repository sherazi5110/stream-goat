package com.lagradost.cloudstream3.linux

import org.json.JSONArray
import org.json.JSONObject

/** A small list kept on this computer (newest first, capped): the songs played, the ones you like. In backups, like every settings file. */
class HistoryStore(private val file: String, private val cap: Int) {
    data class Entry(val id: String, val title: String, val subtitle: String = "", val image: String? = null, val at: Long = System.currentTimeMillis())

    private val prefs get() = Platform.context.getSharedPreferences(file, 0)
    private val list = ArrayList(load())
    val items: List<Entry> get() = list

    private fun load(): List<Entry> = runCatching {
        val a = JSONArray(prefs.getString("items", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o ->
            Entry(o.getString("id"), o.optString("title"), o.optString("subtitle"), o.optString("image").ifBlank { null }, o.optLong("at"))
        } }
    }.getOrDefault(emptyList())

    private fun save() = prefs.edit().putString("items", JSONArray(list.map {
        JSONObject().put("id", it.id).put("title", it.title).put("subtitle", it.subtitle).put("image", it.image ?: "").put("at", it.at)
    }).toString()).apply()

    /** Adds [e] at the top (moving it there when it's already in the list). */
    fun add(e: Entry) {
        list.removeAll { it.id == e.id }
        list.add(0, e)
        while (list.size > cap) list.removeAt(list.lastIndex)
        save()
    }
    fun remove(id: String) { list.removeAll { it.id == id }; save() }
    fun contains(id: String) = list.any { it.id == id }
    fun clear() { list.clear(); save() }
}
