package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class RoomLightTest {
    /** Seconds until the brightness changes with this light, or -1 if it does not in a minute. */
    private fun RoomLight.under(lux: Float, from: Long): Int {
        read(lux)
        for (s in 0..60) if (settle(from + s * 1000L)) return s
        return -1
    }

    @Test fun moreLightNeverDims() {
        val levels = (0..2000).map { roomPercent(it.toFloat()) }
        assertTrue(levels.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(6, levels.first())
        assertEquals(100, levels.last())
        assertEquals(6, roomPercent(-1f))
        // A dark bedroom, a lamp, a room by day, and a window.
        assertTrue(roomPercent(1f) in 6..8 && roomPercent(8f) in 13..18 && roomPercent(28f) in 44..50 && roomPercent(200f) in 85..95)
    }
    @Test fun theFirstReadingCountsAtOnce() {
        val room = RoomLight()
        assertFalse(room.settle(0))
        assertEquals(-1, room.percent)
        assertEquals(0, room.under(30f, 1000))
        assertEquals(50, room.percent)
    }
    @Test fun aLampLightsItSoonAndItDimsSlowly() {
        val room = RoomLight()
        room.under(1f, 1000)
        assertEquals(1, room.under(60f, 10_000))
        assertEquals(70, room.percent)
        assertEquals(4, room.under(1f, 100_000))
        assertEquals(7, room.percent)
    }
    @Test fun aShadowThatPassesChangesNothing() {
        val room = RoomLight()
        room.under(60f, 1000)
        room.read(5f)
        assertFalse(room.settle(10_000)); assertFalse(room.settle(12_000))
        room.read(60f)
        assertFalse(room.settle(13_000))
        // And the next one starts to count again.
        room.read(5f)
        assertFalse(room.settle(14_500)); assertFalse(room.settle(16_000))
        assertEquals(70, room.percent)
    }
    @Test fun smallChangesAreLeftAlone() {
        val room = RoomLight()
        room.under(30f, 1000)
        assertEquals(-1, room.under(34f, 10_000))
        assertEquals(-1, room.under(27f, 100_000))
        assertEquals(50, room.percent)
    }
}
