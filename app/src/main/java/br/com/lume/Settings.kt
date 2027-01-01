package br.com.lume

import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * What Ajustes is about, by what a person wants to change and not by which part of the app does it.
 * The first page shows how each one stands; inside, the side menu goes from one to the next.
 */
enum class Topic(val title: String, val icon: Int) {
    CALL("Escuta", R.drawable.ic_mic),
    SOUND("Voz e sons", R.drawable.ic_volume_up),
    LOOK("Mascote e cores", R.drawable.ic_palette),
    REST("Sempre ativa", R.drawable.ic_bedtime),
    PRIVACY("IA e privacidade", R.drawable.ic_lock),
    DEVICE("Aparelho", R.drawable.ic_devices),
    PERMITS("Permissões", R.drawable.ic_check_circle_outline)
}

/** Just opened: it arrives moving. Later the page is only rebuilt by what changes in it. */
internal const val FRESH = -1

/** Opens Ajustes at a [topic], or at its first page. [Page.SETTINGS] alone returns to the one last open. */
fun MainActivity.openSettings(topic: Topic? = null) {
    settingsTopic = topic
    settingsScroll = FRESH
    show(Page.SETTINGS)
}

/** From a topic to the first page, and from there to where Ajustes was opened. */
fun MainActivity.leaveSettings() = if (settingsTopic == null) show(appsReturn) else openSettings()

fun MainActivity.settings() {
    val topic = settingsTopic ?: return settingsHome()
    shell("Ajustes", topic.title, Topic.entries.map { Section(it.icon, it.title, it == topic) { openSettings(it) } }) { leaveSettings() }
    val list = SettingsList(this)
    when (topic) {
        Topic.CALL -> list.call()
        Topic.SOUND -> list.sound()
        Topic.LOOK -> list.look()
        Topic.REST -> list.rest()
        Topic.PRIVACY -> list.privacy()
        Topic.DEVICE -> list.device()
        Topic.PERMITS -> list.permits()
    }
    list.finish()
}

/** The topics with how each stands. One that needs the person says so in the accent color. */
private fun MainActivity.settingsHome() = with(root) {
    head("Ajustes") { leaveSettings() }
    Topic.entries.filter { it != Topic.PERMITS }.forEachIndexed { i, topic ->
        val (state, attention) = summary(topic)
        val card = box(24 + i % 3 * 308, 84 + i / 3 * 152, 296, 144)
        card.contentDescription = topic.title
        card.stateDescription = state.replace("\n", ", ")
        card.press(panel, 20) { openSettings(topic) }
        card.box(20, 16, 40, 40, raised, 20).icon(topic.icon, 8, 8, 24, accent)
        if (attention) card.box(266, 20, 10, 10, accent, 5)
        card.label(topic.title, Type.HEADLINE, 20, 58, 264)
        card.label(state, Type.SUPPORT, 20, 90, 264, 48, if (attention) accent else muted, android.view.Gravity.TOP, 2)
        if (settingsScroll == FRESH) card.enter(i * 30L)
    }
    // The permissions close the page, the whole width: what is missing is read at once.
    val (state, attention) = summary(Topic.PERMITS)
    val bar = box(24, 388, 912, 72)
    bar.contentDescription = Topic.PERMITS.title
    bar.stateDescription = state
    bar.press(panel, 20) { openSettings(Topic.PERMITS) }
    bar.box(20, 16, 40, 40, raised, 20).icon(Topic.PERMITS.icon, 8, 8, 24, accent)
    bar.label(Topic.PERMITS.title, Type.HEADLINE, 76, 0, 160, 72)
    bar.label(state, Type.SUPPORT, 244, 0, 616, 72, if (attention) accent else muted, android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END)
    bar.icon(R.drawable.ic_next_month, 872, 24, 24, muted)
    if (settingsScroll == FRESH) bar.enter(6 * 30L)
    settingsScroll = 0
}

