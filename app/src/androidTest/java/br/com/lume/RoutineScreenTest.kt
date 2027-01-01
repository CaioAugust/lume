package br.com.lume

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import java.time.ZonedDateTime
import org.json.JSONObject

fun ScreenTest.routinesTest(): String {
    check(Build.MODEL.contains("sdk"))
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val store = RoutineStore(app)
    val current = ZonedDateTime.now()
    val schedule = current.plusMinutes(if (current.second < 54) 1 else 2)
    val rule = Routine(title = "Rotina no emulador", minute = schedule.hour * 60 + schedule.minute,
        steps = listOf(RoutineStep(RoutineAction.SHOW, "A rotina executou no Lume Device.")))
    fun contains(view: View, message: String) {
        if (view is TextView && view.text.toString() == message) {
            check(view.performClick())
            return
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child is TextView && child.text.toString() == message) { contains(child, message); return }
            }
        }
        error("Botão ausente: $message")
    }
    try {
        runOnMainSync {
            app.routines.open()
            contains(app.root, "Criar automação")
        }
        capture("automacao-criar22") {}
        runOnMainSync {
            contains(app.root, "Salvar")
            val saved = store.all().single { it.title == "Bom dia" }
            check(saved.steps.first().text == "Bom dia!")
            store.remove(saved.id)
            check(Routine.parse(JSONObject(rule.json().toString())) == rule)
            store.save(rule)
            app.routines.open()
        }
        capture("automacao-lista22") {}
        runOnMainSync { app.show(Page.AMBIENT) }
        repeat(145) {
            if ("Concluída" in store.result(rule.id)) {
                check(store.all().any { it.id == rule.id && it.enabled })
                return "Criação no Lume Device, persistência, disparo real por horário e ação offline em repouso."
            }
            SystemClock.sleep(500)
        }
        error("O agendamento não executou: ${store.result(rule.id)}")
    } finally {
        runOnMainSync { store.remove(rule.id); app.show(Page.HOME) }
    }
}
