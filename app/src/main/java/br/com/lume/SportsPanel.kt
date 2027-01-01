package br.com.lume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal const val BOARD_HEIGHT = 304
private const val CARD_HEIGHT = 260
private const val RAIL_ROW = 60
private val gameTime = DateTimeFormatter.ofPattern("dd/MM · HH:mm")
private val raceDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val podiumGold = 0xffffcb75.toInt()

private fun MatchScore.day() = date.atZone(ZoneId.systemDefault()).format(gameTime)
private fun MatchScore.statusLabel() = when (state) {
    MatchScore.State.FINAL -> "Encerrado"
    MatchScore.State.LIVE -> "Ao vivo"
    MatchScore.State.SCHEDULED -> "Agendado"
}

private fun periodLabel(period: Int) = if (period <= 4) "${period}º Q" else "Pror. " + (period - 4)

private fun MatchScore.gameClock(league: ScoreLeague): String = when (state) {
    MatchScore.State.SCHEDULED, MatchScore.State.FINAL -> day()
    MatchScore.State.LIVE -> if (status == "STATUS_HALFTIME") "Intervalo" else {
        val part = when {
            period <= 0 -> ""
            league == ScoreLeague.NBA || league == ScoreLeague.NFL -> periodLabel(period)
            period <= 2 -> "${period}º tempo"
            else -> "Prorrogação"
        }
        listOf(part, clock).filter(String::isNotBlank).joinToString(" · ")
    }
}

private fun sportColor(hex: String?, fallback: Int): Int {
    val raw = hex?.takeIf { it.length == 6 }?.toIntOrNull(16) ?: return fallback
    val red = (raw shr 16) and 255
    val green = (raw shr 8) and 255
    val blue = raw and 255
    var light = .12f
    fun lift(value: Int) = (value + (255 - value) * light).roundToInt()
    val minimum = 4.5f * (Color.luminance(raised) + .05f) - .05f
    var color = Color.rgb(lift(red), lift(green), lift(blue))
    while (Color.luminance(color) < minimum && light < .92f) {
        light += .08f
        color = Color.rgb(lift(red), lift(green), lift(blue))
    }
    return color
}

private fun teamCode(team: ScoreTeam?, name: String) =
    team?.code?.takeIf(String::isNotBlank) ?: name.split(' ').filter(String::isNotBlank)
        .let { words -> if (words.size > 1) words.take(3).joinToString("") { it.take(1) } else name.take(3) }.uppercase()

private fun FrameLayout.sportNumber(value: String, style: Type, x: Int, y: Int, w: Int, h: Int, tint: Int = white, align: Int = center) =
    label(value, style, x, y, w, h, tint, align).digits()

private class PitchLines(context: Context, private val nfl: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x18ffffff; strokeWidth = 1.4f; style = Paint.Style.STROKE }
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRoundRect(1f, 1f, w - 1, h - 1, 12f, 12f, paint)
        if (nfl) {
            for (i in 1..9) {
                val x = w * i / 10
                canvas.drawLine(x, 2f, x, h - 2, paint)
            }
        } else {
            canvas.drawLine(w / 2, 2f, w / 2, h - 2, paint)
            canvas.drawCircle(w / 2, h / 2, h * .28f, paint)
            canvas.drawRect(1f, h * .22f, 51f, h * .78f, paint)
            canvas.drawRect(w - 51, h * .22f, w - 1, h * .78f, paint)
        }
    }
}

private fun FrameLayout.teamTile(name: String, team: ScoreTeam?, color: Int, x: Int, width: Int, extra: Int) {
    val edge = 56 + extra / 2
    val initial = label(teamCode(team, name), Type.HEADLINE, x, 54, width, edge, color, center)
    val crest = place(ImageView(context), x + (width - edge) / 2, 54, edge, edge)
    team?.let { SportsArtwork.show(it.logo, crest, initial) }
    label(name, Type.SUPPORT, x + 4, 114 + extra * 3 / 4, width - 8, align = center)
    box(x + (width - 24) / 2, 143 + extra * 7 / 8, 24, 4, color, 2)
}

