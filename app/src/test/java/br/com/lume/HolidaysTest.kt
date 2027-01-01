package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HolidaysTest {
    private fun on(day: String, country: String = "BR") = holidayOn(LocalDate.parse(day), country)
    @Test fun movableFeasts() {
        assertEquals(LocalDate.of(2026, 4, 5), easter(2026)); assertEquals(LocalDate.of(2027, 3, 28), easter(2027)); assertEquals(LocalDate.of(2030, 4, 21), easter(2030))
        assertEquals(LocalDate.of(2026, 4, 12), orthodoxEaster(2026)); assertEquals(LocalDate.of(2027, 5, 2), orthodoxEaster(2027)); assertEquals(LocalDate.of(2030, 4, 28), orthodoxEaster(2030))
        assertEquals("Carnaval", on("2027-02-09")!!.name); assertNotEquals("Carnaval", on("2027-02-10")?.name)
        assertEquals("Corpus Christi", on("2026-06-04")!!.name); assertEquals("Dia das Mães", on("2026-05-10")!!.name)
        assertEquals("Dia dos Pais", on("2026-08-09")!!.name); assertEquals("Ação de Graças", on("2026-11-26", "US")!!.name)
        assertEquals("Ano-Novo Lunar", on("2028-01-26", "CN")!!.name); assertEquals("Midsommar", on("2026-06-19", "SE")!!.name)
    }
    @Test fun todayIsChristmas() {
        assertEquals(Festa.NATAL, on("2026-12-25")!!.theme); assertEquals("Feliz Natal!", on("2026-12-25")!!.greeting)
        assertEquals("Boas festas!", on("2026-12-20")!!.greeting); assertEquals("Feliz 2027!", on("2026-12-31")!!.greeting)
        assertEquals("Feliz 2027!", on("2027-01-01")!!.greeting)
    }
    @Test fun brazilOnlyHasItsOwnDates() {
        assertEquals("Dia dos Namorados", on("2026-06-12")!!.name); assertEquals("Dia das Crianças", on("2026-10-12")!!.name); assertEquals("Finados", on("2026-11-02")!!.name)
        assertEquals("Tempo de festa junina", on("2026-06-17")!!.greeting); assertEquals("Halloween", on("2026-10-31")!!.name)
        for (day in listOf("2026-02-14" to "Dia de São Valentim", "2026-02-18" to "Ano-Novo Lunar", "2026-03-20" to "Eid al-Fitr", "2026-07-14" to "Festa nacional", "2026-11-26" to "Ação de Graças", "2026-12-06" to "Hanukkah"))
            assertNotEquals(day.second, on(day.first)?.name)
        assertNull(on("2026-07-04")); assertNull(on("2026-07-14")); assertNull(on("2026-11-26"))
    }
    @Test fun eachCountryHasItsDates() {
        assertEquals("FR", on("2026-07-14", "FR")!!.country); assertEquals("Dia de São Valentim", on("2026-02-14", "US")!!.name); assertNull(on("2026-09-07", "PT"))
        assertEquals("Dia do Trabalho", on("2026-09-07", "US")!!.name); assertNull(on("2026-05-01", "US")); assertEquals("Dia do Trabalho", on("2026-05-01", "PT")!!.name)
        assertEquals("Dia das Mães", on("2026-05-03", "PT")!!.name); assertEquals("Dia dos Pais", on("2026-03-19", "PT")!!.name); assertEquals("São João", on("2026-06-24", "PT")!!.name)
        assertEquals("Páscoa", on("2026-04-12", "GR")!!.name); assertNull(on("2026-04-05", "GR")); assertNull(on("2026-12-25", "SA")); assertEquals("Diwali", on("2026-11-08", "IN")!!.name)
        assertEquals(setOf("Tanabata"), setOf(on("2026-07-07", "JP")!!.name)); assertNull(on("2026-07-07"))
    }
    @Test fun everyDateIsComplete() {
        for (year in 2026..2036) for (day in holidays(year)) {
            assertTrue(day.name, day.places.removePrefix("!").split(' ').all { it.isEmpty() || it in countries })
            assertTrue(day.name, day.greeting.isNotBlank() && !day.to.isBefore(day.from))
        }
        assertTrue(countries.keys.all { code -> holidays(2026).any { code in it.places && !it.places.startsWith('!') } })
        assertEquals(Festa.entries.toSet(), festiveCalendar(LocalDate.of(2026, 12, 25)).map { it.theme }.toSet())
        val brazil = festiveCalendar(LocalDate.of(2026, 12, 25), "BR").map { it.theme }.toSet()
        assertEquals(17, brazil.size); assertFalse(Festa.HANUKA in brazil)
    }
    @Test fun theChosenCountryWins() { assertEquals("JP", festiveCountry("JP")); assertTrue(festiveCountry("ZZ") in countries); assertTrue(festiveCountry(null) in countries) }
}
