package com.vuhpquang.zentask.sync

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SyncEngineTest {
    private var wall = 1_000L
    private val store = ZenStore(createSqlDriver(null), wall = { wall })
    private val requests = mutableListOf<SyncRequest>()

    private fun engine(handler: suspend MockRequestHandleScope.(SyncRequest) -> HttpResponseData): SyncEngine {
        val http = HttpClient(MockEngine { data: HttpRequestData ->
            val req = ZenJson.decodeFromString(SyncRequest.serializer(), (data.body as TextContent).text)
            requests += req
            assertEquals("Bearer tok", data.headers[HttpHeaders.Authorization])
            handler(req)
        })
        return SyncEngine(store, SyncApi(http, "https://example.test", token = { "tok" }), wall = { wall })
    }

    private fun MockRequestHandleScope.ok(resp: SyncResponse) = respond(
        ZenJson.encodeToString(SyncResponse.serializer(), resp),
        HttpStatusCode.OK,
        headersOf(HttpHeaders.ContentType, "application/json"),
    )

    private fun echo(serverId: String = "srv", checkpoint: Long = 1) = SyncResponse(serverId, checkpoint, emptyList(), false)

    @Test
    fun pushesPendingAndAdvancesCheckpoint() = runTest {
        store.put(EntityTypes.task, Task(id = "t1", title = "a"))
        val remote = SyncRecord("task", "t2", mapOf("id" to kotlinx.serialization.json.JsonPrimitive("t2")), mapOf("id" to Hlc(5, 0, "b").encode()))
        val status = engine { ok(SyncResponse("srv", 9, listOf(remote), false)) }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertEquals(listOf("t1"), requests.single().changes.map { it.id })
        assertEquals(0L, requests.single().checkpoint)
        assertTrue(store.pending(10).isEmpty())
        assertEquals(9L, store.checkpoint)
        assertEquals("srv", store.serverId)
        assertEquals(setOf("t1", "t2"), store.list(EntityTypes.task).map { it.id }.toSet())
    }

    @Test
    fun failedPushKeepsOutboxAndCheckpoint() = runTest {
        store.put(EntityTypes.task, Task(id = "t1"))
        store.checkpoint = 4
        val down = engine { respond("down", HttpStatusCode.ServiceUnavailable) }.syncOnce()
        assertEquals(SyncErrorKind.SERVER, assertIs<SyncStatus.Failed>(down).kind)
        val offline = engine { throw IOException("offline") }.syncOnce()
        assertEquals(SyncErrorKind.NETWORK, assertIs<SyncStatus.Failed>(offline).kind)
        val garbage = engine { respond("not json", HttpStatusCode.OK) }.syncOnce()
        assertEquals(SyncErrorKind.SERVER, assertIs<SyncStatus.Failed>(garbage).kind)
        assertEquals(1, store.pending(10).size)
        assertEquals(4L, store.checkpoint)
    }

    @Test
    fun unauthorizedReportsKind() = runTest {
        store.put(EntityTypes.task, Task(id = "t1"))
        val e = engine { respond("""{"error":"unauthorized"}""", HttpStatusCode.Unauthorized) }
        val status = e.syncOnce()
        assertEquals(SyncErrorKind.UNAUTHORIZED, assertIs<SyncStatus.Failed>(status).kind)
        assertEquals(status, e.status.value)
        assertEquals(1, store.pending(10).size)
    }

    @Test
    fun editDuringInFlightSyncStaysPending() = runTest {
        store.put(EntityTypes.task, Task(id = "t1", title = "a"))
        var first = true
        val status = engine {
            if (first) {
                first = false
                wall += 1
                store.put(EntityTypes.task, store.get(EntityTypes.task, "t1")!!.copy(title = "during"))
            }
            ok(echo())
        }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertEquals(2, requests.size, "the edit made during the first request is pushed by a second one")
        assertEquals(kotlinx.serialization.json.JsonPrimitive("during"), requests[1].changes.single().fields["title"])
        assertTrue(store.pending(10).isEmpty())
    }

    @Test
    fun serverIdChangeReuploadsEverything() = runTest {
        store.put(EntityTypes.task, Task(id = "a"))
        store.put(EntityTypes.task, Task(id = "b"))
        store.markSynced(store.pending(10))
        store.serverId = "old"
        store.checkpoint = 50
        val status = engine { ok(echo(serverId = "new", checkpoint = 2)) }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertEquals(50L, requests[0].checkpoint)
        assertEquals(0L, requests[1].checkpoint)
        assertEquals(setOf("a", "b"), requests[1].changes.map { it.id }.toSet())
        assertEquals("new", store.serverId)
        assertTrue(store.pending(10).isEmpty())
    }

    @Test
    fun loopsUntilNoMore() = runTest {
        repeat(450) { store.put(EntityTypes.task, Task(id = "t$it")) }
        var call = 0
        val status = engine {
            call++
            ok(SyncResponse("srv", call.toLong(), emptyList(), hasMore = call == 3))
        }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertEquals(listOf(200, 200, 50, 0), requests.map { it.changes.size })
        assertEquals(listOf(0L, 1L, 2L, 3L), requests.map { it.checkpoint })
        assertEquals(4L, store.checkpoint)
    }

    @Test
    fun rejectedChangeIsParkedAndPullStillHappens() = runTest {
        store.put(EntityTypes.task, Task(id = "bad"))
        store.put(EntityTypes.task, Task(id = "good"))
        val remote = SyncRecord("task", "r1", mapOf("id" to kotlinx.serialization.json.JsonPrimitive("r1")), mapOf("id" to Hlc(5, 0, "b").encode()))
        val status = engine { req ->
            if (req.changes.any { it.id == "bad" }) {
                ok(SyncResponse("srv", 3, listOf(remote), false, rejected = listOf(RejectedChange("task", "bad", "bad_request"))))
            } else ok(echo(checkpoint = 3))
        }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertTrue(store.pending(10).isEmpty())
        assertEquals(listOf("bad"), store.parked().map { it.first.id })
        assertTrue(store.get(EntityTypes.task, "r1") != null)
        assertEquals(1, requests.size)
    }

    @Test
    fun changesAnOlderServerRefusedGoOutOnceAtTheNextStart() = runTest {
        var knows = false
        store.put(EntityTypes.sub, com.vuhpquang.zentask.model.Sub(id = "s1", name = "Netflix"))
        val server: suspend MockRequestHandleScope.(SyncRequest) -> HttpResponseData = { req ->
            ok(SyncResponse("srv", 1, emptyList(), false, rejected = if (knows) emptyList() else req.changes.map { RejectedChange(it.entity, it.id, "bad_request") }))
        }
        val first = engine(server)
        first.syncOnce()
        assertEquals(listOf("s1"), store.parked().map { it.first.id })
        repeat(3) { first.syncOnce() }
        assertEquals(1, requests.count { it.changes.isNotEmpty() }, "not asked again and again while the app runs")
        // The next start, the server is still the old one: asked once, kept.
        requests.clear()
        engine(server).also { it.syncOnce(); it.syncOnce() }
        assertEquals(1, requests.count { it.changes.isNotEmpty() })
        assertEquals(listOf("s1"), store.parked().map { it.first.id })
        // The server was updated meanwhile; the first try of this start finds no network.
        requests.clear()
        knows = true
        var offline = true
        val updated = engine { if (offline) throw IOException("offline") else server(it) }
        updated.syncOnce()
        offline = false
        assertIs<SyncStatus.Synced>(updated.syncOnce())
        assertTrue(store.parked().isEmpty() && store.pending(10).isEmpty())
        requests.clear()
        engine(server).syncOnce()
        assertTrue(requests.single().changes.isEmpty(), "sent once, not at every start")
    }

    @Test
    fun clockSkewRejectionRestampsAndRetries() = runTest {
        val future = Hlc(wall + 48 * 3_600_000L, 0, store.nodeId).encode()
        store.applyRemote(listOf(SyncRecord("task", "t1", mapOf("id" to kotlinx.serialization.json.JsonPrimitive("t1")), mapOf("id" to future))))
        store.markAllPending()
        val status = engine { req ->
            val skewed = req.changes.filter { r -> r.clocks.values.any { Hlc.parse(it)!!.millis > wall + 24 * 3_600_000L } }
            ok(SyncResponse("srv", 1, emptyList(), false, rejected = skewed.map { RejectedChange(it.entity, it.id, "clock_skew") }))
        }.syncOnce()
        assertIs<SyncStatus.Synced>(status)
        assertEquals(2, requests.size)
        assertTrue(store.pending(10).isEmpty())
        assertTrue(store.parked().isEmpty())
    }

    // ---- First picks (ZenStore.putFirst) ----

    private fun pick(value: String) = store.putFirst(EntityTypes.preference, Preference(id = "p", key = "p", value = value))
    private fun picked() = store.get(EntityTypes.preference, "p")?.value
    private fun JsonElement?.text() = (this as JsonPrimitive).content

    /** A server with one record at most, merging as the real one does. */
    private inner class OneRecord(var there: SyncRecord? = null) {
        var version = if (there == null) 0L else 1L
        fun put(r: SyncRecord) { val m = there?.let { merge(it, r) } ?: r; if (m != there) { there = m; version++ } }
        fun answer(req: SyncRequest): SyncResponse {
            req.changes.forEach(::put)
            return SyncResponse("srv", version, listOfNotNull(there.takeIf { version > req.checkpoint }), false)
        }
    }

    private fun fromPhone(value: String, clock: Hlc) =
        SyncRecord("preference", "p", mapOf("id" to JsonPrimitive("p"), "key" to JsonPrimitive("p"), "value" to JsonPrimitive(value)), listOf("id", "key", "value").associateWith { clock.encode() })

    @Test
    fun aFirstPickGoesOutOnlyAfterEverythingWasPulled() = runTest {
        assertTrue(pick("USD"))
        val pages = mutableListOf(true, false, false)
        var at = 0L
        engine { ok(SyncResponse("srv", ++at, emptyList(), hasMore = pages.removeAt(0))) }.syncOnce()
        assertEquals(listOf(0, 0, 1), requests.map { it.changes.size }, "two pages heard, then sent")
        assertTrue(store.firsts().isEmpty() && store.parked().isEmpty())
        assertEquals("USD", picked())
        // Known now: no first pick any more, and an edit is an ordinary one.
        assertFalse(pick("EUR"))
        store.update(EntityTypes.preference, "p") { it.copy(value = "EUR") }
        assertEquals("EUR", store.pending(10).single().record.fields["value"].text())
    }

    @Test
    fun aFirstPickWaitsAgainWhenSendingItFailed() = runTest {
        pick("USD")
        var down = true
        val server = OneRecord()
        val engine = engine { req -> if (down && req.changes.isNotEmpty()) throw IOException("gone") else ok(server.answer(req)) }
        assertIs<SyncStatus.Failed>(engine.syncOnce())
        assertEquals(1, store.firsts().size)
        // Before the next try the phone picked one.
        server.put(fromPhone("VND", Hlc(0, 0, "0")))
        down = false
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals("VND", picked())
        assertEquals("VND", server.there!!.fields["value"].text())
    }

    @Test
    fun oneThatGetsThereJustBeforeTheFirstPickStays() = runTest {
        pick("USD")
        val server = OneRecord()
        engine { req ->
            // Between the two requests, from an app that stamps it with its time.
            if (req.changes.isNotEmpty()) server.put(fromPhone("VND", Hlc(1, 0, "phone")))
            ok(server.answer(req))
        }.syncOnce()
        assertEquals("VND", picked())
        assertEquals("VND", server.there!!.fields["value"].text())
    }

    @Test
    fun pickedAgainAfterAnAnswerGotLostTheNewPickCounts() = runTest {
        pick("USD")
        val server = OneRecord()
        var lost = false
        val engine = engine { req ->
            val answer = server.answer(req)
            if (req.changes.isNotEmpty() && !lost) { lost = true; throw IOException("the answer got lost") }
            ok(answer)
        }
        assertIs<SyncStatus.Failed>(engine.syncOnce())
        assertEquals("USD", server.there!!.fields["value"].text())
        assertTrue(pick("EUR"))
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals("EUR", picked())
        assertEquals("EUR", server.there!!.fields["value"].text())
        assertTrue(store.firsts().isEmpty() && store.pending(10).isEmpty())
    }

    @Test
    fun anotherServerIsHeardAgainBeforeAFirstPickGoesThere() = runTest {
        store.serverId = "old"
        store.checkpoint = 50
        pick("USD")
        val server = OneRecord(fromPhone("VND", Hlc(0, 0, "0")))
        engine { ok(server.answer(it)) }.syncOnce()
        assertEquals("VND", picked())
        assertTrue(requests.all { it.changes.isEmpty() })
    }

    @Test
    fun calendarCallsUseTheTokenAndReportServerErrors() = runTest {
        val seen = mutableListOf<String>()
        val http = HttpClient(MockEngine { data ->
            seen += "${data.method.value} ${data.url.encodedPath}"
            assertEquals("Bearer tok", data.headers[HttpHeaders.Authorization])
            when (data.url.encodedPath) {
                "/v1/calendar/google/start" -> respond("""{"url":"https://accounts.google.com/x"}""", HttpStatusCode.OK)
                "/v1/calendar/ical" -> respond("""{"error":"The link must start with https:// or webcal://"}""", HttpStatusCode.BadRequest)
                else -> respond("", HttpStatusCode.NoContent)
            }
        })
        val api = SyncApi(http, "https://example.test", token = { "tok" })
        assertEquals("https://accounts.google.com/x", api.calendarConnectUrl())
        val e = kotlin.test.assertFailsWith<SyncException> { api.addIcal("Work", "ftp://x") }
        assertEquals("The link must start with https:// or webcal://", e.message)
        api.removeCalendarAccount("acc1")
        api.refreshCalendars()
        assertEquals(listOf("POST /v1/calendar/google/start", "POST /v1/calendar/ical", "DELETE /v1/calendar/accounts/acc1", "POST /v1/calendar/sync"), seen)
    }
}
