package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.layout.fillMaxSize
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Downloads
import io.github.sherazi5110.cloudstream.Downloads.State
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.OfflineApi
import io.github.sherazi5110.cloudstream.Playable
import kotlinx.coroutines.launch
import java.io.File

/** Download buttons for title pages and the Downloads tab of the Library. */
object DownloadsUi {
    /** Bumps (at most a few times a second) whenever a download changes. */
    @Composable
    fun version(): Int {
        var v by remember { mutableIntStateOf(0) }
        DisposableEffect(Unit) {
            val main = Handler(Looper.getMainLooper())
            var pending = false
            val off = Downloads.onChange {
                if (pending) return@onChange
                pending = true
                main.postDelayed({ pending = false; v++ }, 400)
            }
            onDispose { off() }
        }
        return v
    }

    fun status(i: Downloads.Item): String = when (i.state) {
        State.QUEUED -> "Waiting"
        State.RUNNING -> (if (i.progress >= 0) "${(i.progress * 100).toInt()}%" + amounts(i) else "Starting…") +
            (if (i.speed > 0) " · ${human(i.speed)}/s" else "") + (i.secondsLeft.takeIf { it >= 0 }?.let { " · ${eta(it)} to go" } ?: "")
        State.PAUSED -> "Paused" + (if (i.progress > 0) " at ${(i.progress * 100).toInt()}%" + amounts(i) else "")
        State.DONE -> Downloads.converting(i.id)?.let { "Converting ${(it * 100).toInt()}% · keep the app open" }
            ?: ("Downloaded" + (if (i.total > 0) " · ${human(i.total)}" else "") + (i.convertNote?.let { " · $it" } ?: ""))
        State.FAILED -> "Failed: ${i.error ?: "unknown error"}"
    }

    /** " · 1.9 GB of 2.2 GB · 300 MB left" (or the parts of a stream when its size isn't known yet). */
    fun amounts(i: Downloads.Item): String = when {
        i.total > 0 && i.segments == 0 -> " · ${human(i.bytes)} of ${human(i.total)} · ${human((i.total - i.bytes).coerceAtLeast(0))} left"
        i.segments > 0 -> " · ${i.segmentsDone} of ${i.segments} parts · ${i.segments - i.segmentsDone} left" + (if (i.bytes > 0) " · ${human(i.bytes)} saved" else "")
        i.bytes > 0 -> " · ${human(i.bytes)} saved"
        else -> ""
    }

    fun eta(seconds: Long): String = when {
        seconds >= 3600 -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
        seconds >= 60 -> "${seconds / 60} min"
        else -> "$seconds s"
    }

    fun human(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
        else -> "${bytes / 1024} KB"
    }

    /** What the download chooser is asked about (shown by [ChooserDialog] in AppRoot). */
    class Request(val api: MainAPI, val r: LoadResponse, val p: Playable)
    var request by mutableStateOf<Request?>(null)

