package br.com.lume

import android.os.SystemClock
import br.com.lume.agent.Place
import br.com.lume.agent.Topic
import br.com.lume.agent.agent
import br.com.lume.agent.tint

/**
 * The agents of the debug build, which answer from a script: a request that creates things, undoing it, and a question
 * that waits for a yes. Without a key and without cost.
 */
fun ScreenTest.agentTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val before = app.agenda.entries()
    val report = StringBuilder()
    fun task(): AgentTask? { var value: AgentTask? = null; runOnMainSync { value = AgentDesk.current(app.prefs) }; return value }
    fun wait(state: String, seconds: Int = 30): AgentTask {
        val limit = SystemClock.uptimeMillis() + seconds * 1000L
        while (SystemClock.uptimeMillis() < limit) { task()?.takeIf { it.state == state }?.let { return it }; SystemClock.sleep(100) }
        error("Esperava $state e está ${task()}")
    }
    fun ask(text: String) = runOnMainSync { app.ask(text) }
    fun song(value: Playback?) = PlayerPanel::class.java.getDeclaredField("playback").apply { isAccessible = true }.set(app.player, value)
    val dentist = Entry(Kind.REMINDER, "Dentista", now() + 90_000_000)
    try {
        runOnMainSync {
            app.prefs.edit().putInt("ambient_delay", 0).putInt("mascot_sleep_delay", 0).putBoolean("speak", false).commit()
            AgentDesk.all(app.prefs).forEach { AgentDesk.report(app.prefs, it.json().put("gone", true)) }
            app.show(Page.MENU)
        }
        capture("agente-0-apps") {}
        runOnMainSync { app.show(Page.HOME) }
        SystemClock.sleep(500)

        val start = SystemClock.uptimeMillis()
        ask("peça ao agente para planejar o jantar de sexta")
        capture("agente-1-pedido") {}
        wait("RUNNING")
        report.append("começou em ${SystemClock.uptimeMillis() - start} ms, ")
        runOnMainSync { app.dismissNotice() }
        capture("agente-2-pilula") {}
        runOnMainSync { song(Playback(MusicTrack("um", "Noite Feliz", "Coral", "", 301_000), true, 96_000, true, true, true)); app.desk!!.musicChanged() }
        SystemClock.sleep(700)
        capture("agente-3-com-musica") {}
        runOnMainSync { song(null); app.desk!!.musicChanged(); app.showNotice(Notice.Open(task2(app)!!.liveId), 14_000) }
        capture("agente-4-janela") {}
        val done = wait("DONE")
        report.append("terminou em ${SystemClock.uptimeMillis() - start} ms, ")
        SystemClock.sleep(900)
        capture("agente-5-pronto") {}
        runOnMainSync {
            val items = app.agenda.entries()
            check(items.count { it.kind == Kind.SHOP && it.title in listOf("2 limões sicilianos", "Vinho branco") } == 2) { "As compras não chegaram" }
            check(items.any { it.kind == Kind.REMINDER && it.title == "Começar o risoto" && it.due > now() }) { "O lembrete não chegou" }
            check(app.agenda.checklists.lists().single { it.title == "Jantar de sexta" }.items.size == 4)
            app.dismissNotice(alone = true)
        }
        capture("agente-6-espera") {}
        runOnMainSync { check(app.tellAgent(Door.UNDO, done.id)) }
        val limit = SystemClock.uptimeMillis() + 8000
        while (app.agenda.entries().any { it.title == "Vinho branco" }) { check(SystemClock.uptimeMillis() < limit) { "Não desfez" }; SystemClock.sleep(100) }
        SystemClock.sleep(300)
        runOnMainSync { check(app.agenda.entries().none { it.title == "Começar o risoto" } && app.agenda.checklists.lists().none { it.title == "Jantar de sexta" }) }
        report.append("desfez, ")

        // Deleting waits for a yes; "não" leaves it alone.
        runOnMainSync { app.agenda.put(dentist) }
        for ((answer, stays) in listOf("não" to true, "sim" to false)) {
            ask("peça ao agente para apagar o dentista")
            val asked = wait("ASKING")
            check("Dentista" in asked.question && asked.agent == "Casa") { "$asked" }
            SystemClock.sleep(3500)
            if (stays) capture("agente-7-pergunta") {}
            ask(answer)
            wait("DONE")
            runOnMainSync { check(app.agenda.entries().any { it.id == dentist.id } == stays) { "Resposta “$answer” não valeu" } }
            SystemClock.sleep(2500)
        }
        capture("agente-8-apagou") {}
        report.append("autorização respeitada, ")

        // The agents are a page of Lume: they come from the apps, go back to them and give Lume its color back.
        runOnMainSync { app.show(Page.MENU); app.openAgents(); check(app.page == Page.AGENTS && app.agentScreen.open) { "Os agentes não abriram" } }
        capture("agente-9-inicio") {}
        for ((i, place) in listOf(Place.Tasks, Place.Routines, Place.Memory, Place.Setup(), Place.One("viagem"), Place.Look("viagem"), Place.Setup(Topic.VOICE), Place.Setup(Topic.ABOUT)).withIndex())
            capture("agente-lugar-$i") { app.agentScreen.go(place) }
        runOnMainSync { app.agentScreen.go(Place.One("viagem")); check(accent == agent("viagem").tint) { "A página não ficou na cor do agente" }; app.agentScreen.go(Place.Home); app.agentScreen.back() }
        runOnMainSync { check(app.page == Page.MENU && !app.agentScreen.open && accent == app.look().color) { "Não voltou aos aplicativos na cor do Lume" } }
        report.append("abriu e voltou aos aplicativos, ")

        // What Lume hears for the agents goes to the one that was open. Stopped before it is read aloud.
        runOnMainSync { app.openAgents(); app.dictation = Dictation("estudos", null); check(app.dictated("explique juros compostos") && app.page == Page.AGENTS) { "O pedido não voltou aos agentes" } }
        val heard = wait("RUNNING")
        check(heard.agent == "Estudos") { "Foi para ${heard.agent}" }
        capture("agente-trabalhando") {}
        runOnMainSync { check(app.tellAgent(Door.STOP, heard.id)) }
        SystemClock.sleep(1200)
        report.append("pedido falado chegou ao agente certo, ")

        // "Ei, Lume" over the page of the agents hears at once, in the color of Lume.
        val wake = checkNotNull(WakeService.instance) { "Ligue o “Ei, Lume” para este teste" }
        runOnMainSync {
            app.prefs.edit().putBoolean("cloudMic", false).commit()
            wake.trigger(true)
            check(app.page == Page.LISTEN) { "O Lume não veio escutar" }
            check(accent == app.look().color) { "O Lume ficou com a cor de um agente" }
            app.show(Page.HOME)
        }
        report.append("“Ei, Lume” atendeu sobre os agentes")
        return report.toString()
    } finally {
        runOnMainSync {
            song(null)
            AgentDesk.all(app.prefs).forEach { AgentDesk.report(app.prefs, it.json().put("gone", true)) }
            app.agenda.entries().filterNot { item -> before.any { it.id == item.id } }.forEach { app.agenda.remove(it) }
            app.agenda.checklists.lists().firstOrNull { it.title == "Jantar de sexta" }?.let { app.agenda.checklists.remove(it.id) }
            app.prefs.edit().apply {
                for (key in listOf("ambient_delay", "mascot_sleep_delay")) (saved[key] as? Int)?.let { putInt(key, it) } ?: remove(key)
                (saved["speak"] as? Boolean)?.let { putBoolean("speak", it) } ?: remove("speak")
                (saved["cloudMic"] as? Boolean)?.let { putBoolean("cloudMic", it) } ?: remove("cloudMic")
            }.commit()
            app.notice = null
            app.show(Page.HOME)
        }
    }
}
private fun task2(app: MainActivity) = AgentDesk.current(app.prefs)
