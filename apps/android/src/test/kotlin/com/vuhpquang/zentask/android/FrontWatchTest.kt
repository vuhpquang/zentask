package com.vuhpquang.zentask.android

import kotlin.test.Test
import kotlin.test.assertEquals

class FrontWatchTest {
    private val said = mutableListOf<String>()
    private val watch = FrontWatch({ said += "front" }, { said += "away" })

    @Test
    fun comingBackIsSaidOnce() {
        watch.started()
        // A page of its own over the first one: the new one starts before the old one stops.
        watch.started(); watch.stopped(false)
        assertEquals(listOf("front"), said)
        watch.stopped(false)
        watch.started()
        assertEquals(listOf("front", "away", "front"), said)
    }

    @Test
    fun builtAgainForOtherColoursIsNoReturn() {
        watch.started()
        watch.stopped(true)
        watch.started()
        assertEquals(listOf("front"), said)
        watch.stopped(false)
        watch.started()
        assertEquals(listOf("front", "away", "front"), said)
    }
}