    /** Download: asks which source and quality first (Settings → Downloads), then starts. */
    fun start(context: android.content.Context, api: MainAPI, r: LoadResponse, p: Playable) {
        // The progress notification needs permission on Android 13+ (downloads work either way).
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            context.findActivity()?.let { ActivityCompat.requestPermissions(it, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7) }
        }
        if (io.github.sherazi5110.cloudstream.Settings.downloadAsk) request = Request(api, r, p) else begin(api, r, p, null)
    }

    fun begin(api: MainAPI, r: LoadResponse, p: Playable, choice: Downloads.Choice?) {
        Downloads.start(api, r, p, choice)
        App.toast("Downloading ${if (Engine.playables(r).size > 1) "${r.name} ${p.label}" else r.name}")
    }

    fun play(item: Downloads.Item) {
        App.scope.launch {
            if (item.file == null || (!File(item.file).isFile && !Downloads.canPlayEarly(item))) { App.toast(if (item.state == State.DONE) "The file is gone" else "Not enough is saved yet to play"); return@launch }
            val api = OfflineApi(item.apiName)
            val r = api.response(item)
            val p = Engine.playables(r).firstOrNull { it.data == item.data } ?: return@launch
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Playback.play(api, r, p) }
        }
    }

    fun icon(item: Downloads.Item?) = when (item?.state) {
        null -> Icons.Filled.Download
        State.DONE -> Icons.Filled.DownloadDone
        State.FAILED -> Icons.Filled.ErrorOutline
        State.PAUSED -> Icons.Filled.Pause
        else -> Icons.Filled.Download
    }

    fun label(item: Downloads.Item?) = when (item?.state) {
        null -> "Download"
        State.RUNNING -> "Downloading " + (if (item.progress >= 0) "${(item.progress * 100).toInt()}%" else "…")
        State.QUEUED -> "Waiting"
        State.PAUSED -> "Paused"
        State.DONE -> "Downloaded"
        State.FAILED -> "Download failed"
    }

    /** Rebuilds downloads as plain MP4s that VLC, MX Player, a TV or a computer can play (see [Downloads.convert]). */
    fun convert(list: List<Downloads.Item>) {
        val todo = list.filter { Downloads.converting(it.id) == null }
        if (todo.isEmpty()) { io.github.sherazi5110.cloudstream.App.toast("Already converting"); return }
        io.github.sherazi5110.cloudstream.App.toast(if (todo.size == 1) "Converting… the progress shows on the download" else "Converting ${todo.size} downloads one by one…")
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            var ok = 0
            todo.forEach { if (runCatching { Downloads.convert(it.id) }.getOrDefault(false)) ok++ }
            io.github.sherazi5110.cloudstream.App.toast(when {
                ok == todo.size -> if (ok == 1) "Converted: it plays in any player now" else "All $ok converted: they play in any player now"
                ok == 0 -> "Couldn't convert" + (if (todo.size == 1) " this video" else " these videos") +
                    (io.github.sherazi5110.cloudstream.Remux.lastError?.let { " ($it)" } ?: "") + ": the original is kept"
                else -> "$ok of ${todo.size} converted (the others are kept as they were)"
            })
        }
    }

    /** Asks first: a tap by mistake shouldn't lose a download. */
    fun askDelete(item: Downloads.Item) {
        val what = item.title + (listOfNotNull(item.season?.let { "S$it" }, item.episode?.let { "E$it" }).joinToString("").takeIf { it.isNotEmpty() }?.let { " $it" } ?: "")
        if (item.state == State.DONE) Confirm.ask("Delete this download?", "$what will be removed from your phone.") { Downloads.delete(item.id) }
        else Confirm.ask("Cancel this download?", "$what stops downloading and what's saved so far is deleted.", "Cancel download") { Downloads.delete(item.id) }
    }

    /** Pause, resume, play the copy or delete it. */
    @Composable
    fun Menu(open: Boolean, item: Downloads.Item?, onDismiss: () -> Unit) {
        if (item == null) return
        DropdownMenu(open, onDismissRequest = onDismiss, modifier = Modifier.freshOkOnly()) {
            DropdownMenuItem(text = { Text(status(item), maxLines = 2, color = Palette.muted) }, onClick = onDismiss, enabled = false)
            if (item.state == State.DONE) DropdownMenuItem(text = { Text("Play downloaded copy") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }, onClick = { onDismiss(); play(item) })
            // Watch it now: what's saved plays from the phone, the rest streams, and the download carries on.
            if (Downloads.canPlayEarly(item)) DropdownMenuItem(text = { Text("Play while downloading") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }, onClick = { onDismiss(); play(item) })
            when (item.state) {
                State.DONE -> Unit
                State.RUNNING, State.QUEUED -> DropdownMenuItem(text = { Text("Pause") }, leadingIcon = { Icon(Icons.Filled.Pause, null) }, onClick = { onDismiss(); Downloads.pause(item.id) })
                State.PAUSED, State.FAILED -> DropdownMenuItem(text = { Text(if (item.state == State.FAILED) "Try again" else "Resume") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                    onClick = { onDismiss(); Downloads.resume(item.id) })
            }
            if (item.state == State.DONE && Downloads.converting(item.id) == null) {
                DropdownMenuItem(text = { Text("Convert for any player") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) }, onClick = {
                    onDismiss(); convert(listOf(item))
                })
                DropdownMenuItem(text = { Text("Convert all downloads") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) }, onClick = {
                    onDismiss(); convert(Downloads.all().filter { it.state == State.DONE })
                })
                DropdownMenuItem(text = { Text("Download again") }, leadingIcon = { Icon(Icons.Filled.Download, null) }, onClick = {
                    onDismiss()
                    Confirm.ask("Download again?", "The saved copy is deleted and downloaded again. Use this when it won't play.", "Download again") { Downloads.redownload(item.id) }
                })
            }
            DropdownMenuItem(text = { Text(if (item.state == State.DONE) "Delete download" else "Cancel and delete") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                onClick = { onDismiss(); askDelete(item) })
        }
    }

    /** A small round status for an episode: a check when downloaded, the percentage while downloading. */
    @Composable
    fun Badge(item: Downloads.Item?, modifier: Modifier = Modifier) {
        if (item == null) return
        val bg = when (item.state) { State.DONE -> Palette.watched; State.FAILED -> Palette.error; else -> Palette.accent }
        Row(modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon(item), null, tint = Color.White, modifier = Modifier.size(14.dp))
            if (item.state == State.RUNNING && item.progress >= 0)
                Text("${(item.progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 3.dp))
        }
    }
}

