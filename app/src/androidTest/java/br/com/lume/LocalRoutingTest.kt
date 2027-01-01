package br.com.lume

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import java.io.File

fun ScreenTest.localRoutingTest(): String {
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val original = app.prefs.all
    val hadKey = app.vault.ready
    val initialIds = app.agenda.entries().map(Entry::id).toSet()
    val cloudCalls = java.util.concurrent.atomic.AtomicInteger()
    val checklist = "Viagem de teste"
    try {
        runOnMainSync {
            app.prefs.edit().putBoolean("followUp", false).putBoolean("speak", false).putInt("ambient_delay", 0).apply()
            if (!hadKey) app.vault.set("local-routing-fixture")
            app.consult = { _, _, _, _ -> cloudCalls.incrementAndGet(); "Resposta da pesquisa de teste." }

            app.show(Page.HOME)
            app.ask("crie um checklist de $checklist com passaporte, protetor solar e carregador")
            check(app.page == Page.CHECKLISTS)
            val list = app.agenda.checklists.lists().single { it.title == checklist }
            check(app.checklistId == list.id && list.items.size == 3)

            app.ask("marque passaporte")
            check(ChecklistStore(app.prefs).lists().single { it.id == list.id }.items.first().done)
            app.ask("adicione guardar dólares ao checklist $checklist")
            check(app.agenda.checklists.lists().single { it.id == list.id }.items.size == 4)
            app.show(Page.CHAT)
            app.ask("crie um timer")
            check(app.pendingLocalRequest?.followUp == LocalFollowUp.EntryDetails(Kind.TIMER))
            app.ask("dois minutos")
            check(app.agenda.entries().single { it.id !in initialIds && it.kind == Kind.TIMER }.due > now() + 115_000)
            app.ask("me lembre de buscar a encomenda")
            check(app.pendingLocalRequest?.followUp == LocalFollowUp.EntryDetails(Kind.REMINDER, "buscar a encomenda"))
            app.ask("amanhã às nove")
            check(app.agenda.entries().any { it.id !in initialIds && it.kind == Kind.REMINDER && it.title == "buscar a encomenda" })
            app.ask("organização da viagem")
            check(app.pendingLocalRequest == null)
        }
        val until = SystemClock.elapsedRealtime() + 3500
        while (cloudCalls.get() < 1 && SystemClock.elapsedRealtime() < until) SystemClock.sleep(50)
        check(cloudCalls.get() == 1)
        capture("lume262-checklist") {
            app.openChecklists(app.agenda.checklists.lists().single { it.title == checklist }.id)
        }
        runOnMainSync {
            app.prefs.edit().putInt("mascot", 1).apply()
            app.show(Page.HOME)
        }
        val renderLimit = SystemClock.elapsedRealtime() + 4000
        var ready = false
        while (!ready && SystemClock.elapsedRealtime() < renderLimit) {
            runOnMainSync {
                val face = app.root.findViewWithTag<Eyes>("restingMascot") ?: error("Mascote não encontrado")
                ready = face.liveBot
            }
            if (!ready) SystemClock.sleep(120)
        }
        check(ready) { "O mascote ficou no retrato estático no emulador" }
        // An animating WebView can keep the main queue busy indefinitely.
        val screen = requireNotNull(uiAutomation.takeScreenshot())
        File(targetContext.cacheDir, "lume262-mascote.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screen.recycle()
        return "Checklist persistido, adição e conclusão de itens, timer e lembrete por confirmação. Apenas a conversa chamou o Gemini. Mascote renderizado ao vivo."
    } finally {
        runOnMainSync {
            app.agenda.entries().filter { it.id !in initialIds }.forEach(app.agenda::remove)
            val edit = app.prefs.edit()
            for (key in listOf("checklists", "mascot", "followUp", "speak", "ambient_delay")) {
                when (val saved = original[key]) {
                    is String -> edit.putString(key, saved)
                    is Int -> edit.putInt(key, saved)
                    is Boolean -> edit.putBoolean(key, saved)
                    else -> edit.remove(key)
                }
            }
            edit.apply()
            if (!hadKey) app.vault.set("")
            app.consult = null
            app.show(Page.HOME)
        }
    }
}