/** Two short lines about a topic, and whether something there is waiting for the person. */
private fun MainActivity.summary(topic: Topic): Pair<String, Boolean> = when (topic) {
    Topic.CALL -> {
        val name = wakePhrase().title
        "“$name” " + (if (wakeEnabled) "ligado" else "desligado") + "\nSensibilidade: " + micLevels[prefs.getInt("sensitivity", 1).coerceIn(micLevels.indices)] to false
    }
    Topic.SOUND -> "Volume em ${percentOf(AudioManager.STREAM_MUSIC)}%\n" + when {
        !prefs.getBoolean("speak", true) -> "Não lê em voz alta"
        speech.readLocal -> "Lê tudo em voz alta"
        else -> "Lê as respostas"
    } to false
    Topic.LOOK -> look().let { bots[it.mascot].title + "\nCor: " + colorName(it.color) } to false
    Topic.REST -> (if (ambientSeconds == 0) "Desligada" else "Relógio ${clockFace.title}\nDepois de ${intervalLabel(ambientSeconds)}") to false
    Topic.PRIVACY -> if (!vault.ready) "Falta a chave do Gemini" to true
        else "Gemini conectado\nTranscrição: " + (if (prefs.getBoolean("cloudMic", true)) "Gemini" else "no aparelho") to false
    Topic.DEVICE -> (if (link.paired) "Companion conectado" else "Companion não conectado") + "\nClima de ${city()}" to false
    Topic.PERMITS -> {
        val missing = permits().filter { !it.given }.sortedByDescending { it.needed }
        when (missing.size) {
            0 -> "Tudo permitido"
            1, 2 -> "Falta permitir: " + missing.joinToString(" e ") { it.title.replaceFirstChar(Char::lowercase) }
            else -> "Falta permitir: ${missing[0].title.replaceFirstChar(Char::lowercase)} e mais ${missing.size - 1}"
        } to missing.any { it.needed }
    }
}

private fun colorName(color: Int) = colorNames.getOrElse(colors.indexOf(color)) { "Personalizada" }

private fun MainActivity.percentOf(stream: Int): Int {
    val audio = getSystemService(AudioManager::class.java)
    val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
    return (100 * audio.getStreamVolume(stream) + max / 2) / max
}

/**
 * The rows of a topic, in titled groups. Every row keeps one rule: the name and what it does on the left, how it
 * stands now on the right. An arrow means that it opens something.
 */
internal class SettingsList(val app: MainActivity, private val page: Page = Page.SETTINGS) {
    private val kept = app.settingsScroll
    private val list = app.root.rows(SIDE, 84, WIDE, 396, 2000)
    private val scroll = list.parent as ScrollView
    private var y = 0
    lateinit var card: FrameLayout
        private set
    var at = 0

    fun group(title: String, fill: () -> Unit) {
        if (y > 0) y += 24
        list.label(title, Type.STRONG, 24, y, WIDE - 48, 28, muted)
        y += 36
        card = list.box(0, y, WIDE, 0, panel, 20)
        card.clipToOutline = true
        at = 0
        fill()
        card.layoutParams.height = at
        y += at
    }

    /** A card without a title, close to the one above it. */
    fun block(fill: () -> Unit) {
        if (y > 0) y += 12
        card = list.box(0, y, WIDE, 0, panel, 20)
        card.clipToOutline = true
        at = 0
        fill()
        card.layoutParams.height = at
        y += at
    }

