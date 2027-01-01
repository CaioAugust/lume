package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Test

class ReactionTest {
    @Test fun automatic() {
        for ((text, mood) in listOf(
            "Eu te amo!" to Mood.LOVE, "Salvei!" to Mood.HAPPY, "Que dia é hoje?" to Mood.CURIOUS,
            "Infelizmente, não consegui." to Mood.SAD, "Boa noite!" to Mood.CALM, "Incrível!" to Mood.WOW,
            "Combinado!" to Mood.WINK, "Agora são 8 horas." to Mood.CALM
        )) assertEquals(text, mood, expression(text))
    }
    @Test fun noCloudForGreetings() {
        for (text in listOf("obrigado", "boa noite", "eu te amo", "estou triste"))
            assertEquals(Target.EMOTION, route(text).target)
    }
}
