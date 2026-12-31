package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.account.QrAnswered
import com.vuhpquang.zentask.account.QrOpened
import com.vuhpquang.zentask.android.ui.LetIn
import com.vuhpquang.zentask.sync.QrAsk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** What the phone says about a device that wants in: nothing but a server's yes ever reads as signed in. */
class LetInTest {
    private val ask = QrAsk("id", "MacBook", "ZenTask for Mac", "mac", "Da Lat", sameNetwork = true, at = 0, expiresIn = 60_000, numbers = listOf(83, 47, 12))

    @Test fun onlyTheServersYesIsDone() {
        assertEquals(LetIn.Done(ask), LetIn.after(QrAnswered.DONE, ask))
        for (a in QrAnswered.entries - QrAnswered.DONE) assertEquals(false, LetIn.after(a, ask).let { it is LetIn.Done || (it as? LetIn.Ended)?.good == true }, "$a")
        for (o in listOf(QrOpened.Gone, QrOpened.Used, QrOpened.Failed("x"))) assertEquals(false, assertIs<LetIn.Ended>(LetIn.of(o)).good)
    }

    @Test fun aWrongNumberIsTheEndButALostAnswerIsNot() {
        assertEquals(LetIn.Ended("Not signed in", "The number didn't match. Nobody got in."), LetIn.after(QrAnswered.WRONG_NUMBER, ask))
        val still = assertIs<LetIn.Ask>(LetIn.after(QrAnswered.FAILED, ask))
        assertEquals(ask, still.ask)
        assertNotNull(still.problem)
    }

    @Test fun anotherTryOnlyWhereItCanHelp() {
        assertEquals(true, assertIs<LetIn.Ended>(LetIn.of(QrOpened.Failed("No connection to the server"))).again)
        assertEquals(false, assertIs<LetIn.Ended>(LetIn.of(QrOpened.Used)).again)
        assertEquals(LetIn.Password, LetIn.of(QrOpened.PasswordNeeded))
    }

    /** Usage events never carry the code. */
    @Test fun thePageIsCountedWithoutItsCode() = assertEquals("qr_sign_in", pageFeature(LET_IN_PAGE + "H4TN9WKC"))
}
