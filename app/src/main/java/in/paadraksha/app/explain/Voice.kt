package `in`.paadraksha.app.explain

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.annotation.ChecksSdkIntAtLeast
import java.util.Locale

/**
 * TextToSpeech in ta-IN / hi-IN / en-IN. If the voice for a language is missing on the phone,
 * [speak] returns false and the UI keeps showing the text on screen (the fallback).
 */
class Speaker(context: Context) {
    private val silentQa = context.packageName.endsWith(".screeningqa")
    @Volatile private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }

    fun isAvailable(lang: AppLanguage): Boolean {
        if (!ready) return false
        val r = tts.isLanguageAvailable(Locale.forLanguageTag(lang.ttsTag))
        return r >= TextToSpeech.LANG_AVAILABLE
    }

    fun speak(text: String, lang: AppLanguage): Boolean {
        if (silentQa || !isAvailable(lang)) return false
        tts.language = Locale.forLanguageTag(lang.ttsTag)
        if (tts.voice?.isNetworkConnectionRequired != false) return false
        tts.setSpeechRate(0.9f)
        return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "paadraksha") == TextToSpeech.SUCCESS
    }

    fun stop() { if (ready) tts.stop() }
    fun shutdown() = tts.shutdown()
}

/**
 * Speech-to-text for the follow-up question, ONLY when the phone can do it offline
 * (privacy rule: no cloud calls). On Android 13+ we use the on-device recognizer when present;
 * otherwise we ask the default recognizer to prefer offline and the UI offers typing.
 */
class Listener(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    /** Must be called on the main thread (SpeechRecognizer requirement). */
    fun listen(lang: AppLanguage, onText: (String) -> Unit, onError: (Int) -> Unit) {
        stop()
        if (!onDeviceAvailable()) { onError(-1); return }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else onText(text)
                stop()
            }
            override fun onError(error: Int) { onError(error); stop() }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.ttsTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        })
        recognizer = r
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}
