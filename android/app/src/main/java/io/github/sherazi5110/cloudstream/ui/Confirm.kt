package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * "Delete …?" before anything is deleted or removed, so a slip of the finger (or the remote) loses nothing.
 * Shown by [ConfirmDialog] in AppRoot; Cancel is the safe default.
 */
object Confirm {
    class Ask(val title: String, val message: String?, val action: String, val run: () -> Unit)

    var pending by mutableStateOf<Ask?>(null)

    fun ask(title: String, message: String? = null, action: String = "Delete", run: () -> Unit) {
        pending = Ask(title, message, action, run)
    }
}

@Composable
fun ConfirmDialog() {
    val a = Confirm.pending ?: return
    SimpleDialog(a.title, { Confirm.pending = null }, confirm = a.action, onConfirm = { Confirm.pending = null; a.run() }) {
        Text(a.message ?: "This can't be undone.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    }
}
