package br.com.lume.agent

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import br.com.lume.*

// How an agent looks, thinks and what it may do.

private val pages = listOf("Avatar", "Cor", "Nome", "IA", "Permissões")

fun AgentScreen.lookPage(agent: Agent, tab: Int) {
    head("Personalizar")
    if (Team.changed(agent)) root.corner("Voltar ao original", role = Role.SECONDARY) {
        confirm("Voltar ${agent.name} ao original?", "O nome, o avatar, a cor e as permissões voltam a ser como vieram.", "Voltar") { Team.reset(agent.id); draw() }
    } else if (agent.own) root.corner("Excluir", role = Role.DANGER) {
        confirm("Excluir ${agent.name}?", "As rotinas dele também saem. As tarefas que ele já fez continuam na lista.", "Excluir") {
            Office.habits.all().filter { it.agent == agent.id }.forEach { Office.habits.remove(it.id) }
            Team.remove(agent.id)
            go(Place.Home)
        }
    }
    hero(agent, agent.line, agent.name)
    val on = root.box(344, 84, 592, 396)
    on.tabs(pages, tab, 0, 0, 592) { scrolled.clear(); swap(Place.Look(agent.id, it)) }
    val area = on.box(0, 72, 592, 324)
    when (tab) {
        0 -> avatars(area, agent)
        1 -> tints(area, agent)
        2 -> naming(area, agent)
        3 -> mind(area, agent)
        else -> permissions(area, agent)
    }
}
private fun AgentScreen.save(agent: Agent) { Team.put(agent); draw() }

private fun ring(on: Boolean, radius: Int) = GradientDrawable().apply { setColor(if (on) raised else panel); if (on) setStroke(3, accent); cornerRadius = radius.toFloat() }

private fun AgentScreen.avatars(area: FrameLayout, agent: Agent) {
    val list = list(0, 0, 592, 324, (faces.size + 5) / 6 * 100 + 16, "faces", area)
    // In the order of the gallery of Lume, which puts the friendliest first.
    gallery.filter { it in faces }.forEachIndexed { i, bot ->
        val on = agent.bot == bot
        list.box(i % 6 * 100, i / 6 * 100, 92, 92).apply {
            contentDescription = bots[bot].title + if (on) ", em uso" else ""
            isSelected = on
            press(0, 24) { if (!on) save(agent.copy(mascot = bots[bot].id)) }
            lit(ring(on, 24))
            place(BotView(context, bot, agent.tint), 14, 14, 64, 64)
        }
    }
}

private fun AgentScreen.tints(area: FrameLayout, agent: Agent) {
    val custom = agent.color != 0 && agent.color !in colors
    area.row("Igual ao Lume", "Muda junto quando você troca a cor do Lume", 0, 592, icon = R.drawable.ic_palette) { save(agent.copy(color = if (agent.color == 0) Office.color else 0)) }
        .switch(592 - 88, 20, agent.color == 0, "tint-lume")
    colorOrder.forEachIndexed { i, index ->
        val color = colors[index]
        val on = agent.color == color
        area.box(i % 7 * 84, 88 + i / 7 * 72, 84, 64).apply {
            contentDescription = colorNames[index] + if (on) ", em uso" else ""
            isSelected = on
            press(0, 32, 10) { save(agent.copy(color = color)) }
            if (on) box(12, 2, 60, 60).background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(3, white) }
            box(18, 8, 48, 48, color, 24)
        }
    }
    area.box(6 * 84, 160, 84, 64).apply {
        contentDescription = "Outra cor"
        isSelected = custom
        press(0, 32, 10) { if (!custom) save(agent.copy(color = themeColor(hueAndVivid(agent.tint).first + 12, .8f))) }
        if (custom) box(12, 2, 60, 60).background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(3, white) }
        place(Spectrum(context, agent.color.takeIf { custom }), 18, 8, 48, 48)
    }
    if (custom) {
        val (hue, vivid) = hueAndVivid(agent.color)
        lateinit var bars: List<ColorBar>
        val change = { bar: ColorBar, done: Boolean ->
            bars.forEach { it.hue = bar.hue.takeIf { _ -> bar === bars[0] } ?: it.hue; it.vivid = bar.vivid.takeIf { _ -> bar === bars[1] } ?: it.vivid }
            if (done) save(agent.copy(color = themeColor(bars[0].hue, bars[1].vivid)))
        }
        bars = listOf(true, false).mapIndexed { i, tone ->
            area.label(if (tone) "Tom" else "Intensidade", Type.SUPPORT, 4 + i * 304, 232, 280, tint = muted)
            area.place(ColorBar(this, tone, hue, vivid, change), i * 304, 260, 288, 44)
        }
    } else area.label("A cor vale para o avatar, para as páginas dele e para os avisos na pílula do Lume.", Type.SUPPORT, 4, 244, 580, 56, muted, alignLeft, 2)
}

