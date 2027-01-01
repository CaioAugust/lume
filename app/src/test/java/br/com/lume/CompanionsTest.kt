package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class CompanionsTest {
    @Test fun upToFiveOfAnyKind() {
        var list = Companions()
        for (i in 1..7) list = list.with("h$i", if (i % 2 == 0) "Mac" else "Galaxy")
        assertEquals(listOf("Galaxy", "Mac", "Galaxy 2", "Mac 2", "Galaxy 3"), list.all.map { it.name })
        assertTrue(list.full)
        assertFalse("h6" in list)
        val fewer = list.without("h3")
        assertFalse(fewer.full)
        assertEquals("Galaxy 2", fewer.with("h8", "Galaxy").all.last().name)
    }
    @Test fun survivesSaving() {
        val list = Companions().with("a", "Mac").with("b", "Celular \"da sala\"")
        assertEquals(list, Companions.read(list.save()))
        assertEquals(Companions(), Companions.read("quebrado"))
        assertEquals(Companions(), Companions.read(null))
    }
    @Test fun knowsOlderApps() {
        assertEquals("Mac", Companions.nameOf("mac", ""))
        assertEquals("Celular", Companions.nameOf("", ""))
        assertEquals("Pixel 9", Companions.nameOf("android", " Pixel\n 9 ".replace("\n", "")))
    }
}
