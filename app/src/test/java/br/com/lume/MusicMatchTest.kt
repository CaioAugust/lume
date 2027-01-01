package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicMatchTest {
    private fun song(id: Int, title: String, artist: String, album: String = "") = MusicTrack("$id", title, artist, album, 1000)
    private val songs = listOf(song(1, "Manhã de Sol", "Banda Azul", "Janelas"), song(2, "Sol", "Ana Lima"),
        song(3, "Chuva", "Banda Azul", "Janelas"), song(4, "O Sol e a Lua", "Duo do Mar"))

    @Test fun titles() {
        assertEquals(listOf("2", "1", "4"), songs.matching("sol").map { it.id })
        assertEquals(listOf("1"), songs.matching("manha de sol").map { it.id })
    }
    @Test fun artistsAndAlbums() {
        assertEquals(listOf("1", "3"), songs.matching("Banda Azul").map { it.id })
        assertEquals(listOf("3"), songs.matching("chuva da banda azul").map { it.id })
        assertEquals(listOf("1", "3"), songs.matching("janelas").map { it.id })
    }
    @Test fun nothing() {
        assertEquals(emptyList<MusicTrack>(), songs.matching("de"))
        assertEquals(emptyList<MusicTrack>(), songs.matching("samba"))
    }
    @Test fun onlyFilesOfTheDeviceAreKept() {
        assertEquals(true, songs[0].own)
        assertEquals(false, MusicTrack("app:x", "a", "b", "", 0).own)
    }
}
