package br.com.lume

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.FrameLayout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/** State for the Notícias app and the cards returned to Conversa. */
class BriefingPanel(private val host: MainActivity) {
    internal var sources = BriefingSources()
    private var topic = NewsTopic.GENERAL
    private var scoreQuery: BriefingQuery.Scores? = null
    private var featured: String? = null
    private val scoreLeague get() = scoreQuery?.league
    private val available = mutableMapOf<BriefingQuery, Briefing>()
    private val loadedAt = mutableMapOf<BriefingQuery, Long>()
    private val failures = mutableSetOf<BriefingQuery>()
    private val pending = mutableSetOf<BriefingQuery>()

    internal fun choose(query: BriefingQuery) {
        featured = null
        when (query) {
            is BriefingQuery.News -> { topic = query.topic; scoreQuery = null }
            is BriefingQuery.Scores -> scoreQuery = query
        }
    }

    private fun selection(): BriefingQuery = scoreQuery ?: BriefingQuery.News(topic)

    internal fun openDetails(card: Briefing, id: String?) {
        val query = when (card) {
            is Briefing.Scores -> card.query
            is Briefing.Race -> card.query
            is Briefing.Headlines -> return
        }
        choose(query)
        featured = id
        if (query !in available) {
            available[query] = card
            loadedAt[query] = 0L
        }
        appsReturn = Page.CHAT
        host.show(Page.NEWS)
    }

    private fun load(query: BriefingQuery, refresh: Boolean) {
        if (!pending.add(query)) return
        failures.remove(query)
        thread(name = "lume-noticias") {
            val result = runCatching { sources.get(query, refresh) }
            host.runOnUiThread {
                if (host.isDestroyed) return@runOnUiThread
                pending.remove(query)
                result.onSuccess {
                    available[query] = it
                    loadedAt[query] = android.os.SystemClock.elapsedRealtime()
                }.onFailure {
                    if (query in available) {
                        if (refresh && host.page == Page.NEWS && selection() == query) host.toast("A fonte não respondeu. Mostrando os últimos dados.")
                        loadedAt[query] = android.os.SystemClock.elapsedRealtime()
                    }
                    failures.add(query)
                }
                if (host.page == Page.NEWS && selection() == query && !host.formOpen) host.show(Page.NEWS)
            }
        }
    }

    fun render() = with(host.root) {
        with(host) { head(if (scoreLeague == null) "Notícias" else "Placares") { show(appsReturn) } }
        val query = selection()
        val refreshing = query in pending
        val again = corner(if (refreshing) "Atualizando…" else "Atualizar", 868, Role.SECONDARY) {
            if (!refreshing) { load(query, true); host.show(Page.NEWS) }
        }
        val league = scoreLeague
        if (league != null) {
            corner("Notícias", (again.layoutParams as FrameLayout.LayoutParams).leftMargin - 8, Role.SECONDARY) {
                choose(BriefingQuery.News(topic))
                host.show(Page.NEWS)
            }
            val options = listOf(ScoreLeague.FOOTBALL, ScoreLeague.BRAZIL, ScoreLeague.NBA, ScoreLeague.F1, ScoreLeague.NFL)
            tabs(options.map { it.title }, options.indexOf(league), 24, 84, 912, stretch = true) {
                val value = options[it]
                choose(BriefingQuery.Scores(value, includeScheduled = value == ScoreLeague.NFL))
                host.show(Page.NEWS)
            }
        } else {
            val topics = NewsTopic.entries
            tabs(topics.map { it.title } + "Placares", topics.indexOf(topic), 24, 84, 912, stretch = true) {
                choose(topics.getOrNull(it)?.let { value -> BriefingQuery.News(value) } ?: BriefingQuery.Scores(ScoreLeague.FOOTBALL))
                host.show(Page.NEWS)
            }
        }
        val top = 152
        val edition = available[query]
        when {
            edition != null -> {
                if (hasSports(edition)) {
                    box(24, top, 912, BOARD_HEIGHT).apply {
                        tag = "briefingCard"
                        sportsDashboard(edition, 912, featured) { featured = it }
                    }
                } else rows(24, top, 912, 480 - top, briefingHeight(edition, 18) + 16).showBriefing(host, edition, 912, 18)
                host.live {
                    val ttl = if (query is BriefingQuery.News) 300_000L else 60_000L
                    if (android.os.SystemClock.elapsedRealtime() - (loadedAt[query] ?: 0L) >= ttl) load(query, false)
                }
            }
            query in failures -> {
                nothing(if (league == null) R.drawable.ic_newspaper else R.drawable.ic_scoreboard, "A fonte não respondeu", "Confira a conexão e tente de novo.", 24, 912, top + 8)
                val w = fit("Tentar de novo")
                button("Tentar de novo", (960 - w) / 2, top + 208, w) { load(query, true); host.show(Page.NEWS) }
            }
            else -> {
                label("Buscando ${if (league == null) "notícias" else "placares"}…", Type.BODY, 24, top + 72, 912, tint = muted, align = center)
                place(ThinkingDots(context), 422, top + 104, 116, 64)
                load(query, false)
            }
        }
    }

