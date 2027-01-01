package br.com.lume

import kotlin.concurrent.thread

/** The apps, drawn as icons. Relógio, Tempo and Agenda show the time, the temperature and what is pending. */
fun MainActivity.menu() = with(root) {
    head("Aplicativos")
    loadWeather()
    val temp = weather
    val pending = agenda.entries().count { !it.done && it.kind in listOf(Kind.REMINDER, Kind.TASK, Kind.SHOP) }
    class App(val name: String, val top: Int, val bottom: Int, val badge: Int, val open: () -> Unit, val about: String, val art: android.widget.FrameLayout.() -> Unit)
    val apps = mutableListOf<App>()
    /** [about] is what the app says when it has room for more than its picture. */
    fun app(name: String, top: Int, bottom: Int, badge: Int = 0, open: () -> Unit, about: String = "", art: android.widget.FrameLayout.() -> Unit) {
        apps += App(name, top, bottom, badge, open, about, art)
    }
    fun draw(index: Int, app: App, spot: Spot) = with(app) {
        val cell = box(spot.x, 84 + spot.row * 188, spot.w, 180)
        cell.contentDescription = name
        cell.press(0, 24) { appsReturn = Page.MENU; open() }
        val tile = cell.box(spot.inset, 8, spot.w - 2 * spot.inset, 112)
        tile.background = gradient(top, bottom, 36)
        // The picture keeps its size; what is left of a wide one says what the app does.
        val picture = tile.box(if (spot.wide) 0 else (spot.w - 2 * spot.inset - 112) / 2, 0, 112, 112)
        picture.art()
        if (spot.wide) tile.label(about, Type.STRONG, 108, 0, spot.w - 2 * spot.inset - 116, 112, if (top == accent) ink else white, lines = 2)
        cell.label(name, Type.STRONG, 0, 124, spot.w, 56, align = android.view.Gravity.CENTER_HORIZONTAL, lines = 2)
        if (badge > 0) cell.label(if (badge > 99) "99+" else "$badge", Type.SUPPORT, spot.w - spot.inset - 32, 0, 40, 32, ink, center).background = tile(accent, 16)
        cell.enter(20L * index)
    }
    fun android.widget.FrameLayout.glyph(res: Int, tint: Int = white) = icon(res, 32, 32, 48, tint)
    fun dim(c: Int, f: Float) = android.graphics.Color.rgb((android.graphics.Color.red(c) * f).toInt(),
        (android.graphics.Color.green(c) * f).toInt(), (android.graphics.Color.blue(c) * f).toInt())
    app("Conversa", accent, dim(accent, .7f), open = { show(Page.CHAT) }) { glyph(R.drawable.ic_chat_bubble_outline, ink) }
    app("Relógio", 0xff2f3747.toInt(), 0xff151a24.toInt(), open = { show(Page.CLOCK) }) {
        val day = label("", Type.SUPPORT, 0, 22, 112, tint = accent, align = center)
        val time = label("", Type.TITLE, 0, 46, 112, align = center).digits()
        live {
            day.text = now().fmt("EEE d").replace(".", "").uppercase(pt)
            time.text = now().fmt("HH:mm")
        }
    }
    app("Tempo", 0xff5a9bff.toInt(), 0xff2556d4.toInt(), open = { show(Page.WEATHER) }) {
        if (temp != null) {
            icon(symbol(temp.code, temp.night), 36, 16, 40, white)
            label("${temp.current}°", Type.TITLE, 0, 60, 112, align = center)
        } else glyph(R.drawable.ic_wb_twilight)
    }
    app("Agenda", 0xffffb35c.toInt(), 0xffef6c00.toInt(), pending, { kind = Kind.REMINDER; show(Page.TIMERS) }) { glyph(R.drawable.ic_check_circle_outline) }
    app("Notícias", 0xff087e91.toInt(), 0xff13576c.toInt(), open = { show(Page.NEWS) }) { glyph(R.drawable.ic_newspaper) }
    app("Música", 0xfff2709c.toInt(), 0xffc2255c.toInt(), open = { show(Page.MUSIC) }) { glyph(R.drawable.ic_music) }
    app("Aparência", 0xffb59cff.toInt(), 0xff6f47e6.toInt(), open = { show(Page.STYLE) }) { glyph(R.drawable.ic_palette) }
    app("Ajustes", 0xff97a0b0.toInt(), 0xff4d5666.toInt(), open = { openSettings() }) { glyph(R.drawable.ic_settings) }
    app("Android", 0xff5fd27a.toInt(), 0xff2b8a3e.toInt(), open = { show(Page.APPS) }) { glyph(R.drawable.ic_dashboard) }
    app("Automações", 0xff518fce.toInt(), 0xff3157a0.toInt(), open = { routines.open() }) { glyph(R.drawable.ic_schedule) }
    app("Lume Agents", 0xff8a7bff.toInt(), 0xff4b3fc4.toInt(),
        AgentDesk.all(prefs).count { it.live && !it.running }, { openAgents() }, "Tarefas com vários passos") { place(TeamFace(context, white), 23, 22, 66, 66) }
    if (SMART_HOME_ENABLED) app("Casa inteligente", 0xff329994.toInt(), 0xff236675.toInt(), open = { show(Page.SMART_HOME) }) { glyph(R.drawable.ic_devices) }
    appGrid(apps.size, apps.indices.filter { apps[it].about.isNotEmpty() }).forEachIndexed { i, spot -> draw(i, apps[i], spot) }
}

