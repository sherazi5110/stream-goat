package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.CloudApi
import io.github.sherazi5110.cloudstream.Debrid
import io.github.sherazi5110.cloudstream.Engine
import kotlinx.coroutines.launch

/**
 * Cloud library: what's already on the debrid account (TorBox torrents, Usenet and web downloads; Real-Debrid and
 * AllDebrid torrents; Premiumize folders), newest first. Open an item for its videos; one video plays at once.
 */
@Composable
fun CloudLibraryScreen() {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Debrid.CloudItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }
    var kind by remember { mutableStateOf<String?>(null) }
    var onlyReady by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    val files = remember { mutableStateMapOf<String, List<Debrid.File>>() }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(version) {
        loading = true; error = null
        runCatching { Debrid.cloud() }.onSuccess { items = it }.onFailure { error = it.message ?: "Couldn't read your cloud" }
        loading = false
    }

    fun play(item: Debrid.CloudItem, file: Debrid.File) {
        if (busy != null) return
        busy = item.id + "|" + file.id
        scope.launch {
            val api = CloudApi()
            val response = runCatching { api.load(CloudApi.url(item, file)) }.getOrNull()
            busy = null
            val target = response?.let { Engine.playables(it).firstOrNull() }
            if (response == null || target == null) App.toast("Couldn't open ${file.path.substringAfterLast('/')}")
            else Playback.play(api, response, target)
        }
    }

    fun openItem(item: Debrid.CloudItem) {
        if (!item.ready) { App.toast("Still downloading on ${Debrid.kind?.label ?: "the service"}" + (item.progress?.let { " ($it%)" } ?: "")); return }
        if (open == item.id) { open = null; return }
        open = item.id
        files[item.id]?.let { if (it.size == 1) play(item, it[0]); return }
        busy = item.id
        scope.launch {
            runCatching { Debrid.cloudFiles(item) }.onSuccess { list ->
                files[item.id] = list
                if (list.isEmpty()) App.toast("No video files in ${item.name}")
                else if (list.size == 1) { busy = null; play(item, list[0]); return@launch }
            }.onFailure { App.toast(it.message ?: "Couldn't list the files") }
            busy = null
        }
    }

    Column(Modifier.fillMaxSize().topSafe().padding(horizontal = if (isWide) 24.dp else phoneEdge, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isWide) IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back") { Nav.back() } else PhoneBack { Nav.back() }
            Text("Cloud library" + (Debrid.kind?.let { " · ${it.label}" } ?: ""), style = if (isWide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp).weight(1f))
            if (loading) Spinner(Modifier.size(28.dp))
            else PillButton("Refresh", Icons.Filled.Refresh, primary = false, compact = true) { version++ }
        }
        val all = items.orEmpty()
        val kinds = all.map { it.type }.distinct()
        LazyRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip("All · ${all.size}", kind == null, compact = true) { kind = null } }
            if (kinds.size > 1) items(kinds) { k -> Chip("${typeLabel(k)} · ${all.count { it.type == k }}", kind == k, compact = true) { kind = if (kind == k) null else k } }
            item { Chip("Ready only", onlyReady, compact = true) { onlyReady = !onlyReady } }
        }
        when {
            !Debrid.active -> Hint("Sign in to a debrid service first: Settings → Metadata & integrations → Debrid service.")
            error != null -> Text(error!!, color = Palette.error, style = MaterialTheme.typography.bodyMedium)
            items != null && all.isEmpty() -> Hint("Nothing on your account yet. Torrents you play through ${Debrid.kind?.label ?: "the service"} show up here.")
        }
        val shown = all.filter { (kind == null || it.type == kind) && (!onlyReady || it.ready) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.type + "|" + it.id }) { item ->
                Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(12.dp))) {
                    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.01f) { openItem(item) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val status = if (item.ready) "Ready" else "Downloading" + (item.progress?.let { " $it%" } ?: "")
                            Text(listOfNotNull(typeLabel(item.type).takeIf { kinds.size > 1 }, size(item.size), status).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = if (item.ready) Palette.muted else Palette.accent)
                        }
                        if (busy == item.id) Spinner(Modifier.size(24.dp))
                        else if (item.ready) Icon(Icons.Filled.PlayArrow, null, tint = Palette.accent)
                    }
                    if (open == item.id) files[item.id]?.takeIf { it.size > 1 }?.let { list ->
                        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            list.sortedBy { it.path.lowercase() }.forEach { f ->
                                Row(Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.01f) { play(item, f) }.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(f.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(size(f.size).orEmpty(), style = MaterialTheme.typography.bodySmall, color = Palette.muted,
                                        modifier = Modifier.padding(horizontal = 8.dp))
                                    if (busy == item.id + "|" + f.id) Spinner(Modifier.size(20.dp))
                                    else Icon(Icons.Filled.PlayArrow, null, tint = Palette.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun typeLabel(type: String) = when (type) {
    "torrents", "torrent", "magnet" -> "Torrents"
    "usenet" -> "Usenet"
    "webdl" -> "Web downloads"
    "folder" -> "Folders"
    else -> type
}

private fun size(bytes: Long): String? = when {
    bytes <= 0 -> null
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    else -> "%d MB".format(bytes / (1L shl 20))
}
