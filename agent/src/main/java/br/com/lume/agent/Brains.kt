package br.com.lume.agent

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Prices in dollars per million tokens, as in docs/modelos-gemini.md and the providers' own pages on 25/12/2026. */
class Model(val id: String, val title: String, val input: Double, val output: Double, val cached: Double = input, val stored: Double = input,
            /** Requests longer than this many tokens cost [longer] times as much. */
            val long: Int = Int.MAX_VALUE, val longer: Int = 1) {
    fun price(fresh: Int, cache: Int, write: Int, out: Int): Double {
        val times = if (fresh + cache + write > long) longer else 1
        return times * (fresh * input + cache * cached + write * stored + out * output) / 1e6
    }
}

enum class Provider(val title: String, val company: String, val light: Model, val strong: Model, val brain: Brain) {
    GEMINI("Gemini", "Google", Model("gemini-3.5-flash-lite", "3.5 Flash-Lite", .30, 2.50), Model("gemini-helium", "Helium", 1.50, 7.50), GeminiBrain()),
    CLAUDE("Claude", "Anthropic", Model("claude-haiku-5-5", "Haiku 5.5", .10, .50, .01, .125, 100_000, 5),
        Model("claude-sonnet-5-6", "Sonnet 5.6", 2.0, 10.0, .10, 2.50), ClaudeBrain()),
    CHATGPT("ChatGPT", "OpenAI", Model("gpt-6-luna", "GPT-6 Luna", .10, .50, .01, .125), Model("gpt-6.2-sol", "GPT-6.2 Sol", 2.0, 10.0, .10, 2.50), OpenAiBrain());

    /** The company with its article, as it is said. */
    val whose get() = (if (this == GEMINI) "o " else "a ") + company
}

/** One request to a provider. */
class Letter(val url: String, val headers: Map<String, String>, val body: JSONObject)

/** What came back: what to keep in the conversation, exactly as received, and what it means. */
class Reply(val keep: List<JSONObject>, val calls: List<Call>, val text: String, val sources: List<Source>, val did: List<Step>, val cost: Double,
            /** The provider paused its own work and wants the same conversation sent again. */
            val more: Boolean = false,
            /** It ended without an answer, and why. */
            val trouble: String = "")

/** The way each provider writes a conversation. The history is only ever added to, never edited. */
interface Brain {
    fun asked(text: String): List<JSONObject>
    /** The results of the tools, and a [note] from the engine when there is one. */
    fun answers(calls: List<Call>, note: String?): List<JSONObject>
    fun letter(key: String, model: Model, strong: Boolean, role: String, tools: List<Tool>, web: Boolean, history: List<JSONObject>): Letter
    fun read(reply: JSONObject, model: Model): Reply
    fun send(letter: Letter): JSONObject = Wire.post(letter)
}

private fun array(items: Iterable<Any>) = JSONArray().apply { items.forEach { put(it) } }
private fun obj(vararg all: Pair<String, Any?>) = JSONObject().apply { all.forEach { (name, value) -> put(name, value) } }
fun host(url: String) = runCatching { URI(url).host.removePrefix("www.") }.getOrNull() ?: url.take(40)
private fun searched(query: String) = Step(Did.SEARCH, "Pesquisou “$query”")
private fun opened(url: String) = Step(Did.READ, "Leu ${host(url)}")
private fun List<Source>.clean() = filter { it.url.startsWith("https://") || it.url.startsWith("http://") }.distinctBy { it.url }

/** Gemini, by the Interactions API without storing the conversation at Google (store = false). */
open class GeminiBrain : Brain {
    override fun asked(text: String) = listOf(obj("type" to "user_input", "content" to text))
    override fun answers(calls: List<Call>, note: String?) = calls.map {
        obj("type" to "function_result", "name" to it.name, "call_id" to it.id, "result" to array(listOf(obj("type" to "text", "text" to it.result.orEmpty()))))
    } + if (note != null) asked(note) else emptyList()

    override fun letter(key: String, model: Model, strong: Boolean, role: String, tools: List<Tool>, web: Boolean, history: List<JSONObject>): Letter {
        val all = tools.map { obj("type" to "function", "name" to it.id, "description" to it.about, "parameters" to it.schema) } +
            if (web) listOf(obj("type" to "google_search"), obj("type" to "url_context")) else emptyList()
        val config = obj("thinking_level" to if (strong) "medium" else "low")
        // Google's own tools beside ours only work in this mode.
        if (web) config.put("tool_choice", "validated")
        return Letter("https://generativelanguage.googleapis.com/v1beta/interactions", mapOf("x-goog-api-key" to key),
            obj("model" to model.id, "store" to false, "system_instruction" to role, "input" to array(history), "tools" to array(all), "generation_config" to config))
    }

