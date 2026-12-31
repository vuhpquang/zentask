package com.vuhpquang.zentask.server

import com.vuhpquang.zentask.server.auth.QrRequests
import com.vuhpquang.zentask.server.auth.Tokens
import com.vuhpquang.zentask.server.store.ServerDb
import com.vuhpquang.zentask.sync.MADE_BY_PASSWORD
import com.vuhpquang.zentask.sync.MADE_BY_QR
import com.vuhpquang.zentask.sync.QrAsk
import com.vuhpquang.zentask.sync.QrCreated
import com.vuhpquang.zentask.sync.QrRequest
import com.vuhpquang.zentask.sync.QrState
import com.vuhpquang.zentask.sync.QrStatus
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules of the QR sign-in (hub spec 2026-12-31, section 3), with a clock of its own. */
class QrRequestsTest {
    private var now = 1_000_000_000_000L
    private val dir = Files.createTempDirectory("zentask-qr")
    private val db = ServerDb(dir.resolve("zentask.db")) { now }
    private val qr = QrRequests(db) { now }
    private val phone = db.createDevice("Pixel 9", "h-phone")
    private val other = db.createDevice("Pixel 7", "h-other")

    @AfterTest fun close() = db.close()

    private fun ask(network: String = "home", name: String = "MacBook"): QrCreated =
        assertIs<QrRequests.Asked.Created>(qr.ask(QrRequest(name, "ZenTask for Mac", "mac"), network, "Da Lat")).created

    private fun poll(c: QrCreated): QrStatus {
        now += 2_000
        return assertIs<QrRequests.Polled.Status>(qr.poll(c.id, c.secret)).status
    }

    private fun open(c: QrCreated, by: String = phone, network: String = "home"): QrAsk = assertIs<QrRequests.Opened.Ask>(qr.open(c.code, by, network)).ask

    /** The new device reads its number, the phone picks it. */
    private fun approve(c: QrCreated, by: String = phone) {
        val ask = open(c, by)
        assertEquals(QrRequests.Answered.DONE, qr.answer(ask.id, by, allow = true, number = poll(c).number))
    }

    @Test fun wholeFlowGivesOneSessionOnce() {
        val c = ask()
        assertEquals(QrState.WAITING, poll(c).state)
        assertNull(poll(c).number, "no number before the scan")
        val ask = open(c)
        assertEquals(listOf("MacBook", "ZenTask for Mac", "Da Lat"), listOf(ask.name, ask.app, ask.place))
        assertTrue(ask.sameNetwork)
        val seen = poll(c)
        assertEquals(QrState.SEEN, seen.state)
        assertTrue(seen.number in ask.numbers && ask.numbers.toSet().size == 3 && ask.numbers.all { it in 10..99 })
        assertEquals(QrRequests.Answered.DONE, qr.answer(ask.id, phone, true, seen.number))
        assertEquals(2, db.listDevices().size, "no session before it is collected")
        val done = poll(c)
        assertEquals(QrState.APPROVED, done.state)
        assertEquals(c.id, done.deviceId, "the request's id is the device's")
        val device = assertNotNull(db.deviceByTokenHash(Tokens.hash(done.token!!)))
        assertEquals(listOf(c.id, "full", MADE_BY_QR, phone, "Da Lat", "mac"), listOf(device.id, device.scope, device.madeBy, device.approvedBy, device.place, device.platform))
        now += 2_000
        assertIs<QrRequests.Polled.Unknown>(qr.poll(c.id, c.secret), "a second collect gets nothing")
        assertEquals(3, db.listDevices().size)
    }

    @Test fun openingNeverSignsIn() {
        val c = ask()
        open(c)
        repeat(5) { assertNull(poll(c).token) }
        assertEquals(2, db.listDevices().size)
    }

    @Test fun oneWrongNumberRefuses() {
        val c = ask()
        val ask = open(c)
        val right = poll(c).number!!
        assertEquals(QrRequests.Answered.WRONG_NUMBER, qr.answer(ask.id, phone, true, ask.numbers.first { it != right }))
        assertEquals(QrRequests.Answered.GONE, qr.answer(ask.id, phone, true, right), "no second try")
        assertEquals(QrState.REFUSED, poll(c).state)
    }

    @Test fun missingNumberRefuses() {
        val c = ask()
        assertEquals(QrRequests.Answered.WRONG_NUMBER, qr.answer(open(c).id, phone, true, null))
    }

