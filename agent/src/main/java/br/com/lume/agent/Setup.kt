package br.com.lume.agent

import android.app.AlarmManager
import android.os.Build
import android.view.Gravity
import android.widget.FrameLayout
import br.com.lume.*

// Ajustes: six topics that show how each is, and one page for each.

enum class Topic(val title: String, val icon: Int) {
    MIND("Inteligência", R.drawable.ic_star), COST("Gastos", R.drawable.ic_calculate), TEAM("Agentes", R.drawable.ic_agent),
    VOICE("Voz", R.drawable.ic_volume_up), DATA("Memória e dados", R.drawable.ic_bookmark), ABOUT("Sobre", R.drawable.ic_settings)
}

private fun Topic.state(): Pair<String, String> = when (this) {
    Topic.MIND -> Provider.entries.filter(Office::has).let { on ->
        (if (on.isEmpty()) "Falta uma chave" else on.joinToString(", ") { it.title }) to (on.firstOrNull { one -> Office.unsearched(one) && agents.any { Office.provider(it) == one } }?.let { "${it.title} sem busca na web" }
            ?: if (on.size == Provider.entries.size) "Todas as chaves prontas" else "Toque para adicionar outra")
    }
    Topic.COST -> "${money(Office.ledger.today())} hoje" to "Teto de ${money(Office.ledger.cap)} por dia"
    Topic.TEAM -> "${agents.size} agentes" to "Avatar, cor e permissões"
    Topic.VOICE -> listOf("Lê o que você pedir por voz", "Sempre lê o resultado", "Nunca lê o resultado")[Office.reads] to "“Ei, Lume, peça ao agente…”"
    Topic.DATA -> Office.memory.all().size.let { if (it == 0) "Nada guardado" else if (it == 1) "1 lembrança" else "$it lembranças" } to Office.store.all().size.let { if (it == 0) "Nenhuma tarefa na lista" else if (it == 1) "1 tarefa na lista" else "$it tarefas na lista" }
    Topic.ABOUT -> "Parte do Lume ${BuildInfo.version}" to if (exact()) "Tudo certo" else "Falta uma permissão"
}
/** What still needs the person. */
private val Topic.alert get() = this == Topic.MIND && Provider.entries.none(Office::has) || this == Topic.ABOUT && !exact() || this == Topic.COST && Office.ledger.today() >= Office.ledger.cap

private fun exact() = Build.VERSION.SDK_INT < 31 || Office.app.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

fun AgentScreen.setupPage(topic: Topic?) {
    if (topic == null) {
        section("Ajustes")
        Topic.entries.forEachIndexed { i, one ->
            val (first, second) = one.state()
            root.box(SIDE + i % 2 * 328, 84 + i / 2 * 128, 320, 120).apply {
                contentDescription = "${one.title}. $first. $second"
                press(panel, 20) { go(Place.Setup(one)) }
                bead(one.icon, 20, 20, 48)
                label(one.title, Type.HEADLINE, 84, 14, 220)
                label(first, Type.SUPPORT, 84, 50, 224, tint = if (one.alert) DANGER else white)
                label(second, Type.SUPPORT, 84, 76, 224, tint = muted)
                if (one.alert) box(290, 24, 12, 12, DANGER, 6)
                if (arriving) enter(i * 30L)
            }
        }
        return
    }
    head(topic.title)
    when (topic) {
        Topic.MIND -> minds()
        Topic.COST -> costs()
        Topic.TEAM -> team()
        Topic.VOICE -> voice()
        Topic.DATA -> data()
        Topic.ABOUT -> about()
    }
}

// ---------- Inteligência ----------

private fun price(model: Model) = "US$ %.2f e %.2f".format(br, model.input, model.output)

