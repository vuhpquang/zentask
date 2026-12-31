package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.sync.QrCreated
import com.vuhpquang.zentask.sync.QrRequest
import com.vuhpquang.zentask.sync.QrStatus
import com.vuhpquang.zentask.sync.SyncApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The new device's side, against a made-up server and a clock that only moves when told. */
@OptIn(ExperimentalCoroutinesApi::class)
class QrSignInTest {
    private class Server(private val scope: TestScope) {
        val calls = mutableListOf<String>()
        var asks: () -> Pair<HttpStatusCode, String> = {
            HttpStatusCode.Created to ZenJson.encodeToString(QrCreated.serializer(), QrCreated("id${calls.count { it.startsWith("POST") }}", "s3cret", "H4TN9WKC", 5L, 120_000))
        }
        var status = HttpStatusCode.OK to QrStatus("waiting")
        var offline = false
        val tokens = mutableListOf<String>()

        private val http = HttpClient(MockEngine.create {
            dispatcher = StandardTestDispatcher(scope.testScheduler)
            addHandler { req -> answer(req) }
        })

        private suspend fun MockRequestHandleScope.answer(req: HttpRequestData): HttpResponseData {
            calls += "${req.method.value} ${req.url.encodedPath}"
            if (offline) throw IllegalStateException("offline")
            if (req.method == HttpMethod.Post) return asks().let { (code, body) -> respond(body, code) }
            assertEquals("Bearer s3cret", req.headers[HttpHeaders.Authorization])
            return if (req.method == HttpMethod.Delete) respond("", HttpStatusCode.NoContent)
            else respond(ZenJson.encodeToString(QrStatus.serializer(), status.second), status.first)
        }

        val polls get() = calls.count { it.startsWith("GET") }

        val qr = QrSignIn(
            SyncApi(http, SERVER, token = { error("a device that isn't signed in has no token") }), SERVER, scope.backgroundScope,
            QrRequest("MacBook", "ZenTask for Mac", "mac"), wall = { scope.currentTime }, one = EmptyCoroutineContext,
        ) { tokens += it }
    }

