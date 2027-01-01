package br.com.lume

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** [status] is the HTTP answer, or 0 when the failure was something else. */
class ServiceError(msg: String, val status: Int = 0) : Exception(msg)
fun request(url: String, body: JSONObject? = null, key: String? = null, timeout: Int = 25000, onExpiry: ((Long) -> Unit)? = null): JSONObject {
    val http = URL(url).openConnection() as HttpsURLConnection
    try {
        http.connectTimeout = minOf(timeout, 4500)
        http.readTimeout = timeout
        http.instanceFollowRedirects = false
        if (onExpiry != null) http.setRequestProperty("User-Agent", "Lume/1.6 (br.com.lume; personal Android display)")
        if (body != null) {
            http.requestMethod = "POST"
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json")
            http.setRequestProperty("x-goog-api-key", key)
            val bytes = body.toString().toByteArray()
            http.setFixedLengthStreamingMode(bytes.size)
            http.outputStream.use { it.write(bytes) }
        }
        when (http.responseCode) {
            in 200..299 -> return http.inputStream.bufferedReader().use { JSONObject(it.readText()) }.also { onExpiry?.invoke(http.expiration) }
            429 -> throw ServiceError("Limite de consultas atingido. Tente mais tarde.")
            400, 401, 403 -> throw ServiceError(if (key != null) "Confira sua chave em Ajustes." else "Confira o nome da cidade.")
            else -> throw ServiceError("Serviço indisponível. Tente de novo em instantes.")
        }
    } finally { http.disconnect() }
}

data class Turn(val user: Boolean, val message: String, val card: Briefing? = null, val checklistId: String? = null)
const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/"
// Both text and speech use server-sent events. Never log API keys, prompts or audio.
fun geminiEvents(url: String, body: JSONObject, secret: String, consume: (JSONObject) -> Unit) {
    val http = URL(url).openConnection() as HttpsURLConnection
    try {
        http.connectTimeout = 4500
        http.readTimeout = 18000
        http.instanceFollowRedirects = false
        http.requestMethod = "POST"
        http.doOutput = true
        http.setRequestProperty("Content-Type", "application/json")
        http.setRequestProperty("Accept", "text/event-stream")
        http.setRequestProperty("Accept-Encoding", "identity")
        http.setRequestProperty("x-goog-api-key", secret)
        val bytes = body.toString().toByteArray()
        http.setFixedLengthStreamingMode(bytes.size)
        http.outputStream.use { it.write(bytes) }
        when (val status = http.responseCode) {
            in 200..299 -> Unit
            429 -> throw ServiceError("Limite de consultas atingido. Tente mais tarde.", status)
            401,403 -> throw ServiceError("Confira a chave e as permissões em Ajustes.", status)
            else -> throw ServiceError("Serviço indisponível (HTTP $status).", status)
        }
        http.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            readEvents(reader) { raw ->
                val event = JSONObject(raw)
                if (event.has("error") || event.optString("event_type") in listOf("error","interaction.failed"))
                    throw ServiceError("A transmissão foi interrompida.")
                consume(event)
            }
        }
    } finally { http.disconnect() }
}

fun readEvents(reader: java.io.BufferedReader, consume: (String) -> Unit) {
    val data = StringBuilder()
    while (true) {
        val line = reader.readLine()
        if (line.isNullOrEmpty()) {
            if (data.isNotEmpty()) {
                val raw = data.toString()
                if (raw == "[DONE]") return
                consume(raw)
                data.clear()
            }
            if (line == null) return
        } else if (line.startsWith("data:")) {
            if (data.isNotEmpty()) data.append('\n')
            data.append(line.substring(5).removePrefix(" "))
        }
    }
}

/**
 * Asks the first model and, when the service refuses it before anything was written, the next one: a model over its
 * quota, busy or withdrawn does not leave the person without an answer. A refused key is refused by all of them.
 */
