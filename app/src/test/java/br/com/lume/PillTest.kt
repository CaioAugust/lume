package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class PillTest {
    @Test fun springsArriveAndRest() {
        for (motion in Motion.entries) {
            val spring = Spring(72f)
            spring.go(720f, 0, motion)
            var top = 0f
            for (t in 0L..1200L step 16) { spring.sample(t); top = maxOf(top, spring.x) }
            assertEquals(720f, spring.x, 0f)
            assertFalse(spring.moving)
            if (motion == Motion.OPEN) assertTrue("overshoot $top", top in 725f..760f) else assertTrue("$motion $top", top <= 720.5f)
        }
    }
    @Test fun interruptedSpringsKeepPositionAndSpeed() {
        val spring = Spring(0f)
        spring.go(100f, 0, Motion.OPEN)
        spring.sample(100)
        val before = spring.x
        spring.sample(108)
        val speed = spring.x - before
        spring.go(0f, 108, Motion.CLOSE)
        assertEquals(before + speed, spring.x, .01f)
        spring.sample(110)
        assertTrue("still going up", spring.x > before + speed)
        spring.sample(2000)
        assertEquals(0f, spring.x, 0f)
    }
    @Test fun aFingerHoldsTheSpringUntilItIsReleased() {
        val spring = Spring(240f)
        spring.hold(200f)
        spring.sample(500)
        assertEquals(200f, spring.x, 0f)
        spring.go(240f, 500, Motion.OPEN)
        assertTrue(spring.moving)
        // The same target again does not start over.
        spring.sample(600)
        val x = spring.x
        spring.go(240f, 600, Motion.OPEN)
        assertEquals(x, spring.x, 0f)
    }
    @Test fun theMostUrgentActivityLeads() {
        val music = Live("music", LiveKind.MUSIC)
        val eggs = Live("timer:a", LiveKind.TIMER)
        val pasta = Live("timer:b", LiveKind.TIMER)
        val watch = Live("watch", LiveKind.WATCH)
        val alarm = Live("alarm:c", LiveKind.ALARM)
        assertEquals(listOf(music, eggs, pasta, watch, alarm), liveOrder(listOf(alarm, eggs, music, pasta, watch), null))
        assertEquals(alarm, liveOrder(listOf(alarm, eggs, music), "alarm:c").first())
        val soon = pasta.copy(soon = true)
        assertEquals(listOf(soon, alarm, music, eggs), liveOrder(listOf(alarm, eggs, music, soon), "alarm:c"))
        assertTrue(liveOrder(emptyList(), "music").isEmpty())
    }
    @Test fun timeLeftIsShort() {
        assertEquals("08:42", span(522_000))
        assertEquals("00:01", span(1))
        assertEquals("00:00", span(-50))
        assertEquals("1:01:01", span(3_661_000))
        assertEquals("8:42", shortSpan(522_000))
        assertEquals("2h05", shortSpan(7_500_000))
        assertEquals(60_000L, Entry(Kind.TIMER, "Ovos", 0, paused = 60_000).left(5))
        assertEquals(0L, Entry(Kind.TIMER, "Ovos", 10).left(5000))
    }
    @Test fun windowsStayLongEnoughToRead() {
        val long = Notice.Message("Lume", "x".repeat(200), 0)
        assertTrue(windowHold(long, null, false) in 9000L..20000L)
        assertEquals(4500L, windowHold(Notice.Message("Hoje", "19:04", 0), null, false))
        assertEquals(7000L, windowHold(Notice.Message("Tente de novo", "Não entendi", 0, miss = true), null, false))
        for (card in listOf(Notice.Weather, Notice.Watch, Notice.Open("music"), Notice.Volume(50, 8, 15), long))
            assertTrue(windowHold(card, null, true) >= 30000L)
    }
}
