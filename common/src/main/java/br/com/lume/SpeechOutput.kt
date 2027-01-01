package br.com.lume

import android.content.Context
import android.media.*
import android.os.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

val voices = listOf("Aoede" to "Feminina", "Charon" to "Masculina", "Kore" to "Feminina", "Fenrir" to "Masculina")
enum class Tone(val title: String, val style: String) {
    NATURAL("Natural", "Converse com naturalidade e simpatia."),
    BRIGHT("Animado", "Fale com entusiasmo, sorriso na voz e ritmo ágil."),
    FORMAL("Formal", "Fale com precisão e tom profissional, sereno e formal."),
    SOFT("Calmo", "Fale de forma tranquila, suave e acolhedora.")
}

fun spokenText(text: String) = text.replace(Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")) {
    val h = it.groupValues[1].toInt()
    val m = it.groupValues[2].toInt()
    (if (h == 1) "uma hora" else if (h == 2) "duas horas" else "$h horas") +
        (if (m == 0) "" else if (m == 1) " e um minuto" else " e $m minutos")
}.replace(Regex("""°(?: *[Cc]\b)?""")," graus ").replace("**","").replace("…",".").trim()

// Do not commit a partial number, abbreviation, or token at a network chunk boundary.
private val boundaries = Regex("""[.!?…](?=\s)|\n|[,;](?=\s)""")
fun firstPhrase(text: String): String? {
    for (end in boundaries.findAll(text)) {
        val prefix = text.take(end.range.last+1).trim()
        if (prefix.length < 14 || (end.value in listOf(",",";") && prefix.length < 82)) continue
        if (prefix.substringAfterLast(' ').lowercase() in listOf("sr.","sra.","dr.","dra.","ex.","prof.","etc.")) continue
        return prefix
    }
    return if (text.length > 150) text.take(150).substringBeforeLast(' ', "").trim().takeIf { it.length >= 80 } else null
}

/** Says a reply. [begin] starts with the first words of an answer still being written and returns how to give the rest. */
interface Speaker {
    fun say(message: String, id: String, preview: Boolean = false)
    fun begin(first: String, id: String, preview: Boolean = false): (String) -> Unit
}

/** [onProblem] tells the person why a voice they asked to hear did not play. */
class SpeechOutput(private val context: Context, private val reactions: Reactions? = null, private val onProblem: (String) -> Unit = {}) : Speaker {
    private val prefs = context.getSharedPreferences("lume", Context.MODE_PRIVATE)
    private val vault = Vault(prefs)
    private val handler = Handler(Looper.getMainLooper())
    private var playing: Playback? = null
        set(value) { field = value; TalkOver.hold(this, value != null) }
    val voice get() = prefs.getInt("geminiVoice", prefs.getInt("offlineVoice",
        listOf(0,2,1,3).getOrNull(prefs.getInt("voiceId",0)) ?: 0)).coerceIn(voices.indices)
    val tone get() = Tone.entries.getOrElse(prefs.getInt("tone",0)) { Tone.NATURAL }
    val active get() = playing != null
    /** Whether there is a voice to speak with: the Gemini's, or the one of Android without a key. */
    val ready get() = vault.ready || AndroidVoice.available(context)
    val readLocal get() = prefs.getBoolean("readLocal",false) && prefs.getBoolean("speak",true)
    var onChange: (() -> Unit)? = null
    var synthesize: (Vault,String,String,String,(ByteArray)->Unit) -> Unit = SpeechApi::speak
    var onFirstAudio: (() -> Unit)? = null
    var onResult: ((Boolean) -> Unit)? = null

    fun stop() {
        val old = playing ?: return
        playing = null
        old.cancel()
        onChange?.invoke()
    }
    fun close() {
        onChange = null
        onFirstAudio = null
        onResult = null
        stop()
    }

    override fun say(message: String, id: String, preview: Boolean) {
        begin(message,id,preview)(message)
    }

    // Start the first phrase immediately. The caller supplies the complete answer once,
    // so even a long reply costs at most two synthesis requests, regardless of token count.
    override fun begin(first: String, id: String, preview: Boolean): (String) -> Unit {
        stop()
        val head = first.substringBefore("\n\nFontes ·").take(1600).trim()
        if (head.isEmpty() || !ready) {
            if (preview) onProblem("Este Android não tem voz instalada. Adicione a chave do Gemini em Ajustes.")
            reactions?.onDone(id)
            return {}
        }
        val session = Playback(id,preview,voices[voice].first,tone.style)
        playing = session
        onChange?.invoke()
        session.start(head)
        return { answer ->
            if (playing === session) {
                val full = answer.substringBefore("\n\nFontes ·").take(1600).trim()
                session.finish(if (full.startsWith(head)) full.drop(head.length).trim() else "")
            }
        }
    }