    /** Fits the list to its rows and keeps what was in view when only a value changed. */
    fun finish() {
        // The scroller asks the list for its own height, so the room under the last group is a minimum.
        list.minimumHeight = y + 24
        if (kept > 0) scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                scroll.removeOnLayoutChangeListener(this)
                scroll.scrollTo(0, kept)
            }
        })
        if (kept == FRESH) list.enter(0)
        app.settingsScroll = maxOf(0, kept)
        scroll.setOnScrollChangeListener { _, _, top, _, _ -> app.settingsScroll = top }
    }

    fun line(title: String, info: String, taken: Int, h: Int = ROW, left: Int = 24, tint: Int = white, click: (() -> Unit)?): FrameLayout {
        if (at > 0) card.box(24, at, WIDE - 48, 1, raised, 0)
        val line = card.box(0, at, WIDE, h)
        // Only the light of the touch: a row does not shrink inside its card.
        if (click != null) line.tap(0, 0, click)
        val width = WIDE - left - taken
        if (info.isEmpty()) line.label(title, Type.STRONG, left, 0, width, minOf(h, ROW), tint)
        else {
            line.label(title, Type.STRONG, left, 12, width, tint = tint)
            line.label(info, Type.SUPPORT, left, 40, width, tint = muted).tag = "info"
        }
        at += h
        return line
    }

    /** Opens a page or a window; [value] is how it stands. [art] is drawn 56 × 52 before the name. */
    fun open(title: String, info: String, value: String = "", art: (FrameLayout.() -> Unit)? = null, tint: Int = white, click: () -> Unit) {
        val w = if (value.isEmpty()) 0 else minOf(textWidth(app, value, Type.STRONG) + 4, 220)
        val line = line(title, info, w + 72, left = if (art == null) 24 else 96, tint = tint, click = click)
        if (art != null) line.box(24, 12, 56, 52).art()
        if (w > 0) line.label(value, Type.STRONG, WIDE - 56 - w, 0, w, ROW, accent, alignRight)
        line.icon(R.drawable.ic_next_month, WIDE - 44, 26, 24, muted)
        line.contentDescription = title
        if (value.isNotEmpty()) line.stateDescription = value
    }

    /** The name, drawn. It opens the group that tells about the app. */
    fun brand() {
        card.box(0, at, WIDE, 104).logo(24, 28, 48)
        at += 104
    }

    fun fact(title: String, value: String) {
        val w = textWidth(app, value, Type.STRONG) + 4
        line(title, "", w + 40, click = null).label(value, Type.STRONG, WIDE - 24 - w, 0, w, ROW, muted, alignRight)
    }

    fun toggle(title: String, info: String, on: Boolean, click: () -> Unit) {
        val line = line(title, info, 112, click = click)
        line.switch(WIDE - 88, (ROW - 36) / 2, on, title)
        line.contentDescription = "$title, " + if (on) "ligado" else "desligado"
    }
    fun flip(title: String, info: String, key: String, default: Boolean) = app.prefs.getBoolean(key, default).let { on ->
        toggle(title, info, on) { app.prefs.edit().putBoolean(key, !on).apply(); app.show(page) }
    }

    fun choice(title: String, info: String, options: List<String>, chosen: Int, pick: (Int) -> Unit) {
        line(title, info, 24, 140, click = null).tabs(options, chosen, 24, 76, WIDE - 48, stretch = true, h = SMALL, rest = Role.RAISED) {
            pick(it)
            app.show(page)
        }
    }

    /** A volume of Android. It follows the buttons of the device and what is asked by voice. */
    fun volume(title: String, stream: Int) {
        val audio = app.getSystemService(AudioManager::class.java)
        val least = audio.getStreamMinVolume(stream)
        val line = line(title, "", 100, 104, click = null)
        val percent = line.label("", Type.STRONG, WIDE - 104, 0, 80, ROW, accent, alignRight).digits()
        lateinit var slider: Slider
        fun read() { percent.text = "${app.percentOf(stream)}%" }
        slider = line.place(Slider(app, "Volume, $title", audio.getStreamMaxVolume(stream) - least, audio.getStreamVolume(stream) - least) { level, _ ->
            runCatching { audio.setStreamVolume(stream, level + least, 0) }
            read()
        }, 24, 48, WIDE - 48, 56)
        app.live { if (!slider.dragging) { slider.value = audio.getStreamVolume(stream) - least; read() } }
    }

    /** A picture of the screen at rest, with its clock to choose. */
    fun preview() = with(app) {
        val box = card.box(0, at, WIDE, 172)
        val screen = box.box(12, 12, 296, 148, Color.BLACK, 12)
        screen.clipToOutline = true
        if (backdrop != Backdrop.BLACK) screen.place(Scenery(this, backdrop, accent) { weather }, 0, 0, 296, 148)
        if (ambientMascot) screen.place(Eyes(this, look().copy(smile = false, blush = false), Mood.CALM), 100, 6, 96, 54)
        val clock = screen.place(AmbientClock(this, clockFace, live = true), 43, if (ambientMascot) 58 else 31, 210, 86)
        live { clock.update() }
        box.button("Trocar relógio", 332, 26, 292, role = Role.RAISED) { show(Page.CLOCKS) }.contentDescription = "Trocar relógio, ${clockFace.title}"
        box.button("Ver prévia", 332, 90, 292, role = Role.RAISED) { previewAmbient() }
        at += 172
    }
}

