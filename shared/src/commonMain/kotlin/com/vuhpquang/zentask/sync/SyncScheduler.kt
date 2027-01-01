package com.vuhpquang.zentask.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.time.Clock

/**
 * When to sync (spec §7): [debounceMs] after local changes settle, every [periodMs] while started
 * (the app starts it when active and stops it when inactive), and on [requestNow] (launch, sync button,
 * network back). Requests that pile up during a sync collapse into one. [requestOnReturn] is for an app that comes to the
 * front, as often as its owner likes: it asks for nothing when a sync runs, or was there in the last [returnGapMs].
 */
class SyncScheduler(
    private val scope: CoroutineScope,
    private val changes: Flow<Unit>,
    private val debounceMs: Long = 2_000,
    private val periodMs: Long = 300_000,
    private val returnGapMs: Long = 15_000,
    /** The time of day: what counts up from the start of the device stands still while that sleeps. */
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val sync: suspend () -> Any?,
) {
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** When a sync was last asked for, began or ended. */
    @Volatile private var lastAt: Long? = null
    @Volatile private var running = false

    /** Convenience: schedule [engine] on the store's local changes. */
    constructor(scope: CoroutineScope, engine: SyncEngine, changes: Flow<Unit>) :
        this(scope, changes, sync = { engine.syncOnce() })

    @OptIn(FlowPreview::class)
    fun start() {
        if (job != null) return
        job = scope.launch {
            launch { changes.debounce(debounceMs).collect { requests.trySend(Unit) } }
            launch {
                while (isActive) {
                    delay(periodMs)
                    // A device that wakes up is at the end of this wait and comes to the front in one moment: one sync for both.
                    requestOnReturn()
                }
            }
            for (request in requests) {
                running = true
                lastAt = now()
                try {
                    sync()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // SyncEngine reports failures through its status; never let one stop the scheduler.
                } finally {
                    lastAt = now()
                    running = false
                }
            }
        }
    }

    fun requestNow() {
        lastAt = now()
        requests.trySend(Unit)
    }

    fun requestOnReturn() {
        // A time before the last one means the clock was put right: then nothing is known about how long ago that was.
        if (job == null || running || lastAt?.let { now() - it in 0 until returnGapMs } == true) return
        requestNow()
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
