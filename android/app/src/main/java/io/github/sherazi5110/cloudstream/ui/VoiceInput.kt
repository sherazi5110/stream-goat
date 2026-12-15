package io.github.sherazi5110.cloudstream.ui

import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.sherazi5110.cloudstream.App
import kotlinx.coroutines.launch

/** Saying instead of typing (Search, Discover's Ask): [toggle] starts or stops listening; [listening] while it does. */
class VoiceInput internal constructor() {
    var listening by mutableStateOf(false)
        internal set
    internal var start: () -> Unit = {}
    internal var stop: () -> Unit = {}
    fun toggle() = if (listening) stop() else start()
}

/**
 * Voice typing: the device's own voice screen first (Google's, on most phones and TVs). Without one, the app
 * listens itself with the device's speech service (or Android 13+'s on-device one), after asking for the
 * microphone. The words go to [onText].
 */
@Composable
fun rememberVoiceInput(prompt: String, onText: (String) -> Unit): VoiceInput {
    val context = LocalContext.current
    val deliver by rememberUpdatedState(onText)
    val voice = remember { VoiceInput() }
    val recognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(Unit) { onDispose { recognizer.value?.destroy(); recognizer.value = null } }

    fun intent() = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        // Some speech services refuse a request that doesn't say which app it's from (error 5).
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    // Set below: the app's own listening, used when the device's voice screen comes back with no words.
    val fallback = remember { mutableStateOf<() -> Unit>({}) }
    val screen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }
        io.github.sherazi5110.cloudstream.GlitchReport.step("Voice screen answered: code ${r.resultCode}, ${if (said != null) "words" else "no words"}")
        when {
            said != null -> deliver(said)
            // Some voice screens (device makers' own, or one that didn't hear) come back empty: the app listens
            // itself instead of doing nothing. Back pressed on the voice screen (cancelled, no data) is left alone.
            r.resultCode != android.app.Activity.RESULT_CANCELED || r.data != null -> fallback.value()
            else -> App.toast("Didn't hear anything: press the mic and speak")
        }
    }

    /** Recording with the microphone for up to 6 s, written out by your own speech-to-text key (Settings). */
    var recording by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun recordWithKey() {
        val file = java.io.File(context.cacheDir, "voice-search.m4a").apply { delete() }
        val rec = runCatching {
            (if (android.os.Build.VERSION.SDK_INT >= 31) android.media.MediaRecorder(context) else @Suppress("DEPRECATION") android.media.MediaRecorder()).apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000); setAudioEncodingBitRate(64_000)
                setOutputFile(file.path); prepare(); start()
            }
        }.getOrElse { App.toast("The microphone didn't start: type it instead"); return }
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var done = false
        val finish: () -> Unit = finish@{
            if (done) return@finish
            done = true; recording = null; voice.listening = false
            runCatching { rec.stop() }; rec.release()
            App.toast("Writing out what you said…")
            App.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val text = runCatching { io.github.sherazi5110.cloudstream.SpeechToText.transcribe(file.readBytes(), "audio/mp4").joinToString(" ") { it.text }.trim() }
                file.delete()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    text.onSuccess { if (it.isNotBlank()) deliver(it) else App.toast("Didn't catch that: try again") }
                        .onFailure { App.toast("Speech to text failed: ${it.message ?: it.javaClass.simpleName}") }
                }
            }
        }
        recording = finish
        voice.listening = true
        App.toast("Listening… (6 seconds, or press the mic again when you're done)")
        handler.postDelayed({ finish() }, 6_000)
    }

    /** No speech service worked: your own key, else what to do. */
    fun lastResort(why: String) {
        io.github.sherazi5110.cloudstream.GlitchReport.step("Voice: $why")
        if (io.github.sherazi5110.cloudstream.SpeechToText.ready) recordWithKey()
        else App.toast("$why. Turn on Google's voice typing (or install the Google app), or add a speech-to-text key in " +
            "Settings → Metadata & integrations: type it for now")
    }

    /** The device's speech service, then (Android 13+) the on-device one, then [lastResort]. */
    fun listenHere(onDevice: Boolean = false) {
        val sr = runCatching {
            when {
                !onDevice && SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                android.os.Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                else -> null
            }
        }.getOrNull()
        io.github.sherazi5110.cloudstream.GlitchReport.step("Voice: the app listens (${if (sr == null) "no speech service" else if (onDevice) "on-device service" else "speech service"})")
        if (sr == null) { lastResort(if (onDevice) "The speech service refused" else "This device has no speech recognition"); return }
        recognizer.value?.destroy(); recognizer.value = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: android.os.Bundle?) {
                voice.listening = false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { deliver(it) }
                    ?: App.toast("Didn't catch that: try again")
            }
            override fun onError(error: Int) {
                voice.listening = false
                io.github.sherazi5110.cloudstream.GlitchReport.step("Voice: speech service error $error")
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> App.toast("Didn't catch that: try again")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> App.toast("Allow the microphone to use voice")
                    // The service refused or isn't working (5 client, 4/11 server, 8 busy, 12/13 language): the next way.
                    else -> android.os.Handler(android.os.Looper.getMainLooper()).post {
                        recognizer.value?.destroy(); recognizer.value = null
                        if (!onDevice && android.os.Build.VERSION.SDK_INT >= 33) listenHere(onDevice = true)
                        else lastResort(if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
                            "Voice needs the internet on this device" else "The speech service didn't work (error $error)")
                    }
                }
            }
            override fun onReadyForSpeech(params: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        voice.listening = true
        App.toast("Listening…")
        runCatching { sr.startListening(intent()) }.onFailure { voice.listening = false; lastResort("Voice didn't start") }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listenHere() else App.toast("Allow the microphone to use voice")
    }

    fallback.value = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) listenHere() else mic.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    voice.start = {
        val viaScreen = runCatching { screen.launch(intent()) }.isSuccess
        if (!viaScreen) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) listenHere() else mic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    voice.stop = { recording?.invoke() ?: run { recognizer.value?.stopListening(); voice.listening = false } }
    return voice
}