private fun SettingsList.call() = with(app) {
    val name = wakePhrase().title
    group("Chamar pelo nome") {
        toggle("Ativação por voz", "Diga “$name” em qualquer tela.", wakeEnabled) { toggleWake() }
        open("Treinar a chamada", "Repita “$name” 8 vezes. Leva 1 minuto.", if (CallSamples.taught(this)) "Feito" else "") {
            training.open(Training.Mode.TEACH, Page.SETTINGS)
            show(Page.TRAIN)
        }
        open("Testar a chamada", "Veja se o Lume reconhece a sua voz.") {
            training.open(Training.Mode.TEST, Page.SETTINGS)
            show(Page.TRAIN)
        }
    }
    group("Microfone") {
        choice("Sensibilidade", "Mais alta ouve de mais longe, mas pode acordar sem querer.", micLevels, prefs.getInt("sensitivity", 1)) {
            prefs.edit().putInt("sensitivity", it).apply()
            WakeService.instance?.reloadProfile()
        }
        val focus = prefs.getInt("voiceFocus", 1).coerceIn(focusLevels.indices)
        choice("Redução de ruído", focusHints[focus], focusLevels, focus) {
            prefs.edit().putInt("voiceFocus", it).apply()
            WakeService.instance?.reloadProfile()
        }
        open("Testar o microfone", "Grave 5 segundos e ouça com e sem o filtro.") { show(Page.MIC) }
    }
    group("Conversa") {
        flip("Conversa contínua", "Depois de responder, ouve de novo sem “$name”.", "followUp", true)
    }
}

private fun SettingsList.sound() = with(app) {
    group("Volume") {
        volume("Música e voz", AudioManager.STREAM_MUSIC)
        volume("Alarmes e timers", AudioManager.STREAM_ALARM)
    }
    group("Voz do Lume") {
        val reads = if (!prefs.getBoolean("speak", true)) 0 else if (speech.readLocal) 2 else 1
        val info = when {
            reads == 0 -> "As respostas aparecem só na tela."
            !speech.ready -> "Para ouvir, adicione a chave do Gemini em IA e privacidade."
            reads == 1 -> "Lê as respostas das suas perguntas."
            else -> "Lê as respostas e também timers, alarmes e listas."
        }
        choice("Ler em voz alta", info, listOf("Nada", "Respostas", "Tudo"), reads) {
            prefs.edit().putBoolean("speak", it > 0).putBoolean("readLocal", it == 2).apply()
            if (it == 0) speech.stop()
        }
        open("Voz e tom", "Escolha quem fala e o jeito de falar.",
            voices.getOrElse(speech.voice) { voices.first() }.first + " · " + speech.tone.title) { show(Page.VOICES) }
    }
    group("Toques") {
        val about = listOf("Quando o tempo acaba ou chega a hora.", "Na hora marcada de cada lembrete.", "Avisos curtos do Lume.")
        AlertSoundKind.entries.forEachIndexed { i, sound ->
            open(sound.title, about[i], sound.profile(prefs).style.title) { alertSoundKind = sound; show(Page.ALERT_SOUNDS) }
        }
    }
}

