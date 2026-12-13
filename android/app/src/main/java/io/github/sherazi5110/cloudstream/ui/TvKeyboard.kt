package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import kotlinx.coroutines.flow.first

/**
 * TV remotes: the on-screen keyboard opens when you press OK on a text box, not as soon as the selection moves onto
 * it (moving through Settings kept popping it up). For every text box in the app at once: a text box's request for the
 * keyboard waits here until OK is pressed ([MainActivity] calls [okPressed]). Phones and tablets are unchanged.
 */
object TvKeyboard {
    /** OK was pressed while a text box was waiting for it. */
    private var allowed by mutableStateOf(false)

    fun okPressed() { allowed = true }

    @OptIn(ExperimentalComposeUiApi::class)
    private val interceptor = PlatformTextInputInterceptor { request, next ->
        allowed = false
        try {
            snapshotFlow { allowed }.first { it }
            next.startInputMethod(request)
        } finally {
            allowed = false
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun Provide(content: @Composable () -> Unit) {
        if (!isTv || !io.github.sherazi5110.cloudstream.Settings.keyboardOnOk) return content()
        InterceptPlatformTextInput(interceptor) { content() }
    }
}
