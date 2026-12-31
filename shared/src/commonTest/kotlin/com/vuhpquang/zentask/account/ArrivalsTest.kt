package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DEVICE_NEWS_MS
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.SyncApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** "MacBook signed in" on the other devices: it waits until it was shown, and is shown once. */
class ArrivalsTest {
    private val now = 1_000 * DEVICE_NEWS_MS
    private val store = ZenStore(createSqlDriver(null))
    private var asked = 0
    private var devices = listOf(device("me", null, now - 1, current = true), device("mac", "phone", now - 60_000))

    private fun device(id: String, by: String?, at: Long, current: Boolean = false) = DeviceInfo(id, id, at, now, approvedBy = by, current = current)

    /** A start of the app: same database, nothing in memory. */
    private fun account() = Account(
        SyncApi(HttpClient(MockEngine { asked++; respond(ZenJson.encodeToString(AccountInfo.serializer(), AccountInfo(devices, true))) }), SERVER, token = { "t" }), SERVER, store,
    )

    @Test fun waitsForSomebodyToShowItAndComesBackAfterARestart() = runTest {
        account().heard(now - 60_000) // nobody collects, and the app ends
        val again = account()
        again.heard(now - 60_000)
        assertEquals(listOf("mac"), again.arrivals.first { it.isNotEmpty() }.map { it.id }, "a screen that opens later still gets it")
        again.acknowledge(listOf("mac"))
        assertEquals(emptyList(), again.arrivals.value)
        again.heard(now - 60_000)
        account().run { heard(now - 60_000); assertEquals(emptyList(), arrivals.value, "told once") }
    }

    @Test fun asksOncePerNews() = runTest {
        val a = account()
        repeat(3) { a.heard(now - 60_000) }
        assertEquals(1, asked)
        a.heard(0)
        assertEquals(1, asked)
        devices = devices + device("watch", "phone", now - 30_000)
        a.heard(now - 30_000)
        assertEquals(listOf("mac", "watch"), a.arrivals.value.map { it.id })
        a.acknowledge(listOf("mac"))
        assertEquals(listOf("watch"), a.arrivals.value.map { it.id })
        assertEquals(listOf("watch"), account().run { heard(now - 30_000); arrivals.value.map { it.id } }, "only what wasn't shown")
    }

    @Test fun leavesOutItselfWhatItLetInPasswordsAndOldNews() = runTest {
        devices = listOf(
            device("me", "phone", now - 5, current = true), device("mine", "me", now - 5), device("typed", null, now - 5),
            device("old", "phone", now - DEVICE_NEWS_MS - 1), device("new", "phone", now - 5),
        )
        assertEquals(listOf("new"), account().run { heard(now - 5); arrivals.value.map { it.id } })
    }

    @Test fun signingInAgainAsksAgainButTellsOnce() = runTest {
        val a = account()
        a.heard(now - 60_000)
        a.startOver()
        a.heard(now - 60_000)
        assertEquals(listOf("mac"), a.arrivals.value.map { it.id })
        a.acknowledge(listOf("mac"))
        a.startOver()
        a.heard(now - 60_000)
        assertEquals(emptyList(), a.arrivals.value)
    }

    private companion object { const val SERVER = "https://zen.example" }
}
