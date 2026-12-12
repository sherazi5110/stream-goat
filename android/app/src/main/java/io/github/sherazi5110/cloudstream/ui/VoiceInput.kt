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

    val screen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { deliver(it) }
    }

    fun listenHere() {
        val sr = when {
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            android.os.Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else -> null
        }
        if (sr == null) {
            App.toast("This device has no speech recognition (install or turn on Google's voice typing): type it instead")
            return
        }
        recognizer.value?.destroy(); recognizer.value = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: android.os.Bundle?) {
                voice.listening = false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { deliver(it) }
                    ?: App.toast("Didn't catch that: try again")
            }
            override fun onError(error: Int) {
                voice.listening = false
                App.toast(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that: try again"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow the microphone to use voice"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice needs the internet on this device"
                    else -> "Voice didn't work (error $error): type it instead"
                })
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
        runCatching { sr.startListening(intent()) }.onFailure { voice.listening = false; App.toast("Voice didn't start: type it instead") }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listenHere() else App.toast("Allow the microphone to use voice")
    }

    voice.start = {
        val viaScreen = runCatching { screen.launch(intent()) }.isSuccess
        if (!viaScreen) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) listenHere() else mic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    voice.stop = { recognizer.value?.stopListening(); voice.listening = false }
    return voice
}
