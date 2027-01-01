package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class VoiceFlowTest {
    @Test fun personalRequestsStayLocal() {
        mapOf(
            "Lume, quantas tarefas eu tenho?" to Target.TASKS,
            "Quais são as minhas tarefas pendentes" to Target.TASKS,
            "Tenho algum alarme programado?" to Target.ALARMS,
            "O que tem na minha lista de compras?" to Target.SHOP,
            "Quais são os meus próximos lembretes" to Target.REMINDERS,
            "Quanto falta para o meu timer acabar?" to Target.TIMERS,
            "Qual o clima hoje?" to Target.WEATHER,
            "Me diz se vai chover amanhã" to Target.WEATHER,
            "Qual a previsão do tempo para amanhã em Curitiba?" to Target.WEATHER,
            "Qual é a temperatura agora em São Paulo?" to Target.WEATHER,
            "Como está o tempo na minha cidade" to Target.WEATHER,
            "Quantos graus está fazendo?" to Target.WEATHER,
            "me diga as horas" to Target.TIME,
            "Qual a diferença entre tempo e clima?" to Target.UNKNOWN,
            "Como criar um timer no Android?" to Target.UNKNOWN,
            "Qual o melhor aplicativo de tarefas?" to Target.UNKNOWN,
            "me explique o que é um despertador" to Target.UNKNOWN,
            "Pesquise sobre previsões do tempo" to Target.SEARCH
        ).forEach { (text, expected) -> assertEquals(text,expected,route(text).target) }
        assertEquals(WeatherQuery("curitiba",true),localWeather("qual a previsao do tempo para amanha em curitiba"))
        assertEquals(WeatherQuery(null,false),localWeather("como esta o tempo na minha cidade"))
        assertEquals("pão",command("Adicione na lista de compras pão")?.title)
        assertEquals("regar as flores",command("Me lembre daqui a dez minutos de regar as flores")?.title)
        assertEquals("ir ao mercado",command("Crie uma tarefa para ir ao mercado")?.title)
        assertEquals(Kind.TIMER,command("Marca cinco minutos no timer")?.kind)
        assertNull(command("Não marque cinco minutos"))
    }

    @Test fun captureTracksFanAndQuietRoom() {
        val levels = (0..3).map { InputLevel(it) }
        for (room in levels) {
            repeat(130) { room.observe(150.0,true) }
            assertTrue(room.threshold() > 150)
            repeat(90) { room.observe(5.0,false) }
            assertTrue(room.threshold() < 50)
        }
        assertTrue(levels.zipWithNext().all { (a,b) -> a.threshold() > b.threshold() })
    }

    @Test fun filterReducesDeskRumble() {
        fun level(hz:Int): Double {
            val filter = MicFilter()
            val block = ByteArray(FRAME)
            repeat(10) { n ->
                for(i in block.indices step 2) {
                    val x = (1000*sin(Math.PI*hz*(n*FRAME+i)/16000)).toInt()
                    block[i] = x.toByte(); block[i+1] = (x shr 8).toByte()
                }
                filter.process(block)
            }
            return energy(block)
        }
        assertTrue(level(30) < level(500)*.5)
        assertTrue(level(500) > 600)
    }

    @Test fun localSpeech() {
        assertEquals("Agora são duas horas e 15 minutos.",spokenText("Agora são 02:15."))
        assertEquals("uma hora",spokenText("01:00"))
    }

    @Test fun timeInWords() {
        assertEquals(Triple("É", "uma", "e meia"), timeInWords(13, 30))
        assertEquals(Triple("São", "dez", "e vinte e três"), timeInWords(22, 23))
        assertEquals(Triple("É", "meia-noite", "em ponto"), timeInWords(0, 0))
        assertEquals(Triple("É", "meio-dia", "e quinze"), timeInWords(12, 15))
        assertEquals(Triple("São", "duas", "e quarenta"), timeInWords(14, 40))
    }

    @Test fun galleryKeepsExistingClockIds() {
        val clocks = ClockFace.entries
        assertEquals(listOf("CLASSIC","FLIP","DIAL","LED","DOTS","RINGS","OUTLINE","SERIF"),
            clocks.take(8).map { it.name })
        assertEquals(listOf(8, 6, 8), listOf(ClockGroup.BASIC, ClockGroup.ART, ClockGroup.LIVE).map { group -> clocks.count { it.group == group } })
        assertTrue(clocks.drop(14).all { it.group == ClockGroup.LIVE })
        assertEquals(clocks.size, clocks.map { it.title }.distinct().size)
    }
}
