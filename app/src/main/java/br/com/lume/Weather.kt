package br.com.lume

import kotlin.concurrent.thread

fun MainActivity.loadWeather(force: Boolean = false) {
    findPlace()
    val location = city()
    val store = WeatherStore(prefs)
    if (weather == null) weather = store.read(location)
    val stamp = weather?.at ?: 0L
    if (!force && (weatherLoading || now()-stamp in 0..899999L || now()-requestedAt in 0..59999L)) return
    val generation = ++weatherVersion
    weatherLoading = true
    requestedAt = now()
    weatherError = ""
    thread(name = "lume-clima") {
        val result = runCatching { store.load(location) }
        runOnUiThread {
            if (isDestroyed || generation != weatherVersion || location != city()) return@runOnUiThread
            weatherLoading = false
            result.onSuccess { weather = it; store.save(location, it) }
                .onFailure { weatherError = (it as? ServiceError)?.message ?: "Confira a conexão e tente de novo." }
            if (!formOpen) when (page) {
                Page.HOME -> { weatherBadge(); weatherArrived() }
                Page.MENU, Page.WEATHER -> show(page)
                else -> Unit
            }
        }
    }
}

// A one-off city or tomorrow's forecast must not change the configured home location.
fun MainActivity.forecastFor(query: WeatherQuery) {
    val location = query.place ?: city()
    val store = WeatherStore(prefs)
    busy = true
    show(Page.CHAT)
    thread(name = "lume-previsao") {
        val result = runCatching {
            if (query.tomorrow) store.tomorrow(location).second else weatherSpeech(store.load(location))
        }
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            busy = false
            if (page == Page.CHAT) reply(result.getOrElse { "Não consegui consultar a previsão. Confira a cidade e a conexão." })
        }
    }
}
