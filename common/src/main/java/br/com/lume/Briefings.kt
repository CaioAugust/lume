package br.com.lume

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class NewsTopic(val title: String, val source: String, val url: String) {
    GENERAL("Destaques", "g1", "https://g1.globo.com/rss/g1/"),
    WORLD("Mundo", "g1", "https://g1.globo.com/rss/g1/mundo/"),
    TECH("Tecnologia", "g1", "https://g1.globo.com/rss/g1/tecnologia/"),
    ECONOMY("Economia", "g1", "https://g1.globo.com/rss/g1/economia/"),
    SCIENCE("Ciência", "Pesquisa FAPESP", "https://revistapesquisa.fapesp.br/feed/"),
    SPORTS("Esportes", "ge", "https://ge.globo.com/rss/ge/")
}

enum class ScoreLeague(val title: String, val path: String) {
    FOOTBALL("Futebol", "soccer/all"),
    BRAZIL("Brasileirão", "soccer/bra.1"),
    BRAZIL_CUP("Copa do Brasil", "soccer/bra.copa_do_brazil"),
    LIBERTADORES("Libertadores", "soccer/conmebol.libertadores"),
    CHAMPIONS("Champions League", "soccer/uefa.champions"),
    PREMIER("Premier League", "soccer/eng.1"),
    SPAIN("Campeonato Espanhol", "soccer/esp.1"),
    FRANCE("Campeonato Francês", "soccer/fra.1"),
    GERMANY("Bundesliga", "soccer/ger.1"),
    NBA("NBA", "basketball/nba"),
    NFL("NFL", "football/nfl"),
    F1("Fórmula 1", "")
}

sealed interface BriefingQuery {
    data class News(val topic: NewsTopic, val filter: String = "") : BriefingQuery
    data class Scores(val league: ScoreLeague, val date: LocalDate? = null, val team: String? = null,
                      val liveOnly: Boolean = false, val includeScheduled: Boolean = false) : BriefingQuery
}

private val competitions = mapOf(
    ScoreLeague.BRAZIL to listOf("brasileirao", "serie a brasileira", "campeonato brasileiro"),
    ScoreLeague.BRAZIL_CUP to listOf("copa do brasil"),
    ScoreLeague.LIBERTADORES to listOf("libertadores"),
    ScoreLeague.CHAMPIONS to listOf("champions", "liga dos campeoes"),
    ScoreLeague.PREMIER to listOf("premier", "campeonato ingles"),
    ScoreLeague.SPAIN to listOf("la liga", "campeonato espanhol"),
    ScoreLeague.FRANCE to listOf("ligue 1", "campeonato frances"),
    ScoreLeague.GERMANY to listOf("bundesliga", "campeonato alemao"),
    ScoreLeague.NBA to listOf("nba", "basquete"),
    ScoreLeague.NFL to listOf("nfl", "futebol americano", "super bowl"),
    ScoreLeague.F1 to listOf("formula 1", "formula um", "f1", "f 1", "grande premio")
)

private val clubAliases = mapOf(
    ScoreLeague.BRAZIL to listOf("flamengo", "palmeiras", "corinthians", "sao paulo", "santos", "fluminense",
        "botafogo", "vasco", "gremio", "internacional", "atletico mg", "atletico mineiro", "cruzeiro", "bahia", "fortaleza",
        "ceara", "vitoria", "bragantino", "mirassol", "sport recife", "athletico paranaense"),
    ScoreLeague.PREMIER to listOf("manchester city", "manchester united", "arsenal", "chelsea", "liverpool", "tottenham", "newcastle"),
    ScoreLeague.SPAIN to listOf("real madrid", "barcelona", "atletico madrid", "atletico de madrid"),
    ScoreLeague.FRANCE to listOf("psg", "paris saint germain", "marseille", "monaco"),
    ScoreLeague.GERMANY to listOf("bayern", "borussia dortmund", "leverkusen"),
    ScoreLeague.NBA to listOf("lakers", "celtics", "warriors", "knicks", "bulls", "nuggets", "bucks", "heat", "mavericks",
        "spurs", "thunder", "clippers", "suns", "raptors", "rockets", "76ers", "nets", "cavaliers", "timberwolves",
        "pistons", "pacers", "hawks", "magic", "hornets", "wizards", "grizzlies", "kings", "pelicans", "jazz", "blazers")
)

