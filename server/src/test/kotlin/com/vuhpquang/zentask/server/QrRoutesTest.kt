package com.vuhpquang.zentask.server

import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.server.auth.NetworkKeys
import com.vuhpquang.zentask.server.auth.Places
import com.vuhpquang.zentask.server.auth.RELEASE_SIGNER
import com.vuhpquang.zentask.server.auth.parseAddress
import com.vuhpquang.zentask.server.store.ServerDb
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DEVICE_NEWS_MS
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.LoginResponse
import com.vuhpquang.zentask.sync.QrAsk
import com.vuhpquang.zentask.sync.QrCreated
import com.vuhpquang.zentask.sync.QrStatus
import com.vuhpquang.zentask.sync.SyncResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The QR sign-in and the devices over HTTP, with several devices against one server. */
class QrRoutesTest {
    private var now = 1_000_000_000_000L

    private fun run(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { module(testConfig(), now = { now }) }
        block()
    }

    private suspend fun HttpClient.call(method: HttpMethod, path: String, token: String? = null, body: String? = null, ip: String = "203.0.113.7"): HttpResponse =
        request(path) {
            this.method = method
            token?.let { bearerAuth(it) }
            header("CF-Connecting-IP", ip)
            body?.let { contentType(ContentType.Application.Json); setBody(it) }
        }

    private suspend fun HttpClient.ask(ip: String = "203.0.113.7"): QrCreated {
        val res = call(HttpMethod.Post, "/v1/auth/qr", body = """{"name":"MacBook","app":"ZenTask for Mac","platform":"mac"}""", ip = ip)
        assertEquals(HttpStatusCode.Created, res.status, res.bodyAsText())
        return ZenJson.decodeFromString(QrCreated.serializer(), res.bodyAsText())
    }

    private suspend fun HttpClient.poll(c: QrCreated): QrStatus {
        now += 2_000
        return ZenJson.decodeFromString(QrStatus.serializer(), call(HttpMethod.Get, "/v1/auth/qr/${c.id}", c.secret).bodyAsText())
    }

    private suspend fun HttpClient.open(c: QrCreated, token: String, ip: String = "203.0.113.7") = call(HttpMethod.Post, "/v1/auth/qr/open", token, """{"code":"${c.code}"}""", ip)

    private suspend fun HttpClient.letIn(phone: String): QrStatus {
        val c = ask()
        val ask = ZenJson.decodeFromString(QrAsk.serializer(), open(c, phone).bodyAsText())
        val number = poll(c).number
        assertEquals(HttpStatusCode.NoContent, call(HttpMethod.Post, "/v1/auth/qr/${ask.id}/answer", phone, """{"allow":true,"number":$number}""").status)
        return poll(c)
    }

    private suspend fun HttpClient.account(token: String) = ZenJson.decodeFromString(AccountInfo.serializer(), call(HttpMethod.Get, "/v1/account", token).bodyAsText())

    private suspend fun HttpClient.mcpToken(): String {
        val res = call(HttpMethod.Post, "/v1/auth/login", body = """{"password":"$TEST_PASSWORD","deviceName":"Claude","scope":"mcp"}""")
        return ZenJson.decodeFromString(LoginResponse.serializer(), res.bodyAsText()).token
    }

    @Test fun aPhoneLetsAMacIn() = run {
        val phone = client.loginToken("Pixel 9")
        val done = client.letIn(phone)
        val mac = done.token!!
        assertEquals(HttpStatusCode.OK, client.call(HttpMethod.Post, "/v1/sync", mac, """{"checkpoint":0,"changes":[]}""").status, "a full session")
        val seen = client.account(mac)
        assertEquals(listOf("Pixel 9", "MacBook"), seen.devices.map { it.name })
        val me = seen.devices.single { it.current }
        assertEquals(listOf(done.deviceId, "qr", "Pixel 9", "mac"), listOf(me.id, me.madeBy, me.approvedByName, me.platform))
        assertEquals(listOf(me.id), seen.devices.first().letIn)
        assertTrue(seen.phoneSignIn)
    }