/** Relógio: the time, with the next alarm under it. */
fun MainActivity.clock() = with(root) {
    place(Aura(context, look().color), 296, -50, 632, 553)
    val heading = clockApp(today())
    // The only number larger than 96 px: this screen is read from across the room.
    val clock = label("", Type.NUMBER, SIDE, 112, WIDE, 184, align = center)
    clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 152f)
    live {
        heading.text = today()
        clock.text = now().fmt("HH:mm")
    }
    val next = agenda.entries().filter { it.kind == Kind.ALARM && !it.done && it.due > now() }.minByOrNull { it.due }
    label(if (next == null) "Nenhum alarme marcado" else "Próximo alarme · " + next.due.fmt(if (next.due - now() < 86400000L) "HH:mm" else "EEE, HH:mm").replace(".", "") +
        if (next.daily) " · todos os dias" else "", Type.BODY, SIDE, 312, WIDE, tint = muted, align = center)
    val go = if (next == null) "Criar alarme" else "Ver alarmes"
    val w = fit(go)
    button(go, SIDE + (WIDE - w) / 2, 372, w, role = Role.SECONDARY) { kind = Kind.ALARM; show(Page.TIMERS) }
}

fun MainActivity.city() = prefs.getString("city", "São Paulo") ?: "São Paulo"
fun MainActivity.changeCity() {
    input("Cidade da previsão", "Nome da cidade", city(), limit = 55) {
        prefs.edit().putString("city", it).putBoolean("cityAuto", false).apply()
        weatherScene = true
        newCity()
        show(page)
    }
}

/** The forecast of the city before goes away and the new one is asked for. */
fun MainActivity.newCity() {
    weatherVersion++
    weatherLoading = false
    weather = null
    requestedAt = 0
    weatherError = ""
    loadWeather()
    if (page == Page.SETTINGS && !formOpen) show(page)
}

fun symbol(code: Int, night: Boolean) = when {
    code >= 95 -> R.drawable.ic_thunderstorm
    code >= 2 -> R.drawable.ic_wb_cloudy
    night -> R.drawable.ic_bedtime
    else -> R.drawable.ic_wb_sunny
}

