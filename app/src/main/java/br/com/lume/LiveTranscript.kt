package br.com.lume

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// Capture never waits on Vosk. One session is capped at 25 seconds (800 kB).
// Only complete utterances can dispatch actions, never these changing hypotheses.
class LiveTranscript(context: Context, private val partial: (String) -> Unit) {
    private class Block(val bytes: ByteArray, val speech: Boolean)
    private val chunks = LinkedBlockingQueue<Block>()
    private val end = Block(ByteArray(0),false)
    @Volatile private var cancelled = false
    private val result = FutureTask {
        val decoder = SpeechDecoder.openTranscript(context) ?: return@FutureTask ""
        try {
            val completed = mutableListOf<String>()
            var previous = ""
            var gain = 1.0
            var loudest = 0.0
            var count = 0
            val packet = ByteArray(4*FRAME)
            val prefix = ByteArray(6400)
            decoder.accept(prefix, false)
            var packetCount = 0
            while (!cancelled) {
                val block = chunks.take()
                if (block === end) break
                val audio = block.bytes
                // One gain for the whole request, set by the loudest moment so far. Following each syllable flattens
                // the voice, and the model then misses more words.
                val level = energy(audio)
                if (block.speech && level > maxOf(6.0, loudest)) {
                    loudest = level
                    gain = (3000/loudest).coerceIn(1.0, 32.0)
                }
                if (gain > 1.05) amplify(audio,gain)
                audio.copyInto(packet, count * FRAME)
                if (++count < 4) continue
                count = 0
                val update = decoder.accept(packet, ++packetCount > 1)
                if (update.isEmpty()) continue
                val decoded = JSONObject(update)
                if (decoded.has("text")) completed.add(decoded.optString("text"))
                val hypothesis = (completed + decoded.optString("partial")).joinToString(" ").trim()
                if (hypothesis.isNotBlank() && hypothesis != previous && !cancelled) {
                    previous = hypothesis
                    partial(hypothesis)
                }
            }
            if (cancelled) "" else {
                if (count > 0) {
                    val tail = decoder.accept(packet.copyOf(count*FRAME), false)
                    if (tail.isNotBlank()) completed.add(JSONObject(tail).optString("text"))
                }
                completed.add(JSONObject(decoder.finalResult()).optString("text"))
                OfflineVoice.cleanTranscript(completed.joinToString(" ").trim())
            }
        } finally {
            runCatching { decoder.close() }
        }
    }
    init { thread(name = "lume-legendas") { result.run() } }
    fun feed(frame: ByteArray, speech: Boolean) { if (!result.isDone) chunks.offer(Block(frame.copyOf(),speech)) }
    fun end() { chunks.offer(end) }
    fun finish(timeoutMs: Long): String {
        return runCatching { result.get(timeoutMs, TimeUnit.MILLISECONDS) }.getOrElse {
            cancel()
            ""
        }
    }
    fun cancel() { cancelled = true; chunks.clear(); chunks.offer(end) }
}
