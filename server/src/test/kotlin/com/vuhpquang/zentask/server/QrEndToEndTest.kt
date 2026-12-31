package com.vuhpquang.zentask.server

import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.account.QrAnswered
import com.vuhpquang.zentask.account.QrOpened
import com.vuhpquang.zentask.account.QrStep
import com.vuhpquang.zentask.account.SignedOut
import com.vuhpquang.zentask.account.SwitchSet
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncStatus
import io.ktor.client.HttpClient
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The apps' own core on both sides of the QR sign-in, against the real server code. */
class QrEndToEndTest {
    private fun cores(block: suspend ApplicationTestBuilder.(core: () -> ZenTaskCore) -> Unit) = testApplication {
        application { module(testConfig()) }
        val made = mutableListOf<ZenTaskCore>()
        val http: HttpClient = client
        block { ZenTaskCore(null, "http://localhost", http).also { made += it } }
        made.forEach { it.stopSync() }
    }

    private suspend inline fun <reified T : QrStep> com.vuhpquang.zentask.account.QrSignIn.next(): T = withTimeout(15_000) { step.first { it is T } as T }

    private suspend fun ZenTaskCore.syncUntil(done: () -> Boolean) {
        startSync()
        withTimeout(10_000) { while (!done()) { requestSync(); delay(50) } }
    }

    private suspend fun letIn(phone: ZenTaskCore, new: ZenTaskCore, name: String): String {
        val token = CompletableDeferred<String>()
        val qr = new.qrSignIn(name, "ZenTask for Mac", "mac") { token.complete(it) }
        qr.show()
        val scan = qr.next<QrStep.Scan>()
        val ask = assertIs<QrOpened.Ask>(phone.account.open(phone.account.code(scan.link)!!)).ask
        assertEquals(name, ask.name)
        assertEquals(QrAnswered.DONE, phone.account.answer(ask.id, true, qr.next<QrStep.Pick>().number))
        qr.next<QrStep.Done>()
        return withTimeout(5_000) { token.await() }
    }

    @Test fun aPhoneLetsAMacInAndTheOthersHear() = cores { core ->
        val phone = core(); val tablet = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9", "phone")
        tablet.login(TEST_PASSWORD, "Tab S10", "tablet")
        tablet.startSync()
        withTimeout(10_000) { tablet.syncStatus.first { it is SyncStatus.Synced } }

        val token = letIn(phone, mac, "MacBook")
        assertTrue(mac.token == token, "the core signs its calls with the new session")
        val devices = mac.account.load().devices
        assertEquals(listOf("Pixel 9", "Tab S10", "MacBook"), devices.map { it.name })
        assertEquals("Pixel 9", devices.last().approvedByName)

        // Nobody is looking when the news comes; it waits for whoever looks later.
        tablet.syncUntil { tablet.account.arrivals.value.isNotEmpty() }
        assertEquals(listOf("MacBook"), withTimeout(1_000) { tablet.account.arrivals.first { it.isNotEmpty() } }.map(DeviceInfo::name))
        assertEquals(emptyList(), phone.account.arrivals.value, "the phone that let it in knows")
    }

    /** A device that came in and signed the others out can't keep it quiet, and nobody is told twice. */
    @Test fun whoeverSignsInAfterwardsIsToldOnce() = cores { core ->
        val phone = core(); val stranger = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        letIn(phone, stranger, "Laptop")
        stranger.account.signOutOthers()

        suspend fun toldAfterSigningIn(): List<String> {
            phone.login(TEST_PASSWORD, "Pixel 9")
            val before = System.currentTimeMillis()
            phone.syncUntil { (phone.syncStatus.value as? SyncStatus.Synced)?.let { it.at >= before } == true }
            phone.stopSync()
            return phone.account.arrivals.value.map(DeviceInfo::name)
        }
        assertEquals(listOf("Laptop"), toldAfterSigningIn())
        assertEquals(listOf("Laptop"), toldAfterSigningIn(), "nobody has seen it yet")
        phone.account.acknowledge(phone.account.arrivals.value.map { it.id })
        assertEquals(emptyList(), phone.account.arrivals.value)
        assertEquals(emptyList(), toldAfterSigningIn())
    }