    @Test fun theDeviceThatCameInByQrMustTypeThePasswordFirst() = run {
        val mac = client.letIn(client.loginToken("Pixel 9")).token!!
        val refused = client.open(client.ask(), mac)
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("""{"error":"password_needed"}""", refused.bodyAsText())
        assertEquals(HttpStatusCode.UnprocessableEntity, client.call(HttpMethod.Post, "/v1/auth/confirm", mac, """{"password":"nope"}""").status)
        assertEquals(HttpStatusCode.Forbidden, client.open(client.ask(), mac).status)
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Post, "/v1/auth/confirm", mac, """{"password":"$TEST_PASSWORD"}""").status)
        assertEquals(HttpStatusCode.OK, client.open(client.ask(), mac).status)
    }

    /** Refusing isn't enough: what was refused must not have happened either. */
    @Test fun aRefusedDeviceChangesNothing() = run {
        val phone = client.loginToken("Pixel 9")
        val mac = client.letIn(phone).token!!
        suspend fun names() = client.account(phone).devices.map { it.name }

        // Letting another one in: the code isn't touched, and answering it anyway does nothing.
        val c = client.ask()
        assertEquals(HttpStatusCode.Forbidden, client.open(c, mac).status)
        assertEquals("waiting", client.poll(c).state, "not even seen")
        client.call(HttpMethod.Post, "/v1/auth/qr/${c.id}/answer", mac, """{"allow":true,"number":11}""")
        client.call(HttpMethod.Post, "/v1/auth/qr/${c.id}/answer", mac, """{"allow":false}""")
        assertEquals("waiting", client.poll(c).state)
        val ask = ZenJson.decodeFromString(QrAsk.serializer(), client.open(c, phone).bodyAsText())
        val number = client.poll(c).number
        client.call(HttpMethod.Post, "/v1/auth/qr/${ask.id}/answer", mac, """{"allow":true,"number":$number}""")
        assertEquals("seen", client.poll(c).state, "only the phone that opened it answers")
        assertEquals(listOf("Pixel 9", "MacBook"), names())

        // Making a token takes the password, whoever asks.
        for (scope in listOf("full", "mcp")) {
            val res = client.call(HttpMethod.Post, "/v1/auth/login", mac, """{"password":"","deviceName":"Claude","scope":"$scope"}""")
            assertEquals(HttpStatusCode.Unauthorized, res.status)
        }
        assertEquals(listOf("Pixel 9", "MacBook"), names())

        // The switch: off from anywhere, on only with the password.
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Put, "/v1/account/phone-sign-in", mac, """{"on":false}""").status)
        assertFalse(client.account(phone).phoneSignIn)
        val refused = client.call(HttpMethod.Put, "/v1/account/phone-sign-in", mac, """{"on":true}""")
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("""{"error":"password_needed"}""", refused.bodyAsText())
        assertFalse(client.account(phone).phoneSignIn, "still off")
        assertEquals(HttpStatusCode.NotFound, client.call(HttpMethod.Post, "/v1/auth/qr", body = """{"name":"x","app":"y"}""").status)
        client.call(HttpMethod.Post, "/v1/auth/confirm", mac, """{"password":"nope"}""")
        client.call(HttpMethod.Put, "/v1/account/phone-sign-in", mac, """{"on":true}""")
        assertFalse(client.account(phone).phoneSignIn, "a wrong password opens nothing")
        client.call(HttpMethod.Post, "/v1/auth/confirm", mac, """{"password":"$TEST_PASSWORD"}""")
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Put, "/v1/account/phone-sign-in", mac, """{"on":true}""").status)
        assertTrue(client.account(phone).phoneSignIn)
    }

    @Test fun confirmingSharesTheLimitOnWrongPasswords() = run {
        val phone = client.loginToken("Pixel 9")
        repeat(3) { assertEquals(HttpStatusCode.Unauthorized, client.login(password = "bad").status) }
        repeat(2) { assertEquals(HttpStatusCode.UnprocessableEntity, client.call(HttpMethod.Post, "/v1/auth/confirm", phone, """{"password":"bad"}""").status) }
        assertEquals(HttpStatusCode.TooManyRequests, client.call(HttpMethod.Post, "/v1/auth/confirm", phone, """{"password":"$TEST_PASSWORD"}""").status)
        assertEquals(HttpStatusCode.TooManyRequests, client.login().status)
    }

    @Test fun aFloodOfCodesDoesntLockThePassword() = run {
        repeat(6) { client.ask() }
        val res = client.call(HttpMethod.Post, "/v1/auth/qr", body = """{"name":"x","app":"y"}""")
        assertEquals(HttpStatusCode.TooManyRequests, res.status)
        client.ask(ip = "198.51.100.4")
        assertEquals(HttpStatusCode.OK, client.login().status)
    }

    @Test fun mcpTokensCantTouchAnyOfIt() = run {
        val mcp = client.mcpToken()
        val c = client.ask()
        assertEquals(HttpStatusCode.Forbidden, client.open(c, mcp).status)
        assertEquals("""{"error":"forbidden"}""", client.open(c, mcp).bodyAsText())
        for ((m, p) in listOf(
            HttpMethod.Post to "/v1/auth/qr/${c.id}/answer", HttpMethod.Post to "/v1/auth/confirm", HttpMethod.Get to "/v1/account",
            HttpMethod.Put to "/v1/account/phone-sign-in", HttpMethod.Delete to "/v1/devices", HttpMethod.Delete to "/v1/devices/current",
        )) assertEquals(HttpStatusCode.Forbidden, client.call(m, p, mcp, "{}").status, "$m $p")
        assertEquals("waiting", client.poll(c).state)
    }

    @Test fun wrongNumberSecondPhoneAndClosedScreen() = run {
        val phone = client.loginToken("Pixel 9")
        val second = client.loginToken("Pixel 7")
        val c = client.ask()
        val ask = ZenJson.decodeFromString(QrAsk.serializer(), client.open(c, phone).bodyAsText())
        assertEquals("""{"error":"code_used"}""", client.open(c, second).bodyAsText())
        val wrong = ask.numbers.first { it != client.poll(c).number }
        val res = client.call(HttpMethod.Post, "/v1/auth/qr/${ask.id}/answer", phone, """{"allow":true,"number":$wrong}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, res.status)
        assertEquals("refused", client.poll(c).state)
        assertEquals(HttpStatusCode.Conflict, client.call(HttpMethod.Post, "/v1/auth/qr/${ask.id}/answer", phone, """{"allow":true,"number":$wrong}""").status)
        val closed = client.ask()
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Delete, "/v1/auth/qr/${closed.id}", closed.secret).status)
        assertEquals("""{"error":"code_gone"}""", client.open(closed, phone).bodyAsText())
        assertEquals(HttpStatusCode.NotFound, client.call(HttpMethod.Get, "/v1/auth/qr/${closed.id}", closed.secret).status)
        assertEquals(HttpStatusCode.Unauthorized, client.call(HttpMethod.Get, "/v1/auth/qr/${closed.id}").status)
    }

    @Test fun theSwitch() = run {
        val phone = client.loginToken("Pixel 9")
        val waiting = client.ask()
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Put, "/v1/account/phone-sign-in", phone, """{"on":false}""").status)
        assertFalse(client.account(phone).phoneSignIn)
        assertEquals("refused", client.poll(waiting).state)
        assertEquals(HttpStatusCode.NotFound, client.call(HttpMethod.Post, "/v1/auth/qr", body = """{"name":"x","app":"y"}""").status)
        client.call(HttpMethod.Put, "/v1/account/phone-sign-in", phone, """{"on":true}""")
        client.ask()
    }

    @Test fun signingOutAPhoneWithWhatItLetIn() = run {
        val keep = client.loginToken("Mac mini")
        val phone = client.loginToken("Pixel 9")
        val phoneId = client.account(phone).devices.single { it.current }.id
        val alone = client.letIn(phone).token!!
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Delete, "/v1/devices/$phoneId", keep).status)
        assertEquals(HttpStatusCode.OK, client.call(HttpMethod.Get, "/v1/account", alone).status, "stays unless asked for")
        assertEquals("Pixel 9", client.account(keep).devices.single { it.name == "MacBook" }.approvedByName, "its name stays known")

        val again = client.loginToken("Pixel 9")
        val tablet = client.letIn(again)
        client.call(HttpMethod.Post, "/v1/auth/confirm", tablet.token, """{"password":"$TEST_PASSWORD"}""")
        val watch = client.letIn(tablet.token!!)
        val againId = client.account(again).devices.single { it.current }.id
        assertEquals(setOf(tablet.deviceId, watch.deviceId), client.account(keep).devices.single { it.id == againId }.letIn.toSet())
        client.call(HttpMethod.Delete, "/v1/devices/$againId?letIn=true", keep)
        for (t in listOf(again, tablet.token, watch.token)) assertEquals(HttpStatusCode.Unauthorized, client.call(HttpMethod.Get, "/v1/account", t).status)
        assertEquals(HttpStatusCode.OK, client.call(HttpMethod.Get, "/v1/account", alone).status)
    }

    @Test fun signingItselfOutAndAllOthers() = run {
        val a = client.loginToken("A"); val b = client.loginToken("B"); val c = client.loginToken("C"); val mcp = client.mcpToken()
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Delete, "/v1/devices/current", a).status)
        assertEquals(HttpStatusCode.Unauthorized, client.call(HttpMethod.Get, "/v1/account", a).status)
        assertEquals(HttpStatusCode.NoContent, client.call(HttpMethod.Delete, "/v1/devices", b).status)
        assertEquals(listOf("B"), client.account(b).devices.map { it.name })
        assertEquals(HttpStatusCode.Unauthorized, client.call(HttpMethod.Get, "/v1/account", c).status)
        assertEquals(HttpStatusCode.Unauthorized, client.call(HttpMethod.Post, "/mcp", mcp, "{}").status)
    }

    @Test fun syncSaysThatADeviceCameIn() = run {
        val mac = client.loginToken("Mac mini")
        val phone = client.loginToken("Pixel 9")
        suspend fun news(t: String) = ZenJson.decodeFromString(SyncResponse.serializer(), client.call(HttpMethod.Post, "/v1/sync", t, """{"checkpoint":0,"changes":[]}""").bodyAsText()).deviceNews
        assertEquals(0, news(mac))
        client.letIn(phone)
        assertTrue(news(mac) > 0)
        assertEquals(0, news(phone))
    }

    /** A device that got in and signed the others out: whoever signs in again must still hear of it. */
    @Test fun aSessionMadeAfterwardsHearsOfItForAWeek() = run {
        val stranger = client.letIn(client.loginToken("Pixel 9"))
        val cameIn = now
        client.call(HttpMethod.Delete, "/v1/devices", stranger.token)
        now += 60_000
        val again = client.loginToken("Pixel 9")
        suspend fun news() = ZenJson.decodeFromString(SyncResponse.serializer(), client.call(HttpMethod.Post, "/v1/sync", again, """{"checkpoint":0,"changes":[]}""").bodyAsText()).deviceNews
        assertTrue(news() in cameIn - 10_000..cameIn)
        now = cameIn + DEVICE_NEWS_MS - 60_000
        assertTrue(news() > 0)
        now = cameIn + DEVICE_NEWS_MS + 60_000
        assertEquals(0, news())
    }

    @Test fun oldClientsSeeWhatTheySawBefore() = run {
        val token = client.loginToken("old app")
        val list = ZenJson.decodeFromString(ListSerializer(DeviceInfo.serializer()), client.call(HttpMethod.Get, "/v1/devices", token).bodyAsText())
        assertEquals("old app", list.single().name)
        assertNull(list.single().platform)
        assertEquals("password", list.single().madeBy)
    }

    @Test fun placeAndNetworkComeFromTheServer() = run {
        val phone = client.loginToken("Pixel 9")
        val ask = ZenJson.decodeFromString(QrAsk.serializer(), client.open(client.ask(ip = "2001:db8:1:2:aaaa::1"), phone, ip = "2001:db8:1:2:bbbb::9").bodyAsText())
        assertTrue(ask.sameNetwork, "the same /64")
        assertNull(ask.place, "no city database, no place")
        assertFalse(ZenJson.decodeFromString(QrAsk.serializer(), client.open(client.ask(), phone, ip = "2001:db8:1:2:bbbb::9").bodyAsText()).sameNetwork)
    }

    @Test fun nothingSecretIsStored() {
        val dir = Files.createTempDirectory("zentask-qr-store")
        testApplication {
            application { module(testConfig(dir), now = { now }) }
            val c = client.ask()
            val token = client.letIn(client.loginToken("Pixel 9")).token!!
            val bytes = Files.list(dir).toList().filter { Files.isRegularFile(it) }.joinToString("") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
            for (s in listOf(c.secret, c.code, token, "203.0.113.7")) assertFalse(bytes.contains(s))
        }
    }

    @Test fun devicesOfAnOlderDatabaseWereMadeWithThePassword() {
        val file = Files.createTempDirectory("zentask-old").resolve("zentask.db")
        DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
            c.createStatement().use { it.execute("CREATE TABLE devices (id TEXT PRIMARY KEY, name TEXT NOT NULL, token_hash TEXT NOT NULL UNIQUE, created_at INTEGER NOT NULL, last_seen_at INTEGER NOT NULL, revoked_at INTEGER, scope TEXT NOT NULL DEFAULT 'full')") }
            c.createStatement().use { it.execute("INSERT INTO devices VALUES ('a', 'MacBook', 'h', 1, 2, NULL, 'full')") }
        }
        repeat(2) {
            ServerDb(file).use { db ->
                val d = db.deviceByTokenHash("h")!!
                assertEquals(listOf("password", null, null, null), listOf(d.madeBy, d.approvedBy, d.place, d.platform))
            }
        }
    }

    @Test fun linkPageAndAssetLinks() = run {
        val page = client.call(HttpMethod.Get, "/link")
        assertEquals(HttpStatusCode.OK, page.status)
        val csp = page.headers["Content-Security-Policy"]!!
        assertTrue("frame-ancestors 'none'" in csp && "script-src 'sha256-" in csp && "default-src 'none'" in csp)
        assertEquals("no-referrer", page.headers["Referrer-Policy"])
        val links = client.call(HttpMethod.Get, "/.well-known/assetlinks.json")
        assertEquals(ContentType.Application.Json, links.contentType()?.withoutParameters())
        val text = links.bodyAsText()
        assertTrue(RELEASE_SIGNER in text && "\"com.vuhpquang.zentask\"" in text)
        assertFalse(".dev" in text)
    }

    @Test fun addresses() {
        for (bad in listOf(null, "", "localhost", "abc", "example.com", "1.2.3", "1.2.3.4.5", "zz::1", "1.2.3.4, 5.6.7.8")) assertNull(parseAddress(bad), "$bad")
        val keys = NetworkKeys()
        fun key(t: String) = keys.of(parseAddress(t))
        assertEquals(key("203.0.113.7"), key("::ffff:203.0.113.7"))
        assertNotEquals(key("203.0.113.7"), key("203.0.113.8"))
        assertEquals(key("2001:db8:1:2::1"), key("2001:db8:1:2:ffff:ffff:ffff:ffff"))
        assertNotEquals(key("2001:db8:1:2::1"), key("2001:db8:1:3::1"))
        assertNotEquals(key("203.0.113.7"), NetworkKeys().of(parseAddress("203.0.113.7")), "another process, other keys")
        assertFalse("203" in key("203.0.113.7") && "113" in key("203.0.113.7"))
    }

    @Test fun placesWithoutAFile() {
        assertNull(Places(null).of(parseAddress("8.8.8.8")))
        assertNull(Places(File("/nowhere/city.mmdb").toPath()).of(parseAddress("8.8.8.8")))
    }

    /** With the real file, where there is one (Pulse's copy next door in the hub); skipped elsewhere. */
    @Test fun placesWithPulsesFile() {
        val file = File("../../pulse/data/geo/dbip-city-lite.mmdb").takeIf { it.exists() } ?: return
        val place = Places(file.toPath()).of(parseAddress("113.161.1.1"))
        assertTrue(!place.isNullOrBlank() && '(' !in place, "$place")
        assertNull(Places(file.toPath()).of(parseAddress("127.0.0.1")))
        assertNull(Places(file.toPath()).of(parseAddress("192.168.1.4")))
    }
}

/** `CF-Connecting-IP` is trusted because the port is published on this machine only. */
class ComposeFileTest {
    @Test fun theServerIsPublishedOnLoopbackOnly() {
        val lines = File("../docker-compose.yml").readLines().map { it.trim() }
        val ports = lines.dropWhile { it != "ports:" }.drop(1).takeWhile { it.startsWith("- ") }
        assertEquals(listOf("- \"127.0.0.1:3100:3100\""), ports)
        assertFalse(lines.any { it.startsWith("network_mode") || it.startsWith("expose") })
    }
}
