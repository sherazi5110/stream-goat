// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// The phone's pages (the phone design): a large title with round buttons and the profile picture, a switch between the
// page's sections, chips, and lists. Used wherever the phone layout is (upright); TVs, computers and wide windows aren't.

/** The phone pages' side margin. */
internal val phoneEdge: Dp @Composable get() = if (smallPhone) 16.dp else 20.dp

/** The design's line icons. */
internal object PhoneIcons {
    private fun icon(name: String, path: String, width: Float = 2f) = lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    }
    val Back by lazy { ImageVector.Builder("back", 24.dp, 24.dp, 24f, 24f, autoMirror = true).addPath(addPathNodes("M15 6l-6 6 6 6"), stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }
    val Next by lazy { ImageVector.Builder("next", 24.dp, 24.dp, 24f, 24f, autoMirror = true).addPath(addPathNodes("M9 6l6 6-6 6"), stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }
    val Plus by icon("plus", "M12 5v14M5 12h14")
    val Refresh by icon("refresh", "M19 12a7 7 0 1 1 -2 -5l2 2M19 4v5h-5")
    val Download by icon("download", "M12 4v11M7 11l5 5 5-5M5 20h14")
    val Search by icon("search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0 -14zM16 16l5 5")
    val Extension by icon("extension", "M4 8h5a2.5 2.5 0 1 1 5 0h5v5a2.5 2.5 0 1 0 0 5v2H4z")
    val Home by icon("home", "M4 11l8-7 8 7v9h-5v-6H9v6H4z")
    val Tv by icon("tv", "M4 6h16v11H4zM9 21h6")
    val Listen by icon("listen", "M4 14v-2a8 8 0 0 1 16 0v2M4 14h3v6H4zM17 14h3v6h-3z")
    val Video by icon("video", "M3 6h18v12H3zM10.5 9.5v5l4-2.5z")
    val Books by icon("books", "M5 4v16M10 4v16M14 5l5 15")
    val Down by icon("down", "M6 9l6 6 6-6")
    val Bin by icon("bin", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5")
    val Sort by icon("sort", "M4 7h16M7 12h10M10 17h4")
    val More by icon("more", "M12 5v.01M12 12v.01M12 19v.01", 3f)
    val Bookmark by icon("bookmark", "M7 4h10v16l-5-4.5L7 20z")
    val Bookmarked by lazy { ImageVector.Builder("bookmarked", 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes("M7 4h10v16l-5-4.5L7 20z"), fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }
    val Share by icon("share", "M12 15V4M8 7.5l4-4 4 4M5 12v8h14v-8")
    val Hide by icon("hide", "M3 12c2.5-4 5.5-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6zM4 4l16 16")
    val Person by icon("person", "M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0 -8zM5 20c0-4 3-6 7-6s7 2 7 6")
    val Stadium by icon("leagues", "M7 4h10v5a5 5 0 0 1 -10 0zM7 6H4v1a3 3 0 0 0 3 3M17 6h3v1a3 3 0 0 1 -3 3M12 14v4M8 20h8")
}

/**
 * A page whose [header] slides away as you scroll down and comes back as soon as you scroll up, so a small phone keeps
 * its room for the page. Works with any scrolling [content]. Another [section] starts with the header in view.
 */
@Composable
internal fun PhonePage(section: Any?, header: @Composable ColumnScope.() -> Unit, content: @Composable () -> Unit) {
    val fold = remember { Fold() }
    LaunchedEffect(section) { fold.offset = 0f }
    Layout(contents = listOf({ Column(Modifier.fillMaxWidth(), content = header) }, { Box(Modifier.fillMaxSize()) { content() } }),
        modifier = Modifier.fillMaxSize().topSafe().clipToBounds().nestedScroll(fold)) { (head, page), c ->
        val h = head.first().measure(c.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        fold.height = h.height
        val up = fold.offset.roundToInt().coerceIn(-h.height, 0)
        val p = page.first().measure(Constraints.fixed(c.maxWidth, (c.maxHeight - h.height - up).coerceAtLeast(0)))
        layout(c.maxWidth, c.maxHeight) { p.place(0, h.height + up); h.place(0, up) }
    }
}

private class Fold : NestedScrollConnection {
    /** How far the header is slid up (0: in view, −height: gone). */
    var offset by mutableFloatStateOf(0f)
    var height = 0
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y == 0f) return Offset.Zero
        val before = offset.coerceIn(-height.toFloat(), 0f)
        offset = (before + available.y).coerceIn(-height.toFloat(), 0f)
        return Offset(0f, offset - before)
    }
}

/** A phone page's top: its name, round buttons ([actions]) and the profile picture (Settings, profiles). */
@Composable
internal fun PhoneTitle(title: String, back: Boolean = false, profile: Boolean = !back, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = if (back) 8.dp else phoneEdge, end = if (profile) phoneEdge - 4.dp else phoneEdge, top = 10.dp, bottom = 8.dp)
        .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (back) PhoneBack { Nav.back() }
        CappedText(1.15f) {
            Text(title, style = if (smallPhone) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displayMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        }
        actions()
        if (profile) ProfileButton(44.dp)
    }
}

/** The top of two pages that share a button (Live TV and Sports, Podcasts and Music): both names large, the other one a tap away. */
@Composable
internal fun PhoneTitles(spot: BarSpot, actions: @Composable RowScope.() -> Unit = {}) {
    val tabs = spot.shown
    if (tabs.size < 2) return PhoneTitle(spot.title, actions = actions)
    Row(Modifier.fillMaxWidth().padding(start = phoneEdge, end = phoneEdge - 4.dp, top = 10.dp, bottom = 8.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CappedText(if (smallPhone) 1f else 1.1f) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(if (smallPhone) 11.dp else 14.dp)) {
                tabs.forEach { t ->
                    val on = t == Nav.tab
                    // Small phones: "TV", so both names fit beside the buttons.
                    Text(if (t == Tab.LIVE && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 385) "TV" else t.label, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) Palette.text else Palette.muted,
                        modifier = (if (t == tabs.last()) Modifier.weight(1f, fill = false) else Modifier).card(RoundedCornerShape(8.dp), focusScale = 1f) { Nav.select(t) }.semantics { role = Role.Tab; selected = on }.heightIn(min = 44.dp).wrapContentHeight())
                }
            }
        }
        actions()
        ProfileButton(44.dp)
    }
}