    @Test fun refusedOnThePhone() {
        val c = ask()
        assertEquals(QrRequests.Answered.DONE, qr.answer(open(c).id, phone, false, null))
        assertEquals(QrState.REFUSED, poll(c).state)
        assertIs<QrRequests.Opened.Used>(qr.open(c.code, phone, "home"))
    }

    @Test fun expiresAfterTwoMinutesAlsoWhenSeen() {
        val waiting = ask(); val seen = ask()
        val ask = open(seen)
        now += QrRequests.LIFE_MS - 1
        assertEquals(QrState.WAITING, assertIs<QrRequests.Polled.Status>(qr.poll(waiting.id, waiting.secret)).status.state)
        now += 1
        assertIs<QrRequests.Opened.Gone>(qr.open(waiting.code, phone, "home"))
        assertEquals(QrRequests.Answered.GONE, qr.answer(ask.id, phone, true, ask.numbers[0]))
        assertEquals(QrState.EXPIRED, poll(waiting).state)
        assertEquals(QrState.EXPIRED, poll(seen).state)
        now += 5 * 60_000
        assertIs<QrRequests.Polled.Unknown>(qr.poll(waiting.id, waiting.secret), "forgotten in the end")
    }

    @Test fun approvedButNotCollectedIsDropped() {
        val c = ask()
        approve(c)
        now += QrRequests.COLLECT_MS
        assertEquals(QrState.EXPIRED, poll(c).state)
        assertEquals(2, db.listDevices().size)
    }

    @Test fun aSecondPhoneIsTooLate() {
        val c = ask()
        val first = open(c)
        assertIs<QrRequests.Opened.Used>(qr.open(c.code, other, "home"))
        assertEquals(QrRequests.Answered.GONE, qr.answer(first.id, other, true, poll(c).number), "nor can it answer")
        assertEquals(first.numbers, open(c).numbers, "the same phone can look again")
    }

    @Test fun aDeviceLetInByQrCantLetOthersInUntilThePasswordWasTyped() {
        val c = ask()
        approve(c)
        val mac = poll(c).deviceId!!
        val next = ask()
        assertIs<QrRequests.Opened.PasswordNeeded>(qr.open(next.code, mac, "home"))
        assertIs<QrRequests.Opened.PasswordNeeded>(qr.open("23456789", mac, "home"), "and it doesn't learn which codes exist")
        assertEquals(QrState.WAITING, poll(next).state)
        db.passwordTyped(mac)
        assertEquals(MADE_BY_PASSWORD, db.device(mac)!!.madeBy)
        assertEquals(phone, db.device(mac)!!.approvedBy, "who let it in stays known")
        approve(next, by = mac)
        assertEquals(QrState.APPROVED, poll(next).state)
    }

    @Test fun phoneSignedOutBeforeTheSessionIsCollected() {
        val c = ask()
        approve(c)
        db.revoke(phone)
        assertEquals(QrState.REFUSED, poll(c).state)
        assertEquals(listOf(other), db.listDevices().map { it.id })
    }

    @Test fun signItOutBeforeItWasCollected() {
        val c = ask()
        approve(c)
        assertTrue(qr.drop(c.id))
        assertEquals(QrState.REFUSED, poll(c).state)
        assertEquals(false, qr.drop(c.id))
        assertEquals(false, qr.drop(ask().id), "only one that was approved")
    }

    @Test fun switchedOff() {
        val waiting = ask(); val seen = ask(); val approved = ask()
        val ask = open(seen)
        approve(approved)
        qr.on = false
        assertIs<QrRequests.Asked.Off>(qr.ask(QrRequest("Mac", "ZenTask"), "home", null))
        for (c in listOf(waiting, seen, approved)) assertEquals(QrState.REFUSED, poll(c).state)
        assertEquals(QrRequests.Answered.GONE, qr.answer(ask.id, phone, true, ask.numbers[0]))
        assertIs<QrRequests.Opened.Gone>(qr.open(waiting.code, phone, "home"))
        assertEquals(false, QrRequests(db) { now }.on, "remembered across a restart")
        qr.on = true
        ask()
    }

    @Test fun sixCodesAMinutePerSource() {
        repeat(QrRequests.ASK_PER_SOURCE) { ask("home") }
        assertIs<QrRequests.Asked.TooMany>(qr.ask(QrRequest("Mac", "ZenTask"), "home", null))
        ask("office")
        now += 60_000
        ask("home")
    }

