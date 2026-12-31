package com.vuhpquang.zentask.account

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import com.vuhpquang.zentask.ZenTaskCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QrModulesTest {
    private val link = QrLink.of(ZenTaskCore.DEFAULT_SERVER, "H4TN9WKC")

    @Test fun whatIsDrawnCanBeRead() {
        for (small in listOf(false, true)) {
            val m = QrModules.of(link, small)
            val bits = BitMatrix(m.size).apply { for (y in 0 until m.size) for (x in 0 until m.size) if (m.dark(x, y)) set(x, y) }
            assertEquals(link, Decoder().decode(bits).text)
        }
    }

    @Test fun theWatchGetsBiggerSquares() {
        assertTrue(QrModules.of(link, small = true).size < QrModules.of(link).size)
    }
}
