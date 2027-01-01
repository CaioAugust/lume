package br.com.lume

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SpeechApi {
    fun wav(pcm: ByteArray): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(pcm.size); put(pcm)
    }.array()

    /** Words of this house, for both transcribers: names and terms that a general model would write differently. */
    val vocabulary = listOf("Lume", "timer", "cronômetro", "temporizador", "clima", "previsão do tempo", "lembrete", "checklist",
        "playlist", "músicas curtidas", "Brasileirão", "Fórmula 1")
    /** The requests are in Portuguese, with names of songs and artists in English. */
    val languages = listOf("pt-BR", "en-US")

    /** A whole recording at once, for when the live transcription did not arrive. */
    fun audioRequest(pcm: ByteArray): JSONObject {
        val audio = JSONObject().put("mimeType", "audio/wav").put("data", Base64.encodeToString(wav(pcm), Base64.NO_WRAP))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
                .put(JSONObject().put("inlineData", audio)))))
            .put("generationConfig", JSONObject().put("audioTranscriptionConfig", JSONObject().put("mode", "VERBATIM")
                .put("languageCodes", JSONArray(languages)).put("customVocabulary", JSONArray(vocabulary))))
    }

    fun transcript(result: JSONObject): String {
        // Without speech there is no part, or no content at all.
        val parts = result.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val text = (0 until parts.length()).map { parts.getJSONObject(it) }.filterNot { it.optBoolean("thought") }
            .map { part -> part.optString("text").ifBlank { part.optJSONObject("audioTranscription")?.optString("text").orEmpty() }.trim() }
            .filter { it.isNotEmpty() }.joinToString(" ").trim('"','“','”')
        if (text.simple() in setOf("[silencio]", "[inaudivel]", "silencio", "[]") || text.none { it.isLetterOrDigit() }) return ""
        return text
    }
    fun listen(vault: Vault, pcm: ByteArray) = transcript(request(GEMINI + "models/gemini-transcribe-1:generateContent",
        audioRequest(pcm), vault.read(), 6500))

    fun speechRequest(text: String, voice: String, style: String): JSONObject {
        val metadata = JSONObject().put("type", "speech_metadata").put("style", "Português brasileiro. $style")
        val part = JSONObject().put("type", "text").put("text", text).put("annotations", JSONArray().put(metadata))
        return JSONObject().put("model", "gemini-3.8-flash-lite-tts").put("store", false).put("stream", true)
            .put("input", JSONArray().put(JSONObject().put("type", "user_input").put("content", JSONArray().put(part))))
            .put("response_format", JSONObject().put("type", "audio"))
            .put("generation_config", JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", voice))))
    }
    fun speak(vault: Vault, text: String, voice: String, style: String, emit: (ByteArray) -> Unit) {
        var received = false
        geminiEvents(GEMINI + "interactions", speechRequest(text,voice,style), vault.read()) { event ->
            val delta = event.optJSONObject("delta") ?: return@geminiEvents
            if (delta.optString("type") == "audio" && delta.optString("data").isNotEmpty()) {
                val audio = Base64.decode(delta.getString("data"), Base64.DEFAULT)
                if (audio.isNotEmpty()) {
                    emit(audio)
                    received = true
                }
            }
        }
        if (!received) throw ServiceError("O Gemini não retornou áudio.")
    }
}
