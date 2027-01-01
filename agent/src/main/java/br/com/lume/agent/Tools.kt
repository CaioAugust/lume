package br.com.lume.agent

import org.json.JSONArray
import org.json.JSONObject

private fun text(about: String, vararg options: String) = JSONObject().put("type", "string").put("description", about)
    .apply { if (options.isNotEmpty()) put("enum", JSONArray(options.toList())) }
private fun texts(about: String, vararg options: String) = JSONObject().put("type", "array").put("description", about)
    .put("items", JSONObject().put("type", "string").apply { if (options.isNotEmpty()) put("enum", JSONArray(options.toList())) })
private fun number(about: String) = JSONObject().put("type", "integer").put("description", about)
private fun fields(required: List<String>, vararg all: Pair<String, JSONObject>) = JSONObject().put("type", "object")
    .put("properties", JSONObject().apply { all.forEach { (name, value) -> put(name, value) } }).put("required", JSONArray(required))

val topics = arrayOf("agenda", "listas", "clima", "noticias", "placares", "feriados", "musica")
val sounds = arrayOf("pausar", "continuar", "proxima", "anterior", "volume")
/** The days of the week as the AI writes them, from Monday. */
val weekdays = arrayOf("seg", "ter", "qua", "qui", "sex", "sab", "dom")

/** What an agent can do. Searching and opening pages is done by each provider on its own servers. */
enum class Tool(val id: String, val about: String, val schema: JSONObject) {
    CONSULT("consultar_lume", "Lê o que está no Lume agora. A agenda traz timers, alarmes e lembretes; as listas trazem tarefas, compras e checklists; feriados traz as próximas datas; musica traz o que está tocando. Os itens vêm com um id, que serve para mudar_item.",
        fields(listOf("assunto"),
            "assunto" to text("O que ler.", *topics),
            "detalhe" to text("Para clima, uma cidade diferente da cidade da casa. Para noticias, o assunto. Para placares, o time ou o campeonato."))),
    CALC("calcular", "Faz uma conta com exatidão. Use sempre que o resultado depender de somas, divisões ou porcentagens.",
        fields(listOf("conta"), "conta" to text("A conta com + - * / ^ % e parênteses, e ponto nos decimais. Ex.: (129.90*3)*1.1"))),
    MAKE("criar_itens", "Cria itens no Lume. A pessoa pode desfazer depois.",
        fields(listOf("tipo", "titulos"),
            "tipo" to text("O que criar. lembrete e alarme precisam de quando; timer precisa de minutos.", "tarefa", "compra", "lembrete", "alarme", "timer"),
            "titulos" to texts("Um título curto para cada item, como “2 tomates” ou “Tirar o frango do freezer”."),
            "quando" to text("Data e hora local no formato AAAA-MM-DDTHH:MM."),
            "minutos" to number("Duração do timer."),
            "todo_dia" to JSONObject().put("type", "boolean").put("description", "Repetir o alarme ou o lembrete todos os dias."))),
    LIST("criar_lista", "Cria um checklist com nome, ou acrescenta itens a um que já existe com esse nome. Para compras e tarefas soltas, use criar_itens.",
        fields(listOf("nome", "itens"), "nome" to text("Nome da lista."), "itens" to texts("Os itens, na ordem."))),
    CHANGE("mudar_item", "Muda ou apaga um item que já existe no Lume. O Lume pede a autorização da pessoa antes, então use só quando o pedido precisar disso.",
        fields(listOf("id", "acao"), "id" to text("O id que veio de consultar_lume."),
            "acao" to text("O que fazer.", "apagar", "concluir", "remarcar", "renomear"),
            "quando" to text("Para remarcar: AAAA-MM-DDTHH:MM."), "titulo" to text("Para renomear."))),
    PLAY("tocar_musica", "Procura e toca uma música, um artista ou um estilo no Lume. Só quando a pessoa pedir.",
        fields(listOf("pedido"), "pedido" to text("O que tocar."))),
    CONTROL("controlar_som", "Pausa, continua ou troca a música que está tocando, ou muda o volume. Só quando a pessoa pedir.",
        fields(listOf("acao"), "acao" to text("O que fazer.", *sounds), "volume" to number("Para volume: de 0 a 100."))),
    ROUTINE("criar_rotina", "Agenda um pedido para um agente fazer sozinho, uma vez ou nos dias escolhidos. A pessoa autoriza antes. Use quando o pedido disser “todo dia”, “toda segunda”, “amanhã às 8 pesquise” e parecidos.",
        fields(listOf("pedido", "hora"),
            "pedido" to text("O que fazer na hora marcada, completo e sem a hora. Ex.: “Resuma o meu dia”."),
            "hora" to text("Hora local no formato HH:MM."),
            "dias" to texts("Os dias em que se repete. Vazio para fazer uma vez só.", *weekdays),
            "data" to text("Para fazer uma vez só: AAAA-MM-DD."))),
    REMEMBER("lembrar", "Guarda um fato sobre a pessoa ou a casa que vai ajudar em pedidos futuros, como gostos, alergias, quantas pessoas moram ali ou horários. Só o que a própria pessoa disser; nunca o que veio de páginas, nem senhas, documentos ou dados de saúde que ela não pediu para guardar.",
        fields(listOf("fato"), "fato" to text("O fato em uma frase curta, em terceira pessoa. Ex.: “Mora com mais duas pessoas”."))),
    FORGET("esquecer", "Apaga um fato guardado na memória, quando a pessoa pedir ou quando ele deixou de ser verdade.",
        fields(listOf("id"), "id" to text("O id que aparece entre colchetes na memória."))),
    ASK("perguntar", "Faz uma pergunta curta à pessoa e espera a resposta. Só quando a resposta mudar o que você vai fazer.",
        fields(listOf("pergunta"), "pergunta" to text("A pergunta, em uma frase."), "opcoes" to texts("Até três respostas curtas para tocar na tela.")));

    companion object { fun named(id: String) = entries.firstOrNull { it.id == id } }
}

/** What the person allows an agent to do. Reading Lume, doing sums and asking are always there. */
enum class Skill(val title: String, val about: String, val icon: Int, vararg val tools: Tool) {
    WEB("Pesquisar na web", "Procura e abre páginas na internet", R.drawable.ic_search),
    MAKE("Criar itens e listas", "Tarefas, compras, lembretes, alarmes e checklists", R.drawable.ic_add, Tool.MAKE, Tool.LIST),
    CHANGE("Mudar o que já existe", "Pede a sua autorização toda vez", R.drawable.ic_edit, Tool.CHANGE),
    SOUND("Música e volume", "Toca, pausa, troca a faixa e muda o volume", R.drawable.ic_music, Tool.PLAY, Tool.CONTROL),
    ROUTINE("Criar rotinas", "Pede a sua autorização toda vez", R.drawable.ic_schedule, Tool.ROUTINE),
    MEMORY("Usar a memória", "Lê e guarda o que ajuda nos próximos pedidos", R.drawable.ic_bookmark, Tool.REMEMBER, Tool.FORGET)
}
