package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class AgendaTest {
    private val base = ZonedDateTime.parse("2026-12-31T22:04:12-03:00[America/Sao_Paulo]")
    @Test fun timer() {
        assertEquals(3900000L, parseDuration("1 hora e 5 min"))
        assertEquals(10000L, command("Timer de 10 segundos", base)!!.due - base.toInstant().toEpochMilli())
        assertEquals("00:01:00", duration(59650))
        assertEquals("00:00:00", duration(-1))
        assertNull(command("Timer de 0 minutos"))
        assertNull(command("timer 5"))
        assertNull(command("Timer de 2 minutos e cancele"))
    }
    @Test fun nextDay() {
        val expected = base.plusDays(1).withHour(7).withMinute(30).withSecond(0).toInstant().toEpochMilli()
        assertEquals(expected, command("Alarme 07:30", base)!!.due)
        assertEquals(expected, command("Me acorde amanhã às 7h30", base)!!.due)
        assertNull(command("Alarme 24:02", base))
        assertNull(command("alarme 22:60", base))
    }
    @Test fun reminder() {
        val r = command("Me lembre de ligar para João às 23:10", base)!!
        assertEquals("ligar para João", r.title)
        assertEquals(Kind.REMINDER, r.kind)
        assertEquals(base.withHour(23).withMinute(10).withSecond(0).toInstant().toEpochMilli(), r.due)
        val later = command("Lembrete de regar as plantas em 2 horas", base)!!
        assertEquals("regar as plantas", later.title)
        assertEquals(base.plusHours(2).toInstant().toEpochMilli(), later.due)
    }
    @Test fun dailyAlarmKeepsTime() {
        val first = base.minusDays(2).withSecond(0)
        val alarm = Entry(Kind.ALARM, "Acordar", first.toInstant().toEpochMilli(), daily = true)
        assertEquals(base.plusDays(1).withSecond(0).toInstant().toEpochMilli(), alarm.nextDay(base).due)
    }
    @Test fun list() {
        assertEquals("Café", command("Compras Café")!!.title)
        assertEquals(Kind.TASK, command("tarefa passear")!!.kind)
        assertNull(command("Quanto custa café?"))
        assertNull(command("como criar um timer de 10 minutos?"))
    }
}
