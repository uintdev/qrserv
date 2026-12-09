package dev.uint.qrserv.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** One pixel per module, with no margin. */
fun qrBitmap(data: String): Bitmap = render(encode(data), margin = 0, scale = 1)

/** With a quiet zone, scaled to about [height] pixels and centered on a canvas [widthRatio] times as wide. */
fun paddedQrBitmap(data: String, height: Int, widthRatio: Int = 1): Bitmap {
    val matrix = encode(data)
    return render(matrix, margin = QUIET_ZONE, scale = maxOf(1, height / (matrix.width + 2 * QUIET_ZONE)), widthRatio)
}

private fun encode(data: String) = QRCodeWriter().encode(
    data,
    BarcodeFormat.QR_CODE,
    0,
    0,
    mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0),
)

private fun render(matrix: BitMatrix, margin: Int, scale: Int, widthRatio: Int = 1): Bitmap {
    val height = (matrix.width + 2 * margin) * scale
    val width = height * widthRatio
    val left = (width - height) / 2
    val pixels = IntArray(width * height) { i ->
        val x = (i % width - left).floorDiv(scale) - margin
        val y = (i / width) / scale - margin
        val dark = x in 0 until matrix.width && y in 0 until matrix.height && matrix[x, y]
        if (dark) Color.BLACK else Color.WHITE
    }
    return createBitmap(width, height, Bitmap.Config.RGB_565).apply { setPixels(pixels, 0, width, 0, 0, width, height) }
}

private const val QUIET_ZONE = 4
