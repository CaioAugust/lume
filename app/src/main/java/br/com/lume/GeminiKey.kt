package br.com.lume

import kotlin.concurrent.thread

const val KEY_PAGE = "https://aistudio.google.com/apikey"

/** Asks for the key of the Gemini and keeps it, unless the service refuses it. [done] runs once it is kept. */
fun MainActivity.askKey(done: () -> Unit) = input("Chave do Gemini", "Cole ou digite sua chave", secure = true, limit = 300) { typed ->
    val from = page
    toast("Conferindo a chave…")
    thread(name = "lume-chave") {
        val accepted = Gemini.accepts(typed)
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            if (accepted == false) return@runOnUiThread toast("O Gemini não aceitou essa chave. Confira e tente de novo.")
            runCatching { vault.set(typed) }.onFailure {
                toast("Não foi possível proteger a chave neste Android.")
            }.onSuccess {
                toast(if (accepted == true) "Chave conectada." else "Chave salva. Sem conexão para conferir agora.")
                if (page == from && !formOpen) done()
            }
        }
    }
}
