package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicCommandsTest {
    @Test fun controls() {
        for ((text, action) in listOf(
            "Ei, Lume, avance a música" to "next",
            "pule para a próxima faixa" to "next",
            "volta pra música anterior" to "previous",
            "retroceder" to "previous",
            "para de tocar" to "stop",
            "pare a música" to "stop",
            "pause a faixa" to "pause",
            "continue a música" to "play"
        )) assertEquals(text, Request(Target.MUSIC_CONTROL, value = action), route(text))
        assertEquals(Target.PAUSE, route("pause o cronômetro").target)
        assertEquals(Target.PAUSE_TIMER, route("pause o timer").target)
    }
    @Test fun launch() {
        for (text in listOf("música", "abra música", "toque uma música", "Lume, abra a música"))
            assertEquals(text, Target.MUSIC, route(text).target)
    }
    @Test fun play() {
        for ((text, query) in listOf(
            "Lume, toque uma música do Bruno Mars" to "Bruno Mars",
            "coloca uma música da Marisa Monte" to "Marisa Monte",
            "quero ouvir João & Maria" to "João & Maria",
            "uma música do Bruno Mars" to "Bruno Mars",
            "toque uma playlist de samba" to "samba"
        )) assertEquals(text, Request(Target.PLAY, value = query), route(text))
    }
    @Test fun otherRequests() {
        for ((text, target) in listOf(
            "coloque um alarme para as oito" to Target.CREATE,
            "me lembre de tocar música em 10 minutos" to Target.CREATE,
            "coloque café na lista de compras" to Target.CREATE,
            "coloca um timer" to Target.HELP,
            "pesquise a história da música" to Target.SEARCH,
            "Gemini, o que é Spotify" to Target.AI,
            "não toque música" to Target.UNKNOWN
        )) assertEquals(text, target, route(text).target)
    }
    @Test fun likedSongs() {
        for (text in listOf("toque as músicas curtidas", "Lume, toque minhas músicas curtidas", "toca as minhas curtidas", "Toque as músicas que eu curti.",
            "coloque minhas músicas favoritas", "quero ouvir minhas curtidas", "músicas curtidas", "toque a minha playlist de músicas curtidas",
            "bota para tocar as curtidas", "tocar todas as minhas músicas curtidas"))
            assertEquals(text, Request(Target.LIKED), route(text))
        for (text in listOf("toque minhas músicas curtidas em ordem aleatória", "toque as curtidas no aleatório", "toque minhas curtidas embaralhadas"))
            assertEquals(text, Request(Target.LIKED, value = "shuffle"), route(text))
        assertEquals(Request(Target.PLAY, value = "Curtida Boa"), route("toque Curtida Boa"))
        assertEquals(Target.PLAY, route("toque uma playlist de samba").target)
    }
}