fun <T> firstThatAnswers(models: List<String>, started: () -> Boolean, ask: (String) -> T): T {
    for (model in models.dropLast(1)) try {
        return ask(model)
    } catch (e: ServiceError) {
        if (e.status == 401 || e.status == 403 || started()) throw e
    }
    return ask(models.last())
}

object Gemini {
    /** Whether the service takes this key: null when it could not be reached to tell. */
    fun accepts(secret: String): Boolean? = runCatching {
        val http = URL(GEMINI + "models?pageSize=1").openConnection() as HttpsURLConnection
        try {
            http.connectTimeout = 6000
            http.readTimeout = 8000
            http.instanceFollowRedirects = false
            http.setRequestProperty("x-goog-api-key", secret)
            when (http.responseCode) { in 200..299 -> true; 400, 401, 403 -> false; else -> null }
        } finally { http.disconnect() }
    }.getOrNull()

    const val MODEL = "gemini-helium"
    const val MODEL_NAME = "Gemini Helium"
    /** The economical one, for when the first cannot answer. */
    const val RESERVE = "gemini-3.5-flash-lite"

    fun question(prompt: String, messages: JSONArray, search: Boolean): JSONObject {
        // Left alone, Helium thinks at length before the first word. Whoever asked out loud is waiting for it.
        val thinking = JSONObject().put("thinkingLevel", if (search) "low" else "minimal")
        val payload = JSONObject().put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            .put("contents", messages)
            .put("generationConfig", JSONObject().put("thinkingConfig", thinking))
        if (search) payload.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        return payload
    }

    fun ask(vault: Vault, history: List<Turn>, query: String, search: Boolean, onText: (String) -> Unit = {}): String {
        val secret = try { vault.read() } catch (_: Exception) { throw ServiceError("Salve a chave novamente em Ajustes.") }
        val prompt = "Você é o Lume. Responda em português do Brasil com clareza e brevidade, sem markdown. Comece com uma frase curta que responda diretamente à pergunta. " +
            "Converse com simpatia, também quando perguntarem como você está. Não execute ações nem alegue acesso ao dispositivo. " +
            "Timers, alarmes, lembretes, listas, música, volume e clima o próprio Lume resolve ao ouvir o pedido. Se a frase parecer um pedido desses que saiu incompleto, " +
            "diga em uma frase como repetir, por exemplo “timer de cinco minutos”. Hoje é ${now().fmt("dd/MM/yyyy")}."
        val messages = JSONArray()
        fun add(role: String, value: String) {
            messages.put(JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", value))))
        }
        history.takeLast(4).dropWhile { !it.user }.forEach { add(if (it.user) "user" else "model", it.message) }
        add("user", query)
        val payload = question(prompt, messages, search)
        val reply = StringBuilder()
        val sources = linkedSetOf<String>()
        fun read(event: JSONObject) {
            val candidate = event.optJSONArray("candidates")?.optJSONObject(0) ?: return
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            val before = reply.length
            if (parts != null) for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (!part.optBoolean("thought")) reply.append(part.optString("text"))
            }
            if (before < reply.length) onText(reply.toString().trimStart())
            val chunks = candidate.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
            if (chunks != null) for (i in 0 until chunks.length()) {
                chunks.optJSONObject(i)?.optJSONObject("web")?.optString("title")
                    ?.takeIf { it.isNotBlank() }?.let(sources::add)
            }
        }
        firstThatAnswers(listOf(MODEL, RESERVE), { reply.isNotEmpty() }) { model ->
            geminiEvents(GEMINI + "models/$model:streamGenerateContent?alt=sse", payload, secret, ::read)
        }
        val answer = reply.toString().trim()
        if (answer.isBlank()) throw ServiceError("Não encontrei uma resposta.")
        if (!search) return answer
        val note = if (sources.isEmpty()) "sem fontes verificadas" else sources.take(4).joinToString(", ")
        return "$answer\n\nFontes · $note"
    }
}