/**
 * The Library's Downloads tab: Continue watching (downloads you started), then what's still downloading, then
 * Completed. One block per title with its poster and, once finished, its saved details.
 */
@Composable
fun DownloadsTab() {
    val v = DownloadsUi.version()
    var libraryVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = io.github.sherazi5110.cloudstream.Library.onChange { libraryVersion++ }; onDispose { off() } }
    val list = remember(v) { Downloads.all() }
    if (list.isEmpty()) {
        EmptyState("No downloads", "Use Download on a movie, or hold an episode and choose Download, to watch it without a connection.", Modifier.fillMaxWidth())
        return
    }
    val groups = remember(list) { list.groupBy { it.apiName + "\n" + it.url }.values.toList() }
    val (finished, going) = remember(groups) { groups.partition { g -> g.all { it.state == State.DONE } } }
    // Downloads watched part of the way, the most recent first.
    val resume = remember(list, libraryVersion) {
        val byKey = list.filter { it.state == State.DONE || Downloads.canPlayEarly(it) }.associateBy { it.apiName + "\n" + it.data }
        io.github.sherazi5110.cloudstream.Library.history().mapNotNull { e ->
            val d = byKey[e.apiName + "\n" + e.episodeData] ?: return@mapNotNull null
            val p = io.github.sherazi5110.cloudstream.Library.progress(d.apiName, d.data) ?: return@mapNotNull null
            val f = if (p.duration > 0) p.position / p.duration else 0.0
            if (io.github.sherazi5110.cloudstream.Library.begun(p.position, p.duration) && f <= 0.92) d to f.toFloat() else null
        }.distinctBy { it.first.id }
    }
    // Downloads finished before details were kept: fetch them once now.
    androidx.compose.runtime.LaunchedEffect(finished.size) {
        finished.forEach { g -> if (io.github.sherazi5110.cloudstream.DownloadMeta.get(g.first().apiName, g.first().url) == null)
            runCatching { io.github.sherazi5110.cloudstream.DownloadMeta.fetch(g.first()) } }
    }
    val poster = if (isWide) 112.dp else 88.dp
    val edge = if (isWide) 16.dp else phoneEdge
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = if (isWide) 16.dp else 10.dp, bottom = 16.dp + LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Text("Saved in ${Downloads.folder().path.substringAfter("/Android/").let { "Android/$it" }}. Uninstalling the app removes them.",
                style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        }
        if (resume.isNotEmpty()) item(key = "resume") {
            Column {
                SectionTitle("Continue watching")
                TvRowScroll { rowState ->
                    androidx.compose.foundation.lazy.LazyRow(state = rowState, contentPadding = PaddingValues(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(resume, key = { "resume|" + it.first.id }) { (d, f) -> ResumeCard(d, f, poster) }
                    }
                }
            }
        }
        if (going.isNotEmpty()) {
            item(key = "going") { SectionTitle("Downloading") }
            uniqueItems(going, key = { "g|" + it.first().apiName + "|" + it.first().url }) { g -> DownloadGroup(g, poster) }
        }
        if (finished.isNotEmpty()) {
            item(key = "done") { SectionTitle("Completed") }
            uniqueItems(finished, key = { "d|" + it.first().apiName + "|" + it.first().url }) { g -> DownloadGroup(g, poster) }
        }
    }
}

