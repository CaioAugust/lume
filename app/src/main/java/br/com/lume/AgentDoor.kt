package br.com.lume

import android.content.ContentProvider
import android.content.ContentValues
import android.media.AudioManager
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * What Lume Agents can do in Lume, and nothing else: read the lists, the weather and the news, create items, play and
 * control the music, read a result aloud and, after a yes, change an item. Only Lume itself gets here.
 */
class AgentDoor : ContentProvider() {
    private val agenda by lazy { Agenda(requireContext()) }
    private val prefs get() = agenda.prefs
    private val sources = BriefingSources()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = requireContext()
        if (Binder.getCallingUid() != Process.myUid()) throw SecurityException()
        val about = JSONObject(arg ?: "{}")
        val answer = runCatching {
            when (method) {
                "look" -> JSONObject().put("color", prefs.getInt("eyes", colors.first())).put("gemini", Vault(prefs).ready)
                "key" -> Vault(prefs).let { if (it.ready) JSONObject().put("key", it.read()) else error("O Lume não tem a chave do Gemini.") }
                // The network is used here, never on the main thread.
                "read" -> read(about.getString("assunto"), about.optString("detalhe").trim().take(80))
                "make" -> onMain { make(about) }
                "list" -> onMain { list(about) }
                "play" -> onMain { play(about.getString("pedido").trim().take(200)) }
                "describe" -> onMain { found(about.getString("id")).let { say(it.question(about)) } }
                "change" -> onMain { change(found(about.getString("id")), about) }
                "control" -> onMain { control(about) }
                "speak" -> onMain { speak(about.getString("text"), about.optBoolean("auto")) }
                "speaking" -> onMain { JSONObject().put("active", MainActivity.alive?.speech?.active == true) }
                "undo" -> onMain { undo(about.getJSONArray("made")) }
                "report" -> onMain { AgentDesk.report(prefs, about); JSONObject() }
                else -> error("Pedido desconhecido.")
            }
        }.getOrElse { JSONObject().put("error", (it as? ServiceError ?: it as? IllegalStateException)?.message ?: "O Lume não conseguiu fazer isso.") }
        return Bundle().apply { putString("json", answer.toString()) }
    }

    /** Everything that changes Lume runs where Lume does, so it never crosses a tap on the screen. */
    private fun onMain(work: () -> JSONObject): JSONObject {
        val task = FutureTask(work)
        main.post(task)
        return try { task.get(8, TimeUnit.SECONDS) } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
    }
    private fun say(text: String, step: String = "", made: List<JSONObject> = emptyList()) = JSONObject().put("text", text).put("step", step)
        .put("made", JSONArray().apply { made.forEach { put(it) } })

    /** The screen that shows what was just changed is drawn again. */
    private fun shown() {
        val app = MainActivity.current ?: return
        if (app.page in listOf(Page.LISTS, Page.TIMERS, Page.CHECKLISTS)) { if (!app.formOpen) app.show(app.page) } else app.desk?.sync()
    }

    // ---------- Reading ----------

    private fun iso(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime().withSecond(0).withNano(0).toString()

    private fun read(topic: String, detail: String): JSONObject = when (topic) {
        "agenda" -> onMain {
            val items = agenda.entries().filter { !it.done && it.kind in listOf(Kind.TIMER, Kind.ALARM, Kind.REMINDER) }.sortedBy { it.due }.take(60)
            say(if (items.isEmpty()) "Nada na agenda." else items.joinToString("\n") {
                "${it.kind.singular}: ${it.title}; ${if (it.paused > 0) "em pausa" else iso(it.due)}${if (it.daily) "; todos os dias" else ""}; id=${it.id}"
            }, "Consultou a agenda")
        }
        "listas" -> onMain {
            fun list(kind: Kind) = agenda.entries().filter { it.kind == kind && !it.done }.take(80).let { items ->
                kind.title + ":" + if (items.isEmpty()) " nada" else items.joinToString("") { "\n- ${it.title}; id=${it.id}" }
            }
            val checks = agenda.checklists.lists().take(20).joinToString("\n") { list ->
                "Checklist ${list.title}; id=${list.id}" + list.items.take(40).joinToString("") { "\n- [${if (it.done) "x" else " "}] ${it.title}; id=${it.id}" }
            }
            say(listOf(list(Kind.TASK), list(Kind.SHOP), checks).filter { it.isNotEmpty() }.joinToString("\n"), "Olhou as listas")
        }
        "clima" -> {
            val f = WeatherStore(prefs).load(detail.ifBlank { prefs.getString("city", "São Paulo") ?: "São Paulo" })
            say("Agora em ${f.city}: ${f.current} °C, ${condition(f.code).lowercase()}, umidade ${f.humidity}%, vento ${f.windKmh} km/h.\nPróximas horas: " +
                f.hours.joinToString(", ") { "${it.time} ${it.temp} °C ${condition(it.code).lowercase()}" } +
                f.days.joinToString("") { "\n${it.date}: de ${it.low} a ${it.high} °C, ${condition(it.code).lowercase()}" }, "Viu o clima em " + f.city.substringBefore(" ·"))
        }
        "noticias" -> {
            val query = briefingQuery(if (detail.isBlank()) "noticias" else "noticias sobre $detail") ?: BriefingQuery.News(NewsTopic.GENERAL)
            val news = sources.get(query) as Briefing.Headlines
            if (news.entries.isEmpty()) say(news.answer(ZoneId.systemDefault()), "Procurou notícias no ${news.source}")
            else say(news.entries.take(10).joinToString("\n") { "- ${it.title}${it.published?.let { at -> "; " + iso(at.toEpochMilli()) }.orEmpty()}; ${it.link}" }, "Leu as manchetes do ${news.source}")
        }
        "placares" -> {
            val query = briefingQuery("resultado do jogo $detail") as? BriefingQuery.Scores ?: BriefingQuery.Scores(ScoreLeague.BRAZIL)
            val scores = sources.get(query)
            val games = (scores as? Briefing.Scores)?.games.orEmpty().take(12).joinToString("") {
                "\n- ${it.home} ${it.homeScore ?: ""} x ${it.awayScore ?: ""} ${it.away}; ${iso(it.date.toEpochMilli())}; " +
                    when (it.state) { MatchScore.State.FINAL -> "encerrado"; MatchScore.State.LIVE -> "ao vivo"; else -> "ainda não começou" }
            }
            say(scores.title + ": " + scores.answer(ZoneId.systemDefault()) + games, "Viu os placares: " + scores.title)
        }
        "feriados" -> {
            val country = festiveCountry(prefs.getString("festive_country", null))
            val dates = festiveCalendar(LocalDate.now(), country).take(12)
            say(dates.joinToString("\n") { "- ${it.name}: ${it.from}" + if (it.to != it.from) " a ${it.to}" else "" }, "Viu as próximas datas comemorativas")
        }
        "musica" -> onMain {
            val now = MainActivity.alive?.player?.playback
            say(if (now == null) "Nada tocando." else "${if (now.playing) "Tocando" else "Em pausa"}: ${now.track.title}, de ${now.track.artist}.", "Viu o que está tocando")
        }
        else -> error("Assunto desconhecido.")
    }

    // ---------- Creating ----------

    /** The same request gives the same id, so doing it again after a restart does not repeat the item. */
    private fun id(about: JSONObject, index: Int) = UUID.nameUUIDFromBytes("${about.getString("job")}/${about.getString("call")}/$index".toByteArray()).toString()
    private fun names(array: JSONArray) = (0 until array.length()).map { array.optString(it).replace(Regex("\\s+"), " ").trim().take(100) }.filter { it.isNotEmpty() }.distinctBy(String::simple).take(40)

    private fun make(about: JSONObject): JSONObject {
        val kind = when (about.getString("tipo")) { "tarefa" -> Kind.TASK; "compra" -> Kind.SHOP; "lembrete" -> Kind.REMINDER; "alarme" -> Kind.ALARM; "timer" -> Kind.TIMER; else -> error("Tipo desconhecido.") }
        val list = kind == Kind.TASK || kind == Kind.SHOP
        val before = agenda.entries()
        val due = when { list -> 0L; kind == Kind.TIMER -> now() + about.getInt("minutos").coerceIn(1, 1440) * 60_000L; else -> about.getLong("due") }
        val made = mutableListOf<Entry>()
        val already = mutableListOf<String>()
        names(about.getJSONArray("titulos")).forEachIndexed { i, title ->
            val item = Entry(kind, title, due, id = id(about, i), daily = !list && kind != Kind.TIMER && about.optBoolean("todo_dia"))
            val same = before.firstOrNull { it.id == item.id }
            when {
                same != null -> made += same
                list && before.any { it.kind == kind && !it.done && it.title.simple() == title.simple() } -> already += title
                else -> { agenda.put(item); made += item }
            }
        }
        shown()
        val step = when {
            made.isEmpty() -> "Nada novo: já estava na lista"
            made.size == 1 && list -> "Pôs “${made[0].title}” nas ${kind.title.lowercase()}"
            list -> "Pôs ${made.size} itens nas ${kind.title.lowercase()}"
            kind == Kind.TIMER -> "Ligou um timer de ${spokenDuration(due - now())}"
            made.size == 1 -> "Criou o ${kind.singular.lowercase()} “${made[0].title}”, ${due.day()} às ${due.fmt("HH:mm")}"
            else -> "Criou ${made.size} ${kind.title.lowercase()}"
        }
        return say((if (made.isEmpty()) "Nada criado." else "Criado: " + made.joinToString("; ") { "${it.title} (id=${it.id})" } + ".") +
            if (already.isEmpty()) "" else " Já estava na lista: ${already.joinToString()}.", step, made.map { JSONObject().put("entry", it.id) })
    }

    private fun list(about: JSONObject): JSONObject {
        val store = agenda.checklists
        val title = names(JSONArray().put(about.getString("nome"))).firstOrNull() ?: error("Falta o nome da lista.")
        val fresh = id(about, 0)
        val old = store.lists().firstOrNull { it.id == fresh } ?: store.lists().firstOrNull { it.title.simple() == title.simple() }
        val list = (old ?: Checklist(title, id = fresh)).withItems(names(about.getJSONArray("itens")))
        val added = list.items.filterNot { item -> old?.items.orEmpty().any { it.id == item.id } }
        store.put(list)
        shown()
        return say("Checklist “${list.title}” (id=${list.id}) com ${list.items.size} itens; ${added.size} novos.",
            when {
                old == null || old.id == fresh -> "Criou o checklist “${list.title}”"
                added.isEmpty() -> "Nada novo: já estava no checklist"
                added.size == 1 -> "Pôs “${added[0].title}” no checklist “${list.title}”"
                else -> "Pôs ${added.size} itens no checklist “${list.title}”"
            },
            if (added.isEmpty()) emptyList() else listOf(JSONObject().put("list", list.id).put("whole", list.id == fresh).put("items", JSONArray(added.map { it.id }))))
    }

    private fun undo(made: JSONArray): JSONObject {
        for (i in 0 until made.length()) {
            val one = made.getJSONObject(i)
            one.optString("entry").takeIf { it.isNotEmpty() }?.let { id -> agenda.entries().firstOrNull { it.id == id }?.let(agenda::remove) }
            val list = agenda.checklists.lists().firstOrNull { it.id == one.optString("list") } ?: continue
            val ours = one.getJSONArray("items").let { items -> (0 until items.length()).map { items.getString(it) }.toSet() }
            val rest = list.copy(items = list.items.filterNot { it.id in ours })
            // What the person added later stays.
            if (rest.items.isEmpty() && one.optBoolean("whole")) agenda.checklists.remove(list.id) else agenda.checklists.put(rest)
        }
        shown()
        return say("Desfeito.")
    }

    private fun play(query: String): JSONObject {
        val app = MainActivity.alive ?: error("O Lume precisa estar aberto para tocar música.")
        app.player.requestMusic(query, autoplay = true)
        return say("O player está procurando “$query” nas músicas do aparelho.", "Pediu para tocar “$query”")
    }

    private fun control(about: JSONObject): JSONObject {
        val action = about.getString("acao")
        if (action == "volume") {
            val audio = requireContext().getSystemService(AudioManager::class.java)
            val percent = about.getInt("volume").coerceIn(0, 100)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeLevel(VolumeChange.To(percent), audio.getStreamVolume(AudioManager.STREAM_MUSIC), max), 0)
            MainActivity.alive?.player?.volumeChanged(percent)
            return say("Volume em $percent%.", "Pôs o volume em $percent%")
        }
        val player = MainActivity.alive?.player
        if (player?.playback == null) error("Nada está tocando.")
        val (command, done) = when (action) {
            "pausar" -> "pause" to "Pausou a música"
            "continuar" -> "play" to "Continuou a música"
            "proxima" -> "next" to "Passou para a próxima música"
            "anterior" -> "previous" to "Voltou para a música anterior"
            else -> error("Não sei fazer “$action”.")
        }
        player.command(command)
        return say("$done.", done)
    }

    /** Reads a result with the voice of Lume; nothing to say stops it. */
    /** On its own, only if the person lets Lume read what it answers. */
    private fun speak(text: String, auto: Boolean): JSONObject {
        val app = MainActivity.alive ?: error("O Lume precisa estar aberto para ler em voz alta.")
        if (auto && !(prefs.getBoolean("speak", true) && Vault(prefs).ready)) return JSONObject()
        if (text.isBlank()) app.speech.stop()
        else if (!Vault(prefs).ready) error("A voz usa a chave do Gemini. Cadastre nos Ajustes do Lume.")
        else app.speech.say(text, "agent", true)
        return JSONObject()
    }

    // ---------- Changing what the person made ----------

    /** An item of the agenda, a checklist, or an item of one. */
    private class Found(val entry: Entry?, val list: Checklist?, val item: CheckItem?) {
        val name = entry?.let { "o ${it.kind.singular.lowercase()} “${it.title}”".replace("o tarefa", "a tarefa") + if (it.due > 0) " (${it.due.day()} às ${it.due.fmt("HH:mm")})" else "" }
            ?: item?.let { "“${it.title}” do checklist “${list!!.title}”" } ?: "o checklist “${list!!.title}”, com ${list.items.size} itens"
        fun question(about: JSONObject) = when (about.getString("acao")) {
            "apagar" -> "Apagar $name?"
            "concluir" -> "Marcar $name como concluído?"
            "remarcar" -> about.getLong("due").let { "Mudar $name para ${it.day()} às ${it.fmt("HH:mm")}?" }
            else -> "Mudar o nome de $name para “${about.getString("titulo").trim().take(100)}”?"
        }
    }
    private fun found(id: String): Found {
        agenda.entries().firstOrNull { it.id == id }?.let { return Found(it, null, null) }
        agenda.checklists.lists().forEach { list ->
            if (list.id == id) return Found(null, list, null)
            list.items.firstOrNull { it.id == id }?.let { return Found(null, list, it) }
        }
        error("Não achei nenhum item com esse id.")
    }
    private fun change(it: Found, about: JSONObject): JSONObject {
        val title = about.optString("titulo").trim().take(100)
        fun put(list: Checklist) = agenda.checklists.put(list)
        val done = when (val action = about.getString("acao")) {
            "apagar" -> {
                when { it.entry != null -> agenda.remove(it.entry); it.item != null -> put(it.list!!.copy(items = it.list.items - it.item)); else -> agenda.checklists.remove(it.list!!.id) }
                "Apagou"
            }
            "concluir" -> {
                if (it.item != null) put(it.list!!.copy(items = it.list.items.map { one -> if (one.id == it.item.id) one.copy(done = true) else one }))
                else if (it.entry?.kind == Kind.TASK || it.entry?.kind == Kind.SHOP) agenda.put(it.entry.copy(done = true))
                else error("Só tarefas, compras e itens de checklist podem ser concluídos.")
                "Concluiu"
            }
            "remarcar" -> {
                val entry = it.entry?.takeIf { one -> one.kind == Kind.REMINDER || one.kind == Kind.ALARM } ?: error("Só lembretes e alarmes podem ser remarcados.")
                agenda.put(entry.copy(due = about.getLong("due")))
                "Remarcou"
            }
            "renomear" -> {
                when { it.entry != null -> agenda.put(it.entry.copy(title = title)); it.item != null -> put(it.list!!.copy(items = it.list.items.map { one -> if (one.id == it.item.id) one.copy(title = title) else one })); else -> put(it.list!!.copy(title = title)) }
                "Renomeou"
            }
            else -> error("Não sei fazer “$action”.")
        }
        shown()
        return say("Feito.", "$done ${it.name}")
    }
}