private fun AgentScreen.minds() {
    Provider.entries.forEachIndexed { i, provider ->
        val has = Office.has(provider)
        val used = agents.count { Office.provider(it) == provider }
        root.box(24 + i * 308, 84, 296, 304, panel, 20).apply {
            label(provider.title, Type.HEADLINE, 20, 18, 160)
            val ready = if (provider == Provider.GEMINI && Brains.rehearsal != null) "Ensaio" else if (has) "Pronta" else "Sem chave"
            chip(ready, 276 - textWidth(context, ready, Type.SUPPORT) - 24, 18, tint = if (has) accent else muted)
            listOf("Econômico" to provider.light, "Forte" to provider.strong).forEachIndexed { j, (name, model) ->
                label(name, Type.SUPPORT, 20, 64 + j * 60, 120, tint = muted)
                label(model.title, Type.STRONG, 120, 62 + j * 60, 156, align = alignRight)
                label(price(model), Type.SUPPORT, 20, 88 + j * 60, 256, tint = muted, align = alignRight)
            }
            label(if (used == 0) "Nenhum agente usa" else if (used == 1) "Usado por 1 agente" else "Usado por $used agentes", Type.SUPPORT, 20, 192, 256, tint = muted)
            if (provider == Provider.GEMINI && Office.unsearched(provider)) button("Sem busca na web", 20, 228, 256, role = Role.RAISED) { searchHelp(provider) }
            else if (provider == Provider.GEMINI) label(if (has) "Usa a chave que já está no Lume." else "Cadastre a chave nos Ajustes do Lume.", Type.SUPPORT, 20, 228, 256, 56, if (has) muted else DANGER, alignLeft, 2)
            else button(if (has) "Trocar ou apagar" else "Adicionar chave", 20, 228, 256, role = Role.RAISED) { key(provider) }
        }
    }
    val ready = Provider.entries.filter(Office::has)
    root.label("Preços por milhão de tokens: o que a IA lê e o que ela escreve.", Type.SUPPORT, 28, 396, 620, 24, muted)
    if (ready.size > 1) root.box(0, 420, 960, 60).apply {
        label("Usar em todos os agentes", Type.STRONG, 28, 0, 300, 56)
        tabs(ready.map { it.title }, ready.indexOfFirst { one -> agents.all { Office.provider(it) == one } }, 336, 0, 600) { i ->
            agents.forEach { Office.choose(it, ready[i], Office.strength(it)) }
            draw()
            note("Todos os agentes usam o ${ready[i].title}.")
        }
    } else root.label("As chaves ficam cifradas neste aparelho e só vão para a empresa dona de cada uma.", Type.SUPPORT, 28, 426, 900, 24, muted)
}

/** Why an agent did not search the web and what the person can do about it. */
fun AgentScreen.searchHelp(provider: Provider) = dialog(640, 336) {
    label("Busca na web", Type.HEADLINE, 24, 20, 520)
    action(R.drawable.ic_close, "Fechar", 568, 12, role = Role.QUIET) { closeForm() }
    val all = if (provider == Provider.GEMINI) listOf(
        "O Google recusou a última busca. O plano gratuito do Gemini não inclui a busca nos modelos que os agentes usam.",
        "Para liberar, ative o faturamento da chave em aistudio.google.com. São 5.000 buscas grátis por mês e depois US$ 14 a cada 1.000. As respostas da IA também passam a ser cobradas.")
    else listOf("${provider.whose.replaceFirstChar { it.uppercase() }} recusou a última busca.", "Veja na sua conta de API se a busca na web está permitida e se há crédito.")
    label(all[0], Type.BODY, 24, 76, 592, 60, align = Gravity.TOP, lines = 2).lineHeight = 26
    label(all[1], Type.BODY, 24, 148, 592, 108, muted, Gravity.TOP, 4).lineHeight = 26
    label("Depois, é só pedir de novo: os agentes percebem sozinhos.", Type.SUPPORT, 24, 280, 592, 32, muted)
}

private fun AgentScreen.key(provider: Provider) {
    if (!Office.has(provider)) return newKey(provider)
    dialog(560, 204) {
        label("Chave do ${provider.title}", Type.HEADLINE, 24, 24, 512)
        label("Fica cifrada neste aparelho e só vai para ${provider.whose}.", Type.BODY, 24, 64, 512, 48, muted, lines = 2).lineHeight = 24
        val swap = fit("Trocar")
        val gone = fit("Apagar")
        button("Trocar", 536 - swap, 124, swap) { closeForm(); newKey(provider) }
        button("Apagar", 524 - swap - gone, 124, gone, role = Role.DANGER_RAISED) { Office.keep(provider, null); closeForm() }
    }
}
private fun AgentScreen.newKey(provider: Provider) = input("Chave de API do ${provider.title}", "Cole ou digite a chave", "Guardar", secure = true, limit = 300) { key ->
    note("Conferindo a chave…")
    Thread {
        val problem = runCatching {
            if (provider == Provider.CLAUDE) Wire.check("https://api.anthropic.com/v1/models", mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21"))
            else Wire.check("https://api.openai.com/v1/models", mapOf("Authorization" to "Bearer $key"))
        }.exceptionOrNull() as? Trouble
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            if (problem?.status == 401) { note("${provider.whose.replaceFirstChar { it.uppercase() }} não aceitou esta chave."); return@runOnUiThread }
            Office.keep(provider, key)
            note(if (problem == null) "Chave conferida e guardada." else "Guardei a chave, mas não consegui conferir agora.")
            draw()
        }
    }.start()
}

