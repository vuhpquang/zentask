package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.sync.QrRequest
import com.vuhpquang.zentask.sync.QrState
import com.vuhpquang.zentask.sync.SyncApi
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock

/** What the new device shows. [until] is on this device's own clock, epoch ms. */
sealed interface QrStep {
    /** The server doesn't offer it (an old server, or switched off): only the password. */
    data object Off : QrStep
    data object Asking : QrStep
    data class Scan(val code: String, val link: String, val until: Long) : QrStep
    /** The phone has scanned: the number to pick there. */
    data class Pick(val number: Int, val until: Long) : QrStep
    /** [link]: the old code, drawn faded. */
    data class Expired(val link: String) : QrStep
    data object Refused : QrStep
    data object Done : QrStep
    data class Problem(val message: String) : QrStep
}

/**
 * Signs this device in with a phone (hub spec `2026-12-31-qr-sign-in-design.md`): asks the server for a code, shows it, and collects the session
 * once the phone said yes. One of these belongs to one screen: [show] when it is seen, [hide] when it is covered (nothing is asked then, the code
 * stays), [close] when it goes away.
 *
 * The secret stays in here. An ended code stays ended until [renew]: nothing asks the server on its own for more than two minutes.
 */
class QrSignIn internal constructor(
    private val api: SyncApi,
    private val server: String,
    private val scope: CoroutineScope,
    private val request: QrRequest,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** One thing at a time: a screen that closes can't be overtaken by an answer that was on its way. */
    private val one: CoroutineContext = Dispatchers.Default.limitedParallelism(1),
    private val signedIn: (token: String) -> Unit,
) {
    private class Held(val id: String, val secret: String, val code: String, val link: String, val until: Long)

    private val state = MutableStateFlow<QrStep>(QrStep.Asking)
    val step: StateFlow<QrStep> = state.asStateFlow()

    private var held: Held? = null
    private var job: Job? = null

    fun show() = act { start() }

    fun hide() = act { stop() }

    fun close() = act { leave() }

    /** "New code", and "Try again". */
    fun renew() = act {
        leave()
        start()
    }

    private fun act(what: () -> Unit) {
        scope.launch(one) { what() }
    }

    private fun start() {
        if (job?.isActive == true) return
        when (state.value) {
            is QrStep.Asking, is QrStep.Scan, is QrStep.Pick -> job = scope.launch(one) { run() }
            else -> {}
        }
    }

    private fun stop() {
        job?.cancel()
        job = null
    }

    private fun leave() {
        stop()
        held?.let { h -> scope.launch { try { api.qrClose(h.id, h.secret) } catch (_: SyncException) { /* It ends by itself. */ } } }
        held = null
        state.value = QrStep.Asking
    }

    private suspend fun run() {
        val h = held ?: ask() ?: return
        while (true) {
            delay(POLL_MS.coerceAtMost((h.until - wall()).coerceAtLeast(0)))
            // Read before the question: a yes given in the last second is still collected.
            val over = wall() >= h.until
            val status = try {
                api.qrPoll(h.id, h.secret)
            } catch (e: SyncException) {
                // No network for a moment, or asked too fast: the code is still good. Anything else ends it.
                if (over || (e.status != null && e.status != TOO_MANY && e.kind != SyncErrorKind.SERVER)) return end(QrStep.Expired(h.link))
                continue
            }
            when (status.state) {
                QrState.APPROVED -> {
                    val token = status.token ?: return end(QrStep.Expired(h.link))
                    signedIn(token)
                    return end(QrStep.Done)
                }
                QrState.REFUSED -> return end(QrStep.Refused)
                QrState.SEEN -> status.number?.let { state.value = QrStep.Pick(it, h.until) }
                QrState.EXPIRED -> return end(QrStep.Expired(h.link))
            }
            if (over) return end(QrStep.Expired(h.link))
        }
    }

    private fun end(step: QrStep) {
        held = null
        state.value = step
    }

    private suspend fun ask(): Held? = try {
        val c = api.qrAsk(request)
        Held(c.id, c.secret, c.code, QrLink.of(server, c.code), wall() + c.expiresIn).also {
            held = it
            state.value = QrStep.Scan(it.code, it.link, it.until)
        }
    } catch (e: SyncException) {
        state.value = when {
            e.status == NOT_FOUND || e.status == METHOD_NOT_ALLOWED || e.kind == SyncErrorKind.UNAUTHORIZED -> QrStep.Off
            e.status == TOO_MANY -> QrStep.Problem("Too many codes. Try again in a minute")
            e.kind == SyncErrorKind.NETWORK -> QrStep.Problem("No connection to the server")
            else -> QrStep.Problem("The server didn't answer")
        }
        null
    }

    private companion object {
        const val POLL_MS = 2_000L
        const val NOT_FOUND = 404
        const val METHOD_NOT_ALLOWED = 405
        const val TOO_MANY = 429
    }
}