private fun FrameLayout.horizontalSports(x: Int, y: Int, w: Int, h: Int, contentWidth: Int): FrameLayout {
    if (contentWidth <= w) return box(x, y, w, h)
    val scroll = place(HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
    }, x, y, w, h)
    return FrameLayout(context).also { scroll.addView(it, contentWidth, h) }
}

private fun FrameLayout.matchBoard(card: Briefing.Scores, match: MatchScore, width: Int, action: (() -> Unit)?) {
    val league = card.query.league
    val basket = league == ScoreLeague.NBA
    val nfl = league == ScoreLeague.NFL
    val extra = if (action == null) BOARD_HEIGHT - CARD_HEIGHT else 0
    val homeColor = sportColor(match.homeTeam?.color, accent)
    val awayColor = sportColor(match.awayTeam?.color, muted)
    tag = "sportHero"
    if (action != null) press(panel, 20, click = action) else background = tile(panel, 20)
    val heading = when (league) {
        ScoreLeague.NBA -> "Basquete · NBA"
        ScoreLeague.NFL -> "Futebol americano · NFL"
        else -> card.title
    }
    label(heading, Type.STRONG, 24, 10, width - 192)
    label(match.statusLabel(), Type.SUPPORT, width - 164, 12, 140, tint = if (match.state == MatchScore.State.LIVE) DANGER else muted, align = alignRight)
    if (!basket) place(PitchLines(context, nfl), 12, 46, width - 24, 110 + extra)
    else box(12, 46, width - 24, 110 + extra, raised, 12)

    val middle = 220
    val scoreSide = (middle - 24) / 2
    val flank = (width - middle) / 2
    teamTile(match.home, match.homeTeam, homeColor, 12, flank - 12, extra)
    teamTile(match.away, match.awayTeam, awayColor, flank + middle, flank - 12, extra)
    val homeScore = match.homeScore
    val awayScore = match.awayScore
    val at = 56 + extra / 4
    if (homeScore != null && awayScore != null) {
        sportNumber(homeScore, Type.CLOCK, flank, at, scoreSide, 56, align = alignRight)
        label("–", Type.HEADLINE, flank + scoreSide, at, 24, 56, muted, center)
        sportNumber(awayScore, Type.CLOCK, flank + scoreSide + 24, at, scoreSide, 56, align = alignLeft)
    } else sportNumber("×", Type.CLOCK, flank, at, middle, 56, muted)
    label(match.gameClock(league), Type.SUPPORT, flank, 114 + extra * 3 / 4, middle, align = center)

    when {
        !basket && !nfl && match.moments.isNotEmpty() -> goals(match, width, homeColor, awayColor, extra)
        (basket || nfl) && (!match.homeTeam?.periods.isNullOrEmpty() || !match.awayTeam?.periods.isNullOrEmpty()) ->
            quarters(match, width, homeColor, awayColor, nfl, extra)
        else -> {
            val headingDetail = match.venue.ifBlank { match.competition }.ifBlank {
                if (match.state == MatchScore.State.SCHEDULED) "Horário local" else "Detalhes da partida"
            }
            val message = when {
                nfl && match.lastPlay.isNotBlank() -> match.lastPlay
                match.state == MatchScore.State.SCHEDULED -> match.day()
                !basket && !nfl && homeScore == "0" && awayScore == "0" -> "Sem gols até aqui".takeIf { match.state == MatchScore.State.LIVE }
                    ?: "Partida sem gols"
                else -> "Lances indisponíveis na fonte"
            }
            label(if (nfl && match.lastPlay.isNotBlank()) "Última jogada" else headingDetail, Type.SUPPORT, 24, 172 + extra, width - 48, tint = muted)
            label(message, Type.STRONG, 24, 200 + extra, width - 48)
        }
    }
}

