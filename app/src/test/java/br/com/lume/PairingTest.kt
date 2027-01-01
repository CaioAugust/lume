package br.com.lume

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingTest {
    private val pin = "D7D6D3DADCA21B7119601ADB1890B881524668312EAF6384F30656859D2F1CF1"

    @Test fun linkRoundTrip() {
        assertEquals("192.168.0.10" to pin, parsePairing(pairingLink("192.168.0.10", pin)))
        assertEquals("10.0.2.16" to pin, parsePairing(" " + pairingLink("10.0.2.16", pin) + "\n"))
    }
    @Test fun rejectsOtherCodes() {
        for (text in listOf("https://example.com", "lume://pair?ip=192.168.0.10&pin=D7D6D3DADCA2",
            "lume://pair?ip=192.168.0.10&pin=${pin.lowercase()}", "lume://pair?ip=host.local&pin=$pin",
            "lume://pair?ip=192.168.0.10&pin=$pin&extra=1")) assertNull(text, parsePairing(text))
    }
    // The longest local address must still read back from the code drawn on the Lume Device.
    @Test fun qrReadsBack() {
        val text = pairingLink("192.168.100.200", pin)
        val matrix = qrMatrix(text)
        val scale = 4
        val quiet = 4 * scale
        val size = matrix.width * scale + 2 * quiet
        val pixels = IntArray(size * size) { -1 }
        for (y in 0 until matrix.height * scale) for (x in 0 until matrix.width * scale)
            if (matrix[x / scale, y / scale]) pixels[(y + quiet) * size + x + quiet] = 0xff000000.toInt()
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels)))
        assertEquals(text, QRCodeReader().decode(bitmap).text)
        assertEquals(41, matrix.width)
    }
}
