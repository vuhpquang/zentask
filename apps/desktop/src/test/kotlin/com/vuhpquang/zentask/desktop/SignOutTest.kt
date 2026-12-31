package com.vuhpquang.zentask.desktop

import com.sun.net.httpserver.HttpServer
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.sync.SyncException
import kotlinx.coroutines.test.runTest
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignOutTest {
    private val prefs = Preferences.userRoot().node("zentask-test-${UUID.randomUUID()}")

    @AfterTest fun clean() = prefs.removeNode()

    private fun state(server: String = "http://127.0.0.1:9"): DesktopState {
        prefs.put("server.token", "made-up")
        val core = ZenTaskCore(null, server).also { it.token = "made-up" }
        return DesktopState(core, prefs, DesktopUpdater(null, "0.1.0", Files.createTempDirectory("zentask-signout").toFile(), prefs), previewSignedIn = true)
    }

    /** The server can't be reached: the devices this one let in are still signed in, so the session that can sign them out is kept. */
    @Test fun withTheOthersItWaitsForTheServer() = runTest {
        val state = state()
        assertFailsWith<SyncException> { state.signOutWithLetIn() }
        assertTrue(state.signedIn)
        assertEquals("made-up", prefs.get("server.token", null))
        assertEquals("made-up", state.core.token)
    }

    /** This session had ended already, maybe without the others: signed out here, and the sign-in card says to check. */
    @Test fun anEndedSessionIsNotReportedAsDone() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { it.sendResponseHeaders(401, -1); it.close() }
            start()
        }
        try {
            val state = state("http://127.0.0.1:${server.address.port}")
            state.signOutWithLetIn()
            assertEquals(false, state.signedIn)
            assertNull(prefs.get("server.token", null))
            assertEquals(DeviceText.ALREADY_OUT, state.ended)
        } finally {
            server.stop(0)
        }
    }

    @Test fun aloneItDoesNot() {
        val state = state()
        state.signOut()
        assertEquals(false, state.signedIn)
        assertNull(prefs.get("server.token", null))
        assertNull(state.core.token)
    }
}
