package com.vuhpquang.zentask.server.mcp

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.server.loginToken
import com.vuhpquang.zentask.server.module
import com.vuhpquang.zentask.server.store.ServerDb
import com.vuhpquang.zentask.server.testConfig
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.sync.SyncApi
import com.vuhpquang.zentask.sync.SyncEngine
import com.vuhpquang.zentask.sync.SyncStatus
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class McpToolsTest {
    private var wall = 1_800_000_000_000L
    private var nextId = 1
    private lateinit var dir: Path

    private fun ApplicationTestBuilder.server() {
        dir = Files.createTempDirectory("mcp")
        application { module(testConfig(dir), now = { wall }) }
    }

    private suspend fun HttpClient.raw(token: String?, body: String): HttpResponse = post("/mcp") {
        token?.let { bearerAuth(it) }
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun HttpClient.rpc(token: String, method: String, params: JsonObject = JsonObject(emptyMap())): JsonObject {
        val body = buildJsonObject { put("jsonrpc", "2.0"); put("id", nextId++); put("method", method); put("params", params) }
        val res = raw(token, body.toString())
        assertEquals(HttpStatusCode.OK, res.status, res.bodyAsText())
        return ZenJson.parseToJsonElement(res.bodyAsText()).jsonObject
    }

    /** Calls a tool; returns (text, isError). */
    private suspend fun HttpClient.tool(token: String, name: String, args: String = "{}"): Pair<String, Boolean> {
        val r = rpc(token, "tools/call", buildJsonObject { put("name", name); put("arguments", ZenJson.parseToJsonElement(args)) })
        val result = r["result"]!!.jsonObject
        return result["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content to result["isError"]!!.jsonPrimitive.boolean
    }

    private fun obj(text: String) = ZenJson.parseToJsonElement(text).jsonObject

    @Test
    fun initializeReturnsCapabilitiesAndSession() = testApplication {
        server()
        val token = client.loginToken("Claude Code")
        val res = client.raw(token, """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""")
        assertEquals(HttpStatusCode.OK, res.status)
        assertNotNull(res.headers["Mcp-Session-Id"])
        val result = obj(res.bodyAsText())["result"]!!.jsonObject
        assertEquals("2025-06-18", result["protocolVersion"]!!.jsonPrimitive.content)
        assertEquals("zentask", result["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertNotNull(result["capabilities"]!!.jsonObject["tools"])
        val odd = client.raw(token, """{"jsonrpc":"2.0","id":2,"method":"initialize","params":{"protocolVersion":"1999-01-01"}}""")
        assertEquals("2025-06-18", obj(odd.bodyAsText())["result"]!!.jsonObject["protocolVersion"]!!.jsonPrimitive.content)
    }

    @Test
    fun toolsListHasSchemas() = testApplication {
        server()
        val token = client.loginToken()
        val tools = client.rpc(token, "tools/list")["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject }
        val names = tools.map { it["name"]!!.jsonPrimitive.content }
        assertTrue(listOf("search_tasks", "create_task", "update_task", "complete_task", "delete_task", "list_lists", "rename_tag").all { it in names })
        tools.forEach { assertEquals("object", it["inputSchema"]!!.jsonObject["type"]!!.jsonPrimitive.content) }
        val search = tools.single { it["name"]!!.jsonPrimitive.content == "search_tasks" }
        assertTrue(search["annotations"]!!.jsonObject["readOnlyHint"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun createSearchUpdateCompleteFlow() = testApplication {
        server()
        val token = client.loginToken()
        val (created, err) = client.tool(token, "create_task", """{"title":"Write MCP docs","due":"2026-11-09","priority":"high","tags":["work"],"notes":"for Claude"}""")
        assertFalse(err, created)
        val task = obj(created)
        val id = task["id"]!!.jsonPrimitive.content
        assertEquals("2026-11-09", task["due"]!!.jsonPrimitive.content)
        assertEquals("high", task["priority"]!!.jsonPrimitive.content)

        val found = obj(client.tool(token, "search_tasks", """{"query":"mcp DOCS"}""").first)
        assertEquals(1, found["count"]!!.jsonPrimitive.int)
        assertEquals(0, obj(client.tool(token, "search_tasks", """{"tag":"home"}""").first)["count"]!!.jsonPrimitive.int)

        val updated = obj(client.tool(token, "update_task", """{"id":"$id","title":"Write MCP guide","due":"2026-11-10T09:30","add_tags":["docs"],"remove_tags":["work"]}""").first)
        assertEquals("Write MCP guide", updated["title"]!!.jsonPrimitive.content)
        assertEquals("2026-11-10T09:30", updated["due"]!!.jsonPrimitive.content)
        assertEquals(listOf("docs"), updated["tags"]!!.jsonArray.map { it.jsonPrimitive.content })

        val full = obj(client.tool(token, "get_task", """{"id":"$id"}""").first)
        assertEquals("for Claude", full["notes"]!!.jsonPrimitive.content)

        assertEquals("completed", obj(client.tool(token, "complete_task", """{"id":"$id"}""").first)["status"]!!.jsonPrimitive.content)
        assertEquals("open", obj(client.tool(token, "reopen_task", """{"id":"$id"}""").first)["status"]!!.jsonPrimitive.content)
        val cleared = obj(client.tool(token, "update_task", """{"id":"$id","due":null}""").first)
        assertTrue("due" !in cleared)
    }

    @Test
    fun quickAddCreate() = testApplication {
        server()
        val token = client.loginToken()
        val t = obj(client.tool(token, "create_task", """{"quick_add":"Gọi mẹ ngày mai 8h tối #family !1"}""").first)
        assertEquals("Gọi mẹ", t["title"]!!.jsonPrimitive.content)
        assertEquals("high", t["priority"]!!.jsonPrimitive.content)
        assertEquals(listOf("family"), t["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertTrue(t["due"]!!.jsonPrimitive.content.endsWith("T20:00"))
    }

    @Test
    fun deleteTrashesUnlessPermanentAndPermanentNeedsTrash() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"Temp"}""").first)["id"]!!.jsonPrimitive.content
        val (refused, isErr) = client.tool(token, "delete_task", """{"id":"$id","permanent":true}""")
        assertTrue(isErr, refused)
        assertTrue(refused.contains("not in Trash"))
        val (trashed, _) = client.tool(token, "delete_task", """{"id":"$id"}""")
        assertTrue(trashed.startsWith("Moved to Trash"))
        assertEquals(1, obj(client.tool(token, "search_tasks", """{"status":"trashed"}""").first)["count"]!!.jsonPrimitive.int)
        val (gone, err2) = client.tool(token, "delete_task", """{"id":"$id","permanent":true}""")
        assertFalse(err2, gone)
        assertEquals(0, obj(client.tool(token, "search_tasks", """{"status":"any"}""").first)["count"]!!.jsonPrimitive.int)
    }

    @Test
    fun badInputsAreToolErrors() = testApplication {
        server()
        val token = client.loginToken()
        val (unknown, e1) = client.tool(token, "get_task", """{"id":"nope"}""")
        assertTrue(e1); assertTrue(unknown.contains("No task with id nope"))
        val (date, e2) = client.tool(token, "create_task", """{"title":"x","due":"next tuesday"}""")
        assertTrue(e2); assertTrue(date.contains("Can't read the date"))
        val (prio, e3) = client.tool(token, "create_task", """{"title":"x","priority":"urgent"}""")
        assertTrue(e3, prio)
        val (type, e4) = client.tool(token, "update_task", """{"id":5}""")
        assertTrue(e4, type)
        val (list, e5) = client.tool(token, "create_task", """{"title":"x","list":"Nowhere"}""")
        assertTrue(e5); assertTrue(list.contains("list_lists"))
    }

    @Test
    fun protocolErrors() = testApplication {
        server()
        val token = client.loginToken()
        assertEquals(-32700, obj(client.raw(token, "{not json").bodyAsText())["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        assertEquals(-32600, obj(client.raw(token, "[1,2]").bodyAsText())["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        assertEquals(-32600, obj(client.raw(token, """{"id":1,"method":"ping"}""").bodyAsText())["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        assertEquals(-32601, client.rpc(token, "resources/list")["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        val unknownTool = client.rpc(token, "tools/call", buildJsonObject { put("name", "rm_rf") })
        assertEquals(-32602, unknownTool["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        val notification = client.raw(token, """{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertEquals(HttpStatusCode.Accepted, notification.status)
        assertEquals(HttpStatusCode.MethodNotAllowed, client.get("/mcp") { bearerAuth(token) }.status)
        assertIs<JsonObject>(client.rpc(token, "ping")["result"])
    }

    @Test
    fun noTokenIs401AndRevokedTokenToo() = testApplication {
        server()
        assertEquals(HttpStatusCode.Unauthorized, client.raw(null, """{"jsonrpc":"2.0","id":1,"method":"ping"}""").status)
        assertEquals(HttpStatusCode.Unauthorized, client.raw("garbage", """{"jsonrpc":"2.0","id":1,"method":"ping"}""").status)
    }

    @Test
    fun rateLimitAfter120CallsPerMinute() = testApplication {
        server()
        val token = client.loginToken()
        repeat(120) { assertFalse(client.tool(token, "list_tags").second) }
        val limited = client.rpc(token, "tools/call", buildJsonObject { put("name", "list_tags") })
        assertEquals(-32029, limited["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        wall += 60_000
        assertFalse(client.tool(token, "list_tags").second)
    }

    @Test
    fun auditOnlyForWrites() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"Audit me"}""").first)["id"]!!.jsonPrimitive.content
        client.tool(token, "search_tasks")
        client.tool(token, "get_task", """{"id":"$id"}""")
        client.tool(token, "complete_task", """{"id":"$id"}""")
        client.tool(token, "get_task", """{"id":"missing"}""")
        val db = ServerDb(dir.resolve("zentask.db"))
        assertEquals(listOf("create_task", "complete_task"), db.auditTools())
        db.close()
    }

    @Test
    fun deviceSeesMcpChangeAfterSync() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val macToken = client.loginToken("Mac")
        val mac = ZenStore(createSqlDriver(null), wall = { wall })
        val engine = SyncEngine(mac, SyncApi(client, "", token = { macToken }), wall = { wall })
        val id = obj(client.tool(ai, "create_task", """{"title":"Made by the AI","list":"inbox"}""").first)["id"]!!.jsonPrimitive.content
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals("Made by the AI", mac.get(EntityTypes.task, id)?.title)
        mac.update(EntityTypes.task, id) { it.copy(title = "Renamed on the Mac") }
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals("Renamed on the Mac", obj(client.tool(ai, "get_task", """{"id":"$id"}""").first)["title"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive("Made by the AI"), JsonPrimitive("Made by the AI"))
    }

    @Test
    fun failedToolCallWritesNothing() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"Keep","notes":"original notes"}""").first)["id"]!!.jsonPrimitive.content
        assertTrue(client.tool(token, "update_task", """{"id":"$id","title":"RENAMED","priority":"urgent"}""").second)
        assertTrue(client.tool(token, "update_task", """{"id":"$id","notes":"partial","list":"no-such-list"}""").second)
        val t = obj(client.tool(token, "get_task", """{"id":"$id"}""").first)
        assertEquals("Keep", t["title"]!!.jsonPrimitive.content)
        assertEquals("original notes", t["notes"]!!.jsonPrimitive.content)
    }

    @Test
    fun tagToolsAcceptHashAndRejectUnknownTags() = testApplication {
        server()
        val token = client.loginToken()
        client.tool(token, "create_task", """{"title":"x","tags":["work"]}""")
        val (renamed, e1) = client.tool(token, "rename_tag", """{"name":"#work","new_name":"#job"}""")
        assertFalse(e1, renamed)
        assertEquals(listOf("job"), obj("{\"t\":" + client.tool(token, "list_tags").first + "}")["t"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertTrue(client.tool(token, "delete_tag", """{"name":"nope"}""").second)
        assertTrue(client.tool(token, "set_tag_color", """{"name":"nope","color":"#112233"}""").second)
        assertFalse(client.tool(token, "delete_tag", """{"name":"#job"}""").second)
    }

    @Test
    fun overlongTagIsRejectedBeforeItReachesTheServer() = testApplication {
        server()
        val token = client.loginToken()
        val (msg, err) = client.tool(token, "create_task", """{"title":"x","tags":["${"a".repeat(80)}"]}""")
        assertTrue(err, msg)
        assertEquals(0, obj(client.tool(token, "search_tasks", """{"status":"any"}""").first)["count"]!!.jsonPrimitive.int)
    }

    @Test
    fun trashingATrashedTaskIsAnError() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"x"}""").first)["id"]!!.jsonPrimitive.content
        assertFalse(client.tool(token, "trash_task", """{"id":"$id"}""").second)
        assertTrue(client.tool(token, "trash_task", """{"id":"$id"}""").second)
        assertTrue(client.tool(token, "delete_task", """{"id":"$id"}""").second)
    }

    @Test
    fun mcpScopedTokenCannotUseTheSyncApi() = testApplication {
        server()
        val res = client.post("/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"${com.vuhpquang.zentask.server.TEST_PASSWORD}","deviceName":"Claude Code","scope":"mcp"}""")
        }
        val token = obj(res.bodyAsText())["token"]!!.jsonPrimitive.content
        assertFalse(client.tool(token, "list_tags").second, "MCP works")
        val sync = client.post("/v1/sync") { bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"checkpoint":0,"changes":[]}""") }
        assertEquals(HttpStatusCode.Forbidden, sync.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/v1/devices") { bearerAuth(token) }.status)
    }

    @Test
    fun datesWithOffsetAndBadTimezone() = testApplication {
        server()
        val token = client.loginToken()
        val t = obj(client.tool(token, "create_task", """{"title":"x","due":"2026-11-09T09:00+07:00"}""").first)
        assertEquals("2026-11-09T09:00", t["due"]!!.jsonPrimitive.content)
        assertTrue(client.tool(token, "create_task", """{"title":"x","due":"2026-11-09","timezone":"PST"}""").second)
    }

    @Test
    fun listToolsFlow() = testApplication {
        server()
        val token = client.loginToken()
        assertFalse(client.tool(token, "create_folder", """{"name":"Personal"}""").second)
        val list = obj(client.tool(token, "create_list", """{"name":"Trip","color":"#2E9E88","folder":"Personal"}""").first)
        assertEquals("Personal", list["folder"]!!.jsonPrimitive.content)
        assertFalse(client.tool(token, "create_section", """{"list":"Trip","name":"Packing"}""").second)
        val t = obj(client.tool(token, "create_task", """{"title":"Passport","list":"Trip"}""").first)["id"]!!.jsonPrimitive.content
        assertFalse(client.tool(token, "move_task_to_section", """{"task_id":"$t","section":"Packing"}""").second)
        assertTrue(client.tool(token, "move_task_to_section", """{"task_id":"$t","section":"Nope"}""").second)
        val updated = obj(client.tool(token, "update_list", """{"list":"Trip","new_name":"Japan trip","archived":true}""").first)
        assertEquals("Japan trip", updated["name"]!!.jsonPrimitive.content)
        assertTrue(updated["archived"]!!.jsonPrimitive.boolean)
        assertTrue(client.tool(token, "update_list", """{"list":"inbox","new_name":"x"}""").second, "the Inbox can't be renamed")
        assertFalse(client.tool(token, "trash_list", """{"list":"Japan trip"}""").second)
        assertEquals(1, obj(client.tool(token, "search_tasks", """{"status":"trashed"}""").first)["count"]!!.jsonPrimitive.int)
        assertFalse(client.tool(token, "restore_list", """{"list":"Japan trip"}""").second)
        assertEquals(0, obj(client.tool(token, "search_tasks", """{"status":"trashed"}""").first)["count"]!!.jsonPrimitive.int)
    }

    @Test
    fun smartListTools() = testApplication {
        server()
        val token = client.loginToken()
        client.tool(token, "create_task", """{"title":"Hot","priority":"high"}""")
        client.tool(token, "create_task", """{"title":"Cold"}""")
        val (made, err) = client.tool(token, "create_smart_list", """{"name":"Urgent","priorities":["high"]}""")
        assertFalse(err, made)
        val lists = ZenJson.parseToJsonElement(client.tool(token, "list_smart_lists").first).jsonArray
        assertEquals("Urgent", lists.single().jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(1, lists.single().jsonObject["open"]!!.jsonPrimitive.int)
        val found = obj(client.tool(token, "search_tasks", """{"smart_list":"Urgent"}""").first)
        assertEquals(listOf("Hot"), found["tasks"]!!.jsonArray.map { it.jsonObject["title"]!!.jsonPrimitive.content })
    }

    @Test
    fun listChangesAreAuditedWithBeforeAndAfter() = testApplication {
        server()
        val token = client.loginToken()
        client.tool(token, "create_list", """{"name":"Trip"}""")
        client.tool(token, "update_list", """{"list":"Trip","new_name":"Japan"}""")
        val db = ServerDb(dir.resolve("zentask.db"))
        val (tool, changes) = db.auditRows().last()
        db.close()
        assertEquals("update_list", tool)
        assertTrue(changes.contains("\"Trip\"") && changes.contains("\"Japan\""), changes)
    }

    @Test
    fun listEventsReadsCalendarRecords() = testApplication {
        server()
        val token = client.loginToken()
        client.tool(token, "list_tags") // start the app (creates the db)
        val db = ServerDb(dir.resolve("zentask.db"))
        db.writeServer("calendarAccount", "acc", mapOf("id" to JsonPrimitive("acc"), "email" to JsonPrimitive("me@x")))
        db.writeServer("calendarSource", "s1", mapOf("id" to JsonPrimitive("s1"), "accountId" to JsonPrimitive("acc"), "name" to JsonPrimitive("Work")))
        db.writeServer(
            "calendarEvent", "e1",
            mapOf(
                "id" to JsonPrimitive("e1"), "sourceId" to JsonPrimitive("s1"), "title" to JsonPrimitive("Standup"),
                "start" to JsonPrimitive(1_794_189_600_000L), "end" to JsonPrimitive(1_794_190_500_000L), "location" to JsonPrimitive("Room 1"),
            ),
        )
        db.close()
        val (text, err) = client.tool(token, "list_events", """{"from":"2026-11-09","to":"2026-11-09"}""")
        assertFalse(err, text)
        val events = obj(text)["events"]!!.jsonArray.map { it.jsonObject }
        assertEquals("Standup", events.single()["title"]!!.jsonPrimitive.content)
        assertEquals("Work", events.single()["calendar"]!!.jsonPrimitive.content)
        assertEquals("2026-11-09T09:00", events.single()["start"]!!.jsonPrimitive.content)
        assertEquals(0, obj(client.tool(token, "list_events", """{"from":"2026-11-10","to":"2026-11-11"}""").first)["events"]!!.jsonArray.size)
        // An all-day event on the 8th ends exactly at the 9th's midnight: not part of the 9th.
        val db2 = ServerDb(dir.resolve("zentask.db"))
        db2.writeServer("calendarEvent", "e2", mapOf("id" to JsonPrimitive("e2"), "sourceId" to JsonPrimitive("s1"), "title" to JsonPrimitive("Yesterday"), "isAllDay" to JsonPrimitive(true), "start" to JsonPrimitive(1_794_070_800_000L), "end" to JsonPrimitive(1_794_157_200_000L)))
        db2.close()
        assertEquals(listOf("Standup"), obj(client.tool(token, "list_events", """{"from":"2026-11-09","to":"2026-11-09"}""").first)["events"]!!.jsonArray.map { it.jsonObject["title"]!!.jsonPrimitive.content })
    }

    @Test
    fun habitAndCountdownTools() = testApplication {
        server()
        val token = client.loginToken()
        client.tool(token, "list_tags") // start the app (creates the replica)
        val (made, err) = client.tool(token, "create_countdown", """{"name":"Trip","date":"2099-01-20"}""")
        assertFalse(err, made)
        val (bday, err2) = client.tool(token, "create_countdown", """{"name":"Mom","date":"1960-11-10","type":"birthday"}""")
        assertFalse(err2, bday)
        val cds = obj(client.tool(token, "list_countdowns").first)["countdowns"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("Mom", "Trip"), cds.map { it["name"]!!.jsonPrimitive.content }, "soonest first")
        assertEquals(true, cds[0]["yearly"]!!.jsonPrimitive.boolean, "birthdays repeat")
        assertTrue(cds[0]["days_left"]!!.jsonPrimitive.int >= 0)
        assertTrue(client.tool(token, "create_countdown", """{"name":"Bad","date":"soon"}""").second)

        assertTrue(client.tool(token, "check_in_habit", """{"habit":"Nope"}""").second, "unknown habit is an error")
        val (h, herr) = client.tool(token, "create_habit", """{"name":"Water","goal":8,"unit":"cups"}""")
        assertFalse(herr, h)
        client.tool(token, "create_habit", """{"name":"Read","days":["MO","WE"]}""")
        val (c1, e1) = client.tool(token, "check_in_habit", """{"habit":"water","amount":3}""")
        assertFalse(e1, c1)
        assertEquals(3.0, obj(c1)["today_value"]!!.jsonPrimitive.content.toDouble())
        client.tool(token, "check_in_habit", """{"habit":"Read","date":"2026-11-02"}""")
        client.tool(token, "check_in_habit", """{"habit":"Read","date":"2026-11-02"}""") // twice = still done, not undone
        val habits = obj(client.tool(token, "list_habits").first)["habits"]!!.jsonArray.map { it.jsonObject }
        val read = habits.single { it["name"]!!.jsonPrimitive.content == "Read" }
        assertEquals("Mon, Wed", read["schedule"]!!.jsonPrimitive.content)
        assertEquals(1, read["total_days"]!!.jsonPrimitive.int)
        assertTrue(client.tool(token, "check_in_habit", """{"habit":"water","amount":-2}""").second, "negative amount")
        val (half, he) = client.tool(token, "check_in_habit", """{"habit":"water","amount":0.5}""")
        assertFalse(he, half)
        assertEquals(3.5, obj(half)["today_value"]!!.jsonPrimitive.content.toDouble())
        assertTrue(client.tool(token, "create_habit", """{"name":"Games","kind":"limit"}""").second, "a limit needs its amount")
        client.tool(token, "create_habit", """{"name":"Doom scrolling","kind":"quit"}""")
        val (slip, slipErr) = client.tool(token, "check_in_habit", """{"habit":"Doom scrolling","slip":true}""")
        assertFalse(slipErr, slip); assertTrue("\"kind\":\"quit\"" in slip && "\"streak\":0" in slip, slip)
        assertTrue(client.tool(token, "check_in_habit", """{"habit":"water","slip":true}""").second, "only quit habits slip")
        client.tool(token, "create_habit", """{"name":"Read news"}""")
        val (amb, ambErr) = client.tool(token, "check_in_habit", """{"habit":"rea"}""")
        assertTrue(ambErr && amb.contains("several"), amb)
        val (undo, ue) = client.tool(token, "check_in_habit", """{"habit":"Read","date":"2026-11-02","undo":true}""")
        assertFalse(ue, undo)
        assertEquals(0, obj(client.tool(token, "list_habits").first)["habits"]!!.jsonArray.map { it.jsonObject }.single { it["name"]!!.jsonPrimitive.content == "Read" }["total_days"]!!.jsonPrimitive.int)
        val audit = ServerDb(dir.resolve("zentask.db")).let { d -> d.auditRows().also { d.close() } }
        assertTrue(audit.any { (tool, changes) -> tool == "check_in_habit" && changes.contains("habitCheckin") }, audit.toString())
    }

    @Test
    fun taskRemindersRepeatAndTimeBlocks() = testApplication {
        server()
        val token = client.loginToken()
        val made = obj(client.tool(token, "create_task", """{"title":"Standup","due":"2026-11-20T09:00","end":"2026-11-20T09:30","reminders":["15m","on_time"],"repeat":"weekdays"}""").first)
        val id = made["id"]!!.jsonPrimitive.content
        val full = obj(client.tool(token, "get_task", """{"id":"$id"}""").first)
        assertEquals(listOf("TRIGGER:-PT15M", "TRIGGER:PT0S"), full["reminders"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertTrue(full["repeat"]!!.jsonPrimitive.content.isNotEmpty())
        // Bad values are refused before anything changes.
        val (_, bad) = client.tool(token, "update_task", """{"id":"$id","title":"Renamed","repeat":"every blue moon"}""")
        assertTrue(bad)
        assertEquals("Standup", obj(client.tool(token, "get_task", """{"id":"$id"}""").first)["title"]!!.jsonPrimitive.content)
        // An all-day task takes days-before reminders; repeat null stops repeating.
        val (allDay, err) = client.tool(token, "update_task", """{"id":"$id","due":"2026-11-21","reminders":["on_day","1d"],"repeat":null}""")
        assertFalse(err, allDay)
        val after = obj(client.tool(token, "get_task", """{"id":"$id"}""").first)
        assertEquals(listOf("TRIGGER:PT9H", "TRIGGER:-PT15H"), after["reminders"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(null, after["repeat"])
    }

    @Test
    fun habitAndCountdownEditing() = testApplication {
        server()
        val token = client.loginToken()
        val (made, err) = client.tool(token, "create_habit", """{"name":"PMP","times_a_week":1,"remind_from":1,"reminders":["20:00"]}""")
        assertFalse(err, made)
        val (bad, badErr) = client.tool(token, "create_habit", """{"name":"Run","remind_from":3}""")
        assertTrue(badErr, bad)
        val updated = obj(client.tool(token, "update_habit", """{"habit":"PMP","times_a_month":2,"remind_from":10}""").first)
        assertEquals("2 times a month", updated["schedule"]!!.jsonPrimitive.content)
        assertFalse(client.tool(token, "update_habit", """{"habit":"PMP","archived":true}""").second)
        assertFalse(client.tool(token, "delete_habit", """{"habit":"PMP"}""").second)
        assertTrue(client.tool(token, "update_habit", """{"habit":"PMP","name":"x"}""").second, "deleted")

        assertFalse(client.tool(token, "create_countdown", """{"name":"Exam","date":"2099-03-01","reminders":["7@09:00"]}""").second)
        assertTrue(client.tool(token, "update_countdown", """{"countdown":"Exam","reminders":["soon"]}""").second)
        assertFalse(client.tool(token, "update_countdown", """{"countdown":"Exam","name":"Final exam","reminders":null}""").second)
        val cds = obj(client.tool(token, "list_countdowns").first)["countdowns"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("Final exam" in cds, cds.toString())
        assertFalse(client.tool(token, "delete_countdown", """{"countdown":"Final exam"}""").second)
    }

    @Test
    fun focusAndSummaryReadOnlyTools() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"Write report"}""").first)["id"]!!.jsonPrimitive.content
        client.tool(token, "complete_task", """{"id":"$id"}""")
        // Wide enough for both the test clock (Jan 2027) and the real one.
        val summary = obj(client.tool(token, "summarize_period", """{"from":"2026-11-01","to":"2027-01-31"}""").first)
        assertEquals(1, summary["done"]!!.jsonPrimitive.int)
        val focus = obj(client.tool(token, "list_focus", """{"from":"2026-01-01","to":"2026-01-07"}""").first)
        assertEquals(0, focus["sessions"]!!.jsonPrimitive.int)
        assertTrue(client.tool(token, "list_focus", """{"from":"2026-02-01","to":"2026-01-01"}""").second)
    }

    @Test
    fun placesAndTemplates() = testApplication {
        server()
        val token = client.loginToken()
        val id = obj(client.tool(token, "create_task", """{"title":"Buy milk"}""").first)["id"]!!.jsonPrimitive.content
        assertTrue(client.tool(token, "set_location_reminder", """{"id":"$id","place":"Home"}""").second, "no places yet")
        assertTrue(obj(client.tool(token, "list_templates").first)["templates"]!!.jsonArray.isEmpty())
        assertTrue(client.tool(token, "create_from_template", """{"template":"Trip"}""").second)
        assertTrue(obj(client.tool(token, "list_places").first)["places"]!!.jsonArray.isEmpty())
    }

    @Test
    fun setLocationReminderAcceptsModeAndWindow() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val macToken = client.loginToken("Mac")
        val mac = ZenStore(createSqlDriver(null), wall = { wall })
        val engine = SyncEngine(mac, SyncApi(client, "", token = { macToken }), wall = { wall })
        com.vuhpquang.zentask.tasks.PlaceActions(mac, wall = { wall }).create("Home", com.vuhpquang.zentask.model.Place.KIND_HOME, 10.77, 106.70)
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        val id = obj(client.tool(ai, "create_task", """{"title":"Water plants"}""").first)["id"]!!.jsonPrimitive.content
        val r = client.tool(ai, "set_location_reminder", """{"id":"$id","place":"Home","mode":"and","from":"18:00","to":"22:00"}""")
        assertFalse(r.second, r.first)
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        val t = mac.get(EntityTypes.task, id)!!
        assertEquals("and", t.placeMode); assertEquals("18:00", t.placeFrom); assertEquals("22:00", t.placeTo)
        assertTrue(client.tool(ai, "set_location_reminder", """{"id":"$id","place":"Home","mode":"sometimes"}""").second)
        // Switching to "leave" without a mode keeps the window set on the phone.
        assertFalse(client.tool(ai, "set_location_reminder", """{"id":"$id","place":"Home","when":"leave"}""").second)
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals("and", mac.get(EntityTypes.task, id)!!.placeMode)
        assertEquals("18:00", mac.get(EntityTypes.task, id)!!.placeFrom)
    }

    @Test
    fun updateTaskSetsRemindFrom() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val macToken = client.loginToken("Mac")
        val mac = ZenStore(createSqlDriver(null), wall = { wall })
        val engine = SyncEngine(mac, SyncApi(client, "", token = { macToken }), wall = { wall })
        val id = obj(client.tool(ai, "create_task", """{"title":"Pay rent","due":"2027-01-25","repeat":"monthly"}""").first)["id"]!!.jsonPrimitive.content
        assertFalse(client.tool(ai, "update_task", """{"id":"$id","remind_from":20}""").second)
        assertIs<SyncStatus.Synced>(engine.syncOnce())
        assertEquals(20, mac.get(EntityTypes.task, id)!!.remindFrom)
        assertTrue(client.tool(ai, "update_task", """{"id":"$id","remind_from":40}""").second)
    }

    // ---- Subscriptions (the day is 2027-01-15) ----

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content
    private fun JsonObject.texts(vararg keys: String): List<String?> = keys.map { text(it) }
    private fun JsonObject.rows(key: String): List<JsonObject> = this[key]?.jsonArray.orEmpty().map { it.jsonObject }

    private suspend fun HttpClient.ok(token: String, name: String, args: String = "{}"): JsonObject =
        tool(token, name, args).let { (text, error) -> assertFalse(error, text); obj(text) }

    private suspend fun HttpClient.refused(token: String, name: String, args: String): String =
        tool(token, name, args).let { (text, error) -> assertTrue(error, text); text }

    /** A device of the owner, where the currency is picked. */
    private inner class Phone(client: HttpClient, token: String) {
        val store = ZenStore(createSqlDriver(null), wall = { wall })
        val subs = com.vuhpquang.zentask.subs.SubCenter(store, { kotlin.time.Instant.fromEpochMilliseconds(wall) }, { kotlinx.datetime.TimeZone.of("Asia/Ho_Chi_Minh") })
        private val engine = SyncEngine(store, SyncApi(client, "", token = { token }), wall = { wall })
        suspend fun sync() = assertIs<SyncStatus.Synced>(engine.syncOnce())
        suspend fun pick(currency: String) { subs.setCurrency(currency); sync() }
    }

    @Test
    fun subscriptionsWaitForTheCurrency() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val phone = Phone(client, client.loginToken("Phone"))
        for ((name, args) in listOf(
            "list_subscriptions" to "{}", "create_subscription" to """{"line":"Netflix 260k"}""", "update_subscription" to """{"subscription":"Netflix","price":1000}""",
            "mark_subscription_paid" to """{"subscription":"Netflix"}""", "cancel_subscription" to """{"subscription":"Netflix"}""",
            "delete_subscription" to """{"subscription":"Netflix"}""", "summarize_subscriptions" to "{}",
        )) assertTrue("No currency has been picked" in client.refused(ai, name, args), name)
        phone.sync()
        assertTrue(phone.store.list(EntityTypes.sub).isEmpty())
        phone.pick("VND")
        assertEquals("VND", client.ok(ai, "list_subscriptions").text("currency"))
        val made = client.ok(ai, "create_subscription", """{"line":"Netflix 260k ngày 14 hằng tháng"}""")
        assertEquals(listOf("Netflix", "260,000 ₫", "monthly", "2027-02-14"), made.texts("name", "price", "renews", "next"))
        phone.sync()
        val row = phone.subs.board().all.single()
        assertEquals(listOf<Any?>(made.text("id"), 260_000_000L, 20270214), listOf(row.sub.id, row.amount, row.due))
    }

    @Test
    fun subscriptionFromFieldsAndFromALine() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val phone = Phone(client, client.loginToken("Phone"))
        phone.subs.setCurrency("VND")
        phone.subs.actions.addCard("Visa blue", null, null)
        phone.sync()
        val internet = client.ok(ai, "create_subscription", """{"name":"Internet","price":275000,"every":3,"unit":"month","next":"2027-01-20","by_hand":true,"card":"visa BLUE","note":"fibre"}""")
        assertEquals(listOf("275,000 ₫", "every 3 months", "2027-01-20", "true", "Visa blue", "fibre"), internet.texts("price", "renews", "next", "by_hand", "card", "note"))
        // Without an amount it is complete, and so is one without anything but a name.
        val gym = client.ok(ai, "create_subscription", """{"name":"Gym"}""")
        assertEquals(listOf(null, "monthly", "2027-01-15"), gym.texts("price", "renews") + gym.rows("payments").single().text("due"))
        // Fields win over the line.
        val music = client.ok(ai, "create_subscription", """{"line":"Spotify 59k ngày 20","price":"65k","next":"2027-01-31"}""")
        assertEquals(listOf("Spotify", "65,000 ₫", "2027-01-31"), music.texts("name", "price", "next"))
        val trial = client.ok(ai, "create_subscription", """{"line":"Notion 7 days free then 120k monthly"}""")
        assertEquals(listOf("2027-01-22", "2027-01-22"), trial.texts("trial_ends", "next"))
        // Another currency is never taken as a number in silence.
        val claude = client.ok(ai, "create_subscription", """{"line":"Claude ${'$'}20 monthly on the 3rd"}""")
        assertEquals(listOf("Claude", null, "2027-02-03"), claude.texts("name", "price", "next"))
        assertTrue("${'$'}20 isn't in ₫" in claude.text("attention")!!, claude.toString())
        for ((args, why) in listOf(
            """{"name":"X","price":"${'$'}20"}""" to "isn't an amount in VND", """{"name":"X","price":9.99}""" to "isn't an amount in VND", """{"name":"X","price":0}""" to "isn't an amount",
            """{"price":1000}""" to "Missing name", """{"name":"X","card":"Amex"}""" to "Visa blue", """{"name":"X","card":"4111 1111 1111 1111"}""" to "not a number",
            """{"line":"Netflix 260k visa 4111 1111 1111 1111"}""" to "not a number", """{"name":"X","note":"4111 1111 1111 1111"}""" to "not a number",
            """{"name":"X","next":"20/1"}""" to "Can't read the date", """{"name":"X","next":"2026-01-20"}""" to "", """{"name":"X","cancel_url":"http://x.y"}""" to "https://", """{"name":"X","every":0}""" to "How often",
        )) assertTrue(why in client.refused(ai, "create_subscription", args), args)
        // Nothing that is sent can make the server write out a number of two billion digits, or read a page as a price.
        for (price in listOf("1e2000000000", "1e-2000000000", "1E+40", "9".repeat(5_000), "\"1${".000".repeat(20_000)}\""))
            assertTrue("isn't an amount in VND" in client.refused(ai, "create_subscription", "{\"name\":\"X\",\"price\":$price}"), price.take(20))
        assertTrue("too long" in client.refused(ai, "create_subscription", "{\"line\":\"Netflix 1${".000".repeat(20_000)}\"}"))
        assertEquals("260,000 ₫", client.ok(ai, "update_subscription", "{\"subscription\":\"Gym\",\"price\":2.6e5}").text("price"))
        phone.sync()
        assertEquals(setOf("Internet", "Gym", "Spotify", "Notion", "Claude"), phone.subs.board().all.map { it.sub.name }.toSet(), "what is refused leaves nothing behind")
    }

    @Test
    fun subscriptionIsChangedPaidCancelledAndDeleted() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val phone = Phone(client, client.loginToken("Phone"))
        phone.pick("VND")
        client.ok(ai, "create_subscription", """{"line":"Netflix 260k ngày 20"}""")
        client.ok(ai, "create_subscription", """{"name":"Internet","price":275000,"next":"2027-01-16","by_hand":true}""")
        wall += 7 * 86_400_000L // 22 January
        // By hand: late until it is paid.
        val late = client.ok(ai, "list_subscriptions").rows("needs_answer").single()
        assertEquals(listOf("Internet", "payment", "6 days late"), late.texts("name", "needs", "status"))
        assertEquals(listOf("2027-01-16"), late["open_payments"]!!.jsonArray.map { it.jsonPrimitive.content })
        val paid = client.ok(ai, "mark_subscription_paid", """{"subscription":"internet"}""")["payment"]!!.jsonObject
        assertEquals(listOf("2027-01-16", "Paid 22 Jan", "275,000 ₫"), paid.texts("due", "status", "amount"))
        // Paid ahead with an amount is the next one, not last month's put right.
        assertEquals("2027-02-16", client.ok(ai, "mark_subscription_paid", """{"subscription":"Internet","amount":"280k"}""")["payment"]!!.jsonObject.text("due"))
        client.ok(ai, "mark_subscription_paid", """{"subscription":"Internet","due":"2027-02-16","undo":true}""")
        assertEquals("2027-02-16", client.ok(ai, "list_subscriptions", """{"subscription":"Internet"}""").text("next"))
        // Pays itself: what is said about it is about the last one.
        val took = client.ok(ai, "mark_subscription_paid", """{"subscription":"Netflix","amount":270000}""")["payment"]!!.jsonObject
        assertEquals(listOf("2027-01-20", "270,000 ₫"), took.texts("due", "amount"))
        assertEquals("payment or skip", client.ok(ai, "mark_subscription_paid", """{"subscription":"Netflix","failed":true}""")["subscription"]!!.jsonObject.text("needs"))
        client.ok(ai, "mark_subscription_paid", """{"subscription":"Netflix","skip":true}""")
        assertTrue("Only one of" in client.refused(ai, "mark_subscription_paid", """{"subscription":"Netflix","skip":true,"failed":true}"""))
        assertTrue("Pass due" in client.refused(ai, "mark_subscription_paid", """{"subscription":"Netflix","undo":true}"""))
        assertTrue("isn't an amount in VND" in client.refused(ai, "mark_subscription_paid", """{"subscription":"Netflix","amount":"${'$'}10"}"""))
        // A new price starts at the next date; the old one is history.
        val dearer = client.ok(ai, "update_subscription", """{"subscription":"Netflix","price":"300k"}""")
        assertEquals(listOf("260,000 ₫" to "2027-01-20", "300,000 ₫" to "2027-02-20"), dearer.rows("prices").map { it.text("price") to it.text("since") })
        val moved = client.ok(ai, "update_subscription", """{"subscription":"Netflix","name":"Netflix Premium","unit":"year","next":"2027-03-01","ask_every":0,"by_hand":true}""")
        assertEquals(listOf("Netflix Premium", "yearly", "2027-03-01", "300,000 ₫"), moved.texts("name", "renews", "next", "price"))
        assertEquals(null, client.ok(ai, "update_subscription", """{"subscription":"Netflix","price":null}""").text("price"))
        // All or nothing: a bad date takes the new name back with it.
        client.refused(ai, "update_subscription", """{"subscription":"Internet","name":"Fibre","next":"2026-01-01"}""")
        assertTrue("No subscription named" in client.refused(ai, "list_subscriptions", """{"subscription":"Fibre"}"""))
        // Cancelled until a date, and back again.
        val over = client.ok(ai, "cancel_subscription", """{"subscription":"Internet","usable_until":"2027-02-10"}""")
        assertEquals(listOf("2027-01-22", "2027-02-10", null), over.texts("cancelled_on", "usable_until", "next"))
        assertTrue(client.ok(ai, "list_subscriptions")["cancelled"] == null)
        assertEquals("Internet", client.ok(ai, "list_subscriptions", """{"include_cancelled":true}""").rows("cancelled").single().text("name"))
        assertTrue("renew_from" in client.refused(ai, "update_subscription", """{"subscription":"Internet","price":1000}"""))
        val back = client.ok(ai, "update_subscription", """{"subscription":"Internet","renew_from":"2027-02-16","price":290000}""")
        assertEquals(listOf("2027-02-16", "290,000 ₫", null), back.texts("next", "price", "cancelled_on"))
        // Two that match: it asks which.
        val second = client.ok(ai, "create_subscription", """{"name":"Internet"}""").text("id")!!
        assertTrue(second in client.refused(ai, "delete_subscription", """{"subscription":"Internet"}"""))
        assertEquals("Deleted Internet", client.tool(ai, "delete_subscription", """{"subscription":"$second"}""").first)
        phone.sync()
        assertEquals(setOf("Internet", "Netflix Premium"), phone.subs.board().all.map { it.sub.name }.toSet())
        assertTrue(phone.store.list(EntityTypes.subTerm).none { it.subId == second })
        val db = ServerDb(dir.resolve("zentask.db"))
        val audit = db.auditRows()
        db.close()
        assertTrue(audit.last().let { (tool, changes) -> tool == "delete_subscription" && "\"Internet\"" in changes && "subTerm" in changes }, audit.last().toString())
        assertTrue(audit.none { it.first == "list_subscriptions" })
    }

    @Test
    fun subscriptionsSummary() = testApplication {
        server()
        val ai = client.loginToken("Claude Code")
        val phone = Phone(client, client.loginToken("Phone"))
        phone.pick("VND")
        assertEquals("Nothing renews this month", client.ok(ai, "summarize_subscriptions").text("summary"))
        val netflix = client.ok(ai, "create_subscription", """{"line":"Netflix 260k ngày 20"}""").text("id")!!
        client.ok(ai, "create_subscription", """{"name":"Gym","next":"2027-01-25","by_hand":true}""")
        phone.sync()
        phone.subs.actions.addPerson(netflix, "Lan", null)
        phone.sync()
        wall += 6 * 86_400_000L // 21 January
        val s = client.ok(ai, "summarize_subscriptions")
        assertEquals(listOf("2027-01-20" to "260,000 ₫", "2027-01-25" to null).drop(1), s.rows("renews").map { it.text("date") to it.text("price") })
        assertEquals(listOf("130,000 ₫", "1,560,000 ₫", "0 ₫"), listOf("a_month", "a_year", "left_this_month").map { s["money"]!!.jsonObject.text(it) })
        assertEquals("1", s.text("without_price"))
        assertEquals(listOf(listOf("Netflix", "Lan", "Owes 130,000 ₫")), s.rows("who_owes").map { o -> o.texts("subscription", "person", "status") })
        // No tool can touch the currency.
        val tools = client.rpc(ai, "tools/list")["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject }.filter { "subscription" in it.text("name")!! }
        assertEquals(7, tools.size)
        assertTrue(tools.none { "currency" in it["inputSchema"]!!.jsonObject["properties"]!!.jsonObject })
        assertTrue(tools.single { it["annotations"]!!.jsonObject["destructiveHint"]!!.jsonPrimitive.boolean }.text("name") == "delete_subscription")
    }
}