private fun FrameLayout.goals(game: MatchScore, width: Int, homeColor: Int, awayColor: Int, topOffset: Int) {
    val moments = game.moments.asReversed()
    label("Lances decisivos", Type.SUPPORT, 24, 162 + topOffset, 250, tint = muted).tag = "sportMoments"
    if (moments.size > 3) label("${moments.size} lances · deslize", Type.SUPPORT, width - 264, 162 + topOffset, 240, tint = muted, align = alignRight)
    val size = (width - 40) / 3
    val strip = horizontalSports(12, 190 + topOffset, width - 24, 58, moments.size * (size + 8) - 8)
    moments.forEachIndexed { i, event ->
        val tile = strip.box(i * (size + 8), 0, size, 58, raised, 12)
        val side = if (event.isHome) teamCode(game.homeTeam, game.home) else teamCode(game.awayTeam, game.away)
        val kind = when (event.kind) {
            MatchMoment.Kind.GOAL -> "Gol"
            MatchMoment.Kind.OWN_GOAL -> "Gol contra"
            MatchMoment.Kind.PENALTY -> "Pênalti"
            MatchMoment.Kind.RED_CARD -> "Cartão vermelho"
        }
        val color = if (event.kind == MatchMoment.Kind.RED_CARD) DANGER else if (event.isHome) homeColor else awayColor
        // The name of who scored says more than the word "Gol", which comes first only when there is no name.
        val line = if (event.player.isBlank()) kind else event.player
        val what = if (event.player.isBlank() || event.kind == MatchMoment.Kind.GOAL) "" else " · $kind"
        tile.label("${event.clock} · $side$what", Type.SUPPORT, 12, 5, size - 20, tint = color)
        tile.label(line, Type.SUPPORT, 12, 29, size - 20)
        tile.contentDescription = "${event.clock}, $side, $kind, ${event.player}"
    }
}

private fun FrameLayout.quarters(game: MatchScore, width: Int, homeColor: Int, awayColor: Int, nfl: Boolean, topOffset: Int) {
    val home = game.homeTeam?.periods.orEmpty()
    val away = game.awayTeam?.periods.orEmpty()
    val periods = (home.keys + away.keys).sorted()
    val length = width - 24
    val cellWidth = (length + 8) / maxOf(4, minOf(periods.size, 5))
    val hasPlay = nfl && game.lastPlay.isNotBlank()
    label("Pontos por quarto", Type.SUPPORT, 24, 162 + topOffset, 170, tint = muted).tag = "sportQuarters"
    label(if (hasPlay) game.lastPlay else "${teamCode(game.homeTeam, game.home)} · ${teamCode(game.awayTeam, game.away)}",
        Type.SUPPORT, 200, 162 + topOffset, width - 224, tint = muted, align = alignRight)
    val grid = horizontalSports(12, 190 + topOffset, length, 58, cellWidth * periods.size - 8)
    periods.forEachIndexed { index, period ->
        val w = cellWidth - 8
        val cell = grid.box(index * cellWidth, 0, w, 58, raised, 12)
        cell.label(periodLabel(period), Type.SUPPORT, 0, 4, w, tint = muted, align = center)
        cell.sportNumber(home[period]?.toString() ?: "–", Type.STRONG, 0, 27, w / 2 - 10, 28, homeColor, alignRight)
        cell.sportNumber(away[period]?.toString() ?: "–", Type.STRONG, w / 2 + 10, 27, w / 2 - 10, 28, awayColor, alignLeft)
        cell.contentDescription = "${periodLabel(period)}, ${game.home} ${home[period] ?: "–"}, ${game.away} ${away[period] ?: "–"}"
    }
}

private val constructorColors = mapOf(
    "mclaren" to 0xffff9b54.toInt(), "ferrari" to 0xffff727b.toInt(), "red_bull" to 0xff92a9ff.toInt(),
    "mercedes" to 0xff6fd8cf.toInt(), "aston_martin" to 0xff82cbb4.toInt(), "williams" to 0xff82b4fb.toInt(),
    "alpine" to 0xfff39cca.toInt(), "haas" to 0xffe0dbe1.toInt(), "sauber" to 0xffaadc81.toInt(),
    "rb" to 0xffb2bde3.toInt(), "audi" to 0xffdbacff.toInt(), "cadillac" to 0xffe0d3bc.toInt()
)