private val space = Regex("\\s+")
fun briefingWords(text: String) = text.simple().replace(Regex("[^a-z0-9/ -]"), " ")
    .replace('-', ' ').replace(space, " ").trim()
private fun String.hasWords(phrase: String) = " $phrase " in " $this "

fun briefingQuery(text: String, today: LocalDate = LocalDate.now()): BriefingQuery? {
    val query = briefingWords(text)
    val headline = listOf("noticia", "noticias", "manchetes", "noticiario", "novidades").any(query::hasWords)
    val editorialQuestion = Regex("""^(?:(?:lume|oi lume|ei lume) )?(?:(?:pesquise|busque|procure|mostre|abra|leia|resuma|me diga|me conte|me de|quais sao|qual e|quero (?:ler|ver|saber)) |(?:as )?(?:ultimas |principais )?(?:noticias?|manchetes|noticiario|novidades)\b)""")
    if (headline && editorialQuestion.containsMatchIn(query)) {
        val topic = when {
            listOf("tecnologia", "tecnologicas", "games", "tecnologia e games", "inteligencia artificial").any(query::hasWords) -> NewsTopic.TECH
            listOf("economia", "economicas", "financas", "mercado").any(query::hasWords) -> NewsTopic.ECONOMY
            listOf("ciencia", "cientificas", "pesquisa", "saude").any(query::hasWords) -> NewsTopic.SCIENCE
            listOf("esporte", "esportes", "esportivas", "futebol", "basquete", "formula 1").any(query::hasWords) -> NewsTopic.SPORTS
            listOf("mundo", "internacional", "internacionais").any(query::hasWords) -> NewsTopic.WORLD
            else -> NewsTopic.GENERAL
        }
        val subject = query.substringAfter(" sobre ", "").removeSuffix(" de hoje").trim()
            .replace(Regex("^(?:o|a|os|as) "), "")
        val filter = subject.takeIf { it !in setOf("tecnologia", "games", "economia", "ciencia", "mundo", "esportes", "brasil") }.orEmpty()
        return BriefingQuery.News(topic, filter.take(80))
    }

    val specified = competitions.entries.firstOrNull { (_, names) -> names.any(query::hasWords) }?.key
    val knownClub = clubAliases.asSequence().flatMap { (league, aliases) -> aliases.asSequence().map { league to it } }
        .filter { query.hasWords(it.second) }.maxByOrNull { it.second.length }
    val asksForScore = listOf("placar", "placares", "resultado", "resultados", "quanto ficou", "quanto foi", "quem ganhou",
        "quem venceu", "como foi o jogo", "como ficou", "jogo de hoje", "jogos de hoje", "jogos de ontem",
        "jogos ao vivo", "jogos", "podio", "ultima corrida", "ultimo gp", "proxima rodada").any(query::hasWords)
    val scoreboard = query.removePrefix("abra ").removePrefix("mostre os ").removePrefix("os ")
        .removePrefix("o ") in setOf("placar", "placares", "resultados", "placares esportivos", "resultados esportivos")
    val football = listOf("futebol", "partida", "partidas", "jogo", "jogos").any(query::hasWords)
    if (!scoreboard && !(asksForScore && (specified != null || knownClub != null || football))) return null
    val date = when {
        query.hasWords("anteontem") -> today.minusDays(2)
        query.hasWords("ontem") -> today.minusDays(1)
        query.hasWords("hoje") || query.hasWords("ao vivo") -> today
        query.hasWords("amanha") -> today.plusDays(1)
        else -> Regex("""\b(\d{1,2})/(\d{1,2})(?:/(\d{4}))?\b""").find(query)?.let { match ->
            runCatching {
                LocalDate.of(match.groupValues[3].toIntOrNull() ?: today.year, match.groupValues[2].toInt(), match.groupValues[1].toInt())
            }.getOrNull()
        }
    }
    val schedule = listOf("quando", "agenda", "jogos de hoje", "que horas", "jogos de amanha").any(query::hasWords)
    return BriefingQuery.Scores(specified ?: knownClub?.first ?: ScoreLeague.FOOTBALL, date, knownClub?.second,
        query.hasWords("ao vivo"), schedule)
}

