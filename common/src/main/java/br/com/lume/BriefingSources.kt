package br.com.lume

import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection

private const val SCOREBOARD = "https://site.api.espn.com/apis/site/v2/sports/"
private const val RACE_RESULTS = "https://api.jolpi.ca/ergast/f1/"
private const val MAX_FEED_BYTES = 3_000_000

/** The only URL used to open an article comes from a feed. Permit HTTPS and regular hosts. */
fun safeArticleLink(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    uri.toString().takeIf { uri.scheme.equals("https", true) && uri.host != null && uri.userInfo == null }
}.getOrNull()

private fun fetchPublic(url: String): String {
    val http = URI(url).toURL().openConnection() as HttpsURLConnection
    try {
        http.connectTimeout = 3500
        http.readTimeout = 5000
        http.instanceFollowRedirects = false
        http.setRequestProperty("Accept-Encoding", "gzip")
        http.setRequestProperty("User-Agent", "Lume Android")
        if (http.responseCode !in 200..299) throw ServiceError("A fonte está indisponível agora.")
        val stream = if (http.contentEncoding.equals("gzip", true)) GZIPInputStream(http.inputStream) else http.inputStream
        return stream.use { it.readFeedText() }
    } finally {
        http.disconnect()
    }
}

private fun InputStream.readFeedText(): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > MAX_FEED_BYTES) throw ServiceError("A fonte retornou dados demais.")
        output.write(buffer, 0, count)
    }
    return output.toString(Charsets.UTF_8.name())
}

private fun parsePublished(raw: String): Instant? =
    runCatching { OffsetDateTime.parse(raw.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }
        .recoverCatching { OffsetDateTime.parse(raw.trim()).toInstant() }
        .getOrNull()

fun parseHeadlines(xml: String): List<Headline> {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(StringReader(xml))
    val items = mutableListOf<Headline>()
    var itemDepth = -1
    var title = ""
    var link = ""
    var published = ""
    while (parser.eventType != XmlPullParser.END_DOCUMENT && items.size < 150) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> if (parser.name == "item") {
                itemDepth = parser.depth
                title = ""; link = ""; published = ""
            } else if (itemDepth >= 0 && parser.depth == itemDepth + 1) {
                when (parser.name) {
                    "title" -> title = parser.nextText().trim().take(260)
                    "link" -> link = parser.nextText()
                    "pubDate" -> published = parser.nextText()
                }
            }
            XmlPullParser.END_TAG -> if (parser.name == "item" && parser.depth == itemDepth) {
                val url = safeArticleLink(link)
                if (title.isNotEmpty() && url != null) items.add(Headline(title, url, parsePublished(published)))
                itemDepth = -1
            }
        }
        parser.next()
    }
    return items.distinctBy { it.link }.sortedByDescending { it.published ?: Instant.EPOCH }
}

private fun scoreTeam(side: JSONObject, team: JSONObject) = ScoreTeam(
    team.optString("abbreviation").take(6),
    team.optString("color").ifBlank { team.optString("alternateColor") },
    team.optString("logoDark").ifBlank {
        team.optString("logo").ifBlank { team.optJSONArray("logos")?.optJSONObject(0)?.optString("href").orEmpty() }
    },
    side.optJSONArray("linescores")?.let { scores ->
        (0 until scores.length()).mapNotNull { i ->
            val row = scores.optJSONObject(i) ?: return@mapNotNull null
            val points = row.optDouble("value")
            val period = row.optInt("period", i + 1)
            if (period !in 1..16 || !points.isFinite() || points < 0 || points != points.toInt().toDouble()) null
            else period to points.toInt()
        }.toMap()
    }.orEmpty()
)

private fun matchMoments(game: JSONObject, home: String, away: String): List<MatchMoment> {
    if (home.isBlank() || away.isBlank()) return emptyList()
    val details = game.optJSONArray("details") ?: return emptyList()
    return (0 until details.length()).mapNotNull { i ->
        val detail = details.optJSONObject(i) ?: return@mapNotNull null
        val side = detail.optJSONObject("team")?.optString("id")
        if (side != home && side != away || detail.optBoolean("shootout")) return@mapNotNull null
        val kind = when {
            detail.optBoolean("redCard") -> MatchMoment.Kind.RED_CARD
            !detail.optBoolean("scoringPlay") -> return@mapNotNull null
            detail.optBoolean("ownGoal") -> MatchMoment.Kind.OWN_GOAL
            detail.optBoolean("penaltyKick") -> MatchMoment.Kind.PENALTY
            else -> MatchMoment.Kind.GOAL
        }
        val clock = detail.optJSONObject("clock")?.optString("displayValue").orEmpty()
        if (clock.isBlank()) return@mapNotNull null
        val player = detail.optJSONArray("athletesInvolved")?.optJSONObject(0)
        MatchMoment(clock, player?.optString("shortName")?.ifBlank { player.optString("displayName") }.orEmpty(), side == home, kind)
    }.takeLast(24)
}

