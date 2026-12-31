package com.vuhpquang.zentask.account

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The squares of a QR code, without the white margin around it (the Mac draws its own with Core Image). */
class QrModules private constructor(val size: Int, private val dark: BooleanArray) {
    fun dark(x: Int, y: Int): Boolean = dark[y * size + x]

    companion object {
        /** [small]: fewer, bigger squares for a watch, with less room for dirt on the picture. */
        fun of(text: String, small: Boolean = false): QrModules {
            val hints = mapOf(EncodeHintType.ERROR_CORRECTION to if (small) ErrorCorrectionLevel.L else ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0)
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
            return QrModules(m.width, BooleanArray(m.width * m.width) { m.get(it % m.width, it / m.width) })
        }
    }
}