    override fun read(reply: JSONObject, model: Model): Reply {
        val steps = reply.optJSONArray("steps").objects { it }
        val calls = mutableListOf<Call>()
        val did = mutableListOf<Step>()
        val sources = mutableListOf<Source>()
        val text = StringBuilder()
        for (step in steps) when (step.optString("type")) {
            "function_call" -> calls += Call(step.optString("id"), step.optString("name"), step.optJSONObject("arguments") ?: JSONObject())
            "google_search_call" -> step.optJSONObject("arguments")?.optJSONArray("queries").strings().forEach { did += searched(it) }
            "url_context_call" -> step.optJSONObject("arguments")?.optJSONArray("urls").strings().forEach { did += opened(it) }
            "model_output" -> step.optJSONArray("content").objects { it }.filter { it.optString("type") == "text" }.forEach { part ->
                text.append(part.optString("text"))
                part.optJSONArray("annotations").objects { it }.filter { it.optString("type") == "url_citation" }
                    .forEach { sources += Source(it.optString("title"), it.optString("url")) }
            }
        }
        val usage = reply.optJSONObject("usage") ?: JSONObject()
        val cost = model.price(usage.optInt("total_input_tokens") + usage.optInt("total_tool_use_tokens"), 0, 0,
            usage.optInt("total_output_tokens") + usage.optInt("total_thought_tokens"))
        val status = reply.optString("status")
        return Reply(steps, calls, text.toString().trim(), sources.clean(), did, cost,
            trouble = if (status == "failed" || status == "incomplete" && calls.isEmpty() && text.isBlank()) "O Gemini parou antes de responder." else "")
    }
}

/** Claude, by the Messages API. */
class ClaudeBrain : Brain {
    override fun asked(text: String) = listOf(obj("role" to "user", "content" to array(listOf(obj("type" to "text", "text" to text)))))
    override fun answers(calls: List<Call>, note: String?): List<JSONObject> {
        val parts = calls.map {
            obj("type" to "tool_result", "tool_use_id" to it.id, "content" to it.result.orEmpty()).apply { if (it.failed) put("is_error", true) }
        } + if (note != null) listOf(obj("type" to "text", "text" to note)) else emptyList()
        return listOf(obj("role" to "user", "content" to array(parts)))
    }

    override fun letter(key: String, model: Model, strong: Boolean, role: String, tools: List<Tool>, web: Boolean, history: List<JSONObject>): Letter {
        // "direct": the results come to the conversation as they are, with no code running at Anthropic to filter them.
        val direct = array(listOf("direct"))
        val all = tools.map { obj("name" to it.id, "description" to it.about, "input_schema" to it.schema) } +
            if (web) listOf(
                obj("type" to "web_search_20260318", "name" to "web_search", "max_uses" to 8, "allowed_callers" to direct),
                obj("type" to "web_fetch_20260318", "name" to "web_fetch", "max_uses" to 6, "max_content_tokens" to 12_000,
                    "citations" to obj("enabled" to true), "allowed_callers" to direct)) else emptyList()
        val headers = mutableMapOf("x-api-key" to key, "anthropic-version" to "2026-10-21")
        val body = obj("model" to model.id, "max_tokens" to 12_000, "system" to role, "tools" to array(all), "messages" to array(history),
            "output_config" to obj("effort" to if (strong) "medium" else "low"), "cache_control" to obj("type" to "ephemeral"))
        if (strong) {
            // If the safety filter declines, Anthropic answers with another of its models in the same request.
            headers["anthropic-beta"] = "server-side-fallback-2026-07-01"
            body.put("fallbacks", "default")
        }
        return Letter("https://api.anthropic.com/v1/messages", headers, body)
    }

    override fun read(reply: JSONObject, model: Model): Reply {
        val content = echo(reply.optJSONArray("content").objects { it })
        val stop = reply.optString("stop_reason")
        val did = mutableListOf<Step>()
        val sources = mutableListOf<Source>()
        val text = StringBuilder()
        for (part in content) when (part.optString("type")) {
            "text" -> {
                text.append(part.optString("text"))
                part.optJSONArray("citations").objects { it }.forEach { sources += Source(it.optString("title"), it.optString("url")) }
            }
            "server_tool_use" -> part.optJSONObject("input")?.let { input ->
                if (part.optString("name") == "web_search") did += searched(input.optString("query")) else if (input.has("url")) did += opened(input.optString("url"))
            }
            "web_fetch_tool_result" -> part.optJSONObject("content")?.takeIf { it.has("url") }?.let {
                sources += Source(it.optJSONObject("content")?.optString("title").orEmpty(), it.optString("url"))
            }
        }
        val usage = reply.optJSONObject("usage") ?: JSONObject()
        val cost = model.price(usage.optInt("input_tokens"), usage.optInt("cache_read_input_tokens"), usage.optInt("cache_creation_input_tokens"), usage.optInt("output_tokens")) +
            .01 * (usage.optJSONObject("server_tool_use")?.optInt("web_search_requests") ?: 0)
        // A request cut by the size limit may have half a tool call.
        val calls = if (stop != "tool_use") emptyList() else content.filter { it.optString("type") == "tool_use" }
            .map { Call(it.optString("id"), it.optString("name"), it.optJSONObject("input") ?: JSONObject()) }
        return Reply(listOf(obj("role" to "assistant", "content" to array(content))), calls, text.toString().trim(), sources.clean(), did, cost,
            more = stop == "pause_turn",
            trouble = when {
                stop == "refusal" -> "O Claude não aceitou este pedido."
                stop == "max_tokens" && text.isBlank() -> "A resposta do Claude ficou longa demais."
                else -> ""
            })
    }

