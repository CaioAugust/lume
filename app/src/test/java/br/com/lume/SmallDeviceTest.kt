package br.com.lume

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallDeviceTest {
    @Test fun littleMemoryMeansFewerFrames() {
        assertTrue(isSmall("MemTotal:         996352 kB"))
        assertFalse(isSmall("MemTotal:        3912044 kB"))
        assertFalse(isSmall("outra coisa"))
    }
}
