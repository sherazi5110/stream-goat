package io.github.sherazi5110.cloudstream.yt

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sherazi5110.cloudstream.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.awaitFirstOrNull

/** Videos this profile hid ("Hide this video"): left out of every YouTube page. YouTube is told too, when it's asked as an account. */
object YtHidden {
    private val prefs get() = App.context.getSharedPreferences(io.github.sherazi5110.cloudstream.Profiles.file("youtube_hidden"), 0)
    private var of: String? = null
    private var list by mutableStateOf<List<String>>(emptyList())
    private fun now(): List<String> {
        val file = io.github.sherazi5110.cloudstream.Profiles.file("youtube_hidden")
        if (of != file) { of = file; list = prefs.getString("ids", null).orEmpty().split(',').filter { it.isNotEmpty() } }
        return list
    }
    val ids: Set<String> get() = runCatching { now().toHashSet() }.getOrDefault(emptySet())

    fun hide(item: Yt.Item) {
        val id = item.videoId ?: return
        // The newest 1,000: a page never holds older ones.
        keep((listOf(id) + now()).distinct().take(1000))
        if (Yt.signedIn) item.raw.feedbackToken?.let { t -> App.scope.launch(Dispatchers.IO) { runCatching { Yt.service.mediaItemService.markAsNotInterestedObserve(t).awaitFirstOrNull() } } }
    }
    fun showAgain() = keep(emptyList())
    private fun keep(l: List<String>) { list = l; prefs.edit().putString("ids", l.joinToString(",")).apply() }
}
