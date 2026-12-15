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

    @OptIn(ExperimentalComposeUiApi::class)
    private val interceptor = PlatformTextInputInterceptor { request, next ->
        allowed = !io.github.sherazi5110.cloudstream.Settings.keyboardOnOk
        fieldFocused = true
        try {
            snapshotFlow { allowed }.first { it }
            next.startInputMethod(request)
        } finally {
            allowed = false
            fieldFocused = false
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun Provide(content: @Composable () -> Unit) {
        if (!isTv) return content()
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
