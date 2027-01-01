package br.com.lume

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * The speech recognition that comes with Android, usually Google's: what hears the requests of who has no key of the Gemini.
 * It opens the microphone by itself, so the Lume must have let go of it. Not every Android has one.
 */
internal object AndroidSpeech {
    /** [text] is null when the service failed and blank when nobody spoke. [begun] is whether someone had already spoken. */
    class Heard(val text: String?, val begun: Boolean)
    interface Turn {
        val cancelled: Boolean
        val finished: Boolean
        fun partial(text: String)
        fun level(value: Float)
        fun ended()
    }

    @Volatile private var restUntil = 0L
    fun available(context: Context) = SystemClock.elapsedRealtime() >= restUntil && SpeechRecognizer.isRecognitionAvailable(context)

    /** Call it away from the main thread: it waits until the request is over. */
    fun listen(context: Context, turn: Turn): Heard {
        val main = Handler(Looper.getMainLooper())
        val result = CompletableFuture<String?>()
        var recognizer: SpeechRecognizer? = null
        var ready = false
        var begun = false
        var last = ""
        fun words(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { ready = true }
            override fun onBeginningOfSpeech() { begun = true }
            override fun onRmsChanged(rms: Float) { turn.level(((rms + 2) / 12).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { turn.ended() }
            override fun onPartialResults(partial: Bundle?) {
                val text = words(partial)
                if (text.isNotEmpty() && text != last) { begun = true; last = text; turn.partial(text) }
            }
            override fun onResults(results: Bundle?) { result.complete(words(results).ifEmpty { last }) }
            override fun onError(error: Int) {
                result.complete(when {
                    last.isNotEmpty() -> last
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ""
                    else -> null
                })
            }
            override fun onEvent(type: Int, params: Bundle?) {}
        }
        main.post {
            runCatching {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(listener)
                    startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
                }
            }.onFailure { result.complete(null) }
        }
        val started = SystemClock.elapsedRealtime()
        var stoppedAt = 0L
        try {
            while (!result.isDone && !turn.cancelled) {
                val time = SystemClock.elapsedRealtime()
                if (!ready && time - started > 3000 || time - started > 30_000 || stoppedAt > 0 && time - stoppedAt > 4000)
                    result.complete(last.ifEmpty { null })
                else if (turn.finished && stoppedAt == 0L) {
                    stoppedAt = time
                    main.post { runCatching { recognizer?.stopListening() } }
                }
                runCatching { result.get(50, TimeUnit.MILLISECONDS) }
            }
        } finally {
            main.post { runCatching { recognizer?.cancel(); recognizer?.destroy() } }
        }
        val text = result.getNow("")
        // A service that fails is left alone for a while, and the Lume hears by itself.
        if (text == null) restUntil = SystemClock.elapsedRealtime() + 5 * 60_000
        return Heard(text, begun)
    }
}
