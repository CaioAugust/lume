package br.com.lume

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test fun presetsAreLegibleAndListed() {
        assertEquals(colors.size, colorNames.size)
        assertEquals(colors.indices.toSet(), colorOrder.toSet())
        assertEquals(colors.size, colors.toSet().size)
        for (color in colors) assertEquals(hex(color), color, legible(color))
        for (i in colors.indices) assertEquals(i, nearestPreset(colors[i]))
    }
    @Test fun customColorsStayLegible() {
        for (hue in 0..360 step 15) for (step in 0..10) {
            val color = themeColor(hue.toFloat(), step / 10f)
            assertTrue("$hue $step ${hex(color)}", luminance(color) >= MIN_LUMINANCE)
            assertEquals(0xff, color ushr 24)
        }
        assertEquals("#ffffff", hex(themeColor(200f, 0f)))
        // Pure red is too dark for the theme: it is lifted toward white but stays red.
        val red = themeColor(0f, 1f)
        assertEquals(255, red shr 16 and 255)
        assertEquals(red shr 8 and 255, red and 255)
        assertTrue((red shr 8 and 255) in 1..200)
    }
    @Test fun pickerRoundTrip() {
        // The custom picker keeps full brightness: presets with a 255 channel are reproducible.
        for (color in colors.filter { c -> listOf(0, 8, 16).any { c shr it and 255 == 255 } }) {
            val (hue, vivid) = hueAndVivid(color)
            val again = themeColor(hue, vivid)
            for (shift in listOf(0, 8, 16))
                assertTrue(hex(color) + " " + hex(again), kotlin.math.abs((color shr shift and 255) - (again shr shift and 255)) <= 1)
        }
    }
    // The launcher draws these on every start. Regenerate with npm run build in tools/avatar.
    @Test fun openBotMascotsHaveStills() {
        val assets = File("../common/src/main/assets")
        for (bot in bots.drop(1)) {
            val path = "bots/${bot.id}.png"
            assertTrue(path, assets.resolve(path).isFile)
        }
        for (retired in listOf("glass", "fluffy")) assertTrue(!assets.resolve("bots/$retired").exists())
        // The mascot that was the last of the list is gone: whoever used it gets Lume.
        assertTrue(mascotOrLume(28) == 0 && mascotOrLume(-1) == 0 && mascotOrLume(27) == 27)
        assertTrue(gallery.sorted() == bots.indices.toList())
    }
}
