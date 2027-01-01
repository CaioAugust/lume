package br.com.lume

import android.graphics.drawable.GradientDrawable

/** Where an app's back button goes: the apps grid when it was opened there, else the home screen. */
var appsReturn = Page.HOME

/** The side menu of an app of the Lume, as [shell] draws it. */
fun MainActivity.shell(app: String, heading: String, sections: List<Section>, close: () -> Unit = { show(appsReturn) }) = root.shell(app, heading, sections, close)

fun gradient(top: Int, bottom: Int, radius: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply {
    cornerRadius = radius.toFloat()
}

/** The open section of Tempo: the weather now, or the next days. */
var weatherTab = 0

fun MainActivity.clockApp(heading: String) = shell("Relógio", heading, listOf(
    Section(R.drawable.ic_schedule, "Relógio", page == Page.CLOCK) { show(Page.CLOCK) },
    Section(Kind.ALARM.icon(), "Alarmes", page == Page.TIMERS && kind == Kind.ALARM) { kind = Kind.ALARM; show(Page.TIMERS) },
    Section(Kind.TIMER.icon(), "Timers", page == Page.TIMERS && kind == Kind.TIMER) { kind = Kind.TIMER; show(Page.TIMERS) },
    Section(R.drawable.ic_timer, "Cronômetro", page == Page.WATCH) { show(Page.WATCH) }))

fun MainActivity.agendaApp(heading: String) = shell("Agenda", heading, listOf(Kind.REMINDER, Kind.TASK, Kind.SHOP).map { type ->
    Section(type.icon(), type.title, page != Page.CHECKLISTS && kind == type) { kind = type; show(if (type == Kind.REMINDER) Page.TIMERS else Page.LISTS) }
} + Section(R.drawable.ic_checklist, "Checklists", page == Page.CHECKLISTS) { openChecklists() })

fun MainActivity.weatherApp(heading: String) = shell("Tempo", heading, listOf(
    Section(R.drawable.ic_wb_sunny, "Agora", weatherTab == 0) { weatherTab = 0; show(Page.WEATHER) },
    Section(R.drawable.ic_wb_cloudy, "Próximos dias", weatherTab == 1) { weatherTab = 1; show(Page.WEATHER) }))
