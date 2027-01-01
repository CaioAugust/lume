package br.com.lume

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiTest {
    private val models = listOf(Gemini.MODEL, Gemini.RESERVE)
    private fun refusing(status: Int, started: Boolean = false): Pair<List<String>, Result<String>> {
        val asked = mutableListOf<String>()
        val answer = runCatching {
            firstThatAnswers(models, { started }) { asked += it; if (it == Gemini.MODEL) throw ServiceError("recusado", status) else "ok" }
        }
        return asked to answer
    }

    @Test fun theNewestAnswersAloneWhenItCan() {
        val asked = mutableListOf<String>()
        assertEquals("ok", firstThatAnswers(models, { false }) { asked += it; "ok" })
        assertEquals(listOf(Gemini.MODEL), asked)
    }
    @Test fun theReserveTakesOverWhenTheNewestIsRefused() {
        for (status in listOf(0, 400, 404, 429, 500, 503)) {
            val (asked, answer) = refusing(status)
            assertEquals("$status", models, asked)
            assertEquals("ok", answer.getOrNull())
        }
    }
    @Test fun aRefusedKeyIsNotTriedAgain() {
        for (status in listOf(401, 403)) {
            val (asked, answer) = refusing(status)
            assertEquals(listOf(Gemini.MODEL), asked)
            assertEquals(status, (answer.exceptionOrNull() as ServiceError).status)
        }
    }
    @Test fun anAnswerThatStartedIsNotStartedAgain() {
        val (asked, answer) = refusing(0, started = true)
        assertEquals(listOf(Gemini.MODEL), asked)
        assertTrue(answer.isFailure)
    }
    @Test fun aQuestionBarelyThinks() {
        fun level(search: Boolean) = Gemini.question("p", JSONArray(), search).getJSONObject("generationConfig")
            .getJSONObject("thinkingConfig").getString("thinkingLevel")
        assertEquals("minimal", level(false))
        assertEquals("low", level(true))
        assertFalse(Gemini.question("p", JSONArray(), false).has("tools"))
        assertTrue(Gemini.question("p", JSONArray(), true).getJSONArray("tools").getJSONObject(0).has("google_search"))
    }
    @Test fun aTranscriptIsReadInEitherShape() {
        fun heard(content: String) = SpeechApi.transcript(JSONObject("""{"candidates":[$content]}"""))
        assertEquals("Crie um timer.", heard("""{"content":{"parts":[{"text":"Crie um timer."}]}}"""))
        assertEquals("toque Shape of You", heard("""{"content":{"parts":[{"audioTranscription":{"text":"toque "}},{"audioTranscription":{"text":"Shape of You"}}]}}"""))
        assertEquals("", heard("""{"finishReason":"STOP"}"""))
        assertEquals("", SpeechApi.transcript(JSONObject("{}")))
    }
}
