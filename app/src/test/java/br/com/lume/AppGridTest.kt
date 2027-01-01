package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGridTest {
    @Test fun noHolesWithAnyNumberOfApps() {
        for (count in 3..14) for (talker in -1 until count) {
            val spots = appGrid(count, listOf(talker))
            assertEquals(count, spots.size)
            val rows = spots.groupBy { it.row }
            assertEquals("$count apps", setOf(0, 1), rows.keys)
            for (row in rows.values) {
                var x = 24
                for (spot in row) { assertEquals("$count apps, $talker", x, spot.x); x += spot.w; assertTrue(spot.w - 2 * spot.inset >= 112) }
                assertEquals("$count apps, $talker", 24 + 912 / ((count + 1) / 2) * ((count + 1) / 2), x)
            }
        }
    }
    @Test fun theOddPlaceGoesToWhoHasSomethingToSay() {
        assertEquals(listOf(10), appGrid(11, listOf(10)).withIndex().filter { it.value.wide }.map { it.index })
        assertTrue(appGrid(12, listOf(10)).none { it.wide })
    }
}
