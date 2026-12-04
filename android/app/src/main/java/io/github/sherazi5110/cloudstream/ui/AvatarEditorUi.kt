package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.AvatarMaker

/**
 * Create your own avatar: a big preview, then tabs (Hair, Face, Expression, Extras, Clothes, Background) whose choices
 * are small previews of your avatar with that choice. Surprise me, Undo, Save. [onSave] gets the avatar string
 * (recipe, and "|#colour" when a background colour is picked).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarEditor(initial: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var recipe by remember { mutableStateOf(AvatarMaker.parse(initial) ?: AvatarMaker.start("avataaars", "neutral")) }
    var background by remember { mutableStateOf(Avatars.colourOf(initial)) }
    val history = remember { mutableStateListOf<Pair<AvatarMaker.Recipe, String?>>() }
    var tab by remember { mutableStateOf(0) }
    var customColour by remember { mutableStateOf(false) }
    fun change(r: AvatarMaker.Recipe = recipe, bg: String? = background) {
        history += recipe to background
        if (history.size > 50) history.removeAt(0)
        recipe = r; background = bg
    }
    val tabs = AvatarMaker.tabs(recipe.style).map { it.label } + "Background"

    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(Modifier.padding(16.dp).widthIn(max = 1000.dp).fillMaxWidth().fillMaxHeight(0.94f)
            .glassPanel(RoundedCornerShape(22.dp), blur = false).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Create your avatar", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                PillButton("Surprise me", null, primary = false, compact = true) { change(AvatarMaker.surprise(recipe.style)) }
                PillButton("Undo", Icons.Filled.Refresh, primary = false, compact = true, modifier = Modifier.padding(start = 8.dp)) {
                    history.removeLastOrNull()?.let { (r, bg) -> recipe = r; background = bg }
                }
            }
            val preview: @Composable (Modifier) -> Unit = { m ->
                Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(if (isWide) 220.dp else 150.dp).clip(CircleShape)
                        .then(if (background != null) Modifier.background(colorOf(background!!)) else Modifier.background(Color.White.copy(alpha = 0.06f)))) {
                        NetImage(AvatarMaker.url(recipe, 512), Modifier.fillMaxSize(), contentScale = ContentScale.Fit, placeholder = false)
                    }
                    Text("Style", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AvatarMaker.styles.forEach { (id, name) ->
                            Chip(name, recipe.style == id, compact = true) { if (recipe.style != id) { change(AvatarMaker.start(id, "neutral")); tab = 0 } }
                        }
                    }
                    Text("Start from", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("man" to "Man", "woman" to "Woman", "neutral" to "Neutral").forEach { (id, name) ->
                            Chip(name, false, compact = true) { change(AvatarMaker.start(recipe.style, id)) }
                        }
                    }
                    Text("A starting look only: every choice is open to everyone.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
            val choices: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)) {
                        items(tabs.size) { i -> Chip(tabs[i], tab == i, compact = true) { tab = i } }
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        val t = AvatarMaker.tabs(recipe.style).getOrNull(tab)
                        if (t == null) {
                            // Background: none (see-through), a ready colour, or any colour.
                            Text("Background", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Chip("None", background == null, compact = true) { change(bg = null) }
                                (Accent.entries.map { it.hex } + listOf("#ffffff", "#1f2937", "#65c9ff", "#a7ffc4", "#ffd5dc")).forEach { hex ->
                                    Swatch(hex, background.equals(hex, true)) { change(bg = hex) }
                                }
                                Chip("Custom…", false, compact = true) { customColour = !customColour }
                            }
                            if (customColour) ColourPicker(background ?: ThemeState.accentHex) { change(bg = it) }
                        } else {
                            if (t.label == "Expression" && recipe.style == "avataaars") {
                                Text("Quick moods", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "😀 Happy" to mapOf("eyes" to "happy", "eyebrows" to "defaultNatural", "mouth" to "smile"),
                                        "😎 Cool" to mapOf("eyes" to "default", "eyebrows" to "flatNatural", "mouth" to "twinkle", "accessories" to "sunglasses"),
                                        "😐 Calm" to mapOf("eyes" to "default", "eyebrows" to "defaultNatural", "mouth" to "default"),
                                        "😜 Silly" to mapOf("eyes" to "winkWacky", "eyebrows" to "raisedExcitedNatural", "mouth" to "tongue"),
                                        "😮 Surprised" to mapOf("eyes" to "surprised", "eyebrows" to "raisedExcited", "mouth" to "disbelief"),
                                    ).forEach { (name, o) -> Chip(name, false, compact = true) { change(recipe.copy(opts = recipe.opts + o)) } }
                                }
                            }
                            t.parts.forEach { part ->
                                Text(part.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    part.values.forEach { value ->
                                        val selected = (recipe.opts[part.key] ?: "") == value
                                        if (part.colour) Swatch("#$value", selected) { change(recipe.copy(opts = recipe.opts + (part.key to value))) }
                                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(Modifier.size(72.dp).card(RoundedCornerShape(16.dp), focusScale = 1.08f) { change(recipe.copy(opts = recipe.opts + (part.key to value))) }
                                                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
                                                .then(if (selected) Modifier.border(3.dp, Palette.accent, RoundedCornerShape(16.dp)) else Modifier)) {
                                                NetImage(AvatarMaker.url(recipe.copy(opts = recipe.opts + (part.key to value)), 144), Modifier.fillMaxSize().padding(4.dp),
                                                    contentScale = ContentScale.Fit, placeholder = false)
                                            }
                                            if (value.isEmpty()) Text("None", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (isWide) Row(Modifier.weight(1f).padding(top = 12.dp)) {
                preview(Modifier.widthIn(max = 280.dp).padding(end = 20.dp))
                choices(Modifier.weight(1f))
            } else Column(Modifier.weight(1f).padding(top = 12.dp)) {
                preview(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                choices(Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                Text("Drawn by DiceBear: needs the internet while you make it; your avatar is kept on the device.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                PillButton("Cancel", null, primary = false, compact = true) { onClose() }
                PillButton("Save", Icons.Filled.Check, compact = true, modifier = Modifier.padding(start = 10.dp)) {
                    onSave(Avatars.withColour(AvatarMaker.encode(recipe), background)); onClose()
                }
            }
        }
    }
}

@Composable
private fun Swatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).card(CircleShape, focusScale = 1.12f) { onClick() }.background(colorOf(hex), CircleShape)
        .then(if (selected) Modifier.border(3.dp, Palette.focusRing, CircleShape) else Modifier.border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)))
}
