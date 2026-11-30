package com.ophoto.ui.filter

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.nio.charset.StandardCharsets

/**
 * Standards-compliant offline QR recipe codec (ZXing, UTF-8, error correction M).
 * The QR can be read by a normal scanner; importing the decoded OPHOTO1 payload remains in FilterImporter.
 */
object QrRecipeCodec {

    const val MATRIX_SIZE = 25

    fun encodeVisualMatrix(shareCode: String): Array<BooleanArray> {
        require(shareCode.toByteArray(StandardCharsets.UTF_8).size <= 1024) { "Share code is too long" }
        val qr = QRCodeWriter().encode(
            shareCode,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 0,
            ),
        )
        return Array(qr.height) { y -> BooleanArray(qr.width) { x -> qr.get(x, y) } }
    }

    private fun isReservedModule(x: Int, y: Int): Boolean {
        if (x < 8 && y < 8) return true
        if (x >= MATRIX_SIZE - 8 && y < 8) return true
        if (x < 8 && y >= MATRIX_SIZE - 8) return true
        if (x == 6 || y == 6) return true
        return false
    }

    private fun drawFinderPattern(grid: Array<BooleanArray>, startX: Int, startY: Int) {
        for (dy in 0..6) {
            for (dx in 0..6) {
                val outer = dx == 0 || dx == 6 || dy == 0 || dy == 6
                val inner = dx in 2..4 && dy in 2..4
                grid[startY + dy][startX + dx] = outer || inner
            }
        }
    }
}