/** Tempo: now and the next hours, or the next days. */
fun MainActivity.climate() = with(root) {
    loadWeather()
    val value = weather
    weatherApp(value?.city ?: city())
    corner("Trocar cidade", role = Role.SECONDARY) { changeCity() }
    if (value == null) {
        if (weatherLoading) {
            label("Consultando a previsão…", Type.BODY, SIDE, 220, WIDE, tint = muted, align = center)
            place(ThinkingDots(context), SIDE + (WIDE - 116) / 2, 260, 116, 64)
        } else {
            nothing(R.drawable.ic_wb_twilight, "Sem previsão", weatherError, SIDE, WIDE, 108)
            val w = fit("Tentar de novo")
            button("Tentar de novo", SIDE + (WIDE - w) / 2, 324, w) { requestedAt = 0; show(page) }
        }
        return@with
    }
    val today = java.time.LocalDate.now().toString()
    val day = value.days.firstOrNull { it.date == today }
    if (weatherTab == 0) {
        val hero = box(SIDE, 84, WIDE, 180, panel, 20)
        val degrees = "${value.current}°"
        hero.label(degrees, Type.NUMBER, 22, 8, 240)
        hero.icon(symbol(value.code, value.night), 22 + textWidth(context, degrees, Type.NUMBER) + 16, 24, 72, accent)
        hero.label(condition(value.code), Type.HEADLINE, 24, 108, 340)
        hero.label(listOfNotNull(value.feels?.let { "Sensação $it°" }, if (value.humidity > 0) "Umidade ${value.humidity}%" else null,
            "Vento ${value.windKmh} km/h").joinToString(" · "), Type.SUPPORT, 24, 140, 400, tint = muted)
        val eyes = hero.place(Eyes(context, look().copy(blush = false, smile = false), Mood.CALM), 440, 12, 184, 108)
        if (day != null) hero.label("Máx ${day.high}° · Mín ${day.low}°", Type.STRONG, 424, 136, 200, align = alignRight)
        eyes.sky = value.sky()
        if (weatherScene) {
            weatherScene = false
            animateSky(eyes, false)
        }
        hero.enter(0)
        for ((i, hour) in value.hours.take(6).withIndex()) {
            val card = box(SIDE + i * 109, 276, 101, 136, panel, 20)
            card.label(hour.time, Type.SUPPORT, 0, 12, 101, tint = muted, align = center)
            card.icon(symbol(hour.code, hour.night), 30, 44, 40, accent)
            card.label("${hour.temp}°", Type.HEADLINE, 0, 92, 101, align = center)
            card.contentDescription = hour.time + ", " + condition(hour.code)
            card.enter(40L + i * 30L)
        }
    } else {
        val days = value.days.take(7)
        if (days.isEmpty()) {
            label("Consultando os próximos dias…", Type.BODY, SIDE, 220, WIDE, tint = muted, align = center)
            if (!weatherLoading && now() - requestedAt > 60000) loadWeather(true)
            return@with
        }
        val low = days.minOf { it.low }
        val span = maxOf(1, days.maxOf { it.high } - low)
        val card = box(SIDE, 84, WIDE, days.size * 46 + 8, panel, 20)
        days.forEachIndexed { i, d ->
            val row = card.box(0, 4 + i * 46, WIDE, 46)
            val date = java.time.LocalDate.parse(d.date)
            val name = when (d.date) {
                today -> "Hoje"
                java.time.LocalDate.now().plusDays(1).toString() -> "Amanhã"
                else -> date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, d", pt)).replace(".", "").replaceFirstChar { it.uppercase() }
            }
            row.label(name, Type.STRONG, 24, 0, 120, 46)
            row.icon(symbol(d.code, false), 152, 11, 24, accent)
            row.label(condition(d.code), Type.SUPPORT, 192, 0, 208, 46, muted)
            row.label("${d.low}°", Type.STRONG, 400, 0, 56, 46, muted, alignRight)
            val track = row.box(472, 19, 96, 8, raised, 4)
            track.box((d.low - low) * 96 / span, 0, maxOf(8, (d.high - d.low) * 96 / span), 8, accent, 4)
            row.label("${d.high}°", Type.STRONG, 568, 0, 56, 46, align = alignRight)
            row.contentDescription = "$name, ${condition(d.code)}, de ${d.low} a ${d.high} graus"
            row.enter(25L * i)
        }
    }
    val info = label(when {
        weatherLoading -> "Atualizando…"
        weatherError.isNotBlank() -> "Sem atualização · Toque para tentar de novo"
        else -> value.source + " · Atualizado às " + value.at.fmt("HH:mm")
    }, Type.SUPPORT, SIDE, 420, WIDE, 36, muted, center)
    if (weatherError.isNotBlank()) info.setOnClickListener { loadWeather(true); show(page) }
}