    /** After another model took over in the middle, only text and finished searches from before it may be sent back. */
    private fun echo(content: List<JSONObject>): List<JSONObject> {
        val turn = content.indexOfLast { it.optString("type") == "fallback" }
        if (turn < 0) return content
        val answered = content.mapNotNull { it.optString("tool_use_id").ifEmpty { null } }.toSet()
        return content.filterIndexed { i, part ->
            val type = part.optString("type")
            i >= turn || type == "text" || type == "server_tool_use" && part.optString("id") in answered || type.endsWith("_tool_result")
        }
    }
}

/** ChatGPT's models, by the Responses API without storing the conversation at OpenAI (store = false). */
class OpenAiBrain : Brain {
    override fun asked(text: String) = listOf(obj("role" to "user", "content" to text))
    override fun answers(calls: List<Call>, note: String?) =
        calls.map { obj("type" to "function_call_output", "call_id" to it.id, "output" to it.result.orEmpty()) } + if (note != null) asked(note) else emptyList()

    override fun letter(key: String, model: Model, strong: Boolean, role: String, tools: List<Tool>, web: Boolean, history: List<JSONObject>): Letter {
        val all = tools.map { obj("type" to "function", "name" to it.id, "description" to it.about, "parameters" to it.schema, "strict" to false) } +
            if (web) listOf(obj("type" to "web_search")) else emptyList()
        return Letter("https://api.openai.com/v1/responses", mapOf("Authorization" to "Bearer $key"),
            obj("model" to model.id, "store" to false, "instructions" to role, "input" to array(history), "tools" to array(all),
                "reasoning" to obj("effort" to if (strong) "medium" else "low"), "max_output_tokens" to 12_000))
    }

    override fun read(reply: JSONObject, model: Model): Reply {
        val output = reply.optJSONArray("output").objects { it }
        val calls = mutableListOf<Call>()
        val did = mutableListOf<Step>()
        val sources = mutableListOf<Source>()
        val text = StringBuilder()
        var searches = 0
        var refused = false
        for (item in output) when (item.optString("type")) {
            "function_call" -> calls += Call(item.optString("call_id"), item.optString("name"),
                runCatching { JSONObject(item.optString("arguments")) }.getOrDefault(JSONObject()))
            "web_search_call" -> item.optJSONObject("action")?.let { action ->
                if (action.optString("type") == "search") {
                    searches++
                    val queries = action.optJSONArray("queries").strings().ifEmpty { listOf(action.optString("query")) }
                    queries.filter { it.isNotBlank() }.forEach { did += searched(it) }
                } else action.optString("url").takeIf { it.isNotBlank() }?.let { did += opened(it) }
            }
            "message" -> item.optJSONArray("content").objects { it }.forEach { part ->
                if (part.optString("type") == "refusal") refused = true
                text.append(part.optString("text"))
                part.optJSONArray("annotations").objects { it }.filter { it.optString("type") == "url_citation" }
                    .forEach { sources += Source(it.optString("title"), it.optString("url")) }
            }
        }
        val usage = reply.optJSONObject("usage") ?: JSONObject()
        val details = usage.optJSONObject("input_tokens_details")
        val cached = details?.optInt("cached_tokens") ?: 0
        val stored = details?.optInt("cache_write_tokens") ?: 0
        val cost = model.price((usage.optInt("input_tokens") - cached - stored).coerceAtLeast(0), cached, stored, usage.optInt("output_tokens")) + .01 * searches
        val cut = reply.optString("status") == "incomplete"
        return Reply(output, if (cut) emptyList() else calls, text.toString().trim(), sources.clean(), did, cost,
            trouble = when {
                refused -> "O ChatGPT não aceitou este pedido."
                (cut || reply.optString("status") == "failed") && text.isBlank() -> "O ChatGPT parou antes de responder."
                else -> ""
            })
    }
}

/** The brains in use. The debug build can put a rehearsal here, which answers from a script without a key or cost. */
object Brains {
    @Volatile var rehearsal: Brain? = null
    fun of(provider: Provider) = rehearsal ?: provider.brain
}
