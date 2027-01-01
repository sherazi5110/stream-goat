// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import org.json.JSONArray
import org.json.JSONObject

/** Your music: the songs you like, your own playlists and what you played. Used on the UI thread. */
object MusicLibrary {
    val favourites = HistoryStore("music_favourites", 2000)
    val songs = HistoryStore("music_history", 300)

    /** Playlist name → songs (in order). */
    private val lists = java.util.TreeMap<String, List<Music.Track>>(loadPlaylists())
    val playlists: Map<String, List<Music.Track>> get() = lists
    private val prefs get() = Platform.context.getSharedPreferences("music_playlists", 0)

    private fun Music.Track.entry() = HistoryStore.Entry(url, title, artist, thumbnail)

    fun played(t: Music.Track) = songs.add(t.entry())
    fun isFavourite(t: Music.Track) = favourites.contains(t.url)
    fun toggleFavourite(t: Music.Track) {
        if (isFavourite(t)) favourites.remove(t.url) else favourites.add(t.entry())
        Notices.show(if (isFavourite(t)) "Added to liked songs" else "Removed from liked songs")
        Music.changed()
    }

    private fun loadPlaylists(): Map<String, List<Music.Track>> = runCatching {
        val o = JSONObject(Platform.context.getSharedPreferences("music_playlists", 0).getString("all", "{}")!!)
        o.keys().asSequence().associateWith { name ->
            val a = o.getJSONArray(name)
            (0 until a.length()).map { i -> a.getJSONObject(i).let { Music.Track(it.getString("url"), it.optString("title"), it.optString("artist"), it.optString("image").ifBlank { null }, 0) } }
        }
    }.getOrDefault(emptyMap())

    private fun savePlaylists() {
        val o = JSONObject()
        lists.forEach { (name, songs) ->
            o.put(name, JSONArray().apply { songs.forEach { put(JSONObject().put("url", it.url).put("title", it.title).put("artist", it.artist).put("image", it.thumbnail ?: "")) } })
        }
        prefs.edit().putString("all", o.toString()).apply()
        Music.changed()
    }

    fun addToPlaylist(name: String, t: Music.Track) {
        val n = name.trim().ifBlank { return }
        val songs = lists[n].orEmpty()
        if (songs.any { it.url == t.url }) { Notices.show("Already in $n"); return }
        lists[n] = songs + t.copy(seconds = 0)
        savePlaylists(); Notices.show("Added to $n")
    }

    fun createPlaylist(name: String) { val n = name.trim().ifBlank { return }; if (n !in lists) { lists[n] = emptyList(); savePlaylists() } }
    fun removeFromPlaylist(name: String, t: Music.Track) { lists[name] = lists[name].orEmpty().filterNot { it.url == t.url }; savePlaylists() }
    fun deletePlaylist(name: String) { lists.remove(name); savePlaylists() }
}