@Composable
private fun DownloadGroup(g: List<Downloads.Item>, poster: androidx.compose.ui.unit.Dp) {
    val first = g.first()
    val meta = io.github.sherazi5110.cloudstream.DownloadMeta.get(first.apiName, first.url)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.width(poster).height(poster * 1.5f).background(Palette.surfaceHigh, RoundedCornerShape(10.dp))) {
            NetImage(meta?.poster ?: first.poster, Modifier.width(poster).height(poster * 1.5f))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(first.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val done = g.filter { it.state == State.DONE }
            val sizes = if (done.size == g.size) DownloadsUi.human(done.sumOf { it.total }) else {
                val have = g.sumOf { if (it.state == State.DONE) it.total else it.bytes }
                val all = g.sumOf { it.total }
                if (all > 0) "${DownloadsUi.human(have)} of ${DownloadsUi.human(all)} · ${DownloadsUi.human((all - have).coerceAtLeast(0))} left" else DownloadsUi.human(have)
            }
            Text(listOfNotNull("${done.size} of ${g.size} downloaded", sizes, meta?.year?.toString(), first.apiName).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            meta?.plot?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            g.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 })).forEach { DownloadLine(it) }
        }
    }
}

/** A download watched part of the way: its poster with how far you got. Plays from there. */
@Composable
private fun ResumeCard(d: Downloads.Item, fraction: Float, width: androidx.compose.ui.unit.Dp) {
    val meta = io.github.sherazi5110.cloudstream.DownloadMeta.get(d.apiName, d.url)
    val code = listOfNotNull(d.season?.let { "S$it" }, d.episode?.let { "E$it" }).joinToString(" ")
    Column(Modifier.width(width * 1.3f).card(RoundedCornerShape(10.dp)) { DownloadsUi.play(d) }) {
        Box(Modifier.width(width * 1.3f).height(width * 1.95f).background(Palette.surfaceHigh, RoundedCornerShape(10.dp))) {
            NetImage(meta?.poster ?: d.poster, Modifier.width(width * 1.3f).height(width * 1.95f))
            Box(Modifier.align(Alignment.Center).size(44.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        ProgressLine(fraction, Modifier.padding(top = 6.dp))
        Text(d.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        if (code.isNotEmpty() || d.episodeName != null) Text(listOfNotNull(code.ifEmpty { null }, d.episodeName).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DownloadLine(item: Downloads.Item) {
    var menu by remember { mutableStateOf(false) }
    val code = listOfNotNull(item.season?.let { "S$it" }, item.episode?.let { "E$it" }).joinToString(" ")
    val title = when {
        !item.isEpisode -> "Movie"
        code.isNotEmpty() -> listOfNotNull(code, item.episodeName).joinToString(" · ")
        else -> item.label ?: item.episodeName ?: "Episode"
    }
    Box {
        // Delete sits beside the line (→ from it), not inside it, where the remote couldn't reach it.
        ActionRow(onClick = { if (item.state == State.DONE) DownloadsUi.play(item) else menu = true }, modifier = Modifier.fillMaxWidth(),
            background = Palette.surface, onLongClick = { menu = true },
            actions = { Icon(Icons.Filled.Delete, "Delete", tint = Palette.muted, modifier = Modifier.size(36.dp).card(CircleShape) { DownloadsUi.askDelete(item) }.padding(8.dp)) }) {
            Box(Modifier.size(34.dp).background(if (item.state == State.DONE) Palette.accent else Palette.surfaceHigh, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (item.state == State.DONE) Icons.Filled.PlayArrow else DownloadsUi.icon(item), null, tint = if (item.state == State.DONE) Palette.onAccent else Palette.text, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(DownloadsUi.status(item), style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    color = if (item.state == State.FAILED) Palette.error else Palette.muted)
                if (item.state != State.DONE && item.progress >= 0) ProgressLine(item.progress.toFloat(), Modifier.padding(top = 6.dp))
            }
        }
        DownloadsUi.Menu(menu, item) { menu = false }
    }
}

/**
 * "Download": which source, then which quality inside it (stream sources hold several). "Best (automatic)" first.
 * Works with touch and the TV remote.
 */
@Composable
fun DownloadChooserDialog() {
    val req = DownloadsUi.request ?: return
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val links = androidx.compose.runtime.remember(req) { androidx.compose.runtime.mutableStateListOf<com.lagradost.cloudstream3.utils.ExtractorLink>() }
    var finished by remember(req) { mutableStateOf(false) }
    var stream by remember(req) { mutableStateOf<com.lagradost.cloudstream3.utils.ExtractorLink?>(null) }
    var heights by remember(req) { mutableStateOf<List<Int>?>(null) }
    // The stream's audio languages, and (once a source and quality are picked) the audio step.
    var streamAudios by remember(req) { mutableStateOf<List<Downloads.AudioOption>>(emptyList()) }
    var pending by remember(req) { mutableStateOf<Downloads.Choice?>(null) }
    var audios by remember(req) { mutableStateOf<List<Downloads.AudioOption>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(req) {
        Engine.links(req.api, req.p.data).collect { e ->
            if (e is io.github.sherazi5110.cloudstream.LinkEvent.Link) {
                val l = e.link
                val ok = l.source != OfflineApi.SOURCE && (l.type == com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO || l.type == com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8 ||
                    io.github.sherazi5110.cloudstream.Debrid.active && io.github.sherazi5110.cloudstream.Torrents.isTorrent(l) &&
                    io.github.sherazi5110.cloudstream.Debrid.hashOf(l.url) != null)
                if (ok && links.none { it.url == l.url }) links.add(l)
            }
            if (e is io.github.sherazi5110.cloudstream.LinkEvent.Done) finished = true
        }
        finished = true
    }
    androidx.compose.runtime.LaunchedEffect(stream) {
        val s = stream ?: return@LaunchedEffect
        heights = null
        val h = Downloads.qualities(s)
        streamAudios = Downloads.audioOptions(s)
        if (h.size <= 1) {
            val c = Downloads.Choice(s.name, s.source, h.firstOrNull() ?: 0)
            if (streamAudios.size > 1) { audios = streamAudios; pending = c }
            else { DownloadsUi.request = null; DownloadsUi.begin(req.api, req.r, req.p, c) }
        } else heights = h
    }
    fun pick(choice: Downloads.Choice?) { DownloadsUi.request = null; DownloadsUi.begin(req.api, req.r, req.p, choice) }
    /** A source and quality picked: the audio next when there's more than one (NetMirror's Hindi, English, …). */
    fun then(choice: Downloads.Choice, options: List<Downloads.AudioOption>) {
        if (options.size > 1) { audios = options; pending = choice } else pick(choice)
    }
    // As in the player's Sources: whole names, a search box and language / quality chips.
    var query by remember(req) { mutableStateOf("") }
    var picked by remember(req) { mutableStateOf(emptySet<String>()) }
    androidx.compose.ui.window.Dialog(onDismissRequest = { DownloadsUi.request = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(Modifier.fillMaxWidth(0.92f).then(Modifier.widthIn(max = 980.dp)).fillMaxHeight(0.88f).glassPanel(RoundedCornerShape(22.dp), blur = false).padding(18.dp)) {
            val sorted = Engine.rank(links.toList())
            val tagsOf = remember(sorted.size) { sorted.associate { it.url to SourceFilters.tags(it.name + " " + it.source, it.quality) } }
            val chips = remember(tagsOf) { SourceFilters.chips(tagsOf.values.toList()) }
            val shown = sorted.filter { l -> picked.all { it in tagsOf[l.url].orEmpty() } && SourceFilters.matches("${l.name} ${l.source}", query) }
            // How fast each source answers, beside it (as in the player's Sources).
            androidx.compose.runtime.LaunchedEffect(sorted.size) {
                io.github.sherazi5110.cloudstream.Ping.start(sorted.map { l -> l.url to (l.headers + listOfNotNull(l.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it })) }, limit = 200, stream = true)
            }
            // The title, the search box and the chips scroll with the list: on a phone held sideways they left room
            // for only a row or two.
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "#header") {
                    Column {
                        Text(if (pending != null) "Download: choose the audio" else if (stream == null) "Download: choose a source" else "Download: choose a quality", style = MaterialTheme.typography.titleLarge)
                        Text(if (Engine.playables(req.r).size > 1) "${req.r.name} · ${req.p.label}" else req.r.name, style = MaterialTheme.typography.bodySmall,
                            color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            pending != null -> "${audios.size} audio languages · the video is saved with the one you pick"
                            stream != null && heights == null -> "Reading ${stream!!.name}'s qualities…"
                            stream != null -> "${stream!!.name} · ${heights!!.size} qualities"
                            !finished && sorted.isEmpty() -> "Looking for sources…"
                            !finished -> "${sorted.size} source(s) so far, still searching…"
                            sorted.isEmpty() -> "No source here can be saved"
                            else -> "${sorted.size} source(s) · ${io.github.sherazi5110.cloudstream.Settings.downloadConnections} connections at once"
                        }, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                    }
                }
                if (stream == null && pending == null && sorted.isNotEmpty()) {
                    item(key = "#search") {
                        androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true,
                            placeholder = { Text("Search: hindi, english, 1080p, a server's name…") },
                            leadingIcon = { Icon(androidx.compose.material.icons.Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.surfaceHigh, focusedContainerColor = Palette.surfaceHigh,
                                unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent),
                            modifier = Modifier.tvKeyboard().fillMaxWidth())
                    }
                    if (chips.isNotEmpty()) item(key = "#chips") {
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)) {
                            items(chips) { tag ->
                                val on = tag in picked
                                Chip(tag, on) { picked = if (on) picked - tag else picked + tag }
                            }
                        }
                    }
                }
                val s = stream
                val waiting = pending
                if (waiting != null) {
                    // Settings' audio language first marked, as the download would pick it on its own.
                    val wanted = io.github.sherazi5110.cloudstream.Settings.audioLanguage.split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    val usual = audios.indexOfFirst { a -> wanted.any { a.key.contains(it) || a.label.lowercase().contains(it) } }.takeIf { it >= 0 } ?: 0
                    items(audios.size) { i ->
                        val a = audios[i]
                        ChooserRow("♪", a.label, if (i == usual) "Your audio language (Settings)" .takeIf { wanted.isNotEmpty() } ?: "The stream's first audio" else null, i == usual) {
                            pick(waiting.copy(audio = a.key))
                        }
                    }
                    item { ChooserRow("↩", "Back", null, false) { pending = null; audios = emptyList(); if (heights == null) stream = null } }
                } else if (s == null) {
                    if (query.isBlank() && picked.isEmpty()) item { ChooserRow("AUTO", "Best (automatic)", "The best source at your preferred quality", true) { pick(null) } }
                    if (shown.isEmpty() && sorted.isNotEmpty()) item {
                        Text("No source matches. Clear the search or a chip.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(12.dp))
                    }
                    uniqueItems(shown, key = { it.url }) { l ->
                        val isStream = l.type == com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8 || l.url.substringBefore('?').endsWith(".m3u8")
                        val tags = tagsOf[l.url].orEmpty().filterNot { it.endsWith("p") || it == "4K" }
                        ChooserRow(com.lagradost.cloudstream3.utils.Qualities.getStringByInt(l.quality).ifEmpty { "AUTO" }, l.name,
                            (tags + listOf(l.source, if (isStream) "Stream · choose its quality next" else "File")).distinct().joinToString(" · "), false,
                            ping = io.github.sherazi5110.cloudstream.Ping.results[l.url]) {
                            if (isStream) stream = l
                            else if (io.github.sherazi5110.cloudstream.Settings.externalDownloader && !isTv) {
                                DownloadsUi.request = null
                                io.github.sherazi5110.cloudstream.ExternalApps.download(appContext, l.url,
                                    l.headers + listOfNotNull(l.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it }), req.r.name)
                            }
                            else then(Downloads.Choice(l.name, l.source), l.audioTracks.mapIndexed { i, _ -> Downloads.AudioOption("#$i", "Audio ${i + 1}") })
                        }
                    }
                } else heights?.let { hs ->
                    items(hs) { h -> ChooserRow("${h}p", "${h}p", if (h == hs.first()) "Best in this source" else "Smaller file", h == hs.first()) { then(Downloads.Choice(s.name, s.source, h), streamAudios) } }
                    item { ChooserRow("↩", "Back to sources", null, false) { stream = null; heights = null } }
                }
            }
        }
    }
}

@Composable
private fun ChooserRow(pill: String, title: String, sub: String?, best: Boolean, ping: io.github.sherazi5110.cloudstream.Ping.Result? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), onClick = onClick)
        .background(if (best) Palette.accent.copy(alpha = 0.16f) else Palette.surfaceHigh, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(pill, style = MaterialTheme.typography.labelMedium, color = Palette.onAccent,
            modifier = Modifier.background(Palette.accent, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            // The whole name, on as many lines as it takes: it says the language, the server and the size.
            Text(title, style = MaterialTheme.typography.titleSmall)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 2.dp)) }
        }
        PingBadge(ping, Modifier.padding(horizontal = 8.dp), strict = true)
        Icon(Icons.Filled.Download, null, tint = Palette.accent)
    }
}
