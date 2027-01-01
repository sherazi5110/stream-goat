package io.github.sherazi5110.cloudstream.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.sherazi5110.cloudstream.Library
import io.github.sherazi5110.cloudstream.LocalApi
import io.github.sherazi5110.cloudstream.LocalLibrary
import kotlinx.coroutines.launch

/**
 * My list → Local files: the videos on this device as a little Netflix of their own: Continue watching, Shows
 * (seasons and episodes grouped under one title) and Movies, with posters. A title opens its page; Play uses the
 * app's player and remembers where you stopped.
 */
@Composable
fun LocalFilesTab() {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var titles by remember { mutableStateOf(LocalLibrary.titles) }
    var scanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun rescan() { scanning = true; LocalLibrary.forgetMisses(); scope.launch { titles = runCatching { LocalLibrary.scan() }.getOrDefault(emptyList()); scanning = false } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; if (ok) rescan() }
    LaunchedEffect(allowed) { if (allowed && !LocalLibrary.scanned) rescan() }

    if (!allowed) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your videos", style = MaterialTheme.typography.titleLarge)
            Text("Films and shows saved on this device, as a library: shows grouped by season and episode, posters, and Continue watching. Stream Goat only reads them on this device.",
                style = MaterialTheme.typography.bodyMedium)
            PillButton("Allow access to videos", null) { ask.launch(permission) }
        }
        return
    }
    val history by produceState(Library.history().filter { it.apiName == LocalApi.NAME }) {
        val off = Library.onChange { value = Library.history().filter { it.apiName == LocalApi.NAME } }
        awaitDispose(off)
    }
    val shows = titles.filter { it.series }
    val movies = titles.filter { !it.series }
    val poster = if (isWide) 140.dp.poster else 108.dp.poster
    val edge = if (isWide) 40.dp else phoneEdge

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp + LocalBottomInset.current)) {
        item(key = "head") {
            SectionTitle(when {
                scanning -> "Looking for videos…"
                titles.isEmpty() -> "No films or shows found"
                else -> "${shows.size} shows · ${movies.size} films"
            }, Modifier.padding(horizontal = edge, vertical = 8.dp), action = if (scanning) null else "Scan again") { rescan() }
            if (scanning && titles.isEmpty()) Spinner(Modifier.fillMaxWidth().height(160.dp))
            if (!scanning && titles.isEmpty()) Text("Videos shorter than 3 minutes are left out. Name episodes like \"Show S01E02\" (or put them in \"Season 1\" folders) to group them.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = edge))
        }
        // Continue watching: local titles with an unfinished play, newest first.
        val going = history.filter { Library.begun(it.position, it.duration) && it.progress < 0.9 }.mapNotNull { h -> LocalLibrary.find(h.url.removePrefix("local:")) }.distinctBy { it.key }
        if (going.isNotEmpty()) item(key = "continue") { LocalRow("Continue watching", going, poster, edge) }
        if (shows.isNotEmpty()) item(key = "shows") { LocalRow("Shows", shows, poster, edge) }
        if (movies.isNotEmpty()) item(key = "movies") { LocalRow("Films", movies, poster, edge) }
    }
}

@Composable
private fun LocalRow(title: String, list: List<LocalLibrary.Title>, poster: androidx.compose.ui.unit.Dp, edge: androidx.compose.ui.unit.Dp) {
    Column(Modifier.padding(top = 12.dp)) {
        SectionTitle(title, Modifier.padding(horizontal = edge))
        TvRowScroll { rowState ->
            LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp)) {
                items(list, key = { "$title|${it.key}" }) { t ->
                    val art by produceState<String?>(null, t.key) { value = LocalLibrary.poster(t) }
                    val card = LocalLibrary.card(t, art)
                    PosterCard(card, poster) { openTitle(card) }
                }
            }
        }
    }
}