/** Search and a page's sections in one pill over the whole width; the open one in white. */
@Composable
internal fun PhoneSections(search: String, onSearch: () -> Unit, labels: List<String>, selected: Int, onPick: (Int) -> Unit) = CappedText {
    val shape = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().padding(horizontal = phoneEdge).height(52.dp).background(Palette.surface, shape).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(if (labels.size > 3) 40.dp else 46.dp, 44.dp).card(shape, focusScale = 1f) { onSearch() }, contentAlignment = Alignment.Center) { Icon(PhoneIcons.Search, search, tint = Palette.text, modifier = Modifier.size(21.dp)) }
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(Modifier.weight(io.github.sherazi5110.cloudstream.I18n.tr(label).length + 3.5f).fillMaxSize().card(shape, focusScale = 1f) { onPick(i) }.semantics { role = Role.Tab; this.selected = on }
                .background(if (on) Palette.chosen else Color.Transparent, shape), contentAlignment = Alignment.Center) {
                Text(label, style = if (labels.size > 3) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, color = if (on) Palette.onChosen else Palette.text)
            }
        }
    }
}

/** In place of [PhoneSections] while searching: the field, and × out of it. */
@Composable
internal fun PhoneSearchField(value: String, onValue: (String) -> Unit, hint: String, onClose: () -> Unit, onSearch: () -> Unit) {
    val focus = remember { FocusRequester() }
    val drawn = androidx.compose.ui.platform.LocalInspectionMode.current; val empty = remember { value.isEmpty() }
    Row(Modifier.fillMaxWidth().padding(start = phoneEdge, end = phoneEdge - 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        PhoneField(value, onValue, hint, Modifier.weight(1f), focus, onSearch, clear = false)
        Box(Modifier.padding(start = 4.dp).size(44.dp).card(CircleShape, focusScale = 1f) { onClose() }, contentAlignment = Alignment.Center) { Icon(PhoneClear, "Close search", tint = Palette.text, modifier = Modifier.size(22.dp)) }
    }
    LaunchedEffect(Unit) { if (empty && !drawn) runCatching { focus.requestFocus() } }
}

/** What can be done with something, from the bottom of the screen: its name, then a line for each. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneSheet(title: String, onClose: () -> Unit, actions: List<Triple<ImageVector, String, () -> Unit>>) =
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, containerColor = Palette.surface.copy(alpha = 1f), dragHandle = null, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        PhoneSheetBody(title, actions.map { (i, l, a) -> Triple(i, l) { onClose(); a() } })
    }

@Composable
internal fun PhoneSheetBody(title: String, actions: List<Triple<ImageVector, String, () -> Unit>>) = Column(Modifier.fillMaxWidth().padding(horizontal = phoneEdge).padding(top = 22.dp, bottom = 18.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 10.dp))
    actions.forEach { (icon, label, act) ->
        Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1f) { act() }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Palette.text, modifier = Modifier.size(23.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp))
        }
    }
}

@Composable
internal fun PhoneBack(onClick: () -> Unit) {
    Box(Modifier.size(44.dp).card(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(PhoneIcons.Back, "Back", tint = Palette.text, modifier = Modifier.size(26.dp))
    }
}

/** A round button in a phone page's title. */
@Composable
internal fun HeadButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).card(CircleShape, onClick = onClick).background(Palette.surface, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Palette.text, modifier = Modifier.size(22.dp))
    }
}