private fun AgentScreen.naming(area: FrameLayout, agent: Agent) {
    fun edit(y: Int, title: String, value: String, click: (() -> Unit)?) = area.box(0, y, 592, 92).apply {
        if (click == null) background = tile(panel, 20) else press(panel, 20, click = click)
        contentDescription = "$title: $value"
        label(title, Type.SUPPORT, 24, 10, 480, tint = muted)
        label(value, Type.BODY, 24, 34, 484, 50, align = alignLeft, lines = 2).lineHeight = 24
        if (click != null) icon(R.drawable.ic_edit, 544, 34, 24, accent)
    }
    edit(0, "Nome", agent.name) {
        input("Nome do agente", agent.name, "Salvar", limit = 24, value = agent.name) { save(agent.copy(name = it.replaceFirstChar { c -> c.uppercase() })) }
    }
    if (agent.own) edit(100, "O que ele faz", agent.line) {
        input("O que ${agent.name} faz?", "Ex.: cuida das plantas e lembra de regar", "Salvar", limit = 400, value = agent.role.substringAfter("criou você: ").trimEnd('.')) { job ->
            val made = Team.create(agent.name, job)
            Team.remove(made.id)
            save(agent.copy(line = made.line, role = made.role))
        }
    } else edit(100, "O que ele faz", agent.line, null)
    area.label("Para chamar por voz: “Ei, Lume, peça ao agente ${agent.name} para…”", Type.SUPPORT, 4, 208, 580, 56, muted, alignLeft, 2)
    if (!agent.own) area.label("Para mudar o que ele faz, crie um agente seu no Início.", Type.SUPPORT, 4, 264, 580, tint = muted)
}

private fun AgentScreen.mind(area: FrameLayout, agent: Agent) {
    val provider = Office.provider(agent)
    val strength = Office.strength(agent)
    area.label("Quem pensa", Type.SUPPORT, 4, 0, 580, tint = muted)
    area.tabs(Provider.entries.map { it.title }, provider.ordinal, 0, 32, 592, true) { Office.choose(agent, Provider.entries[it], strength); draw() }
    if (Office.has(provider)) area.label("O pedido e o que ele ler vão para ${provider.whose}.", Type.SUPPORT, 4, 96, 580, tint = muted)
    else area.box(0, 92, 592, 56).apply {
        press(panel, 20) { go(Place.Setup(Topic.MIND)) }
        contentDescription = "Falta a chave do ${provider.title}. Cadastrar"
        icon(R.drawable.ic_lock, 20, 16, 24, DANGER)
        label("Falta a chave do ${provider.title}", Type.STRONG, 60, 0, 360, 56)
        label("Cadastrar", Type.STRONG, 420, 0, 148, 56, accent, alignRight)
    }
    area.label("Quanto capricha", Type.SUPPORT, 4, 160, 580, tint = muted)
    area.tabs(listOf("Conforme a tarefa", "Econômico", "Forte"), strength, 0, 192, 592, true) { Office.choose(agent, provider, it); draw() }
    area.label(when (strength) {
        1 -> "Sempre o ${provider.light.title}: rápido e barato, bom para tarefas simples."
        2 -> "Sempre o ${provider.strong.title}: pensa mais e custa mais, bom para pesquisas e planos."
        else -> "Usa o ${provider.strong.title} em pesquisas e planos, e o ${provider.light.title} no resto."
    }, Type.SUPPORT, 4, 256, 580, 56, muted, alignLeft, 2)
}

private fun AgentScreen.permissions(area: FrameLayout, agent: Agent) {
    val list = list(0, 0, 592, 324, Skill.entries.size * 84 + 48, "skills", area)
    Skill.entries.forEachIndexed { i, skill ->
        val on = skill in agent.skills
        list.row(skill.title, skill.about, i * 84, 592, icon = skill.icon, taken = 104) { save(agent.copy(skills = if (on) agent.skills - skill else agent.skills + skill)) }.apply {
            switch(592 - 88, 20, on, agent.id + skill.name)
            contentDescription = "${skill.title}, " + if (on) "ligado" else "desligado"
        }
    }
    list.label("Ele sempre pode ler a agenda, as listas e o clima, e fazer contas.", Type.SUPPORT, 4, Skill.entries.size * 84, 580, 40, muted)
}
