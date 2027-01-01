package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class BriefingTest {
    private val today = LocalDate.of(2026,12,17)
    @Test fun newsQuestionsReachTheFeed() {
        assertEquals(Target.NEWS, route("Quais são as notícias de hoje?").target)
        assertEquals(BriefingQuery.News(NewsTopic.TECH), briefingQuery("Lume, me conte as notícias de tecnologia", today))
        assertEquals(BriefingQuery.News(NewsTopic.WORLD), briefingQuery("Mostre as últimas notícias do mundo", today))
        assertEquals(BriefingQuery.News(NewsTopic.GENERAL,"petrobras"), briefingQuery("Pesquise notícias sobre a Petrobras", today))
    }

    @Test fun sportsQueriesKeepLeagueTeamAndRequestedDay() {
        val football = BriefingQuery.Scores(ScoreLeague.BRAZIL, today.minusDays(1), "flamengo")
        assertEquals(football, briefingQuery("Quanto ficou o jogo do Flamengo ontem?", today))
        val nba = BriefingQuery.Scores(ScoreLeague.NBA, today, "lakers", liveOnly = true)
        assertEquals(nba, briefingQuery("Qual o placar ao vivo dos Lakers?", today))
        assertEquals(BriefingQuery.Scores(ScoreLeague.F1), briefingQuery("Quem venceu a última corrida de Fórmula 1?", today))
        assertEquals(BriefingQuery.Scores(ScoreLeague.NFL, today.minusDays(1)), briefingQuery("Quais foram os placares da NFL ontem?", today))
        assertEquals(Target.SCORES, route("Mostre os resultados de futebol").target)
        assertEquals(Target.CREATE, route("Crie um timer de cinco minutos").target)
        assertNull(briefingQuery("Como funciona o basquete?",today))
    }

    @Test fun answerUsesOnlyAvailableScoresAndCallsALiveGameLive() {
        val query = BriefingQuery.Scores(ScoreLeague.NBA)
        val game = MatchScore("1", Instant.parse("2026-12-18T00:00:00Z"), "Lakers", "Celtics", "92", "90",
            MatchScore.State.LIVE, setOf("lakers", "celtics"))
        val zone = ZoneId.of("America/Sao_Paulo")
        val answer = Briefing.Scores(query,listOf(game)).answer(zone)
        assertTrue(answer, "Lakers 92 a 90 Celtics, ao vivo" in answer)
        assertTrue("Não encontrei resultados" in Briefing.Scores(query.copy(date = today),emptyList()).answer(zone))
        assertFalse("0 a 0" in Briefing.Scores(query,listOf(game.copy(homeScore = null))).answer(zone))
    }
}
