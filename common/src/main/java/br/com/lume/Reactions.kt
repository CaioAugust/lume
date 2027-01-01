package br.com.lume

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.UtteranceProgressListener

private val cues = listOf(
    Mood.CONFUSED to Regex("""\b(nao entendi|como assim|nao tenho certeza|nao sei dizer)\b"""),
    Mood.LAUGH to Regex("""\b(k{3,}|(ha){2,}h?|(rs){2,}|piada|engracad[oa]|hilari[oa])\b|😂|🤣"""),
    Mood.CHEER to Regex("""\b(parabens|feliz aniversario|campe(ao|a|oes)|venceu|vitoria|golaco|conseguimos)\b|🎉|🏆"""),
    Mood.SAD to Regex("""\b(nao consegui|nao ouvi|sinto muito|infelizmente|triste|desculp[ae]|falhou|deu errado)\b"""),
    Mood.LOVE to Regex("""\b(te amo|adoro|amor|carinho|apaixonad[oa]|que fofo)\b|❤|😍"""),
    Mood.WOW to Regex("""\b(uau|nossa|incrivel|surpresa|impressionante)\b"""),
    Mood.WINK to Regex("""\b(combinado|por nada|de nada|pode deixar)\b|😉"""),
    Mood.HAPPY to Regex("""\b(salvei|pront[oa]|concluid[oa]|feliz|obrigad[oa]|que bom|bom dia|boa tarde)\b|😊"""),
    Mood.CURIOUS to Regex("""\?""")
)
fun expression(text: String, fallback: Mood = Mood.CALM): Mood {
    val normalized = text.simple() + if (text.trimEnd().endsWith("?")) "?" else ""
    return cues.firstOrNull { it.second.containsMatchIn(normalized) }?.first ?: fallback
}

// Keep expressions transient. Speech callbacks from an interrupted reply must not
// change the face of the next reply, the settings preview, or a ringing alarm.
class Reactions : UtteranceProgressListener() {
    private val handler = Handler(Looper.getMainLooper())
    private var serial = 0L
    private var speech = ""
    private var fallback = Mood.CALM
    private var sentenceEnd = -1
    var face: Eyes? = null
    var mood = Mood.CALM
        private set
    var quietUntil = 0L
        private set
    private val rest = Runnable { pose(Mood.CALM) }
    // What to do once the reply has been said in full; an interrupted reply skips it.
    private var then: (() -> Unit)? = null
    // Whether any of the reply was heard: without a voice it still needs time to be read.
    private var heard = false

    private fun pose(value: Mood) {
        mood = value
        face?.mood = value
    }
    fun react(value: Mood, duration: Long = 3000) {
        handler.removeCallbacks(rest)
        pose(value)
        handler.postDelayed(rest, duration)
    }
    /** How loud the voice is at this moment, from 0 to 1. */
    fun voice(level: Float) { face?.let { if (it.speaking) it.voice = level } }
    fun gesture(value: Gesture) { face?.gesture(value) }
    fun clear() {
        serial++
        handler.removeCallbacks(rest)
        speech = ""
        then = null
        pose(Mood.CALM)
        face = null
    }
    fun beginStream(first: String, tts: Speaker, done: () -> Unit): (String) -> Unit {
        serial++
        val token = serial
        heard = false
        speech = first
        then = done
        fallback = Mood.CALM
        sentenceEnd = -1
        segment(0)
        quietUntil = SystemClock.elapsedRealtime() + 900
        val finish = tts.begin(first, token.toString())
        return { answer ->
            if (serial == token) {
                speech = answer.take(3500)
                finish(answer)
            }
        }
    }
    fun reply(message: String, action: Mood, tts: Speaker?, then: (() -> Unit)? = null) {
        serial++
        this.then = then
        heard = false
        speech = message.take(3500)
        fallback = action
        sentenceEnd = -1
        segment(0)
        if (tts != null) {
            tts.say(speech, serial.toString())
            quietUntil = SystemClock.elapsedRealtime() + 900
            react(mood, 5000L + speech.length * 150L)
        } else if (then != null) {
            // Silent replies: time to read before going on.
            val id = serial
            handler.postDelayed({ if (id == serial) this.then?.also { this.then = null }?.invoke() }, readingTime(speech.length))
        }
    }
    private fun segment(start: Int) {
        if (start !in speech.indices || start <= sentenceEnd) return
        val end = speech.indexOfAny(charArrayOf('.', '!', '?', '\n'), start)
        sentenceEnd = if (end == -1) speech.lastIndex else end
        val value = expression(speech.substring(start, sentenceEnd + 1), fallback)
        react(value, if (start == 0) 3000 else 5000L + (speech.length - start) * 150L)
    }
    override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
        handler.post { if (id == serial.toString()) segment(start) }
    }
    override fun onStart(id: String) {
        handler.post {
            if (id == serial.toString()) {
                heard = true
                face?.speaking = true
                react(mood, 5000L + speech.length * 150L)
            }
        }
    }
    override fun onDone(id: String) = finish(id, true)
    private fun finish(id: String, complete: Boolean) {
        handler.post {
            if (id == serial.toString()) {
                face?.speaking = false
                face?.voice = 0f
                quietUntil = SystemClock.elapsedRealtime() + 450
                react(mood, 650)
                val next = then
                then = null
                if (complete && next != null) {
                    if (heard) next() else {
                        val reply = serial
                        handler.postDelayed({ if (reply == serial) next() }, readingTime(speech.length))
                    }
                }
            }
        }
    }
    @Deprecated("Android TTS callback")
    override fun onError(id: String) = onDone(id)
    override fun onStop(id: String, interrupted: Boolean) = finish(id, false)
}
