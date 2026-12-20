package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.PhoneRemote
import io.github.sherazi5110.cloudstream.Settings

/** Settings → Phone remote: on/off, the QR code and pairing code, and the paired phones. */
@Composable
internal fun PhoneRemoteSection() {
    var on by remember { mutableStateOf(Settings.phoneRemote) }
    var failed by remember { mutableStateOf(false) }
    SwitchRow("Phone remote", "Control this app from your phone's browser: arrows and OK, the player, the volume, and typing into any text box.", on) {
        on = it
        PhoneRemote.setEnabled(it)
        failed = it && !PhoneRemote.running
    }
    if (failed) Hint("Couldn't start it (no free port). Turn it off and on again.")
    if (!on || !PhoneRemote.running) {
        Hint("Turn it on, then scan the QR code with a phone on the same Wi-Fi as this device.")
        return
    }
    // Checked again every few seconds: a network that connects (or changes) after this page opened shows up.
    var tick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3000); tick++ } }
    val address = remember(tick, PhoneRemote.port) { PhoneRemote.address }
    val url = address?.let { "$it/?c=${PhoneRemote.code}" }
    // Checked again with the page (coming back from Android's settings screen).
    val canOpen = remember(tick) { PhoneRemote.canOpenFromBackground() }
    Heading("Connect a phone")
    if (url == null) {
        Text("Looking for this device's Wi-Fi address… If it doesn't show, check that this device is on Wi-Fi or Ethernet (a phone's hotspot works too).",
            style = MaterialTheme.typography.bodyMedium, color = Palette.error)
        // What each way of finding the address saw (for a photo when it doesn't work on a device).
        io.github.sherazi5110.cloudstream.HomeNetwork.details.takeIf { it.isNotBlank() }?.let {
            Text("Details: " + it.replace("\n", " · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            val bitmap = remember(url) { qrBitmap(url, 480).asImageBitmap() }
            Image(bitmap, "QR code to open the remote on your phone", Modifier.size(180.dp)
                .background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("1. Scan the code with your phone's camera.", style = MaterialTheme.typography.bodyMedium)
                Text("2. Enter this code on the phone:", style = MaterialTheme.typography.bodyMedium)
                Text(PhoneRemote.code, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp, color = Palette.accent)
                Text("No camera? Open", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                Text(address.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        PillButton("New code", Icons.Filled.Refresh, Modifier.padding(top = 10.dp), primary = false, compact = true) { PhoneRemote.newCode() }
        Hint("A new code stops others pairing with the old one; phones already paired stay paired.")
    }
    Heading("When Stream Goat isn't open")
    Hint("The remote keeps running in the background (a quiet notification shows it), and starts again when this device turns on. " +
        "The volume works from any app; a press on the remote brings Stream Goat back to the screen.")
    if (!canOpen) {
        Hint("To bring Stream Goat back from another app, Android needs \"Display over other apps\" for Stream Goat.")
        val ctx = androidx.compose.ui.platform.LocalContext.current
        PillButton("Allow opening from the phone", Icons.Filled.OpenInNew, Modifier.padding(top = 6.dp), primary = false, compact = true) {
            val pkg = android.net.Uri.parse("package:" + ctx.packageName)
            val opened = runCatching {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false) || runCatching {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false)
            if (!opened) io.github.sherazi5110.cloudstream.App.toast("This device has no such screen: open Settings → Apps → Special app access → Display over other apps")
        }
    } else Hint("✓ The phone can bring Stream Goat back from other apps.")
    Heading("Paired phones")
    if (PhoneRemote.phones.isEmpty()) Hint("None yet.")
    PhoneRemote.phones.toList().forEach { phone ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Palette.surface, RoundedCornerShape(12.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(phone.name, style = MaterialTheme.typography.titleMedium)
                Text("Last used " + ago(phone.seen), style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            }
            Box { PillButton("Remove", Icons.Filled.Delete, primary = false, compact = true) { PhoneRemote.remove(phone) } }
        }
    }
    Hint("Only devices on your home network can open the remote, and only after entering the code. Remove a phone to unpair it.")
}

private fun ago(at: Long): String {
    val m = (System.currentTimeMillis() - at) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / (24 * 60)} days ago"
    }
}