    @Test fun fiftyOpenAtOnceAndSixtyAMinuteForEverybody() {
        val open = (1..QrRequests.OPEN_AT_ONCE).map { ask("net-$it") }
        assertIs<QrRequests.Asked.TooMany>(qr.ask(QrRequest("Mac", "ZenTask"), "one-more", null))
        open.take(20).forEach { qr.close(it.id, it.secret) }
        repeat(QrRequests.ASK_TOTAL - QrRequests.OPEN_AT_ONCE) { ask("more-$it") }
        assertIs<QrRequests.Asked.TooMany>(qr.ask(QrRequest("Mac", "ZenTask"), "last", null))
    }

    @Test fun tenOpenedCodesAMinutePerSession() {
        repeat(QrRequests.OPEN_PER_SESSION) { assertIs<QrRequests.Opened.Gone>(qr.open("23456789", phone, "home")) }
        val c = ask()
        assertIs<QrRequests.Opened.TooMany>(qr.open(c.code, phone, "home"))
        open(c, by = other)
    }

    @Test fun onePollASecond() {
        val c = ask()
        assertIs<QrRequests.Polled.Status>(qr.poll(c.id, c.secret))
        now += 999
        assertIs<QrRequests.Polled.TooFast>(qr.poll(c.id, c.secret))
        now += 1
        assertIs<QrRequests.Polled.Status>(qr.poll(c.id, c.secret))
    }

    @Test fun theSecretIsNeeded() {
        val c = ask()
        assertIs<QrRequests.Polled.Unknown>(qr.poll(c.id, "wrong"))
        assertIs<QrRequests.Polled.Unknown>(qr.poll(c.id, c.code))
        qr.close(c.id, "wrong")
        assertEquals(QrState.WAITING, poll(c).state)
        qr.close(c.id, c.secret)
        assertIs<QrRequests.Polled.Unknown>(qr.poll(c.id, c.secret))
        assertIs<QrRequests.Opened.Gone>(qr.open(c.code, phone, "home"))
    }

    @Test fun anotherNetworkIsSaid() {
        assertEquals(false, open(ask("cafe"), network = "home").sameNetwork)
    }

    @Test fun codesAndIds() {
        val made = (1..5).map { ask("n$it") }
        assertEquals(5, made.map { it.code }.toSet().size)
        for (c in made) {
            assertTrue(c.code.length == 8 && c.code.all { it in QrRequests.ALPHABET }, c.code)
            assertTrue(c.id.length == 32 && c.secret.length == 43)
            assertNotEquals(c.id, c.secret)
            assertEquals(QrRequests.LIFE_MS, c.expiresIn)
        }
        open(made[0].copy(code = made[0].code.lowercase().chunked(4).joinToString(" ")))
    }

    @Test fun whatADeviceSaysAboutItselfIsPlainText() {
        val c = ask(name = "Mac\u202Eevil\n\u0007Book " + "x".repeat(100))
        val name = open(c).name
        assertTrue(name.startsWith("MacevilBook") && name.length == 60, name)
        val none = assertIs<QrRequests.Asked.Created>(qr.ask(QrRequest(" ", "", "toaster"), "home", null)).created
        open(none).let { assertEquals(listOf("Unknown device", "ZenTask", null), listOf(it.name, it.app, it.platform)) }
    }

    @Test fun signingOutFollowsTheChain() {
        // The phone let the tablet in, somebody typed the password there, and the tablet let the watch in.
        val tablet = ask(name = "Tab").also { approve(it) }.let { poll(it).deviceId!! }
        db.passwordTyped(tablet)
        val watch = ask(name = "Watch").also { approve(it, by = tablet) }.let { poll(it).deviceId!! }
        assertEquals(setOf(tablet, watch), db.letIn()[phone])
        assertEquals(setOf(watch), db.letIn()[tablet])
        assertNull(db.letIn()[watch])
        db.revoke(tablet)
        assertEquals(setOf(tablet, watch), db.letIn()[phone], "also through a device that is gone")
    }

    @Test fun newsForTheOtherDevicesOnly() {
        assertEquals(0, db.deviceNews(other))
        val c = ask().also { approve(it) }
        val id = poll(c).deviceId!!
        assertEquals(now, db.deviceNews(other))
        assertEquals(0, db.deviceNews(phone), "the phone that let it in knows")
        assertEquals(0, db.deviceNews(id))
        db.revoke(id)
        assertEquals(0, db.deviceNews(other))
    }
}
