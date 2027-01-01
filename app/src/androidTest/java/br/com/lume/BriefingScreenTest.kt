package br.com.lume

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun ScreenTest.briefingTest(): String {
    check(Build.MODEL.contains("sdk"))
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val oldSpeak = app.prefs.getBoolean("speak", true)
    val oldFollowUp = app.prefs.getBoolean("followUp", true)
    val oldDelay = app.ambientSeconds
    val oldWake = app.wakeEnabled
    val originalSource = app.briefings.sources
    val originalMic = microphone
    val zone = ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    val stamp = today.atTime(12, 30).atZone(zone).format(DateTimeFormatter.RFC_1123_DATE_TIME)
    val match = today.atTime(12, 0).atZone(zone).toInstant().toString()
    val feed = """<rss version="2.0"><channel><item><title>Novo telescópio registra uma galáxia</title>
        <link>https://example.org/telescopio</link><pubDate>$stamp</pubDate></item>
        <item><title>Link impróprio</title><link>javascript:void(0)</link><pubDate>$stamp</pubDate></item>
        </channel></rss>"""
    val board = """{"events":[{"id":"1","date":"$match","competitions":[{"status":{"type":{"name":"STATUS_FINAL","state":"post","completed":true}},
        "competitors":[{"homeAway":"away","score":"102","linescores":[{"value":22},{"value":25},{"value":30},{"value":25}],
        "team":{"displayName":"Boston Celtics","abbreviation":"BOS","name":"Celtics","color":"008348"}},
        {"homeAway":"home","score":"110","linescores":[{"value":26},{"value":31},{"value":24},{"value":29}],
        "team":{"displayName":"Los Angeles Lakers","abbreviation":"LAL","name":"Lakers","color":"552583"}}]}]},
        {"id":"2","date":"$match","competitions":[{"status":{"type":{"name":"STATUS_FINAL","state":"post","completed":true}},
        "competitors":[{"homeAway":"home","score":"93","team":{"displayName":"Miami Heat","abbreviation":"MIA"}},
        {"homeAway":"away","score":"98","team":{"displayName":"New York Knicks","abbreviation":"NYK"}}]}]}]}"""
    val football = """{"events":[{"id":"3","date":"$match","competitions":[{"status":{"displayClock":"74'","period":2,
        "type":{"name":"STATUS_IN_PROGRESS","state":"in"}},"competitors":[
        {"homeAway":"home","score":"2","team":{"id":"1","displayName":"Flamengo","abbreviation":"FLA","color":"DC2430"}},
        {"homeAway":"away","score":"1","team":{"id":"2","displayName":"Palmeiras","abbreviation":"PAL","color":"00863F"}}],
        "details":[{"scoringPlay":true,"clock":{"displayValue":"19'"},"team":{"id":"2"},"athletesInvolved":[{"shortName":"Vitor Roque"}]},
        {"scoringPlay":true,"clock":{"displayValue":"57'"},"team":{"id":"1"},"athletesInvolved":[{"shortName":"Pedro"}]},
        {"scoringPlay":true,"penaltyKick":true,"clock":{"displayValue":"67'"},"team":{"id":"1"},"athletesInvolved":[{"shortName":"Pedro"}]},
        {"redCard":true,"clock":{"displayValue":"72'"},"team":{"id":"2"},"athletesInvolved":[{"shortName":"G. Gómez"}]}]}]}]}"""
    val race = """{"MRData":{"RaceTable":{"Races":[{"raceName":"GP de São Paulo","date":"$today","round":"21",
        "Circuit":{"circuitName":"Interlagos"},
        "Results":[{"position":"1","grid":"3","laps":"71","points":"25","Time":{"time":"1:32:18.312"},
        "FastestLap":{"rank":"1","Time":{"time":"1:11.210"}},"Driver":{"givenName":"Lando","familyName":"Norris"},
        "Constructor":{"name":"McLaren","constructorId":"mclaren"}},
        {"position":"2","grid":"1","laps":"71","points":"18","Time":{"time":"+4.203"},
        "Driver":{"givenName":"Charles","familyName":"Leclerc"},"Constructor":{"name":"Ferrari","constructorId":"ferrari"}},
        {"position":"3","grid":"5","laps":"71","points":"15","Time":{"time":"+8.932"},
        "Driver":{"givenName":"Max","familyName":"Verstappen"},"Constructor":{"name":"Red Bull","constructorId":"red_bull"}}]}]}}}"""
    val sources = BriefingSources({ url ->
        when {
            "jolpi" in url -> race
            "/soccer/" in url -> football
            "espn" in url -> board
            else -> feed
        }
    })
    fun await(message: String, ready: () -> Boolean) {
        repeat(210) {
            var ok = false
            runOnMainSync { ok = ready() }
            if (ok) return
            SystemClock.sleep(40)
        }
        error(message)
    }
    try {
        runOnMainSync {
            app.prefs.edit().putBoolean("speak",false).putBoolean("followUp",false).putInt("ambient_delay",5).apply()
            if (app.wakeEnabled) app.toggleWake()
            app.briefings.sources = sources
            app.briefings.choose(BriefingQuery.News(NewsTopic.SCIENCE))
            app.show(Page.NEWS)
        }
        await("Feed não apareceu") { app.root.findViewWithTag<View>("briefingCard") != null }
        capture("noticias21") {}
        check(parseHeadlines(feed).size == 1)
        runOnMainSync { app.ask("Quais são as notícias de ciência?") }
        await("Card de notícias faltou na conversa") { app.page == Page.CHAT && app.history.lastOrNull()?.card is Briefing.Headlines }
        runOnMainSync { app.ask("Qual foi o resultado da NBA hoje?") }
        await("Placar faltou na conversa") { (app.history.lastOrNull()?.card as? Briefing.Scores)?.games?.firstOrNull()?.homeScore == "110" }
        await("Quartos da NBA faltaram no card") { app.root.findViewWithTag<View>("sportQuarters") != null }
        capture("conversaNBA22") {}
        runOnMainSync { app.root.findViewWithTag<View>("fixture-2").performClick() }
        await("O card não abriu o segundo jogo") {
            app.page == Page.NEWS && app.root.findViewWithTag<View>("fixture-2")?.isSelected == true
        }
        runOnMainSync { app.root.findViewWithTag<View>("fixture-1").performClick() }
        await("A troca de jogo falhou") {
            app.root.findViewWithTag<View>("fixture-1")?.isSelected == true &&
                app.root.findViewWithTag<View>("sportQuarters") != null
        }
        capture("nba22") {}
        runOnMainSync {
            app.show(Page.CHAT)
            app.ask("Qual o placar do futebol ao vivo?")
        }
        await("Lances do futebol faltaram no card") {
            val score = (app.history.lastOrNull()?.card as? Briefing.Scores)?.games?.firstOrNull()
            score?.moments?.lastOrNull()?.kind == MatchMoment.Kind.RED_CARD &&
                app.root.findViewWithTag<View>("sportMoments") != null
        }
        runOnMainSync {
            val card = app.history.last().card as Briefing.Scores
            app.briefings.openDetails(card, card.games.first().id)
        }
        await("O painel de futebol não abriu") { app.page == Page.NEWS && app.root.findViewWithTag<View>("sportMoments") != null }
        capture("futebol22") {}
        runOnMainSync { app.show(Page.CHAT) }
        runOnMainSync { app.ask("Quem ganhou a última corrida de Fórmula 1?") }
        await("Pódio faltou na conversa") { (app.history.lastOrNull()?.card as? Briefing.Race)?.result?.places?.size == 3 }
        runOnMainSync { app.briefings.openDetails(requireNotNull(app.history.last().card), null) }
        await("Detalhes de corrida faltaram no painel") { app.page == Page.NEWS && app.root.findViewWithTag<View>("sportRaceDetail") != null }
        capture("formula122") {}
        runOnMainSync { app.show(Page.CHAT) }

        await("O serviço ainda está com o microfone") { WakeService.instance?.usingMic != true }
        microphone = {
            object : PcmInput {
                override fun read(frame: ByteArray) { SystemClock.sleep(20); frame.fill(0) }
                override fun close() = Unit
            }
        }
        runOnMainSync { app.listen(followUp = true) }
        await("A escuta saiu da tela de conversa") {
            app.chatListening && app.page == Page.CHAT && app.root.findViewWithTag<View>("heard") != null &&
                app.root.findViewWithTag<View>("briefingCard") != null
        }
        capture("conversa21") {}
        await("O silêncio fechou a conversa") { app.page == Page.CHAT && !app.chatListening }
        SystemClock.sleep(6100)
        runOnMainSync {
            check(app.page == Page.CHAT && app.history.lastOrNull()?.card is Briefing.Race) {
                "Sempre ativa interrompeu a conversa"
            }
        }
        return "Notícias, NBA, futebol e F1 com cards e painéis. Seleção de jogos e conversa persistente."
    } finally {
        runOnMainSync {
            app.show(Page.HOME)
            microphone = originalMic
            app.briefings.sources = originalSource
            app.prefs.edit().putBoolean("speak",oldSpeak).putBoolean("followUp",oldFollowUp).putInt("ambient_delay",oldDelay).commit()
            if (oldWake && !app.wakeEnabled) app.enableWake()
        }
    }
}
