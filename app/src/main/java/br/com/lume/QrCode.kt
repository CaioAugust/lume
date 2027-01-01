package br.com.lume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))

// Dark modules on white, aligned to whole pixels so the code stays sharp on the 960 × 480 panel.
class QrCode(context: Context, text: String, about: String = "QR code de pareamento do Lume Companion App") : View(context) {
    private val matrix = qrMatrix(text)
    private val ink = Paint().apply { color = Color.BLACK }
    init {
        contentDescription = about
        setBackgroundColor(Color.WHITE)
    }
    override fun onDraw(c: Canvas) {
        val quiet = 1 // The white card around the view completes the quiet zone.
        val cell = minOf(width, height) / (matrix.width + 2 * quiet)
        if (cell < 1) return
        val left = (width - cell * matrix.width) / 2f
        val top = (height - cell * matrix.height) / 2f
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) c.drawRect(left + x * cell, top + y * cell, left + (x + 1) * cell, top + (y + 1) * cell, ink)
        }
    }
}