private fun RacePlace.gridNote(): String {
    val start = grid ?: return ""
    val change = start - position
    return when {
        start == 0 -> "Largou dos boxes"
        change > 0 -> "Largou P$start · +$change"
        change < 0 -> "Largou P$start · −${-change}"
        else -> "Largou P$start"
    }
}

private fun FrameLayout.raceBoard(race: RaceResult, width: Int, action: (() -> Unit)?) {
    val high = if (action == null) BOARD_HEIGHT else CARD_HEIGHT
    tag = "sportHero"
    if (action != null) press(panel, 20, click = action) else background = tile(panel, 20)
    label(race.name, Type.STRONG, 24, 10, width - 176)
    label(race.date.format(raceDate), Type.SUPPORT, width - 144, 12, 120, tint = muted, align = alignRight).digits()
    val subtitle = listOfNotNull(race.round?.let { "Etapa $it" }, race.circuit.takeIf(String::isNotBlank))
        .joinToString(" · ").ifBlank { "Resultado da corrida" }
    label(subtitle, Type.SUPPORT, 24, 38, width - 48, tint = muted)
    val podium = listOf(2, 1, 3).mapNotNull { position -> race.places.firstOrNull { it.position == position } }
    val cellWidth = (width - 40) / 3
    podium.forEachIndexed { i, driver ->
        val first = driver.position == 1
        val color = constructorColors[driver.constructor] ?: muted
        val h = high - 122
        val top = if (first) 70 else 78
        val tile = box(12 + (3 - podium.size) * (cellWidth + 8) / 2 + i * (cellWidth + 8), top, cellWidth, high - 44 - top, raised, 12)
        val y = (h - 132) / 2
        tile.sportNumber("P${driver.position}", Type.TITLE, 8, y + 4, cellWidth - 16, 40, if (first) podiumGold else white)
        tile.label(driver.driver, Type.STRONG, 8, y + 46, cellWidth - 16, align = center)
        tile.label(driver.team, Type.SUPPORT, 8, y + 74, cellWidth - 16, tint = color, align = center)
        tile.label(driver.gridNote().ifBlank { driver.time }, Type.SUPPORT, 8, y + 98, cellWidth - 16, tint = muted, align = center)
    }
    val fastest = race.places.firstOrNull { it.fastestLap.isNotBlank() }
    val winner = race.places.firstOrNull { it.position == 1 }
    label(fastest?.let { "Volta mais rápida · ${it.driver} ${it.fastestLap}" }
        ?: winner?.time?.takeIf(String::isNotBlank)?.let { "Tempo do vencedor · $it" }
        ?: "Resultado da corrida", Type.SUPPORT, 24, high - 34, width - 48).tag = "sportRaceDetail"
}

private fun FrameLayout.fixtureRow(game: MatchScore, league: ScoreLeague, width: Int, selected: Boolean, click: () -> Unit) {
    tag = "fixture-${game.id}"
    isSelected = selected
    press(if (selected) raised else panel, 12, click = click)
    contentDescription = "${game.home} e ${game.away}, ${game.homeScore ?: "sem placar"} a ${game.awayScore ?: "–"}"
    val names = "${teamCode(game.homeTeam, game.home)} × ${teamCode(game.awayTeam, game.away)}"
    val score = if (game.homeScore != null && game.awayScore != null) "${game.homeScore}–${game.awayScore}" else "–"
    label(names, Type.STRONG, 12, 3, width - 112)
    val live = game.state == MatchScore.State.LIVE
    label(if (live) game.gameClock(league).ifBlank { "Ao vivo" } else game.day(), Type.SUPPORT, 12, 29, width - 112, tint = if (live) DANGER else muted)
    sportNumber(score, Type.STRONG, width - 108, 0, 96, 56, align = alignRight)
}