    private fun TestScope.pass(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test fun scanPickDone() = runTest {
        val s = Server(this)
        s.qr.show(); runCurrent()
        val scan = assertIs<QrStep.Scan>(s.qr.step.value)
        assertEquals("$SERVER/link#H4TN9WKC", scan.link)
        assertEquals(120_000, scan.until)
        pass(2_000)
        assertEquals(1, s.polls)
        s.status = HttpStatusCode.OK to QrStatus("seen", number = 47)
        pass(2_000)
        assertEquals(QrStep.Pick(47, 120_000), s.qr.step.value)
        s.status = HttpStatusCode.OK to QrStatus("approved", token = "t0k", deviceId = "id1")
        pass(2_000)
        assertEquals(QrStep.Done, s.qr.step.value)
        assertEquals(listOf("t0k"), s.tokens)
        pass(60_000)
        assertEquals(3, s.polls, "nothing is asked after the end")
    }

    @Test fun pollsEveryTwoSecondsForTwoMinutesThenStaysExpired() = runTest {
        val s = Server(this)
        s.qr.show(); runCurrent()
        pass(119_999)
        assertIs<QrStep.Scan>(s.qr.step.value)
        pass(1)
        assertEquals(QrStep.Expired("$SERVER/link#H4TN9WKC"), s.qr.step.value)
        val asked = s.calls.size
        assertTrue(s.polls in 59..61, "${s.polls}")
        s.qr.show(); pass(600_000)
        assertEquals(asked, s.calls.size, "no new code by itself")
        s.qr.renew(); runCurrent()
        assertIs<QrStep.Scan>(s.qr.step.value)
    }

    @Test fun aYesInTheLastSecondIsStillCollected() = runTest {
        val s = Server(this)
        s.qr.show(); runCurrent()
        s.status = HttpStatusCode.OK to QrStatus("seen", number = 12)
        pass(119_000)
        s.status = HttpStatusCode.OK to QrStatus("approved", token = "t", deviceId = "id1")
        pass(1_000)
        assertEquals(QrStep.Done, s.qr.step.value)
    }

    @Test fun refusedAndTheServersOwnExpiry() = runTest {
        for ((state, step) in listOf("refused" to QrStep.Refused, "expired" to QrStep.Expired("$SERVER/link#H4TN9WKC"))) {
            val s = Server(this)
            s.qr.show(); runCurrent()
            s.status = HttpStatusCode.OK to QrStatus(state)
            pass(2_000)
            assertEquals(step, s.qr.step.value)
        }
    }

    @Test fun aRequestTheServerForgotIsExpired() = runTest {
        val s = Server(this)
        s.qr.show(); runCurrent()
        s.status = HttpStatusCode.NotFound to QrStatus("")
        pass(2_000)
        assertIs<QrStep.Expired>(s.qr.step.value)
    }

    @Test fun anOldServerOrTheSwitchMeansPasswordOnly() = runTest {
        val s = Server(this)
        s.asks = { HttpStatusCode.NotFound to """{"error":"not_found"}""" }
        s.qr.show(); pass(60_000)
        assertEquals(QrStep.Off, s.qr.step.value)
        assertEquals(1, s.calls.size)
    }

    @Test fun nothingIsAskedWhileTheScreenIsHidden() = runTest {
        val s = Server(this)
        s.qr.show(); pass(4_000)
        s.qr.hide(); runCurrent()
        val before = s.calls.size
        pass(30_000)
        assertEquals(before, s.calls.size)
        s.qr.show(); pass(2_000)
        assertEquals(before + 1, s.calls.size, "the same code goes on")
        assertIs<QrStep.Scan>(s.qr.step.value)
        s.qr.hide(); pass(120_000); s.qr.show(); runCurrent()
        pass(1)
        assertIs<QrStep.Expired>(s.qr.step.value)
    }

    @Test fun closingTellsTheServerAndTheNextTimeStartsOver() = runTest {
        val s = Server(this)
        s.qr.show(); pass(2_000)
        s.qr.close(); runCurrent()
        assertEquals("DELETE /v1/auth/qr/id1", s.calls.last())
        assertEquals(QrStep.Asking, s.qr.step.value)
        pass(10_000)
        assertEquals("DELETE /v1/auth/qr/id1", s.calls.last())
        s.qr.show(); runCurrent()
        assertIs<QrStep.Scan>(s.qr.step.value)
        assertEquals(2, s.calls.count { it.startsWith("POST") })
    }

    @Test fun aGapInTheNetworkDoesntEndTheCode() = runTest {
        val s = Server(this)
        s.qr.show(); runCurrent()
        s.offline = true; pass(10_000)
        assertIs<QrStep.Scan>(s.qr.step.value)
        s.offline = false; s.status = HttpStatusCode.TooManyRequests to QrStatus(""); pass(2_000)
        assertIs<QrStep.Scan>(s.qr.step.value)
        s.status = HttpStatusCode.OK to QrStatus("seen", number = 33); pass(2_000)
        assertIs<QrStep.Pick>(s.qr.step.value)
    }

    @Test fun noNetworkAtTheStart() = runTest {
        val s = Server(this)
        s.offline = true
        s.qr.show(); runCurrent()
        assertEquals(QrStep.Problem("No connection to the server"), s.qr.step.value)
        s.offline = false
        s.qr.renew(); runCurrent()
        assertIs<QrStep.Scan>(s.qr.step.value)
    }

    @Test fun tooManyCodes() = runTest {
        val s = Server(this)
        s.asks = { HttpStatusCode.TooManyRequests to """{"error":"too_many_codes"}""" }
        s.qr.show(); runCurrent()
        assertEquals(QrStep.Problem("Too many codes. Try again in a minute"), s.qr.step.value)
    }

    private companion object { const val SERVER = "https://zen.example" }
}
