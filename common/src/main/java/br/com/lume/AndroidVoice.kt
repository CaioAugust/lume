package br.com.lume

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The voice that comes with Android, usually Google's: how the Lume speaks for who has no key of the Gemini. */
object AndroidVoice {
    private const val RATE = 24000
    private var engine: TextToSpeech? = null

    fun available(context: Context) = context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()

    @Synchronized private fun engine(context: Context): TextToSpeech {
        engine?.let { return it }
        val started = CompletableFuture<Int>()
        val made = TextToSpeech(context.applicationContext) { started.complete(it) }
        val status = runCatching { started.get(8, TimeUnit.SECONDS) }.getOrDefault(TextToSpeech.ERROR)
        if (status != TextToSpeech.SUCCESS || made.setLanguage(Locale("pt", "BR")) < TextToSpeech.LANG_AVAILABLE) {
            made.shutdown()
            throw ServiceError("A voz do Android não está pronta em português.")
        }
        engine = made
        return made
    }

    /** Gives [text] as 24 kHz mono PCM. Call it away from the main thread. */
    @Synchronized fun speak(context: Context, text: String, consume: (ByteArray) -> Unit) {
        val voice = engine(context)
        val file = File.createTempFile("voz", ".wav", context.cacheDir)
        try {
            val done = CompletableFuture<Boolean>()
            voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (id == file.name) done.complete(true) }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (id == file.name) done.complete(false) }
            })
            val queued = voice.synthesizeToFile(text, Bundle(), file, file.name) == TextToSpeech.SUCCESS
            if (!queued || !runCatching { done.get(20, TimeUnit.SECONDS) }.getOrDefault(false)) {
                engine = null
                voice.shutdown()
                throw ServiceError("A voz do Android não respondeu.")
            }
            val pcm = wavePcm(file.readBytes(), RATE)
            for (from in pcm.indices step 9600) consume(pcm.copyOfRange(from, minOf(from + 9600, pcm.size)))
        } finally { file.delete() }
    }
}

/** The sound of a 16-bit WAV as mono PCM at [rate]. */
fun wavePcm(wav: ByteArray, rate: Int): ByteArray {
    val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
    var channels = 1
    var source = rate
    var at = 12
    while (at + 8 <= wav.size) {
        val name = String(wav, at, 4, Charsets.US_ASCII)
        val size = data.getInt(at + 4)
        val body = at + 8
        if (name == "fmt ") {
            check(data.getShort(body + 14).toInt() == 16) { "WAV is not 16-bit" }
            channels = data.getShort(body + 2).toInt()
            source = data.getInt(body + 4)
        } else if (name == "data") {
            val end = if (size <= 0 || body + size > wav.size) wav.size else body + size
            val frames = (end - body) / (2 * channels)
            if (frames == 0) return ByteArray(0)
            val out = ByteBuffer.allocate((frames.toLong() * rate / source).toInt() * 2).order(ByteOrder.LITTLE_ENDIAN)
            fun sample(i: Int) = data.getShort(body + minOf(i, frames - 1) * 2 * channels).toInt()
            for (i in 0 until out.capacity() / 2) {
                val x = i.toDouble() * source / rate
                val n = x.toInt()
                out.putShort(i * 2, (sample(n) + (sample(n + 1) - sample(n)) * (x - n)).toInt().toShort())
            }
            return out.array()
        }
        at = body + size + (size and 1)
    }
    return ByteArray(0)
}