fun parseScoreboard(json: JSONObject, league: ScoreLeague): List<MatchScore> {
    val events = json.optJSONArray("events") ?: return emptyList()
    val competition = if (league == ScoreLeague.FOOTBALL) "" else
        json.optJSONArray("leagues")?.optJSONObject(0)?.optString("name").orEmpty()
    return (0 until events.length()).mapNotNull { index ->
        val event = events.optJSONObject(index) ?: return@mapNotNull null
        val game = event.optJSONArray("competitions")?.optJSONObject(0) ?: return@mapNotNull null
        val timing = game.optJSONObject("status") ?: event.optJSONObject("status") ?: return@mapNotNull null
        val status = timing.optJSONObject("type") ?: return@mapNotNull null
        if (status.optString("name") in setOf("STATUS_CANCELED", "STATUS_POSTPONED", "STATUS_ABANDONED")) return@mapNotNull null
        val state = when (status.optString("state")) {
            "post" -> MatchScore.State.FINAL.takeIf { status.optBoolean("completed") } ?: return@mapNotNull null
            "in" -> MatchScore.State.LIVE
            "pre" -> MatchScore.State.SCHEDULED
            else -> return@mapNotNull null
        }
        val sides = game.optJSONArray("competitors") ?: return@mapNotNull null
        val teams = (0 until sides.length()).mapNotNull(sides::optJSONObject)
        val home = teams.firstOrNull { it.optString("homeAway") == "home" } ?: return@mapNotNull null
        val away = teams.firstOrNull { it.optString("homeAway") == "away" } ?: return@mapNotNull null
        val date = parsePublished(event.optString("date")) ?: return@mapNotNull null
        val homeInfo = home.optJSONObject("team") ?: return@mapNotNull null
        val awayInfo = away.optJSONObject("team") ?: return@mapNotNull null
        val homeName = homeInfo.optString("displayName")
        val awayName = awayInfo.optString("displayName")
        fun score(side: JSONObject): String? = side.optString("score").takeIf { state != MatchScore.State.SCHEDULED && it.toIntOrNull() != null }
        val names = teams.flatMap { side ->
            val team = side.optJSONObject("team") ?: return@flatMap emptyList()
            listOf("displayName", "shortDisplayName", "name", "location", "abbreviation", "alternateDisplayName")
                .map { team.optString(it) }.filter(String::isNotBlank).map(::briefingWords)
        }.toSet()
        if (homeName.isBlank() || awayName.isBlank()) return@mapNotNull null
        val soccer = league.path.startsWith("soccer/")
        val venue = game.optJSONObject("venue") ?: event.optJSONObject("venue")
        MatchScore(event.optString("id"), date, homeName, awayName, score(home), score(away), state, names,
            competition, scoreTeam(home, homeInfo), scoreTeam(away, awayInfo),
            timing.optString("displayClock"), timing.optInt("period"), status.optString("name"),
            venue?.optString("fullName")?.ifBlank { venue.optString("displayName") }.orEmpty(),
            if (soccer) matchMoments(game, homeInfo.optString("id"), awayInfo.optString("id")) else emptyList(),
            game.optJSONObject("situation")?.optJSONObject("lastPlay")?.optString("text").orEmpty())
    }
}

fun parseRace(json: JSONObject): RaceResult? {
    val races = json.optJSONObject("MRData")?.optJSONObject("RaceTable")?.optJSONArray("Races") ?: return null
    val race = races.optJSONObject(0) ?: return null
    val date = runCatching { LocalDate.parse(race.optString("date")) }.getOrNull() ?: return null
    val results = race.optJSONArray("Results") ?: return null
    val places = (0 until results.length()).mapNotNull { i ->
        val row = results.optJSONObject(i) ?: return@mapNotNull null
        val position = row.optInt("position")
        val driver = row.optJSONObject("Driver") ?: return@mapNotNull null
        val name = listOf(driver.optString("givenName"), driver.optString("familyName")).joinToString(" ").trim()
        if (position <= 0 || name.isBlank()) return@mapNotNull null
        val team = row.optJSONObject("Constructor")
        val fastest = row.optJSONObject("FastestLap")?.takeIf { it.optString("rank") == "1" }
        RacePlace(position, name, team?.optString("name").orEmpty(), team?.optString("constructorId").orEmpty(),
            row.optInt("grid", -1).takeIf { it >= 0 }, row.optJSONObject("Time")?.optString("time").orEmpty(),
            fastest?.optJSONObject("Time")?.optString("time").orEmpty(), row.optInt("laps", -1).takeIf { it >= 0 },
            row.optString("points").takeIf { it.toDoubleOrNull() != null }.orEmpty())
    }.sortedBy { it.position }
    val name = race.optString("raceName")
    return if (name.isBlank() || places.isEmpty()) null else RaceResult(name, date, places,
        race.optJSONObject("Circuit")?.optString("circuitName").orEmpty(), race.optInt("round").takeIf { it > 0 })
}

