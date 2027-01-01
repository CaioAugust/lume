package br.com.lume

import android.os.SystemClock

// A quick answer is a window of the pill on the home screen (drawn in Desk.kt). It leaves by itself once
// Lume stops talking, so "qual é o clima" does not park the screen on the full weather page.
sealed class Notice {
    data class Created(val item: Entry, val since: Long = now()) : Notice()
    data class Listing(val kind: Kind) : Notice()
    object Weather : Notice()
    object Watch : Notice()
    /** [miss]: the Lume did not understand or could not do it; the pill shakes its head. */
    data class Message(val title: String, val text: String, val icon: Int, val opens: Page = Page.CHAT, val miss: Boolean = false) : Notice()
    /** [level] of [steps] is the stream's own scale, reached [from] another; [percent] is what Lume says. */
    data class Volume(val percent: Int, val level: Int, val steps: Int, val from: Int = level, val dragged: Boolean = false) : Notice()
    /** Something the pill already follows, opened with a finger or because it just started. */
    data class Open(val id: String) : Notice()
    /** A song that was asked for, until it plays. */
    data class Music(val query: String, val status: String = "Procurando “$query”") : Notice()
}

/** Time on screen after Lume stops talking: long enough to read, short enough to clear the desk. */
fun noticeHold(message: String?, accessible: Boolean): Long {
    val read = 6000L + (message?.length ?: 0) * 60L
    return if (accessible) maxOf(30000L, read) else read.coerceIn(9000L, 20000L)
}

/** How long an answer stays in the pill, by how much there is to read; a touch starts the count again. */
fun windowHold(card: Notice, message: String?, accessible: Boolean): Long {
    val hold = when (card) {
        Notice.Weather, is Notice.Listing -> 9000L
        is Notice.Created, Notice.Watch -> 6500L
        is Notice.Volume -> 4500L
        // What an agent found or asks takes longer to read than a song.
        is Notice.Open -> if (card.id.startsWith("agent:")) return maxOf(12_000L, noticeHold(message, accessible)) else 5000L
        is Notice.Music -> 25000L
        is Notice.Message -> if (card.miss) 7000L else if (card.text.length <= 24) 4500L else return noticeHold(message ?: card.text, accessible)
    }
    return if (accessible) maxOf(30000L, hold) else hold
}

private fun MainActivity.record(message: String) {
    history.add(Turn(false, message))
    if (history.size > 30) history.subList(0, history.size - 30).clear()
}

private val MainActivity.accessible get() =
    getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled

/** Shows an answer in the pill and says it. A request made from Conversa stays there.
 *  [answer]: it answers a question, so it is read even when timers, alarms and lists are not. */
fun MainActivity.announce(card: Notice, message: String?, action: Mood = Mood.CALM, readAloud: Boolean = true, answer: Boolean = false) {
    if (message != null && (page == Page.CHAT || (page == Page.LISTEN && listenFrom == Page.CHAT))) {
        reply(message, action, readBriefing = answer, readAloud = readAloud)
        return
    }
    message?.let { record(it) }
    showNotice(card, windowHold(card, message, accessible))
    if (message != null) speak(message, action, readAloud, answer)
}

/** Puts [card] in the pill of the home screen for [hold] milliseconds. */
fun MainActivity.showNotice(card: Notice, hold: Long) {
    if (alarm != null) return
    notice = card
    noticeHold = if (accessible) maxOf(30000L, hold) else hold
    noticeUntil = SystemClock.elapsedRealtime() + noticeHold
    noticeHeard = spokenRequest
    spokenRequest = null
    show(Page.HOME)
    if (noticeHeard != null) android.util.Log.i("LumeVoz", "janela em ${SystemClock.elapsedRealtime() - Voice.endedAt} ms")
}

/** A short remark: in the pill on the home screen, at the bottom of any other. */
fun MainActivity.toast(text: String) {
    if (page == Page.HOME && desk != null && !formOpen) showNotice(Notice.Message("", text, R.drawable.ic_chat_bubble_outline, Page.HOME), 3000L + text.length * 50L)
    else floatNotice(text)
}

private fun MainActivity.speak(message: String, action: Mood, readAloud: Boolean = true, answer: Boolean = false) =
    reactions.reply(message, action, if (readAloud && MainActivity.visible && if (answer) prefs.getBoolean("speak", true) && speech.ready else speech.readLocal) speech else null)

/** [spoken]: asked out loud. The shortcut only shows it. */
fun MainActivity.askWeather(spoken: Boolean = true) {
    loadWeather()
    val value = weather
    if (!spoken) return showNotice(Notice.Weather, 14_000)
    weatherAwaited = value == null && weatherLoading
    announce(Notice.Weather, value?.let(::weatherSpeech) ?: weatherError.ifBlank { null }, if (value == null && !weatherAwaited) Mood.SAD else Mood.CALM)
}

/** The forecast arrived while its window was open: fill it and say it. */
fun MainActivity.weatherArrived() {
    if (notice != Notice.Weather || page != Page.HOME) return
    desk?.sync()
    if (!weatherAwaited) return
    weatherAwaited = false
    val message = weather?.let(::weatherSpeech) ?: weatherError.ifBlank { return }
    record(message)
    noticeUntil = maxOf(noticeUntil, SystemClock.elapsedRealtime() + windowHold(Notice.Weather, message, false))
    speak(message, if (weather == null) Mood.SAD else Mood.CALM)
}

/** Opens the app an answer came from. */
fun MainActivity.open(card: Notice) {
    notice = null
    when (card) {
        is Notice.Message -> if (card.opens == Page.HOME) desk?.sync() else show(card.opens)
        Notice.Weather -> show(Page.WEATHER)
        Notice.Watch -> show(Page.WATCH)
        is Notice.Volume -> openSettings(Topic.SOUND)
        else -> show(Page.HOME)
    }
}

/** The window closes back into what it was about, or away. [alone]: its time ended, and maybe nobody saw it. */
fun MainActivity.dismissNotice(alone: Boolean = false) {
    if (!alone) (notice as? Notice.Open)?.let { AgentDesk.seen(prefs, it.id) }
    notice = null
    weatherAwaited = false
    if (page == Page.HOME) desk?.sync()
}
