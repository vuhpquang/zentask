@file:OptIn(ExperimentalCoroutinesApi::class)

package com.vuhpquang.zentask.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncSchedulerTest {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    private var syncs = 0

    @Test
    fun burstOfChangesSyncsOnceAfterDebounce() = runTest {
        val s = SyncScheduler(backgroundScope, changes, sync = { syncs++ })
        s.start()
        runCurrent()
        repeat(3) {
            changes.emit(Unit)
            advanceTimeBy(500)
        }
        assertEquals(0, syncs)
        advanceTimeBy(2_001)
        runCurrent()
        assertEquals(1, syncs)
    }

    @Test
    fun requestNowSyncsImmediately() = runTest {
        val s = SyncScheduler(backgroundScope, changes, sync = { syncs++ })
        s.start()
        s.requestNow()
        runCurrent()
        assertEquals(1, syncs)
    }

    @Test
    fun periodicTickSyncs() = runTest {
        val s = SyncScheduler(backgroundScope, changes, now = { currentTime }, sync = { syncs++ })
        s.start()
        advanceTimeBy(300_001)
        runCurrent()
        assertEquals(1, syncs)
        advanceTimeBy(300_000)
        runCurrent()
        assertEquals(2, syncs)
    }

    @Test
    fun stopCancelsTicks() = runTest {
        val s = SyncScheduler(backgroundScope, changes, sync = { syncs++ })
        s.start()
        s.stop()
        changes.emit(Unit)
        advanceTimeBy(3_600_000)
        runCurrent()
        assertEquals(0, syncs)
    }

    @Test
    fun failingSyncDoesNotStopScheduler() = runTest {
        val s = SyncScheduler(backgroundScope, changes, sync = { syncs++; error("boom") })
        s.start()
        s.requestNow()
        runCurrent()
        s.requestNow()
        runCurrent()
        assertEquals(2, syncs)
    }

    // ---- Coming back to the front ----

    @Test
    fun comingBackSyncsAtMostOnceInFifteenSeconds() = runTest {
        val s = SyncScheduler(backgroundScope, changes, now = { currentTime }, sync = { syncs++ })
        fun back(): Int { s.requestOnReturn(); runCurrent(); return syncs }
        s.start()
        s.requestNow()
        assertEquals(1, back(), "the start of the app is one sync, not two")
        advanceTimeBy(14_000)
        assertEquals(1, back())
        advanceTimeBy(1_000)
        assertEquals(2, back())
        repeat(20) { advanceTimeBy(1_000); back() }
        assertEquals(3, syncs, "in and out for twenty seconds")
        // An own change and "Sync now" wait for nothing.
        s.requestNow()
        runCurrent()
        assertEquals(4, syncs)
    }

    @Test
    fun comingBackWhileOneRunsAddsNone() = runTest {
        val answer = CompletableDeferred<Unit>()
        val s = SyncScheduler(backgroundScope, changes, now = { currentTime }, sync = { syncs++; answer.await() })
        s.start()
        s.requestNow()
        runCurrent()
        // A slow server: still at it after a minute.
        repeat(6) { advanceTimeBy(10_000); s.requestOnReturn(); runCurrent() }
        answer.complete(Unit)
        runCurrent()
        assertEquals(1, syncs)
        s.requestOnReturn()
        runCurrent()
        assertEquals(1, syncs, "it was there just now")
    }

    @Test
    fun wokenUpTheWaitAndTheReturnAreOneSync() = runTest {
        val s = SyncScheduler(backgroundScope, changes, now = { currentTime }, sync = { syncs++ })
        s.start()
        advanceTimeBy(299_999)
        s.requestOnReturn()
        advanceTimeBy(10)
        runCurrent()
        assertEquals(1, syncs)
    }

    @Test
    fun aClockPutBackDoesNotKeepItFromSyncing() = runTest {
        var wall = 10_000_000L
        val s = SyncScheduler(backgroundScope, changes, now = { wall }, sync = { syncs++ })
        s.start()
        s.requestNow()
        runCurrent()
        wall -= 3_600_000
        s.requestOnReturn()
        runCurrent()
        assertEquals(2, syncs)
    }

    @Test
    fun signedOutItAsksForNothing() = runTest {
        val s = SyncScheduler(backgroundScope, changes, now = { currentTime }, sync = { syncs++ })
        s.requestOnReturn()
        s.start()
        runCurrent()
        assertEquals(0, syncs)
    }
}