class BriefingSources(private val download: (String) -> String = ::fetchPublic,
                      private val zone: ZoneId = ZoneId.systemDefault(), private val now: () -> Instant = Instant::now) {
    private data class Cached(val value: Any, val time: Instant)
    private val lock = Any()
    private val cache = LinkedHashMap<String, Cached>()

    // Scope the cache to each provider page, not what the user asked by voice.
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> cached(key: String, lifetime: Long, fresh: Boolean, load: () -> T): T {
        if (!fresh) synchronized(lock) {
            cache[key]?.takeIf { now().isBefore(it.time.plusSeconds(lifetime)) }?.let { return it.value as T }
        }
        val value = load()
        synchronized(lock) {
            cache.remove(key)
            cache[key] = Cached(value, now())
            if (cache.size > 24) cache.remove(cache.keys.first())
        }
        return value
    }

    fun get(query: BriefingQuery, fresh: Boolean = false): Briefing = when (query) {
        is BriefingQuery.News -> {
            val articles = cached(query.topic.url, 240, fresh) { parseHeadlines(download(query.topic.url)) }
            val cutoff = now().minusSeconds(14 * 86400L)
            val terms = briefingWords(query.filter).split(" ").filter { it.length >= 3 && it !in setOf("com", "para", "sobre", "uma", "dos", "das") }
            val selected = articles.filter { article ->
                val published = article.published ?: return@filter false
                val title = briefingWords(article.title)
                published >= cutoff && terms.all { "$it " in "$title " }
            }
            Briefing.Headlines(query, selected.take(18))
        }
        is BriefingQuery.Scores -> if (query.league == ScoreLeague.F1) formula(query, fresh) else fixtures(query, fresh)
    }

    private fun formula(query: BriefingQuery.Scores, fresh: Boolean): Briefing.Race {
        val url = RACE_RESULTS + "current/last/results/?limit=30"
        val result = cached(url, 300, fresh) { listOfNotNull(parseRace(JSONObject(download(url)))) }.firstOrNull()
        return Briefing.Race(query, result?.takeIf { !query.liveOnly && (query.date == null || it.date == query.date) })
    }

    private fun fixtures(query: BriefingQuery.Scores, fresh: Boolean): Briefing.Scores {
        val today = now().atZone(zone).toLocalDate()
        fun fetch(date: LocalDate?): List<MatchScore> {
            val url = SCOREBOARD + query.league.path + "/scoreboard" +
                (date?.let { "?dates=" + it.format(DateTimeFormatter.BASIC_ISO_DATE) }.orEmpty())
            return cached(url, 35, fresh) { parseScoreboard(JSONObject(download(url)), query.league) }
        }
        fun select(events: List<MatchScore>): List<MatchScore> = events.filter { event ->
            val localDate = event.date.atZone(zone).toLocalDate()
            val team = query.team?.let(::briefingWords)
            val aliases = when (team) {
                "atletico mineiro" -> setOf(team,"atletico mg")
                "atletico mg" -> setOf(team,"atletico mineiro")
                "atletico de madrid" -> setOf(team,"atletico madrid")
                else -> setOfNotNull(team)
            }
            (query.date == null || query.date == localDate) &&
                (team == null || event.teams.any { name -> aliases.any { " $it " in " $name " } }) &&
                when {
                    query.liveOnly -> event.state == MatchScore.State.LIVE
                    query.includeScheduled -> true
                    else -> event.state != MatchScore.State.SCHEDULED && localDate >= today.minusDays(45)
                }
        }
        val startingDate = query.date ?: today.takeIf { query.league in setOf(ScoreLeague.FOOTBALL, ScoreLeague.NBA) }
        var games = select(fetch(startingDate))
        if (games.isEmpty() && query.date == null && startingDate != null) {
            games = select(fetch(startingDate.minusDays(1)))
        }
        val sorted = games.distinctBy { it.id }.sortedWith(compareBy<MatchScore> {
            when (it.state) { MatchScore.State.LIVE -> 0; MatchScore.State.FINAL -> 1; MatchScore.State.SCHEDULED -> 2 }
        }.thenByDescending { if (it.state == MatchScore.State.SCHEDULED) -it.date.epochSecond else it.date.epochSecond })
        return Briefing.Scores(query, sorted.take(14))
    }
}