data class Headline(val title: String, val link: String, val published: Instant?)
data class ScoreTeam(val code: String, val color: String, val logo: String, val periods: Map<Int, Int>)
data class MatchMoment(val clock: String, val player: String, val isHome: Boolean, val kind: Kind) {
    enum class Kind { GOAL, OWN_GOAL, PENALTY, RED_CARD }
}
data class MatchScore(val id: String, val date: Instant, val home: String, val away: String, val homeScore: String?,
                      val awayScore: String?, val state: State, val teams: Set<String>,
                      val competition: String = "", val homeTeam: ScoreTeam? = null, val awayTeam: ScoreTeam? = null,
                      val clock: String = "", val period: Int = 0, val status: String = "", val venue: String = "",
                      val moments: List<MatchMoment> = emptyList(), val lastPlay: String = "") {
    enum class State { FINAL, LIVE, SCHEDULED }
}
data class RacePlace(val position: Int, val driver: String, val team: String, val constructor: String = "",
                     val grid: Int? = null, val time: String = "", val fastestLap: String = "",
                     val laps: Int? = null, val points: String = "")
data class RaceResult(val name: String, val date: LocalDate, val places: List<RacePlace>,
                      val circuit: String = "", val round: Int? = null)

sealed interface Briefing {
    val title: String
    val source: String
    fun answer(zone: ZoneId): String

    data class Headlines(val query: BriefingQuery.News, val entries: List<Headline>) : Briefing {
        override val title = query.topic.title
        override val source = query.topic.source
        override fun answer(zone: ZoneId): String {
            if (entries.isEmpty()) return if (query.filter.isBlank()) "A fonte não retornou notícias recentes."
            else "Não encontrei notícias recentes sobre ${query.filter} neste feed."
            val label = when {
                query.filter.isNotBlank() -> "sobre ${query.filter}"
                query.topic == NewsTopic.GENERAL -> "do momento"
                else -> "de ${query.topic.title}"
            }
            return "Destaques $label no $source. " + entries.take(3).joinToString(". ") { it.title.trimEnd('.', '!', '?') } + "."
        }
    }
    data class Scores(val query: BriefingQuery.Scores, val games: List<MatchScore>) : Briefing {
        override val title = query.league.title
        override val source = "ESPN"
        override fun answer(zone: ZoneId): String {
            if (games.isEmpty()) {
                val period = query.date?.format(DateTimeFormatter.ofPattern("dd/MM"))
                val team = query.team?.let { " de $it" }.orEmpty()
                val date = period?.let { " em $it" }.orEmpty()
                return if (query.liveOnly) "Nenhum jogo$team ao vivo na fonte consultada."
                else "Não encontrei resultados$team$date em $title."
            }
            val list = games.take(3).map { game ->
                val date = game.date.atZone(zone)
                if (game.state == MatchScore.State.SCHEDULED) {
                    "${game.home} contra ${game.away}, dia ${date.format(DateTimeFormatter.ofPattern("dd/MM 'às' HH:mm"))}"
                } else if (game.homeScore != null && game.awayScore != null) {
                    "${game.home} ${game.homeScore} a ${game.awayScore} ${game.away}" +
                        if (game.state == MatchScore.State.LIVE) ", ao vivo" else ""
                } else "${game.home} contra ${game.away}, placar indisponível"
            }
            return "$title. " + list.joinToString(". ") + "."
        }
    }
    data class Race(val query: BriefingQuery.Scores, val result: RaceResult?) : Briefing {
        override val title = "Fórmula 1"
        override val source = "Jolpica F1"
        override fun answer(zone: ZoneId): String {
            val race = result ?: return if (query.date == null) "Ainda não encontrei o resultado da última corrida."
                else "Não encontrei uma corrida concluída em ${query.date.format(DateTimeFormatter.ofPattern("dd/MM"))}."
            val top = race.places.take(3).joinToString(". ") { "${it.position}º lugar, ${it.driver}" }
            return "${race.name}, em ${race.date.format(DateTimeFormatter.ofPattern("dd/MM"))}. $top."
        }
    }
}