    private inner class Playback(val id: String, val preview: Boolean, val name: String, val style: String) {
        // Separate bounded queues let the second request overlap playback without reordering audio.
        private inner class Clip(val text: String) {
            val pcm = LinkedBlockingQueue<ByteArray>(12)
            var failure: Throwable? = null
        }
        private val sequence = LinkedBlockingQueue<Clip>(3)
        private val workers = mutableListOf<Thread>()
        @Volatile private var cancelled = false
        private var sealed = false
        private fun enqueue(text: String) {
            val clip = Clip(text)
            sequence.add(clip)
            if (text.isEmpty()) return
            workers += thread(name="lume-tts") {
                try {
                    if (cancelled) return@thread
                    val give = { bytes: ByteArray ->
                        if (cancelled) throw InterruptedException()
                        if (bytes.isNotEmpty()) clip.pcm.put(bytes)
                    }
                    if (vault.ready) synthesize(vault,spokenText(text),name,style,give)
                    else AndroidVoice.speak(context,spokenText(text),give)
                } catch (failure: Exception) {
                    clip.failure = failure
                } finally {
                    if (!cancelled) try { clip.pcm.put(ByteArray(0)) } catch (_: InterruptedException) {}
                }
            }
        }
        fun finish(rest: String) {
            if (sealed || cancelled) return
            sealed = true
            if (rest.isNotEmpty()) enqueue(rest)
            // The first clip may still be in the queue when a short answer completes.
            sequence.add(Clip(""))
        }
        fun start(text: String) {
            enqueue(text)
            workers += thread(name="lume-audio") {
                val result = runCatching { play() }
                handler.post {
                    if (playing !== this) return@post
                    playing = null
                    cancel()
                    if (preview && result.isFailure) {
                        val reason = (result.exceptionOrNull() as? ServiceError)?.message ?: "Não consegui tocar a voz. Confira a conexão."
                        onProblem(reason)
                    }
                    reactions?.onDone(id)
                    onResult?.invoke(result.isSuccess)
                    onChange?.invoke()
                }
            }
        }
        // The face moves with the voice: how loud this piece is, told when it is about to be heard.
        private fun loudness(bytes: ByteArray, from: Int, head: Int, written: Long) {
            if (reactions == null) return
            val end = minOf(from + 2400, bytes.size - 1)
            var sum = 0.0
            var n = 0
            for (i in from until end step 8) { val v = (bytes[i].toInt() and 255 or (bytes[i + 1].toInt() shl 8)).toDouble(); sum += v * v; n++ }
            val level = (kotlin.math.sqrt(sum / maxOf(n, 1)) / 5200).toFloat().coerceIn(0f, 1f)
            handler.postDelayed({ if (playing === this) reactions.voice(level) }, ((written / 2 - head) / 24).coerceIn(0, 300))
        }
        fun cancel() {
            cancelled = true
            workers.forEach { it.interrupt() }
        }
        private fun play() {
            val rate = 24000
            val channel = AudioFormat.CHANNEL_OUT_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(channel).setEncoding(encoding).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(4800,AudioTrack.getMinBufferSize(rate,channel,encoding))).build()
            var written = 0L
            var heard = false
            fun reportPlayback() {
                if (!heard && track.playbackHeadPosition > 0) {
                    heard = true
                    handler.post {
                        if (playing === this) {
                            reactions?.onStart(id)
                            onFirstAudio?.invoke()
                        }
                    }
                }
            }
            try {
                while (!cancelled) {
                    val clip = sequence.poll(35,TimeUnit.SECONDS) ?: error("Reply timed out")
                    if (clip.text.isEmpty()) break
                    while (!cancelled) {
                        val bytes = clip.pcm.poll(24,TimeUnit.SECONDS) ?: error("Audio timed out")
                        if (bytes.isEmpty()) {
                            clip.failure?.let { throw it }
                            break
                        }
                        if (written == 0L) track.play()
                        var offset = 0
                        while (offset < bytes.size && !cancelled) {
                            loudness(bytes, offset, track.playbackHeadPosition, written)
                            val n = track.write(bytes,offset,minOf(2400,bytes.size-offset),AudioTrack.WRITE_BLOCKING)
                            check(n > 0)
                            reportPlayback()
                            offset += n
                            written += n
                        }
                    }
                }
                val deadline = SystemClock.elapsedRealtime() + 3000
                while (!cancelled && track.playbackHeadPosition < written/2 && SystemClock.elapsedRealtime() < deadline)
                    Thread.sleep(15)
                if (!cancelled) reportPlayback()
                check(cancelled || written > 0) { "No audio returned" }
            } finally {
                try {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                    track.flush()
                } finally { track.release() }
            }
        }
    }
}
