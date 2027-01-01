package br.com.lume

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

internal interface StreamingTranscript : AutoCloseable {
    fun feed(bytes: ByteArray, from: Int = 0)
    fun end()
    fun await(timeoutMs: Long): String?
    /** False once the connection failed or ended: nothing else will come from it. */
    val open: Boolean get() = true
}

internal class CloudTranscript(
    key: String,
    private val caption: (String) -> Unit,
) : WebSocketListener(), StreamingTranscript {
    private val result = CompletableFuture<String?>()
    private val pending = ByteArrayOutputStream()
    private val transcript = TranscriptionText()
    private var socket: WebSocket? = null
    private var ready = false
    private var started = false
    private var ended = false
    private var closed = false

    init {
        val request = Request.Builder().url(ENDPOINT).header("x-goog-api-key", key).build()
        socket = client.newWebSocket(request, this)
    }

    @Synchronized
    override fun onOpen(webSocket: WebSocket, response: Response) {
        if (closed) {
            webSocket.cancel()
            return
        }
        socket = webSocket
        send("setup", JSONObject()
            .put("model", "models/gemini-transcribe-live-1")
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT")))
            .put("realtimeInputConfig", JSONObject().put("automaticActivityDetection", JSONObject().put("disabled", true)))
            .put("inputAudioTranscription", JSONObject().put("mode", "VERBATIM")
                .put("languageCodes", JSONArray(SpeechApi.languages))
                .put("customVocabulary", JSONArray(SpeechApi.vocabulary))))
    }

    @Synchronized
    override fun onMessage(webSocket: WebSocket, text: String) {
        if (closed || result.isDone) return
        val envelope = runCatching { JSONObject(text) }.getOrNull() ?: return
        if (envelope.has("setupComplete")) {
            ready = true
            flush()
        }
        val content = envelope.optJSONObject("serverContent") ?: return
        val final = transcript.update(content)
        val preview = transcript.preview
        if (preview.isNotBlank()) caption(preview)
        // With one manually bounded turn, the first finalized segment after activityEnd
        // is usable immediately, even if turnComplete arrives as a separate message.
        if (ended && (final || content.optBoolean("turnComplete") && transcript.final.isNotEmpty())) {
            result.complete(transcript.final)
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { close() }
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { close() }

    @Synchronized
    override fun feed(bytes: ByteArray, from: Int) {
        if (closed || ended) return
        pending.write(bytes, from, bytes.size - from)
        if (pending.size() >= CHUNK) flush()
    }

    @Synchronized
    override fun end() {
        if (closed || ended) return
        ended = true
        flush()
    }

    override fun await(timeoutMs: Long): String? =
        runCatching { result.get(timeoutMs.coerceAtLeast(0), TimeUnit.MILLISECONDS) }.getOrNull()

    override val open: Boolean @Synchronized get() = !closed

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        pending.reset()
        result.complete(null)
        socket?.cancel()
    }

    private fun flush() {
        if (!ready || closed) return
        val audio = pending.toByteArray()
        pending.reset()
        if (!started && audio.isNotEmpty()) {
            started = true
            if (!sendInput("activityStart", JSONObject())) return
        }
        for (offset in audio.indices step CHUNK) {
            val data = Base64.encodeToString(audio, offset, minOf(CHUNK, audio.size - offset), Base64.NO_WRAP)
            if (!sendInput("audio", JSONObject().put("mimeType", "audio/pcm;rate=16000").put("data", data))) return
        }
        if (ended && started) sendInput("activityEnd", JSONObject())
    }

    private fun sendInput(name: String, value: JSONObject) = send("realtimeInput", JSONObject().put(name, value))

    private fun send(name: String, value: JSONObject): Boolean {
        if (socket?.send(JSONObject().put(name, value).toString()) == true) return true
        close()
        return false
    }

    companion object {
        private const val ENDPOINT = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        private const val CHUNK = 5 * FRAME
        private val client = OkHttpClient.Builder().connectTimeout(2500, TimeUnit.MILLISECONDS).build()
    }
}

internal class TranscriptionText {
    private val committed = mutableListOf<String>()
    private var interim = ""
    val final get() = committed.joinToString(" ")
    val preview get() = (committed + interim).filter(String::isNotBlank).joinToString(" ")

    fun update(content: JSONObject): Boolean {
        val partial = content.optJSONObject("interimInputTranscription")
        if (partial != null) interim = partial.optString("text").trim()
        val confirmed = content.optJSONObject("inputTranscription") ?: return false
        val segment = confirmed.optString("text").trim()
        if (segment.isNotEmpty()) committed.add(segment)
        interim = ""
        return true
    }
}