// ---------- Gastos ----------

private val caps = listOf(10, 25, 50, 100, 200, 500)

private fun AgentScreen.costs() {
    val ledger = Office.ledger
    val today = ledger.today()
    val part = (today / ledger.cap).coerceIn(0.0, 1.0).toFloat()
    root.box(24, 84, 448, 372, panel, 20).apply {
        label("Hoje", Type.SUPPORT, 24, 20, 200, tint = muted)
        label(money(today), Type.CLOCK, 24, 44, 400).digits()
        box(24, 104, 400, 12, raised, 6)
        if (part > 0) box(24, 104, maxOf(12, (400 * part).toInt()), 12, if (part >= 1) DANGER else accent, 6)
        label(if (part >= 1) "Chegou no teto. Os agentes voltam amanhã." else "${(part * 100).toInt()}% do teto de ${money(ledger.cap)}", Type.SUPPORT, 24, 124, 400, tint = muted)
        val week = ledger.week()
        val most = maxOf(week.maxOf { it.second }, ledger.cap / 5)
        label("Últimos 7 dias", Type.SUPPORT, 24, 172, 200, tint = muted)
        label(money(week.sumOf { it.second }), Type.SUPPORT, 224, 172, 200, align = alignRight)
        week.forEachIndexed { i, (day, cost) ->
            val h = maxOf(4, (108 * cost / most).toInt())
            box(24 + i * 58, 212, 48, 116).apply { contentDescription = "${weekdays[day.dayOfWeek.value - 1]}, ${money(cost)}" }
                .box(0, 112 - h, 48, h, if (i == 6) accent else raised, 8)
            label(day.dayOfWeek.short, Type.SUPPORT, 24 + i * 58, 332, 48, tint = if (i == 6) white else muted, align = center)
        }
    }
    root.box(488, 84, 448, 212, panel, 20).apply {
        label("Teto por dia", Type.STRONG, 24, 16, 400)
        label("Vale para todos juntos. No teto, eles param.", Type.SUPPORT, 24, 44, 400, tint = muted)
        caps.forEachIndexed { i, cents ->
            val on = cents == (ledger.cap * 100 + .5).toInt()
            button(money(cents / 100.0), 20 + i % 3 * 138, 80 + i / 3 * 62, 132, role = if (on) Role.PRIMARY else Role.RAISED) { ledger.limit(cents); draw() }.isSelected = on
        }
    }
    root.box(488, 308, 448, 148, panel, 20).apply {
        label("Neste mês", Type.STRONG, 24, 12, 200)
        label(money(ledger.month()), Type.STRONG, 224, 12, 200, align = alignRight)
        Provider.entries.forEachIndexed { i, provider ->
            label(provider.title, Type.SUPPORT, 24 + i * 138, 48, 130, tint = muted)
            label(money(ledger.of(provider)), Type.SUPPORT, 24 + i * 138, 70, 130)
        }
        label("As buscas do Google acima de 5.000 são à parte.", Type.SUPPORT, 24, 108, 410, tint = muted)
    }
}

// ---------- Agentes ----------

private fun AgentScreen.team() {
    if (agents.size < Team.MOST) root.corner("Criar agente") { newAgent() }
    val list = list(24, 84, 912, 396, (agents.size + 1) / 2 * 100 + 16)
    agents.forEachIndexed { i, agent ->
        list.box(i % 2 * 460, i / 2 * 100, 452, 92).apply {
            contentDescription = "Personalizar ${agent.name}"
            press(0, 24) { go(Place.Look(agent.id)) }
            lit(glow(agent.tint, 24, 150f, x = .12f, y = .5f))
            face(agent, 20, 16, 60)
            label(agent.name, Type.STRONG, 100, 18, 280)
            label(Office.provider(agent).title + " · " + (if (agent.skills.size == Skill.entries.size) "todas as permissões" else "${agent.skills.size} de ${Skill.entries.size} permissões"), Type.SUPPORT, 100, 48, 300, tint = muted)
            icon(R.drawable.ic_next_month, 412, 34, 24, muted)
        }
    }
}

// ---------- Voz ----------

