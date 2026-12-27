package com.nizamkhadijah.laundrymanagement.data.registration

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestContract

sealed interface QrBitmapEncodeResult {
    data class Success(val bitmap: Bitmap) : QrBitmapEncodeResult
    data class Failure(val message: String, val cause: Throwable? = null) : QrBitmapEncodeResult
}

/**
 * Offline local QR code bitmap generator powered by ZXing Core.
 * Requires no internet connection and no camera permission.
 */
object QrBitmapEncoder {
    const val DEFAULT_SIZE_PX = 768
    private const val MIN_SIZE_PX = 128
    private const val MAX_SIZE_PX = 2048
    private const val QUIET_ZONE_MODULES = 4

    fun encodeToBitmap(
        wirePayload: String,
        sizePx: Int = DEFAULT_SIZE_PX,
        writer: QRCodeWriter = QRCodeWriter(),
        matrixEncoder: (String, BarcodeFormat, Int, Int, Map<EncodeHintType, Any>) -> BitMatrix =
            { contents, format, width, height, hints ->
                writer.encode(contents, format, width, height, hints)
            }
    ): QrBitmapEncodeResult {
        if (wirePayload.isBlank()) {
            return QrBitmapEncodeResult.Failure("Payload QR kosong.")
        }
        val payloadBytes = wirePayload.toByteArray(Charsets.UTF_8).size
        if (payloadBytes > TenantQrRequestContract.MAX_WIRE_BYTES) {
            return QrBitmapEncodeResult.Failure(
                "Ukuran payload QR ($payloadBytes byte) melebihi batas maksimum ${TenantQrRequestContract.MAX_WIRE_BYTES} byte."
            )
        }
        if (sizePx !in MIN_SIZE_PX..MAX_SIZE_PX) {
            return QrBitmapEncodeResult.Failure(
                "Ukuran bitmap QR harus berada pada rentang ${MIN_SIZE_PX}..${MAX_SIZE_PX} px."
            )
        }

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to QUIET_ZONE_MODULES
        )

        return try {
            val matrix = matrixEncoder(wirePayload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            QrBitmapEncodeResult.Success(bitmap)
        } catch (e: WriterException) {
            QrBitmapEncodeResult.Failure(
                message = "Gagal mengenkode QR Code: ${e.message ?: "kesalahan encoder"}",
                cause = e
            )
        } catch (e: IllegalArgumentException) {
            QrBitmapEncodeResult.Failure(
                message = "Input QR Code tidak valid: ${e.message ?: "argumen ditolak"}",
                cause = e
            )
        }
    }
}