    fun answer(text: String, query: BriefingQuery) {
        if (host.busy) return
        host.history.add(Turn(true, text))
        host.pendingQuestion = null
        host.busy = true
        host.show(Page.CHAT)
        thread(name = "lume-resumo") {
            val result = runCatching { sources.get(query) }
            host.runOnUiThread {
                if (host.isDestroyed) return@runOnUiThread
                host.busy = false
                val card = result.getOrNull()
                val answer = card?.answer(ZoneId.systemDefault()) ?: "Não consegui consultar a fonte agora. Pode tentar de novo."
                host.reply(answer, if (card == null) Mood.SAD else Mood.CALM, card, readBriefing = true)
            }
        }
    }
}

private val localStamp = DateTimeFormatter.ofPattern("dd/MM · HH:mm")
private fun stamp(instant: Instant) = instant.atZone(ZoneId.systemDefault()).format(localStamp)
private fun hasSports(card: Briefing) = when (card) {
    is Briefing.Scores -> card.games.isNotEmpty()
    is Briefing.Race -> card.result != null
    is Briefing.Headlines -> false
}

private const val NEWS_ROW = 96

fun briefingHeight(card: Briefing, maximum: Int) = when {
    hasSports(card) -> sportCardHeight(card)
    card is Briefing.Headlines && card.entries.isNotEmpty() -> minOf(card.entries.size, maximum) * NEWS_ROW - 8 + if (maximum <= 3) 68 else 0
    else -> 144
}

/** The app shows every headline as a row of its own; in Conversa, the first ones share a card. */
fun FrameLayout.showBriefing(host: MainActivity, card: Briefing, width: Int, maximum: Int) {
    if (hasSports(card)) {
        sportConversation(card, width) { host.briefings.openDetails(card, it) }
        return
    }
    val news = card is Briefing.Headlines && card.entries.isNotEmpty()
    val boxed = maximum <= 3 || !news
    val body = box(0, 0, width, briefingHeight(card, maximum), if (boxed) panel else 0, 20).apply { tag = "briefingCard" }
    if (boxed) {
        body.icon(if (card is Briefing.Headlines) R.drawable.ic_newspaper else R.drawable.ic_scoreboard, 24, 16, 24, accent)
        body.label(card.title, Type.STRONG, 60, 14, width - 284)
        body.label(card.source, Type.SUPPORT, width - 212, 16, 188, tint = muted, align = alignRight)
    }
    if (!news) {
        body.label(card.answer(ZoneId.systemDefault()), Type.BODY, 24, 60, width - 48, 60, muted, lines = 2)
        return
    }
    val left = if (boxed) 12 else 0
    card.entries.take(maximum).forEachIndexed { i, article ->
        val row = body.box(left, (if (boxed) 56 else 0) + i * NEWS_ROW, width - 2 * left, 88)
        row.press(if (boxed) raised else panel, 20) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(article.link))
            try { host.startActivity(intent) } catch (_: ActivityNotFoundException) { host.toast("O Android está sem navegador.") }
        }
        row.label(article.title, Type.STRONG, 24, 6, width - 2 * left - 88, 54, lines = 2).apply { lineHeight = 26 }
        row.label(article.published?.let(::stamp) ?: card.source, Type.SUPPORT, 24, 60, width - 2 * left - 88, tint = muted)
        row.icon(R.drawable.ic_next_month, width - 2 * left - 48, 32, 24, muted)
    }
}
