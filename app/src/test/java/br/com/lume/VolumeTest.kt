package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VolumeTest {
    private fun volume(text: String) = route(text).let { assertEquals(text, Target.VOLUME, it.target); it.volume }

    @Test fun steps() {
        for (text in listOf("Ei, Lume, aumente o volume", "aumentar volume", "suba o som", "aumenta um pouco o volume",
            "fale mais alto", "volume mais alto"))
            assertEquals(text, VolumeChange.Step(true), volume(text))
        for (text in listOf("abaixa o som", "diminua o volume", "baixe o volume da música", "fala mais baixo"))
            assertEquals(text, VolumeChange.Step(false), volume(text))
        assertEquals(VolumeChange.Step(true, 20), volume("aumente o volume em 20%"))
        assertEquals(VolumeChange.Step(false, 10), volume("diminua o volume em dez por cento"))
    }

    @Test fun levels() {
        for ((text, percent) in listOf("volume em 50%" to 50, "Ei, Lume, volume em 10%" to 10, "volume 30" to 30,
            "volume em cinquenta por cento" to 50, "coloque o volume em 70%" to 70, "aumente o volume para 80%" to 80,
            "deixa o volume no 25" to 25, "volume em vinte e cinco por cento" to 25, "volume no máximo" to 100,
            "volume máximo" to 100, "volume na metade" to 50, "volume em zero" to 0, "volume em cem por cento" to 100))
            assertEquals(text, VolumeChange.To(percent), volume(text))
        assertEquals(VolumeChange.Lowest, volume("volume no mínimo"))
        for (text in listOf("qual é o volume?", "volume", "em quanto está o volume")) assertEquals(text, VolumeChange.Check, volume(text))
        assertEquals(Target.HELP, route("volume em 150%").target)
    }

    @Test fun otherSounds() {
        for (text in listOf("toque o som do mar", "abaixe o som da TV", "me lembre de aumentar o volume às 8",
            "pause a música", "timer de 10 segundos"))
            assertNotEquals(text, Target.VOLUME, route(text).target)
    }

    @Test fun scaleOfFifteenSteps() {
        // Most devices have a media stream that runs from 0 to 15.
        assertEquals(8, volumeLevel(VolumeChange.To(50), 3, 15))
        assertEquals(2, volumeLevel(VolumeChange.To(10), 3, 15))
        assertEquals(1, volumeLevel(VolumeChange.To(2), 3, 15))
        assertEquals(0, volumeLevel(VolumeChange.To(0), 3, 15))
        assertEquals(15, volumeLevel(VolumeChange.Step(true), 15, 15))
        assertEquals(6, volumeLevel(VolumeChange.Step(true, 20), 3, 15))
        assertEquals(0, volumeLevel(VolumeChange.Step(false, 50), 3, 15))
        assertEquals("O volume já está no máximo.", volumeSpeech(VolumeChange.Step(true), 15, 15, 15))
        assertEquals("Volume em 10%.", volumeSpeech(VolumeChange.To(10), 3, 2, 15))
        assertEquals("Volume em 53%.", volumeSpeech(VolumeChange.Step(true), 7, 8, 15))
        assertEquals("Som desligado.", volumeSpeech(VolumeChange.To(0), 3, 0, 15))
    }
}
