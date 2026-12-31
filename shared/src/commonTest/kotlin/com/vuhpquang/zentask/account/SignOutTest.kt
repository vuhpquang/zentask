package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** "Sign out all" on this device: the session is the only way to sign the others out, so it is kept until the server did it. */
class SignOutTest {
    private val calls = mutableListOf<String>()

    private fun core(answer: () -> HttpStatusCode) = ZenTaskCore(null, "https://zen.example", HttpClient(MockEngine {
        calls += "${it.method.value} ${it.url.encodedPathAndQuery}"
        respond("", answer())
    })).also { it.token = "t" }

    @Test fun staysSignedInWhenTheServerDidNotDoIt() = runTest {
        val busy = core { HttpStatusCode.InternalServerError }
        assertFailsWith<SyncException> { busy.signOutWithLetIn() }
        assertEquals("t", busy.token)
        val offline = core { throw IOException("offline") }
        assertEquals(SyncErrorKind.NETWORK, assertFailsWith<SyncException> { offline.signOutWithLetIn() }.kind)
        assertEquals("t", offline.token)
    }

    @Test fun signsOutOnceTheServerDid() = runTest {
        val core = core { HttpStatusCode.NoContent }
        assertEquals(SignedOut.DONE, core.signOutWithLetIn())
        assertNull(core.token)
        assertEquals(listOf("DELETE /v1/devices/current?letIn=true"), calls)
    }

    /** Somebody may have signed out this device alone: the ones it let in could still be there, so it must not look done. */
    @Test fun aSessionThatEndedBeforeIsNotASuccess() = runTest {
        val core = core { HttpStatusCode.Unauthorized }
        assertEquals(SignedOut.ALREADY_OUT, core.signOutWithLetIn())
        assertNull(core.token)
    }

    /** Only this device: at once, also offline. */
    @Test fun aloneItDoesNotWait() = runTest {
        val core = core { throw IOException("offline") }
        core.signOut()
        assertNull(core.token)
    }
}
