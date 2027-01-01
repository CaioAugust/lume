package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class RoutineTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    @Test fun nextOccurrenceKeepsWallClockAndSkipsExcludedDays() {
        val weekdays = Routine(minute = 7 * 60 + 30, days = 31)
        val friday = Instant.parse("2026-12-18T10:30:00Z")
        assertEquals(friday, weekdays.next(friday.minusSeconds(1), saoPaulo))
        assertEquals(Instant.parse("2026-12-21T10:30:00Z"), weekdays.next(friday, saoPaulo))
        assertNull(weekdays.copy(enabled = false).next(friday, saoPaulo))
        assertNull(weekdays.copy(trigger = RoutineTrigger.BOOT).next(friday, saoPaulo))
    }

    @Test fun weatherConditionsUseProviderCodesAndTemperature() {
        assertTrue(RoutineWeather.RAIN.matches(61, 20))
        assertFalse(RoutineWeather.RAIN.matches(71, 2))
        assertTrue(RoutineWeather.CLEAR.matches(0, 22))
        assertFalse(RoutineWeather.CLEAR.matches(3, 22))
        assertTrue(RoutineWeather.HOT.matches(2, 30))
        assertFalse(RoutineWeather.HOT.matches(2, 29))
    }
}