private fun SettingsList.look() = with(app) {
    val style = look()
    val kind = MascotStyle.of(style.mascot)
    group("Aparência") {
        open("Mascote", "Dois estilos: Lume e Open Avatar.", bots[style.mascot].title, art = {
            place(Eyes(context, style, Mood.CALM, animate = false), 0, 0, 56, 52)
        }) { openMascotStyle(null) }
        val (title, info) = when (kind) {
            MascotStyle.LUME -> "Cor e olhos" to "A cor do Lume e do app, o formato e os adereços."
            MascotStyle.OPEN_AVATAR -> "Cor" to "Vale para o mascote e para o app inteiro."
        }
        open(title, info, colorName(style.color), art = { box(10, 8, 36, 36, style.color, 18) }) { show(Page.STYLE) }
    }
    group("Música") {
        flip("Visualizador", "O fundo do início segue o som, nas cores da capa.", "visualizer", true)
    }
    group("Datas comemorativas") {
        flip("Temas de feriados", "Luzes e um enfeite no início em cada data, como o Natal.", "festive", true)
        val country = festiveCountry(prefs.getString("festive_country", null))
        if (prefs.getBoolean("festive", true)) {
            val codes = countries.keys.sortedBy { java.text.Normalizer.normalize(countries.getValue(it), java.text.Normalizer.Form.NFD) }
            val chosen = prefs.getString("festive_country", null)?.takeIf { it in countries }
            open("País", "Só aparecem as datas dele.", if (chosen == null) "${countries[country]} · automático" else countries.getValue(chosen)) {
                choose("País", listOf("Automático · " + countries[deviceCountry()]) + codes.map { countries.getValue(it) }, codes.indexOf(chosen) + 1) {
                    prefs.edit().apply { if (it == 0) remove("festive_country") else putString("festive_country", codes[it - 1]) }.apply()
                    show(Page.SETTINGS)
                }
            }
        }
        val dates = festiveCalendar(java.time.LocalDate.now(), country)
        open("Ver os temas", "Mostra um deles no início por 20 segundos.", "${dates.size} temas") {
            choose("Ver os temas", dates.map { it.name + " · " + it.from.format(java.time.format.DateTimeFormatter.ofPattern("d 'de' MMM", pt)) }, -1) {
                Festive.preview(dates[it])
                show(Page.HOME)
            }
        }
    }
    group("Descanso") {
        open("Dormir depois de", "O mascote fecha os olhos quando ninguém usa.",
            if (mascotSleepSeconds == 0) "Nunca" else intervalLabel(mascotSleepSeconds)) {
            chooseDelay("Dormir depois de", listOf(15, 30, 60, 120, 300, 0), mascotSleepSeconds) {
                prefs.edit().putInt("mascot_sleep_delay", it).apply()
            }
        }
    }
}

private fun SettingsList.rest() = with(app) {
    val delay = ambientSeconds
    fun save(seconds: Int) = prefs.edit().putInt("ambient_delay", seconds).apply()
    group("Relógio de descanso") {
        toggle("Tela sempre ativa", "Mostra um relógio quando ninguém está usando.", delay > 0) {
            // Turning it on again returns to the time it had.
            if (delay > 0) prefs.edit().putInt("ambient_last", delay).putInt("ambient_delay", 0).apply()
            else save(prefs.getInt("ambient_last", 60))
            show(Page.SETTINGS)
        }
        if (delay > 0) {
            preview()
            open("Aparece depois de", "Tempo sem tocar na tela nem falar com o Lume.", intervalLabel(delay)) {
                chooseDelay("Aparece depois de", listOf(15, 30, 60, 120, 300, 600), delay) { save(it) }
            }
        }
    }
    if (delay == 0) return@with
    group("O que aparece") {
        choice("Fundo", when (backdrop) {
            Backdrop.BLACK -> "Preto, sem nada atrás."
            Backdrop.GLOW -> "Uma luz lenta na cor do app ou da música."
            Backdrop.SKY -> "O céu desta hora, com o clima da sua cidade."
        }, Backdrop.entries.map { it.title }, backdrop.ordinal) { prefs.edit().putInt("ambient_back", it).apply() }
        flip("Mascote", "Acompanha a música, o timer e o clima.", "ambient_mascot", true)
        flip("Data, clima e alarme", "Uma linha embaixo do relógio.", "ambient_facts", true)
    }
    group("Brilho da tela") {
        if (lightSensor.exists) flip("Brilho automático", "Segue a luz do ambiente, medida pelo sensor do aparelho.", "ambient_auto", false)
        if (ambientAuto) choice("Intensidade", "O quanto a tela acende para a mesma luz.", lightTastes.map { it.first }, lightTaste) {
            prefs.edit().putInt("ambient_taste", it).apply()
        }
        val levels = listOf(5, 10, 20, 40, 0)
        if (!ambientAuto) choice("Em repouso", "“Sistema” usa o brilho do Android.", levels.map { if (it == 0) "Sistema" else "$it%" },
            levels.indexOf(prefs.getInt("ambient_light", 20))) { prefs.edit().putInt("ambient_light", levels[it]).apply() }
        flip("Modo noturno", if (ambientAuto) "Fundo mais suave das 22h às 6h. O brilho já segue o ambiente." else "O mesmo visual, mais escuro, das 22h às 6h.", "ambient_night", true)
    }
}