/** The sections of a page, side by side over its whole width; the open one in a white pill. */
@Composable
internal fun Segments(labels: List<String>, selected: Int, modifier: Modifier = Modifier, focus: FocusRequester? = null, onPick: (Int) -> Unit) {
    // Large text grows only as far as the names have room for, each on one line.
    CappedText {
        Row(modifier.fillMaxWidth().padding(horizontal = phoneEdge).height(52.dp).background(Palette.surface, RoundedCornerShape(50)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (labels.size > 3) 0.dp else 2.dp)) {
            labels.forEachIndexed { i, label ->
                val on = i == selected
                val shape = RoundedCornerShape(50)
                // Shared out by the length of the names, so the longest has room.
                Box(Modifier.weight(io.github.sherazi5110.cloudstream.I18n.tr(label).length + 4f).fillMaxSize()
                    .then(if (on && focus != null) Modifier.focusRequester(focus) else Modifier)
                    .card(shape, focusScale = 1f) { onPick(i) }.semantics { role = Role.Tab; this.selected = on }
                    .background(if (on) Palette.chosen else Color.Transparent, shape), contentAlignment = Alignment.Center) {
                    Text(label, style = if (labels.size > 3 && smallPhone) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        color = if (on) Palette.onChosen else Palette.muted)
                }
            }
        }
    }
}

/** A search field as the phone pages draw it: a rounded box with the magnifier, and × to clear it. */
@Composable
internal fun PhoneField(
    value: String, onValue: (String) -> Unit, hint: String, modifier: Modifier = Modifier, focus: FocusRequester? = null,
    onSearch: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, clear: Boolean = true,
) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).background(Palette.surface, RoundedCornerShape(24.dp)).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(PhoneIcons.Search, null, tint = Palette.muted, modifier = Modifier.size(20.dp))
        BasicTextField(value, onValue, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.text), cursorBrush = SolidColor(Palette.accentText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch?.invoke() }),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 12.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            decorationBox = { inner -> Box {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            } })
        if (value.isNotEmpty() && clear) IconAction(PhoneClear, "Clear", tint = Palette.muted) { onValue("") }
        else trailing?.invoke()
    }
}

/** The page's title row while searching it: back out of the search, and the field (ready to type in when it opens). */
@Composable
internal fun PhoneSearchRow(value: String, onValue: (String) -> Unit, hint: String, onClose: () -> Unit, onSearch: (() -> Unit)? = null, autoFocus: Boolean = value.isEmpty(), trailing: (@Composable () -> Unit)? = null) {
    val focus = remember { FocusRequester() }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = phoneEdge, top = 10.dp, bottom = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        PhoneBack(onClose)
        PhoneField(value, onValue, hint, Modifier.padding(start = 6.dp), focus, onSearch, trailing)
    }
    val drawn = androidx.compose.ui.platform.LocalInspectionMode.current
    LaunchedEffect(Unit) { if (autoFocus && !drawn) runCatching { focus.requestFocus() } }
}

private val PhoneClear = ImageVector.Builder("clear", 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes("M7 7l10 10M17 7l-10 10"), stroke = SolidColor(Color.Black),
    strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round).build()

/** A heading over a phone page's list or row. */
@Composable
internal fun PhoneHeading(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

/** Rows that belong together, on one rounded card. */
@Composable
internal fun PhoneGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp)).padding(vertical = 6.dp), content = content)

/** A row of chips that scrolls to the screen's edges. */
@Composable
internal fun PhoneChips(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = phoneEdge), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)

/** A thin progress line with round ends. */
@Composable
internal fun PhoneProgress(progress: Float, modifier: Modifier = Modifier, color: Color = Palette.accentText, track: Color = Palette.track) {
    Box(modifier.fillMaxWidth().height(4.dp).background(track, RoundedCornerShape(2.dp))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(color, RoundedCornerShape(2.dp)))
    }
}
