package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class IdleTimeTest {
    @Test fun mascotSleepUsesItsOwnIdleTimer() {
        assertFalse(shouldMascotSleep(Page.HOME, false, 30, 29_999L, false))
        assertTrue(shouldMascotSleep(Page.HOME, false, 30, 30_000L, false))
        assertFalse(shouldMascotSleep(Page.HOME, true, 30, 60_000L, false))
        assertTrue(shouldMascotSleep(Page.AMBIENT, true, 30, 30_000L, false))
        assertFalse(shouldMascotSleep(Page.AMBIENT, true, 30, 60_000L, true))
        assertFalse(shouldMascotSleep(Page.AMBIENT, true, 0, 60_000L, false))
        assertFalse(shouldMascotSleep(Page.CHAT, false, 30, 60_000L, false))
    }

    @Test fun intervals() {
        for ((raw, seconds) in listOf("45" to 45, "15 s" to 15, "3 min" to 180, "2 minutos" to 120,
            "1 hora" to 3600, "24h" to 86400, "5 segundos" to 5)) assertEquals(seconds, parseIdleTime(raw))
        for (raw in listOf("4", "-30", "0 s", "25 h", "muito", "90000", "3.5 h")) assertNull(parseIdleTime(raw))
    }
}
