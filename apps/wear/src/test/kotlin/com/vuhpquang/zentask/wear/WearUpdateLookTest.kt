package com.vuhpquang.zentask.wear

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WearUpdateLookTest {
    @Test fun percentHasItsOwnLine() {
        val look = UpdateLook.of(WearUpdater.State.Downloading(100), keepOn = false)!!
        assertEquals("Downloading", look.title)
        assertEquals(listOf("100%", "Tap to keep on"), look.lines)
        assertEquals(UpdateLook.Tap.KEEP_ON, look.tap)
        assertEquals("Screen stays on", UpdateLook.of(WearUpdater.State.Downloading(8), keepOn = true)!!.lines[1])
    }

    @Test fun aLostConfirmationCanBeOpenedAgain() {
        assertEquals(UpdateLook.Tap.INSTALL, UpdateLook.of(WearUpdater.State.NeedsConfirm, keepOn = true)!!.tap)
    }

    @Test fun screenStaysOnOnlyWhileTheUpdateRuns() {
        assertTrue(UpdateLook.keepsScreenOn(WearUpdater.State.Downloading(1), keepOn = true))
        assertTrue(UpdateLook.keepsScreenOn(WearUpdater.State.Installing, keepOn = true))
        assertFalse(UpdateLook.keepsScreenOn(WearUpdater.State.Downloading(1), keepOn = false))
        assertFalse(UpdateLook.keepsScreenOn(WearUpdater.State.NeedsConfirm, keepOn = true))
        assertFalse(UpdateLook.keepsScreenOn(WearUpdater.State.UpToDate, keepOn = true))
        assertNull(UpdateLook.of(WearUpdater.State.UpToDate, keepOn = true))
    }
}
