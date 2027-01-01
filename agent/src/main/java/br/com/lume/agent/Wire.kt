package br.com.lume.agent

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** A provider did not answer. [status] is its HTTP code, or 0 when it was not reached. [detail] is what it said. */
class Trouble(message: String, val status: Int, val detail: String = "") : Exception(message) {
    val passing get() = status == 0 || status == 408 || status == 429 || status >= 500
}

/** The one connection that is open, so "Parar" can close it. */
object Wire {
    @Volatile private var line: HttpURLConnection? = null
    fun cut() { line?.disconnect() }

    fun post(letter: Letter): JSONObject = talk(letter.url, letter.headers, letter.body)
    /** Asks the provider for its list of models, which costs nothing, to see if a key works. */
    fun check(url: String, headers: Map<String, String>) { talk(url, headers, null) }

    private fun talk(url: String, headers: Map<String, String>, body: JSONObject?): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        line = connection
        try {
            connection.connectTimeout = 15_000
            // A search with a strong model thinks for minutes before the first byte.
            connection.readTimeout = 300_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json")
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            if (status in 200..299) return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val answer = connection.errorStream?.bufferedReader()?.use { it.readText().take(4000) }.orEmpty()
            throw Trouble("HTTP $status", status, reason(answer, headers.values))
        } catch (e: IOException) {
            throw Trouble("Sem resposta", 0, e.javaClass.simpleName)
        } catch (e: org.json.JSONException) {
            throw Trouble("Resposta inválida", 502)
        } finally {
            line = null
            connection.disconnect()
        }
    }

    /** What the provider said, without anything that looks like the key. */
    fun reason(answer: String, secrets: Collection<String>): String {
        val error = runCatching { JSONObject(answer).let { it.optJSONObject("error") ?: it } }.getOrNull() ?: return ""
        var text = error.optString("message")
        // Which limit was reached comes after a long introduction.
        Regex("""Quota exceeded for [^*\n]+""").find(text)?.let { text = it.value }
        secrets.forEach { secret -> secret.removePrefix("Bearer ").takeIf { it.length > 8 }?.let { text = text.replace(it, "•••") } }
        return text.replace(Regex("""\b(sk-|AIza)[\w*.-]+"""), "•••").replace(Regex("\\s+"), " ").take(150)
    }
}
