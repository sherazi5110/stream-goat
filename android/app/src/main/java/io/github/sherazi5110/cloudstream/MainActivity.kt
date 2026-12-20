package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.CommonActivity
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.PendingRepo
import io.github.sherazi5110.cloudstream.ui.Tab

/**
 * The app's screen. It is the official app's MainActivity type (an AppCompatActivity), since extensions' settings
 * screens expect one (supportFragmentManager) and some check `activity is MainActivity`.
 */
class MainActivity : com.lagradost.cloudstream3.MainActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super: Android brings back an extension's window (CNCVerse's donation dialog) when the app is
        // reopened, and couldn't find its class, so the app closed at start.
        supportFragmentManager.fragmentFactory = ExtensionFragments
        super.onCreate(savedInstanceState)
        // Light icons on dark bars, whatever the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        CommonActivity.activity = this
        Smoothness.track(this)
        // TV: the on-screen keyboard covers the bottom of the screen instead of resizing the page, which moved the
        // settings up and down (it shook) while it opened.
        if (App.isTv) window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        // Only a fresh link: reopened from Recents or brought back after Android closed it in the background, the
        // window gets the old link again, and "Add repository" (or a sign-in) came back each time.
        if (savedInstanceState == null && intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) handle(intent)
        // Test builds: once, what the developer log is and why it can't be turned off.
        if (DevLog.enabled && !DevLog.noticeShown()) runCatching {
            android.app.AlertDialog.Builder(this).setTitle("Test build: developer logs")
                .setMessage("This test build sends error logs, crash reports and glitch reports to the developer, so problems on " +
                    "every device can be found and fixed. They include your device model, the app's steps and its error lines; " +
                    "passwords, tokens and email addresses are removed. This is part of testing and can't be turned off; " +
                    "release versions don't send anything.")
                .setPositiveButton("OK", null).show()
        }
        // The intro plays once per launch (not after rotation or returning to the app). It must never hold the
        // app up: besides its own clocks, this timer ends it and redraws the window, whatever the animation does.
        intro.value = savedInstanceState == null && Settings.startupAnimation
        if (intro.value) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ endIntro() }, INTRO_LIMIT_MS)
        setContent {
            io.github.sherazi5110.cloudstream.ui.TvScale {
                CloudStreamTheme {
                    io.github.sherazi5110.cloudstream.ui.TvKeyboard.Provide { AppRoot() }
                    // Over every screen, the player included.
                    io.github.sherazi5110.cloudstream.ui.GlitchDialog()
                    io.github.sherazi5110.cloudstream.ui.GitHubReportQr()
                    if (intro.value) io.github.sherazi5110.cloudstream.ui.IntroScreen { endIntro() }
                }
            }
        }
    }

    private val intro = androidx.compose.runtime.mutableStateOf(false)
    private val shake by lazy { ShakeToReport(this) }

    /**
     * Holding OK on a title opens its menu (Mark as watched, Hide, Remove…). The remote keeps sending OK while it's
     * held: those repeats went to the menu's first entry as soon as it opened, and letting go picked it (holding OK
     * on History marked a title watched). The repeats are dropped, so the menu waits for you to choose.
     */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val ok = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
            event.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER || event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A
        if (ok && event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount > 0) return true
        // A text box selected with the remote opens the keyboard only now (TvKeyboard).
        if (ok && event.action == android.view.KeyEvent.ACTION_DOWN) io.github.sherazi5110.cloudstream.ui.TvKeyboard.okPressed()
        val arrow = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
            event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
        if (arrow && event.action == android.view.KeyEvent.ACTION_DOWN &&
            runCatching { io.github.sherazi5110.cloudstream.ui.FocusKeeper.arrowWithoutSelection() }.getOrDefault(false)) return true
        // A text box with the selection (keyboard closed): ▲/▼ leave it (#118).
        val vertical = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
        if (vertical && App.isTv && io.github.sherazi5110.cloudstream.ui.TvKeyboard.fieldFocused) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN &&
                io.github.sherazi5110.cloudstream.ui.TvKeyboard.moveOut(event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) return true
            if (event.action == android.view.KeyEvent.ACTION_UP) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        PhoneRemote.appVisible = true
        shake.start()
        // Back in the app: what was finished meanwhile in another WeTrakr app shows here (at most every 2 minutes).
        App.scope.launch { runCatching { WeTrakrSync.pull() } }
        // And what changed on the other devices (the shared Google Drive backup).
        CloudBackup.soon()
    }

    override fun onPause() {
        PhoneRemote.appVisible = false
        shake.stop()
        super.onPause()
    }

    private fun endIntro() {
        if (!intro.value) return
        intro.value = false
        window?.decorView?.let { it.invalidate(); it.requestLayout() }
    }

    override fun onStop() {
        // Leaving the app during the intro: come back to the app itself.
        endIntro()
        // Google Drive backup: save what changed before the app is put away.
        CloudBackup.soon(always = true)
        // Test builds: this run's errors go to the developer.
        DevLog.session()
        super.onStop()
    }

    private companion object {
        /** The intro takes about 3.7 s; after this it's gone no matter what. */
        const val INTRO_LIMIT_MS = 6000L
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        if (CommonActivity.activity === this) CommonActivity.activity = null
        super.onDestroy()
    }

    /** cloudstreamrepo://… and https://cs.repo/… links open the Add repository dialog. */
    private fun handle(intent: Intent?) {
        val data = intent?.data?.toString() ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        if (Trackers.handleRedirect(data)) { Nav.select(Tab.MORE); return }
        PendingRepo.url = data
        Nav.select(Tab.EXTENSIONS)
    }
}

/** Windows (fragments) Android brings back: an extension's from its own code, else left out instead of closing the app. */
object ExtensionFragments : androidx.fragment.app.FragmentFactory() {
    override fun instantiate(classLoader: ClassLoader, className: String): androidx.fragment.app.Fragment =
        runCatching { super.instantiate(classLoader, className) }.getOrElse { first ->
            PluginManager.loaded.values.firstNotNullOfOrNull { p ->
                runCatching { super.instantiate(p.loader, className) }.getOrNull()
            } ?: run {
                android.util.Log.w("MainActivity", "Left out $className (its extension isn't loaded)", first)
                Gone()
            }
        }

    /** Takes the missing window's place and removes itself. */
    class Gone : androidx.fragment.app.Fragment() {
        override fun onStart() {
            super.onStart()
            view?.post { runCatching { parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss() } }
                ?: android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching { parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss() }
                }
        }
    }
}
