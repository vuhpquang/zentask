package com.vuhpquang.zentask.android

import android.content.pm.PackageInstaller
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PulseClientTest {
    private class MapStore : PulseStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }

    /** Answers each POST with the next status (or throws for -1) and keeps the bodies. */
    private class FakeTransport(vararg statuses: Int) : PulseTransport {
        val answers = ArrayDeque(statuses.toList())
        val bodies = mutableListOf<String>()
        val agents = mutableListOf<String>()
        override fun post(body: String, userAgent: String): Int {
            bodies += body
            agents += userAgent
            val s = answers.removeFirstOrNull() ?: 202
            if (s == -1) throw IOException("offline")
            return s
        }
    }

    private val dir: File = Files.createTempDirectory("pulse").toFile()
    private val queueFile = File(dir, "pulse-queue.json")
    private val store = MapStore()
    private var now = Instant.parse("2026-12-20T06:00:00Z").toEpochMilli()
    private var delivery = PulseDelivery.SEND
    private val logs = mutableListOf<String>()

    private fun info(id: String) = PulseClientInfo(
        id = id, version = "0.9.0", build = "900", os = "Android", osVersion = "16", model = "Pixel 9",
        arch = "arm64", locale = "vi_VN", tz = "Asia/Ho_Chi_Minh", screen = "412x915",
    )

    private fun client(transport: PulseTransport = FakeTransport(), version: String = "0.9.0") = PulseClient(
        source = "zentask-android", version = version, store = store, queueFile = queueFile, transport = transport,
        delivery = { delivery }, clientInfo = ::info, userAgent = "ZenTask/0.9.0 (Android 16; Pixel 9) Pulse/1",
        now = { now }, zone = { ZoneId.of("Asia/Ho_Chi_Minh") }, log = { logs += it },
    )

    @AfterTest fun cleanUp() { dir.deleteRecursively() }

    // ---- validation ----

    @Test fun namesAndKeysFollowTheWireRules() {
        assertTrue(PulseValidation.isValidName("feature_opened"))
        assertFalse(PulseValidation.isValidName("Feature"))
        assertFalse(PulseValidation.isValidName("a"))
        assertFalse(PulseValidation.isValidName("x".repeat(49)))
        assertFalse(PulseValidation.isValidName("9lives"))
        assertTrue(PulseValidation.isValidKey("from"))
        assertTrue(PulseValidation.isValidKey("A_1"))
        assertFalse(PulseValidation.isValidKey("_x"))
        assertFalse(PulseValidation.isValidKey("k".repeat(33)))
        assertTrue(PulseValidation.isValidSource("zentask-android"))
    }

    @Test fun badNameDropsTheEvent() {
        val c = client()
        c.track("Bad Name")
        assertTrue(c.queued.isEmpty())
        assertTrue(logs.any { "invalid event name" in it })
    }

    @Test fun badPropsAreDroppedAndStringsCut() {
        val r = PulseValidation.check("x_y", mapOf(
            "ok" to "a".repeat(250), "n" to 3, "d" to 1.5, "b" to true, "bad key" to "x",
            "inf" to Double.POSITIVE_INFINITY, "list" to listOf(1), "nil" to null,
        ))
        val props = r.props!!
        assertEquals(200, (props["ok"] as JsonPrimitive).content.length)
        assertEquals(JsonPrimitive(3L), props["n"])
        assertEquals(JsonPrimitive(1.5), props["d"])
        assertEquals(JsonPrimitive(true), props["b"])
        assertEquals(setOf("ok", "n", "d", "b"), props.keys)
        assertEquals(4, r.problems.size)
    }

    @Test fun atMostSixteenProps() {
        val r = PulseValidation.check("x_y", (1..20).associate { "k%02d".format(it) to it })
        assertEquals(16, r.props!!.size)
        assertEquals("k16", r.props!!.keys.max())
    }

    // ---- queue and caps ----

    @Test fun queueKeepsTheNewestThousand() {
        val c = client()
        val times = mutableListOf<Long>()
        // A new day every 400 events, so the daily cap doesn't stop it.
        repeat(1005) { i ->
            now += if (i > 0 && i % 400 == 0) 86_400_000L else 1
            times += now
            c.track("tick")
        }
        assertEquals(PulseClient.MAX_QUEUE, c.queued.size)
        assertEquals(times[5], c.queued.first().at)
        assertEquals(times.last(), c.queued.last().at)
        assertEquals(1000, PulseClient.loadQueue(queueFile).size)
    }

    @Test fun atMostFiveHundredEventsADay() {
        val c = client()
        repeat(520) { c.track("tick") }
        assertEquals(500, c.queued.size)
        now += 86_400_000L
        c.track("tick")
        assertEquals(501, c.queued.size)
    }

    @Test fun queueSurvivesARestart() {
        client().track("feature_opened", mapOf("feature" to "today"))
        val again = client()
        assertEquals(listOf("feature_opened"), again.queued.map { it.name })
        assertEquals(JsonPrimitive("today"), again.queued.single().props["feature"])
    }

    @Test fun damagedQueueFileStartsEmpty() {
        queueFile.writeText("{not json")
        assertTrue(client().queued.isEmpty())
    }

    // ---- sending ----

    @Test fun sendsInBatchesOfAHundred() {
        val t = FakeTransport(202, 202, 202)
        val c = client(t)
        repeat(250) { c.track("tick") }
        assertNull(c.flush())
        assertEquals(3, t.bodies.size)
        val sizes = t.bodies.map { Json.parseToJsonElement(it).jsonObject["events"]!!.jsonArray.size }
        assertEquals(listOf(100, 100, 50), sizes)
        assertTrue(c.queued.isEmpty())
        assertFalse(queueFile.exists())
        assertTrue(t.agents.all { it.startsWith("ZenTask/0.9.0 (Android") })
    }

    @Test fun clientErrorDropsTheBatch() {
        val t = FakeTransport(400)
        val c = client(t)
        c.track("tick")
        assertNull(c.flush())
        assertTrue(c.queued.isEmpty())
    }

    @Test fun serverErrorKeepsTheBatchAndBacksOff() {
        val t = FakeTransport(500, 429, -1, 202)
        val c = client(t)
        c.track("tick")
        assertEquals(60_000L, c.flush())
        assertEquals(1, c.queued.size)
        // Still backing off: no request.
        now += 30_000
        assertNull(c.flush())
        assertEquals(1, t.bodies.size)
        now += 31_000
        assertEquals(120_000L, c.flush()) // 429
        now += 121_000
        assertEquals(240_000L, c.flush()) // offline
        assertEquals(1, c.queued.size)
        now += 241_000
        assertNull(c.flush())
        assertTrue(c.queued.isEmpty())
        assertEquals(0L, c.retryDelayMs)
    }

    @Test fun backoffStopsAtSixHours() {
        val t = FakeTransport(*IntArray(20) { 503 })
        val c = client(t)
        c.track("tick")
        var last = 0L
        repeat(12) {
            last = c.flush() ?: last
            now += last + 1
        }
        assertEquals(PulseClient.MAX_RETRY_MS, last)
    }

    @Test fun notMoreThanOnceAMinute() {
        val t = FakeTransport()
        val c = client(t)
        c.track("tick")
        c.flush()
        c.track("tick")
        now += 30_000
        c.flush()
        assertEquals(1, t.bodies.size)
        now += 31_000
        c.flush()
        assertEquals(2, t.bodies.size)
    }

    @Test fun logModeSendsNothing() {
        delivery = PulseDelivery.LOG
        val t = FakeTransport()
        val c = client(t)
        c.track("tick")
        c.flush()
        assertTrue(t.bodies.isEmpty())
        assertTrue(c.queued.isEmpty())
        assertTrue(logs.any { it.startsWith("POST https://pulse.vuhpquang.com/e {") })
    }

    @Test fun discardModeQueuesNothing() {
        delivery = PulseDelivery.DISCARD
        val c = client()
        c.track("tick")
        assertTrue(c.queued.isEmpty())
    }

    // ---- the switch ----

    @Test fun onByDefault() = assertTrue(client().isEnabled)

    @Test fun offQueuesNothingAndDeletesTheQueue() {
        val t = FakeTransport()
        val c = client(t)
        c.track("tick")
        assertTrue(queueFile.exists())
        PulseClient.setEnabled(store, false)
        c.enabledChanged()
        assertTrue(c.queued.isEmpty())
        assertFalse(queueFile.exists())
        c.track("tick")
        c.recordLaunch()
        assertTrue(c.queued.isEmpty())
        assertNull(c.flush())
        assertTrue(t.bodies.isEmpty())
    }

    @Test fun startingWhileOffDeletesAnOldQueue() {
        client().track("tick")
        PulseClient.setEnabled(store, false)
        assertTrue(client().queued.isEmpty())
        assertFalse(queueFile.exists())
    }

    // ---- launch and update ----

    @Test fun firstRunRecordsOnlyTheLaunch() {
        val c = client()
        c.recordLaunch()
        assertEquals(listOf("app_launched"), c.queued.map { it.name })
    }

    @Test fun sameVersionIsNotAnUpdate() {
        client().recordLaunch()
        val c = client()
        c.recordLaunch()
        assertEquals(listOf("app_launched", "app_launched"), c.queued.map { it.name })
    }

    @Test fun newVersionRecordsAppUpdated() {
        client(version = "0.8.0").recordLaunch()
        val c = client(version = "0.9.0")
        c.recordLaunch()
        val updated = c.queued.last()
        assertEquals("app_updated", updated.name)
        assertEquals(mapOf("from" to JsonPrimitive("0.8.0"), "to" to JsonPrimitive("0.9.0")), updated.props)
        // Recorded once: the next launch of the same version is a plain launch.
        val next = client(version = "0.9.0")
        next.recordLaunch()
        assertEquals(1, next.queued.count { it.name == "app_updated" })
    }

    @Test fun installIdIsARandomUuidKept() {
        val a = client().installId
        assertEquals(a, client().installId)
        assertEquals(36, a.length)
        store.map.clear()
        assertNotEquals(a, client().installId)
    }

    // ---- wire format ----

    @Test fun payloadMatchesTheSpecExactly() {
        val c = client()
        store.set(PulseClient.KEY_INSTALL_ID, "4f6c1a2b-0000-4000-8000-000000000001")
        val events = listOf(
            PulseEvent("q1", "app_launched", Instant.parse("2026-12-20T06:00:00Z").toEpochMilli()),
            PulseEvent("q2", "feature_opened", Instant.parse("2026-12-20T06:00:01.250Z").toEpochMilli(),
                mapOf("feature" to JsonPrimitive("today"))),
        )
        val expected = """{"source":"zentask-android","client":{"id":"4f6c1a2b-0000-4000-8000-000000000001",""" +
            """"version":"0.9.0","build":"900","os":"Android","osVersion":"16","model":"Pixel 9","arch":"arm64",""" +
            """"locale":"vi_VN","tz":"Asia/Ho_Chi_Minh","screen":"412x915"},"events":[""" +
            """{"name":"app_launched","at":"2026-12-20T06:00:00.000Z"},""" +
            """{"name":"feature_opened","at":"2026-12-20T06:00:01.250Z","props":{"feature":"today"}}]}"""
        assertEquals(expected, c.payload(events))
    }

    @Test fun queueIdsNeverReachThePayload() {
        val t = FakeTransport()
        val c = client(t)
        c.track("app_updated", mapOf("from" to "0.8.0", "to" to "0.9.0"))
        c.flush()
        val event = Json.parseToJsonElement(t.bodies.single()).jsonObject["events"]!!.jsonArray.single().jsonObject
        assertEquals(setOf("name", "at", "props"), event.keys)
        assertEquals("0.8.0", event["props"]!!.jsonObject["from"]!!.jsonPrimitive.content)
    }

    // ---- app glue (pure parts) ----

    @Test fun featureIdsNeverCarryContent() {
        assertEquals("task_detail", pageFeature("task:abc123"))
        assertEquals("focus", pageFeature("tool:Focus"))
        assertEquals("countdown", pageFeature("tool:Countdown"))
        assertEquals("rewards", pageFeature("tool:Rewards"))
        assertEquals("settings", pageFeature("settings"))
        assertNull(pageFeature("tool:Other"))
        assertNull(pageFeature("something"))
        assertEquals("today", areaFeature("Today"))
        assertEquals("subscriptions", areaFeature(Area.Subscriptions.name))
        assertEquals("subscription_detail", subFeature("one:abc123"))
        assertEquals("subscription_editor", subFeature("edit:abc123"))
        assertNull(subFeature("payments:abc123"))
        for (id in listOf("today", "calendar", "habits", "lists", "task_detail", "search", "stats", "progress", "places", "quick_add", "quick_add_card", "matrix"))
            assertTrue(PulseValidation.isValidName(id), id)
    }

    @Test fun updateFailureReasons() {
        assertNull(updateFailureReason(PackageInstaller.STATUS_SUCCESS))
        assertNull(updateFailureReason(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals("signature_mismatch", updateFailureReason(PackageInstaller.STATUS_FAILURE_CONFLICT))
        assertEquals("install_failed", updateFailureReason(PackageInstaller.STATUS_FAILURE))
    }
}
