// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.dp

/**
 * Settings → Appearance → Theme: the ready-made themes and your saved ones, the background style and tint, the accent
 * (swatches or any colour), a second colour for gradients, colours from the artwork, and the effects.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeSettings() {
    Heading("Themes")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemePreset.entries.forEach { p -> ThemeCard(p.label, p.mode, colorOf(p.accent), p.accent2?.let(::colorOf), ThemeState.preset == p) { ThemeState.apply(p) } }
        ThemeState.customThemes.forEach { t ->
            var ask by remember { mutableStateOf(false) }
            ThemeCard(t.name, t.mode, colorOf(t.accent), t.accent2?.let(::colorOf), ThemeState.custom == t, onLongClick = { ask = true }) { ThemeState.apply(t) }
            if (ask) SimpleDialog("Delete ${t.name}?", { ask = false }, confirm = "Delete", onConfirm = { ThemeState.deleteCustom(t); ask = false }) {
                Text("Your saved theme is removed; the look you have now stays.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    Hint("Hold a saved theme to delete it. Each profile has its own look.")

    Heading("Background")
    ChoiceChips(ThemeMode.entries, { it.label }, { ThemeState.mode == it }) { ThemeState.changeMode(it) }
    Text("Background tint", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    ChoiceChips(listOf(0, 1, 2), { when (it) { 0 -> "None"; 1 -> "A little"; else -> "A lot" } }, { ThemeState.tint == it }) { ThemeState.changeTint(it) }

    Heading("Accent colour")
    Swatches(ThemeState.accentHex) { ThemeState.changeAccent(it) }
    var picking by remember { mutableStateOf(false) }
    PillButton(if (picking) "Hide colour picker" else "Any colour…", null, primary = false, compact = true, modifier = Modifier.padding(top = 10.dp)) { picking = !picking }
    if (picking) ColourPicker(ThemeState.accentHex) { ThemeState.changeAccent(it) }

    Heading("Second colour")
    Hint("Buttons and selected chips become a gradient from the accent to this colour.")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip("None", ThemeState.accent2Hex == null, compact = true) { ThemeState.changeAccent2(null) }
    }
    Spacer(Modifier.height(8.dp))
    Swatches(ThemeState.accent2Hex ?: "") { ThemeState.changeAccent2(it) }
    var picking2 by remember { mutableStateOf(false) }
    PillButton(if (picking2) "Hide colour picker" else "Any colour…", null, primary = false, compact = true, modifier = Modifier.padding(top = 10.dp)) { picking2 = !picking2 }
    if (picking2) ColourPicker(ThemeState.accent2Hex ?: ThemeState.accentHex) { ThemeState.changeAccent2(it) }

    SwitchRow("Colours from artwork", "The accent glows in the colours of the title on screen.", ThemeState.fromArtwork) { ThemeState.changeFromArtwork(it) }

    var saving by remember { mutableStateOf(false) }
    PillButton("Save as my theme", null, compact = true, modifier = Modifier.padding(top = 12.dp)) { saving = true }
    if (saving) NameDialog("Save theme", "") { name -> saving = false; name?.let { ThemeState.saveCustom(it) } }

    Heading("Effects")
    SwitchRow("Glass blur", "Bars, sheets and dialogs blur what's behind them. Off: solid colours (smoother on slow TVs).", ThemeState.blur) { ThemeState.changeBlur(it) }
    SwitchRow("Film grain", "A fine texture over backdrops.", ThemeState.grain) { ThemeState.changeGrain(it) }
    Text("Animation speed", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
    ChoiceChips(Motion.entries, { it.label }, { ThemeState.motion == it }) { ThemeState.changeMotion(it) }
}

/** A theme's preview: its background with an accent button on it. */
@Composable
private fun ThemeCard(name: String, mode: ThemeMode, accent: Color, accent2: Color?, on: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val bg = when (mode) {
        ThemeMode.CINEMA -> Color(0xFF0B1216); ThemeMode.DARK -> Color(0xFF0C0C10); ThemeMode.AMOLED -> Color.Black
        ThemeMode.MIDNIGHT -> Color(0xFF0A0F1C); ThemeMode.GLASS -> Palette.ink(0.20f, of = accent)
    }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(132.dp).card(shape, onLongClick = onLongClick, onClick = onClick)
        .background(Brush.linearGradient(listOf(bg, androidx.compose.ui.graphics.lerp(bg, accent, if (mode == ThemeMode.GLASS) 0.45f else 0.18f))), shape)
        .then(if (on) Modifier.border(2.dp, Palette.focusRing, shape) else Modifier.border(1.dp, Palette.outline, shape))
        .padding(12.dp)) {
        Box(Modifier.fillMaxWidth().height(22.dp).background(Brush.horizontalGradient(listOf(accent, accent2 ?: accent)), RoundedCornerShape(50)))
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
        Text(mode.label, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(current: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Accent.entries.forEach { a ->
            val on = current.equals(a.hex, true)
            Box(Modifier.size(40.dp).card(CircleShape) { onPick(a.hex) }.background(colorOf(a.hex), CircleShape)
                .then(if (on) Modifier.border(3.dp, Palette.focusRing, CircleShape) else Modifier))
        }
    }
}

/**
 * Any colour: hue, saturation and brightness sliders (← → on a remote) with a preview, or a hex code typed in.
 * [onPick] gets "#rrggbb".
 */
@Composable
internal fun ColourPicker(initial: String, onPick: (String) -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.parseColor(initial), it) } }
    var h by remember { mutableStateOf(start[0]) }
    var sat by remember { mutableStateOf(start[1]) }
    var v by remember { mutableStateOf(start[2]) }
    var hex by remember { mutableStateOf(initial) }
    fun current() = "#%06x".format(android.graphics.Color.HSVToColor(floatArrayOf(h, sat, v)) and 0xffffff)
    fun publish() { hex = current(); onPick(hex) }
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(colorOf(current()), RoundedCornerShape(14.dp)).border(1.dp, Palette.outline, RoundedCornerShape(14.dp)))
            OutlinedTextField(hex, { t ->
                hex = t.trim()
                if (hex.matches(Regex("#?[0-9a-fA-F]{6}"))) {
                    val full = if (hex.startsWith("#")) hex else "#$hex"
                    FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.parseColor(full), it) }.let { h = it[0]; sat = it[1]; v = it[2] }
                    onPick(full.lowercase())
                }
            }, singleLine = true, label = { Text("Hex code") }, modifier = Modifier.tvKeyboard().remoteStop().padding(start = 14.dp).width(180.dp))
        }
        val rainbow = Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })
        PickerSlider("Colour", h, 0f..360f, rainbow) { h = it; publish() }
        PickerSlider("Strength", sat, 0f..1f, Brush.horizontalGradient(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v)))) { sat = it; publish() }
        PickerSlider("Brightness", v, 0.2f..1f, Brush.horizontalGradient(listOf(Color.hsv(h, sat, 0.2f), Color.hsv(h, sat, 1f)))) { v = it; publish() }
    }
}

