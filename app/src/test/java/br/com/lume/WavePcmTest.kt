package br.com.lume

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavePcmTest {
    private fun wav(rate: Int, channels: Int, samples: ShortArray) = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort())
        putInt(rate).putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16).put("data".toByteArray()).putInt(samples.size * 2)
        samples.forEach { putShort(it) }
    }.array()
    private fun samples(pcm: ByteArray) = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).let { b -> List(pcm.size / 2) { b.getShort().toInt() } }

    @Test fun keepsOrResamples() {
        assertEquals(listOf(10, 20, 30), samples(wavePcm(wav(24000, 1, shortArrayOf(10, 20, 30)), 24000)))
        assertEquals(listOf(0, 50, 100, 100), samples(wavePcm(wav(12000, 1, shortArrayOf(0, 100)), 24000)))
        assertEquals(listOf(1, 2), samples(wavePcm(wav(24000, 2, shortArrayOf(1, 9, 2, 9)), 24000)))
        assertEquals(0, wavePcm(ByteArray(12), 24000).size)
    }
}
