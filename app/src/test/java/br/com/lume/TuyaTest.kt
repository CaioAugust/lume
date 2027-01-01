package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class TuyaTest {
    @Test fun namedDevicesAndSmartHomeOpenLocally() {
        val names = setOf(tuyaAlias("Luz da sala"), tuyaAlias("Abajur São João"), tuyaAlias("Aurora"))
        mapOf(
            "Ei, Lume, ligue a luz da sala" to TuyaPower("luz da sala", true),
            "Desliga o abajur São João, por favor" to TuyaPower("abajur sao joao", false),
            "Apague Aurora" to TuyaPower("aurora", false),
            "Acenda minha lâmpada" to TuyaPower("lampada", true)
        ).forEach { (text, command) ->
            val result = route(text, tuyaNames = names)
            assertEquals(text, Target.TUYA_POWER, result.target)
            assertEquals(command, result.tuyaPower)
            assertFalse(needsCloudTranscript(result.target, localFirst = true))
        }
        assertEquals(Target.SMART_HOME, route("Abra a casa inteligente").target)
    }

    @Test fun doesNotReplaceOtherCommandsOrExpandDeviceNames() {
        val names = setOf("luz da sala")
        assertEquals(Target.START, route("Ligue o cronômetro", tuyaNames = names).target)
        assertNull(route("Não ligue a luz da sala", tuyaNames = names).tuyaPower)
        assertNull(route("Como ligar a luz da sala?", tuyaNames = names).tuyaPower)
        assertEquals("luz da sala e da cozinha", route("Ligue a luz da sala e da cozinha", tuyaNames = names).tuyaPower?.name)
        assertFalse(needsCloudTranscript(Target.UNKNOWN, localFirst = true))
        assertTrue(needsCloudTranscript(Target.UNKNOWN, localFirst = false))
        assertTrue(needsCloudTranscript(Target.SEARCH, localFirst = true))
    }
}