private fun AgentScreen.voice() {
    root.box(24, 84, 912, 156, panel, 20).apply {
        label("Ler o resultado em voz alta", Type.STRONG, 24, 16, 860)
        label("O Lume avisa na pílula de qualquer jeito.", Type.SUPPORT, 24, 44, 860, tint = muted)
        tabs(listOf("Quando eu pedir por voz", "Sempre", "Nunca"), Office.reads, 24, 82, 864, true, rest = Role.RAISED) { Office.reads = it; draw() }
    }
    root.label("O que dizer", Type.SUPPORT, 28, 256, 400, tint = muted)
    listOf("Peça ao agente para montar a mala", "O que o agente está fazendo?", "Pare o agente", "Abra os agentes").forEachIndexed { i, said ->
        root.box(24 + i % 2 * 460, 288 + i / 2 * 68, 452, 60, panel, 20).apply {
            icon(R.drawable.ic_mic, 20, 18, 24, accent)
            label(said, Type.BODY, 60, 0, 380, 60)
        }
    }
}

// ---------- Memória e dados ----------

private fun AgentScreen.data() {
    val facts = Office.memory.all().size
    val done = Office.store.all().filterNot { it.state.open }
    val list = list(24, 84, 912, 396, 4 * 84 + 100)
    list.toggle("Aprender com os pedidos", "Os agentes guardam o que você contar e puder ajudar depois", Office.learns, 0, 912) { Office.learns = !Office.learns; draw() }
    list.row("Ver a memória", if (facts == 0) "Nada guardado ainda" else if (facts == 1) "1 lembrança" else "$facts lembranças", 84, 912, icon = R.drawable.ic_bookmark) { go(Place.Memory) }
        .icon(R.drawable.ic_next_month, 864, 26, 24, muted)
    list.row("Apagar a memória", "Os agentes esquecem tudo o que sabem sobre você", 168, 912, icon = R.drawable.ic_delete_outline) {
        if (facts == 0) note("Não há nada guardado.") else confirm("Apagar toda a memória?", "Os agentes esquecem $facts ${if (facts == 1) "lembrança" else "lembranças"}. Não dá para desfazer.", "Apagar") { Office.memory.clear(); draw() }
    }
    list.row("Limpar as tarefas", if (done.isEmpty()) "Nenhuma tarefa terminada" else "${done.size} terminadas, com passos e resultados", 252, 912, icon = R.drawable.ic_checklist) {
        if (done.isEmpty()) note("Não há tarefas terminadas.") else confirm("Limpar as tarefas?", "As que já terminaram saem da lista. O que foi criado no Lume continua lá.", "Limpar") {
            done.forEach { Office.store.remove(it.id); Office.gone(it.id) }
            draw()
        }
    }
    list.label("Tudo fica neste aparelho. Só o pedido, a memória e o que o agente ler vão para a IA escolhida.", Type.SUPPORT, 4, 340, 900, 40, muted)
}

// ---------- Sobre ----------

object BuildInfo { val version: String by lazy { runCatching { Office.app.packageManager.getPackageInfo(Office.app.packageName, 0).versionName }.getOrNull().orEmpty() } }

private fun AgentScreen.about() {
    root.box(24, 84, 296, 372).apply {
        background = glow(accent, 20, 240f, y = .34f)
place(TeamFace(context, accent), 60, 16, 176, 176)
        label("Lume Agents", Type.TITLE, 16, 196, 264, align = center)
        label("Parte do Lume ${BuildInfo.version}", Type.BODY, 16, 240, 264, tint = muted, align = center)
    }
    val list = list(344, 84, 592, 396, 440)
    if (!exact()) list.row("Horários exatos", "Toque para as rotinas rodarem na hora certa", 0, 592, icon = R.drawable.ic_notifications_none) {
        startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:$packageName")))
    } else list.row("Rotinas na hora certa", "O aparelho permite horários exatos", 0, 592, icon = R.drawable.ic_check_circle_outline, taken = 24, click = null)
    val rules = listOf("Perguntam antes de mudar algo que já existia.", "Não compram, não pagam e não enviam mensagens.", "Não digitam senhas nem abrem suas contas.", "Param quando chegam no teto de gasto do dia.", "Podem errar: confira o que for importante nas fontes.")
    list.label("Como eles trabalham", Type.STRONG, 4, 96, 500)
    rules.forEachIndexed { i, rule ->
        list.icon(R.drawable.ic_done, 4, 136 + i * 44, 24, accent)
        list.label(rule, Type.BODY, 44, 134 + i * 44, 540)
    }
}