private fun SettingsList.privacy() = with(app) {
    group("Gemini") {
        val ready = vault.ready
        open("Chave do Gemini", if (ready) "Perguntas e voz gastam créditos da sua conta." else "Sem ela, o Lume não responde perguntas.",
            if (ready) "Conectada" else "Adicionar") {
            askKey { show(Page.SETTINGS) }
        }
        if (ready) {
            fact("Modelo das respostas", Gemini.MODEL_NAME)
            open("Remover a chave", "Desconecta o Gemini deste aparelho.", tint = DANGER) {
                confirm("Remover a chave do Gemini?", "As perguntas param até você adicionar outra chave. O Lume passa a ouvir e falar com o que o Android tiver.", "Remover") {
                    vault.set("")
                    show(Page.SETTINGS)
                }
            }
        }
    }
    group("Lume Agents") {
        open("Ajustes dos agentes", "Inteligência, gastos, avatar, cor, permissões e memória.") { openAgents(setup = true) }
    }
    group("O que você fala") {
        val cloud = prefs.getBoolean("cloudMic", true)
        choice("Transcrição dos pedidos", when {
            !cloud -> "O áudio do pedido fica no aparelho."
            !vault.ready -> if (AndroidSpeech.available(this)) "Sem a chave do Gemini, o áudio vai ao reconhecimento de voz do Android."
                else "Sem a chave do Gemini, o aparelho transcreve, e pode errar bastante."
            SMART_HOME_ENABLED && TuyaStore(this).devices().isNotEmpty() -> "Com Casa inteligente, o aparelho transcreve primeiro."
            else -> "O áudio do pedido vai ao Gemini, com legenda ao vivo."
        }, listOf(if (vault.ready) "No Gemini" else "No Android", "No aparelho"), if (cloud) 0 else 1) { prefs.edit().putBoolean("cloudMic", it == 0).apply() }
    }
    group("Gravações da chamada") {
        flip("Guardar chamadas do dia a dia", "2 segundos de cada “${wakePhrase().title}”, só neste aparelho.", CallSamples.KEY, false)
        val saved = CallSamples.count(this)
        if (saved > 0) open("Apagar gravações", "As do treino e as do dia a dia.", "$saved", tint = DANGER) {
            confirm("Apagar as gravações?", "As $saved gravações da sua chamada saem deste aparelho e não voltam.", "Apagar") {
                CallSamples.clear(this)
                show(Page.SETTINGS)
            }
        }
    }
}

private fun SettingsList.device() = with(app) {
    group("Celular e computador") {
        open("Lume Companion App", "Controle o Lume pelo celular ou pelo computador.",
            if (link.paired) "${link.companions.all.size} de ${Companions.LIMIT}" else "Conectar") { show(Page.LINK) }
    }
    group("Clima") {
        val follows = followsPlace && canPlace
        toggle("Usar a minha localização", if (follows) "A cidade acompanha o aparelho." else "Descobre a sua cidade sozinho.", follows) {
            followPlace(!follows)
            show(Page.SETTINGS)
        }
        open("Cidade da previsão", "Dados de MET Norway e Open-Meteo.", city()) { changeCity() }
    }
    group("Android") {
        open("Tela inicial", "O app que abre ao ligar e ao tocar em Início.", if (isHomeApp()) "Lume" else "Outro app") { chooseHome() }
        open("Wi-Fi, Bluetooth e sistema", "Abre as configurações do Android.") { openAndroidSettings() }
    }
    group("Sobre") {
        brand()
        open("Rever o tour", "O Lume mostra de novo onde ficam as coisas.") { tour.open(review = true) }
        fact("Versão do Lume", packageManager.getPackageInfo(packageName, 0).versionName ?: "")
    }
}

/** Seconds from a list, or typed by the person after “Outro”. Zero is “Nunca”. */
private fun MainActivity.chooseDelay(title: String, options: List<Int>, current: Int, save: (Int) -> Unit) {
    fun done(seconds: Int) { save(seconds); show(Page.SETTINGS) }
    choose(title, options.map { if (it == 0) "Nunca" else intervalLabel(it) } + "Outro", options.indexOf(current).let { if (it < 0) options.size else it }) { index ->
        if (index < options.size) done(options[index])
        else input(title, "Ex. 45 s, 3 min ou 1 h", limit = 18) { text ->
            val seconds = parseIdleTime(text)
            if (seconds != null) done(seconds) else toast("Escolha de 5 segundos a 24 horas.")
        }
    }
}
