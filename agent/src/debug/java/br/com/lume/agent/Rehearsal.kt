package br.com.lume.agent

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * A Gemini that is not there: it answers from a script, in the format of the real one, so the engine, the screens and
 * Lume can be tried in the emulator. It exists only in the debug build.
 */
class Rehearsal : ContentProvider() {
    override fun onCreate(): Boolean { Brains.rehearsal = Script; return true }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

object Script : GeminiBrain() {
    private fun call(id: String, name: String, vararg args: Pair<String, Any>) = JSONObject().put("type", "function_call").put("id", id).put("name", name)
        .put("arguments", JSONObject().apply { args.forEach { (k, v) -> put(k, v) } })
    private fun say(text: String, vararg sources: Pair<String, String>) = JSONObject().put("type", "model_output").put("content", JSONArray().put(
        JSONObject().put("type", "text").put("text", text).put("annotations", JSONArray().apply {
            sources.forEach { (title, url) -> put(JSONObject().put("type", "url_citation").put("title", title).put("url", url)) } })))
    private fun search(vararg queries: String) = JSONObject().put("type", "google_search_call").put("arguments", JSONObject().put("queries", JSONArray(queries.toList())))

    override fun send(letter: Letter): JSONObject {
        for (i in 1..25) { Thread.sleep(100); if (Thread.interrupted()) break }
        val input = letter.body.getJSONArray("input").objects { it }
        // The last request of the conversation and what was done since.
        val from = input.indexOfLast { it.optString("type") == "user_input" && "Pedido: " in it.optString("content") }
        val request = input[from].getString("content").substringAfterLast("Pedido: ").lowercase()
        // "…recusada": a key without searches, as Google answers it.
        if ("recusada" in request && letter.body.getJSONArray("tools").objects { it }.any { it.optString("type") == "google_search" })
            throw Trouble("HTTP 429", 429, "Quota exceeded for metric: ensaio, limit: 0")
        val since = input.drop(from)
        val round = since.count { it.optString("type") == "function_call" }
        val results = since.filter { it.optString("type") == "function_result" }.map { it.getJSONArray("result").getJSONObject(0).getString("text") }
        val friday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.FRIDAY))
        val steps = when {
            "troque" in request -> listOf(say("Troquei a sobremesa por frutas com iogurte.\n\n• Entrada: salada de folhas\n• Prato: risoto de limão siciliano\n• Sobremesa: frutas com iogurte"))
            "todo dia" in request || "toda segunda" in request -> when (round) {
                0 -> listOf(call("r", "criar_rotina", "pedido" to "Como vai ser o meu dia?", "hora" to "07:00", "dias" to JSONArray(weekdays.toList())))
                else -> listOf(say(if ("não autorizou" in results.last()) "Não criei a rotina." else "Pronto, todo dia às 7 horas eu conto como vai ser o seu dia."))
            }
            "moramos" in request -> when (round) {
                0 -> listOf(call("m", "lembrar", "fato" to "Moram quatro pessoas na casa"), call("n", "calcular", "conta" to "4*2.5"))
                else -> listOf(say("Anotado: vou planejar para quatro pessoas."))
            }
            "treino" in request -> listOf(say("Treino de 15 minutos pronto, sem equipamento.\n\n## Aquecimento\n1. Marcha no lugar por 2 minutos\n2. Círculos com os braços por 1 minuto\n\n## Principal\n3. Agachamento, 3 vezes de 12\n4. Prancha, 3 vezes de 20 segundos\n\n> Pare se sentir dor e beba água no meio."))
            "roteiro" in request || "passeio" in request -> when (round) {
                0 -> listOf(search("o que fazer em salvador em 3 dias"), call("a", "consultar_lume", "assunto" to "clima", "detalhe" to "Salvador"))
                else -> listOf(say("Três dias em Salvador, com praia de manhã e centro histórico no fim da tarde.\n\n## Dia 1\n09:00 | Praia do Porto da Barra\n13:00 | Almoço no Rio Vermelho\n16:30 | Pelourinho e Elevador Lacerda\n\n## Dia 2\n09:30 | Igreja do Bonfim\n12:30 | Feira de São Joaquim\n17:00 | Pôr do sol no Farol da Barra\n\n> Estimativa: R$ 350 por dia para duas pessoas, sem hospedagem.",
                    "Guia de Salvador" to "https://www.exemplo.com.br/salvador"))
            }
            "jantar" in request -> when (round) {
                0 -> listOf(call("a", "consultar_lume", "assunto" to "agenda"), call("b", "consultar_lume", "assunto" to "listas"))
                2 -> listOf(search("receita risoto de limão siciliano para dois"),
                    call("c", "criar_itens", "tipo" to "compra", "titulos" to JSONArray(listOf("300 g de arroz arbóreo", "2 limões sicilianos", "100 g de parmesão", "1 cebola", "Folhas para salada", "Vinho branco"))),
                    call("d", "criar_itens", "tipo" to "lembrete", "titulos" to JSONArray(listOf("Começar o risoto")), "quando" to "${friday}T19:00"))
                4 -> listOf(call("e", "criar_lista", "nome" to "Jantar de sexta", "itens" to JSONArray(listOf("Fazer a salada", "Ralar o parmesão", "Aquecer o caldo", "Risoto de limão"))))
                else -> listOf(say("Jantar de sexta planejado: risoto de limão siciliano com salada, para duas pessoas.\n\n• Entrada: salada de folhas\n• Prato: risoto de limão siciliano\n• Sobremesa: sorvete, se tiver\n\nColoquei 6 itens nas compras, criei o checklist “Jantar de sexta” e um lembrete para sexta às 19:00. Supus duas pessoas.",
                    "Risoto de limão siciliano" to "https://www.exemplo.com.br/risoto-de-limao"))
            }
            "apag" in request -> when (round) {
                0 -> listOf(call("a", "consultar_lume", "assunto" to "agenda"))
                1 -> Regex("id=(\\S+)").find(results.last())?.let { listOf(call("b", "mudar_item", "id" to it.groupValues[1].trimEnd(';'), "acao" to "apagar")) } ?: listOf(say("Não há nada na agenda para apagar."))
                else -> listOf(say(if ("autorizou" in results.last()) "Não apaguei nada, como você pediu." else "Apaguei o item da agenda."))
            }
            "pergunt" in request -> when (round) {
                0 -> listOf(call("a", "perguntar", "pergunta" to "Para quantas pessoas é?", "opcoes" to JSONArray(listOf("2", "4", "Mais de 4"))))
                else -> listOf(say("Entendi: " + results.last().substringAfter(": ") + " pessoas."))
            }
            "dia" in request -> when (round) {
                0 -> listOf("agenda", "listas", "clima", "noticias").mapIndexed { i, topic -> call("$i", "consultar_lume", "assunto" to topic) }
                else -> listOf(say("Dia tranquilo pela frente, com um compromisso à tarde.\n\n## Agenda\n09:00 | Reunião com a escola\n15:30 | Dentista\n\n## Para lembrar\n" + results.joinToString("\n") { "• " + it.lineSequence().first().take(90) }))
            }
            else -> when (round) {
                0 -> listOf(search("melhor air fryer até 500 reais 2026"), call("a", "consultar_lume", "assunto" to "listas"))
                else -> listOf(say("A segunda opção entrega mais pelo preço: cabe mais e gasta o mesmo.\n\nModelo A | R$ 289 | 4 litros, a mais barata\n* Modelo B | R$ 379 | 5,5 litros, o melhor equilíbrio\nModelo C | R$ 499 | 6 litros, a mais cara\n\n> Resposta de ensaio, sem pesquisa de verdade.",
                    "Comparativo de air fryers" to "https://www.exemplo.com.br/air-fryers", "Teste de consumo" to "https://www.exemplo.org/consumo"))
            }
        }
        return JSONObject().put("status", "completed").put("steps", JSONArray().apply { steps.forEach { put(it) } })
            .put("usage", JSONObject().put("total_input_tokens", 4200).put("total_output_tokens", 260).put("total_thought_tokens", 300))
    }
}