    @Test fun turningItOnAgainTakesThePassword() = cores { core ->
        val phone = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        letIn(phone, mac, "MacBook")
        assertEquals(SwitchSet.DONE, mac.account.setPhoneSignIn(false))
        assertEquals(SwitchSet.PASSWORD_NEEDED, mac.account.setPhoneSignIn(true))
        assertEquals(false, phone.account.load().phoneSignIn)
        assertNull(mac.account.confirmPassword(TEST_PASSWORD))
        assertEquals(SwitchSet.DONE, mac.account.setPhoneSignIn(true))
        assertEquals(true, phone.account.load().phoneSignIn)
    }

    /** The phone was signed out alone, then says "sign out all": the Mac is still in, and the list still knows who let it in. */
    @Test fun signingOutAllWithAnEndedSessionSaysSo() = cores { core ->
        val phone = core(); val tablet = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        tablet.login(TEST_PASSWORD, "Tab S10")
        letIn(phone, mac, "MacBook")
        tablet.account.signOut(phone.account.load().devices.single { it.current }.id, withLetIn = false)

        assertEquals(SignedOut.ALREADY_OUT, phone.signOutWithLetIn())
        assertNull(phone.token)
        phone.login(TEST_PASSWORD, "Pixel 9")
        val left = phone.account.load().devices.single { it.name == "MacBook" }
        assertEquals("Pixel 9", left.approvedByName)
        phone.account.signOut(left.id, withLetIn = true)
        assertEquals(listOf("Pixel 9", "Tab S10"), phone.account.load().devices.map { it.name }.sorted())
    }

    @Test fun signingOutEndsTheSessionOnTheServer() = cores { core ->
        val phone = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        val token = letIn(phone, mac, "MacBook")
        mac.signOut()
        assertNull(mac.token)
        withTimeout(5_000) { while (phone.account.load().devices.size > 1) delay(20) }
        mac.token = token
        mac.startSync()
        val failed = withTimeout(10_000) { mac.syncStatus.first { it is SyncStatus.Failed } } as SyncStatus.Failed
        assertEquals(SyncErrorKind.UNAUTHORIZED, failed.kind)
    }

    @Test fun aDeviceThatCameInByQrTypesThePasswordOnce() = cores { core ->
        val phone = core(); val mac = core(); val watch = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        letIn(phone, mac, "MacBook")
        val qr = watch.qrSignIn("Watch", "ZenTask", "watch") {}
        qr.show()
        val code = qr.next<QrStep.Scan>().code
        assertEquals(QrOpened.PasswordNeeded, mac.account.open(code))
        assertEquals("Wrong password", mac.account.confirmPassword("nope"))
        assertNull(mac.account.confirmPassword(TEST_PASSWORD))
        assertIs<QrOpened.Ask>(mac.account.open(code))
        assertEquals(QrOpened.Used, phone.account.open(code))
        qr.close()
    }

    @Test fun wrongNumberRefusesOnBothSides() = cores { core ->
        val phone = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        val qr = mac.qrSignIn("MacBook", "ZenTask for Mac", "mac") {}
        qr.show()
        val ask = assertIs<QrOpened.Ask>(phone.account.open(qr.next<QrStep.Scan>().code)).ask
        val right = qr.next<QrStep.Pick>().number
        assertEquals(QrAnswered.WRONG_NUMBER, phone.account.answer(ask.id, true, ask.numbers.first { it != right }))
        qr.next<QrStep.Refused>()
        assertNull(mac.token)
    }

    @Test fun switchedOffTheScreenShowsOnlyThePassword() = cores { core ->
        val phone = core(); val mac = core()
        phone.login(TEST_PASSWORD, "Pixel 9")
        phone.account.setPhoneSignIn(false)
        val qr = mac.qrSignIn("MacBook", "ZenTask for Mac", "mac") {}
        qr.show()
        qr.next<QrStep.Off>()
    }
}
