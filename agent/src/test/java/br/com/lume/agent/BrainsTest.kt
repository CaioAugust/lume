package br.com.lume.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The answers here follow the examples in each provider's documentation of December 2026. */
class BrainsTest {
    private val tools = listOf(Tool.CONSULT, Tool.ASK)
    private val done = listOf(Call("c1", "consultar_lume", JSONObject(), "Nada na agenda."))

    @Test fun gemini() {
        val brain = Provider.GEMINI.brain
        val reply = JSONObject("""{"status":"requires_action","steps":[
            {"type":"thought","signature":"abc"},
            {"type":"google_search_call","id":"s1","arguments":{"queries":["air fryer 2026"]}},
            {"type":"google_search_result","call_id":"s1","result":[{"search_suggestions":"<div/>"}]},
            {"type":"model_output","content":[{"type":"text","text":"Achei.","annotations":[{"type":"url_citation","url":"https://a.com/x","title":"A","start_index":0,"end_index":3}]}]},
            {"type":"function_call","id":"c1","name":"consultar_lume","arguments":{"assunto":"agenda"}}],
            "usage":{"total_input_tokens":1000,"total_output_tokens":100,"total_thought_tokens":100,"total_tool_use_tokens":1000}}""")
        val read = brain.read(reply, Provider.GEMINI.strong)
        assertEquals(5, read.keep.size)
        assertEquals("abc", read.keep[0].getString("signature"))
        assertEquals("agenda", read.calls.single().args.getString("assunto"))
        assertEquals("Pesquisou “air fryer 2026”", read.did.single().text)
        assertEquals("https://a.com/x", read.sources.single().url)
        assertEquals((2000 * 1.5 + 200 * 7.5) / 1e6, read.cost, 1e-12)
        val history = brain.asked("Oi") + read.keep + brain.answers(done, "Termine.")
        val letter = brain.letter("k", Provider.GEMINI.strong, true, "papel", tools, true, history)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/interactions", letter.url)
        assertFalse(letter.body.getBoolean("store"))
        assertEquals("validated", letter.body.getJSONObject("generation_config").getString("tool_choice"))
        assertEquals("c1", letter.body.getJSONArray("input").getJSONObject(6).getString("call_id"))
        assertEquals("user_input", letter.body.getJSONArray("input").getJSONObject(7).getString("type"))
        assertEquals(4, letter.body.getJSONArray("tools").length())
        assertFalse(brain.letter("k", Provider.GEMINI.light, false, "papel", tools, false, history).body.getJSONObject("generation_config").has("tool_choice"))
    }

    @Test fun claude() {
        val brain = Provider.CLAUDE.brain
        val reply = JSONObject("""{"role":"assistant","stop_reason":"tool_use","content":[
            {"type":"thinking","thinking":"","signature":"s"},
            {"type":"server_tool_use","id":"w1","name":"web_search","input":{"query":"air fryer"}},
            {"type":"web_search_tool_result","tool_use_id":"w1","content":[{"type":"web_search_result","url":"https://a.com","title":"A","encrypted_content":"zz"}]},
            {"type":"text","text":"Achei.","citations":[{"type":"web_search_result_location","url":"https://a.com","title":"A"}]},
            {"type":"tool_use","id":"c1","name":"consultar_lume","input":{"assunto":"agenda"}}],
            "usage":{"input_tokens":100,"cache_read_input_tokens":1000,"cache_creation_input_tokens":200,"output_tokens":50,"server_tool_use":{"web_search_requests":1}}}""")
        val read = brain.read(reply, Provider.CLAUDE.strong)
        assertEquals("c1", read.calls.single().id)
        assertEquals(5, read.keep.single().getJSONArray("content").length())
        assertEquals((100 * 2.0 + 1000 * .1 + 200 * 2.5 + 50 * 10) / 1e6 + .01, read.cost, 1e-12)
        val answers = brain.answers(done, "Termine.").single().getJSONArray("content")
        assertEquals("tool_result", answers.getJSONObject(0).getString("type"))
        assertEquals("text", answers.getJSONObject(1).getString("type"))
        val letter = brain.letter("k", Provider.CLAUDE.strong, true, "papel", tools, true, brain.asked("Oi"))
        assertEquals("k", letter.headers["x-api-key"])
        assertEquals("default", letter.body.getString("fallbacks"))
        assertFalse(letter.body.has("temperature"))
        val light = brain.letter("k", Provider.CLAUDE.light, false, "papel", tools, false, brain.asked("Oi"))
        assertFalse(light.body.has("fallbacks"))
        assertEquals(2, light.body.getJSONArray("tools").length())
    }