@Composable
private fun PickerSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, track: Brush, onChange: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 10.dp).background(track, RoundedCornerShape(5.dp)))
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        // Remote: ←/→ change the value, ↑/↓ move to the next setting (the slider took them and only moved).
        Slider(value, onChange, valueRange = range, modifier = Modifier.remoteStop().fillMaxWidth().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent.keyCode
            if (k != android.view.KeyEvent.KEYCODE_DPAD_UP && k != android.view.KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown)
                focus.moveFocus(if (k == android.view.KeyEvent.KEYCODE_DPAD_UP) androidx.compose.ui.focus.FocusDirection.Up else androidx.compose.ui.focus.FocusDirection.Down)
            true
        },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent))
    }
}

/** The film grain over backdrops (Settings → Appearance → Film grain): one small noise tile, repeated. */
fun Modifier.grain(alpha: Float = 0.07f): Modifier = if (!ThemeState.grain || io.github.sherazi5110.cloudstream.Memory.saver) this else this.then(
    Modifier.drawWithCache {
        val brush = androidx.compose.ui.graphics.ShaderBrush(androidx.compose.ui.graphics.ImageShader(Grain.tile,
            androidx.compose.ui.graphics.TileMode.Repeated, androidx.compose.ui.graphics.TileMode.Repeated))
        onDrawWithContent { drawContent(); drawRect(brush, alpha = alpha) }
    })

private object Grain {
    val tile: androidx.compose.ui.graphics.ImageBitmap by lazy {
        val size = 160
        val r = java.util.Random(7)
        val px = IntArray(size * size) { val g = r.nextInt(256); android.graphics.Color.argb(255, g, g, g) }
        android.graphics.Bitmap.createBitmap(px, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/**
 * The artwork's own colour for "Colours from artwork": the most vivid colour of a poster or backdrop (greys, near
 * blacks and near whites left out), brightened enough to read as an accent.
 */
object ArtworkColour {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun of(key: String, image: coil3.Image): Color? = cache[key]?.let { Color(it) } ?: runCatching {
        val bmp = (image as? coil3.BitmapImage)?.bitmap ?: return null
        // Scaled straight from the picture (a full ARGB copy of a backdrop was ~8 MB, never freed).
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 32, 32, true)
        val px = IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
        if (small !== bmp) small.recycle()
        vivid(px)?.also { cache[key] = it }?.let { Color(it) }
    }.getOrNull()

    /** The vivid colour of [argb]: hues weighted by how saturated and bright they are; null for a grey picture. */
    internal fun vivid(argb: IntArray): Int? {
        val buckets = DoubleArray(36); val sums = Array(36) { DoubleArray(3) }
        val hsv = FloatArray(3)
        for (p in argb) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.28f || hsv[2] < 0.22f || hsv[2] > 0.98f && hsv[1] < 0.4f) continue
            val w = (hsv[1] * hsv[2]).toDouble()
            val b = (hsv[0] / 10f).toInt().coerceIn(0, 35)
            buckets[b] += w; sums[b][0] += hsv[0] * w; sums[b][1] += hsv[1] * w; sums[b][2] += hsv[2] * w
        }
        val best = buckets.indices.maxByOrNull { buckets[it] } ?: return null
        if (buckets[best] < 1.0) return null
        val w = buckets[best]
        return android.graphics.Color.HSVToColor(floatArrayOf((sums[best][0] / w).toFloat(), (sums[best][1] / w).toFloat().coerceIn(0.45f, 0.9f),
            (sums[best][2] / w).toFloat().coerceIn(0.75f, 1f)))
    }
}
