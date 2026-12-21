package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.flow.first

/**
 * TV remotes: the on-screen keyboard opens when you press OK on a text box, not as soon as the selection moves onto
 * it (moving through Settings kept popping it up). For every text box in the app at once: a text box's request for the
 * keyboard waits here until OK is pressed ([MainActivity] calls [okPressed]). Phones and tablets are unchanged.
 */
object TvKeyboard {
    /** OK was pressed while a text box was waiting for it. */
    private var allowed by mutableStateOf(false)

    /**
     * A text box has the selection (its keyboard request is open). The remote's ▲/▼ then move to the next item
     * instead of staying in the box: on some boxes (Xiaomi Mi Box 2) the text box kept them and the remote was stuck
     * (#118). [MainActivity] asks [moveOut].
     */
    @Volatile var fieldFocused = false
        private set
    private var focusManager: androidx.compose.ui.focus.FocusManager? = null

    fun okPressed() { allowed = true }

    /** ▲ or ▼ in a text box: the selection moves out of it. True when it did. */
    fun moveOut(down: Boolean): Boolean {
        if (!fieldFocused) return false
        return runCatching { focusManager?.moveFocus(if (down) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up) }
            .getOrNull() == true
    }

    /** The selected text box's request for a keyboard: the phone remote types into it through its own connection. */
    @Volatile private var request: androidx.compose.ui.platform.PlatformTextInputMethodRequest? = null
    /** Counts the text boxes selected (the phone remote reloads its box when another one is selected). */
    @Volatile var serial = 0
        private set

    @OptIn(ExperimentalComposeUiApi::class)
    private val interceptor = PlatformTextInputInterceptor { request, next ->
        // Phones and tablets: the keyboard opens at once, as before (only the phone remote's typing is added).
        allowed = !isTv || !io.github.sherazi5110.cloudstream.Settings.keyboardOnOk
        fieldFocused = true
        this.request = request
        serial++
        try {
            snapshotFlow { allowed }.first { it }
            next.startInputMethod(request)
        } finally {
            allowed = false
            if (this.request === request) { this.request = null; fieldFocused = false }
        }
    }

    /** The selected text box, as the phone remote sees it. Main thread. */
    data class Field(val text: String, val password: Boolean, val number: Boolean, val multiLine: Boolean)

    private fun <T> withConnection(f: (android.view.inputmethod.InputConnection, android.view.inputmethod.EditorInfo) -> T): T? {
        val r = request ?: return null
        val info = android.view.inputmethod.EditorInfo()
        val ic = runCatching { r.createInputConnection(info) }.getOrNull() ?: return null
        return try { f(ic, info) } finally { runCatching { ic.closeConnection() } }
    }

    private fun textOf(ic: android.view.inputmethod.InputConnection): String =
        ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text?.toString()
            ?: ((ic.getTextBeforeCursor(10_000, 0) ?: "").toString() + (ic.getTextAfterCursor(10_000, 0) ?: ""))

    /** What's in the selected text box (null without one). */
    fun field(): Field? = withConnection { ic, info ->
        val cls = info.inputType and android.text.InputType.TYPE_MASK_CLASS
        val variation = info.inputType and android.text.InputType.TYPE_MASK_VARIATION
        val password = cls == android.text.InputType.TYPE_CLASS_TEXT && variation in setOf(
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) ||
            cls == android.text.InputType.TYPE_CLASS_NUMBER && variation == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        // A password's text never goes to the phone: typing there replaces it.
        Field(if (password) "" else textOf(ic), password, cls == android.text.InputType.TYPE_CLASS_NUMBER || cls == android.text.InputType.TYPE_CLASS_PHONE,
            info.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0)
    }

    /**
     * Makes the selected text box hold [text] (only what changed is replaced, so the box's cursor and checks behave
     * as with typing), then presses its Done / Search / Go when [submit]. False without a text box.
     */
    fun setText(text: String, submit: Boolean): Boolean = withConnection { ic, info ->
        ic.beginBatchEdit()
        try {
            val cur = textOf(ic)
            if (cur != text) {
                val start = cur.commonPrefixWith(text).length
                val end = minOf(cur.length - start, text.length - start).let { room -> cur.substring(start).commonSuffixWith(text.substring(start)).length.coerceAtMost(room) }
                ic.finishComposingText()
                ic.setSelection(start, cur.length - end)
                ic.commitText(text.substring(start, text.length - end), 1)
            }
        } finally { ic.endBatchEdit() }
        if (submit) {
            val action = info.imeOptions and android.view.inputmethod.EditorInfo.IME_MASK_ACTION
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_NONE || action == android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED) {
                if (info.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) ic.commitText("\n", 1)
                else ic.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            } else ic.performEditorAction(action)
        }
        true
    } ?: false

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun Provide(content: @Composable () -> Unit) {
        val fm = androidx.compose.ui.platform.LocalFocusManager.current
        androidx.compose.runtime.SideEffect { focusManager = fm }
        InterceptPlatformTextInput(interceptor) { content() }
    }
}

/**
 * A search box the remote (or a keyboard's arrows) can always leave: ▲ and ▼ move the selection out of it, even
 * while the on-screen keyboard is closed and the box still has the selection (Music and YouTube search kept it).
 */
fun androidx.compose.ui.Modifier.dpadLeaves(): androidx.compose.ui.Modifier = this.composed {
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.ui.Modifier.onPreviewKeyEvent { e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) {
            androidx.compose.ui.input.key.Key.DirectionDown -> fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
            androidx.compose.ui.input.key.Key.DirectionUp -> fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
            else -> false
        }
    }
}