    @Test fun claudeStops() {
        val brain = Provider.CLAUDE.brain
        fun read(json: String) = brain.read(JSONObject(json), Provider.CLAUDE.light)
        assertTrue(read("""{"stop_reason":"pause_turn","content":[{"type":"text","text":"…"}]}""").more)
        assertTrue(read("""{"stop_reason":"refusal","content":[]}""").trouble.isNotEmpty())
        // Half a tool call, cut by the size limit, is never run.
        assertTrue(read("""{"stop_reason":"max_tokens","content":[{"type":"tool_use","id":"1","name":"criar_itens","input":{}}]}""").calls.isEmpty())
        // After another model took over, what the first one was thinking and asking is not sent back.
        val kept = read("""{"stop_reason":"end_turn","content":[{"type":"thinking","signature":"a"},{"type":"text","text":"Oi"},{"type":"tool_use","id":"1","name":"x","input":{}},
            {"type":"fallback","from":{"model":"a"},"to":{"model":"b"}},{"type":"text","text":" tudo bem"}]}""").keep.single().getJSONArray("content").objects { it.getString("type") }
        assertEquals(listOf("text", "fallback", "text"), kept)
    }

    @Test fun openAi() {
        val brain = Provider.CHATGPT.brain
        val reply = JSONObject("""{"status":"completed","output":[
            {"type":"reasoning","id":"r","encrypted_content":"zz"},
            {"type":"web_search_call","id":"w","status":"completed","action":{"type":"search","query":"air fryer"}},
            {"type":"web_search_call","id":"w2","status":"completed","action":{"type":"open_page","url":"https://www.a.com/x"}},
            {"type":"message","role":"assistant","content":[{"type":"output_text","text":"Achei.","annotations":[{"type":"url_citation","url":"https://a.com","title":"A"}]}]},
            {"type":"function_call","id":"f","call_id":"c1","name":"consultar_lume","arguments":"{\"assunto\":\"agenda\"}"}],
            "usage":{"input_tokens":1000,"input_tokens_details":{"cached_tokens":600,"cache_write_tokens":100},"output_tokens":100}}""")
        val read = brain.read(reply, Provider.CHATGPT.light)
        assertEquals(5, read.keep.size)
        assertEquals("agenda", read.calls.single().args.getString("assunto"))
        assertEquals(listOf("Pesquisou “air fryer”", "Leu a.com"), read.did.map { it.text })
        assertEquals((300 * .1 + 600 * .01 + 100 * .125 + 100 * .5) / 1e6 + .01, read.cost, 1e-12)
        assertEquals("function_call_output", brain.answers(done, null).single().getString("type"))
        assertEquals("Bearer k", brain.letter("k", Provider.CHATGPT.light, false, "papel", tools, true, brain.asked("Oi")).headers["Authorization"])
    }

    @Test fun longRequestsOfHaikuCostMore() {
        val haiku = Provider.CLAUDE.light
        assertEquals(.01, haiku.price(100_000, 0, 0, 0), 1e-9)
        assertEquals(.1, haiku.price(200_000, 0, 0, 0), 1e-9)
    }

    @Test fun neverShowsAKey() {
        val said = Wire.reason("""{"error":{"message":"Incorrect API key provided: sk-abc123def. Key minha-chave-secreta is bad"}}""", listOf("Bearer minha-chave-secreta"))
        assertFalse(said.contains("abc123"))
        assertFalse(said.contains("secreta"))
    }
}