internal fun FrameLayout.sportsDashboard(card: Briefing, width: Int, focused: String?, focus: (String) -> Unit) {
    val railWidth = 288
    val mainWidth = width - railWidth - 12
    val board = box(0, 0, mainWidth, BOARD_HEIGHT)
    val rail = box(mainWidth + 12, 0, railWidth, BOARD_HEIGHT, panel, 20)
    when (card) {
        is Briefing.Scores -> {
            val games = card.games
            val initial = games.firstOrNull { it.id == focused } ?: games.first()
            rail.label("Partidas", Type.STRONG, 20, 10, 120)
            rail.label("${games.size} · ${card.source}", Type.SUPPORT, 132, 12, railWidth - 152, tint = muted, align = alignRight)
            val list = rail.rows(8, 48, railWidth - 16, BOARD_HEIGHT - 56, games.size * RAIL_ROW)
            val views = games.mapIndexed { i, _ -> list.box(0, i * RAIL_ROW, railWidth - 16, 56) }
            fun select(game: MatchScore) {
                board.removeAllViews()
                board.matchBoard(card, game, mainWidth, null)
                for ((i, row) in views.withIndex()) {
                    val option = games[i]
                    row.removeAllViews()
                    row.fixtureRow(option, card.query.league, railWidth - 16, game.id == option.id) {
                        if (!row.isSelected) {
                            focus(option.id)
                            select(option)
                        }
                    }
                }
            }
            select(initial)
            val index = games.indexOf(initial)
            if (index > 2) (list.parent as View).post { (list.parent as? android.widget.ScrollView)?.scrollTo(0, index * RAIL_ROW) }
        }
        is Briefing.Race -> {
            val race = requireNotNull(card.result)
            board.raceBoard(race, mainWidth, null)
            rail.label("Classificação", Type.STRONG, 20, 10, 150)
            rail.label(card.source, Type.SUPPORT, 164, 12, railWidth - 184, tint = muted, align = alignRight)
            val list = rail.rows(8, 48, railWidth - 16, BOARD_HEIGHT - 56, race.places.size * 56)
            race.places.forEachIndexed { i, driver ->
                val row = list.box(0, i * 56, railWidth - 16, 52)
                row.sportNumber("${driver.position}", Type.STRONG, 4, 0, 32, 52, if (driver.position == 1) podiumGold else muted)
                row.label(driver.driver, Type.SUPPORT, 44, 2, 160)
                if (driver.points.isNotBlank()) row.label("${driver.points} pts", Type.SUPPORT, 204, 2, 60, tint = muted, align = alignRight)
                row.label(driver.team, Type.SUPPORT, 44, 26, 112, tint = muted)
                val result = driver.time.ifBlank { driver.laps?.let { "$it v." }.orEmpty() }
                row.label(result, Type.SUPPORT, 156, 26, 108, tint = muted, align = alignRight).digits()
            }
        }
        is Briefing.Headlines -> Unit
    }
}

internal fun sportCardHeight(card: Briefing) = CARD_HEIGHT + 64 +
    if (card is Briefing.Scores) (card.games.size - 1).coerceIn(0, 2) * 64 else 0

internal fun FrameLayout.sportConversation(card: Briefing, width: Int, open: (String?) -> Unit) {
    tag = "briefingCard"
    when (card) {
        is Briefing.Scores -> {
            val first = card.games.first()
            box(0, 0, width, CARD_HEIGHT).matchBoard(card, first, width) { open(first.id) }
            card.games.drop(1).take(2).forEachIndexed { i, game ->
                box(0, CARD_HEIGHT + 72 + i * 64, width, 56).fixtureRow(game, card.query.league, width, false) { open(game.id) }
            }
        }
        is Briefing.Race -> box(0, 0, width, CARD_HEIGHT).raceBoard(requireNotNull(card.result), width) { open(null) }
        is Briefing.Headlines -> return
    }
    // Right under the first game, so it shows without scrolling.
    val y = CARD_HEIGHT + 8
    button("Ver detalhes", 0, y, fit("Ver detalhes"), role = Role.RAISED) { open((card as? Briefing.Scores)?.games?.first()?.id) }
    label("Fonte: ${card.source}", Type.SUPPORT, width - 260, y, 248, 56, muted, alignRight)
}
