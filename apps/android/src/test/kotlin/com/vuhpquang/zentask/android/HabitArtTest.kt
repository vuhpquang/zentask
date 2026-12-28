package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.ArtInk
import com.vuhpquang.zentask.android.ui.ArtPath
import com.vuhpquang.zentask.android.ui.HabitArtData
import com.vuhpquang.zentask.habits.HabitIcons
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HabitArtTest {
    /** The very files Gradle bundles. */
    private val art = File("../../art/habits").let { d -> fun(name: String) = File(d, "$name.json").readText() }
    private val data = HabitArtData.parse(art("habit-icons"), art("reward-icons"), art("art"))

    @Test fun readsPaths() {
        val p = ArtPath.parse("M 1 2 L 3 4 5 6 Q 7 8 9 10 C 1 2 3 4 5 -6.5 Z M 0 0")
        assertEquals(listOf('M', 'L', 'L', 'Q', 'C', 'Z', 'M'), p.ops)
        val at = mutableListOf<Int>()
        p.walk { _, i -> at += i }
        assertEquals(listOf(0, 2, 4, 6, 10, 16, 16), at)
        assertEquals(-6.5f, p.points[15])
    }

    @Test fun moreNumbersAfterAMoveAreLines() = assertEquals(listOf('M', 'L'), ArtPath.parse("M 1 2 3 4").ops)

    @Test fun rejectsPathsItCannotDraw() {
        assertFailsWith<IllegalArgumentException> { ArtPath.parse("M 1 2 L 3") }
        assertFailsWith<IllegalStateException> { ArtPath.parse("M 1 2 A 3 4") }
    }

    @Test fun everyPickableIconIsDrawn() {
        assertEquals(100, HabitIcons.ALL.size)
        for (i in HabitIcons.ALL) assertTrue(data.icons[i.id]?.layers.orEmpty().isNotEmpty(), i.id)
        for (t in HabitIcons.TONES) assertNotEquals(data.tone(t, dark = false).tile, data.tone(t, dark = true).tile, t)
    }

    @Test fun layersKeepTheirOrderAndWidth() {
        val glass = data.icons.getValue("glass")
        assertEquals(listOf(ArtInk.Main, ArtInk.Ink), glass.layers.map { it.ink })
        assertContentEquals(listOf(null, 3.2f), glass.layers.map { it.width })
    }

    @Test fun theShieldIsNotOffered() {
        assertTrue(data.rewards.none { it.id == HabitArtData.SHIELD })
        assertNotNull(data.reward(HabitArtData.SHIELD))
        assertTrue(data.rewards.all { it.price > 0 })
    }

    @Test fun badgesHaveBothLooks() {
        assertEquals(20, data.badges.size)
        for (b in data.badges.values) for (dark in listOf(true, false)) {
            assertTrue(b.earned.layers(dark).isNotEmpty() && b.locked.layers(dark).isNotEmpty(), b.id)
        }
        assertEquals("66", data.badges.getValue("row_66").number)
    }

    @Test
    fun aRewardCanLookLikeAnyDrawing() {
        val all = data.rewardChoices("")
        assertEquals(HabitArtData.TREATS, all.first().first)
        assertEquals(data.rewards.map { it.id }, all.first().second.map { it.id })
        val ids = all.flatMap { it.second }.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "nothing is offered twice")
        assertEquals(HabitIcons.ALL.map { it.id }.toSet() + data.rewards.map { it.id }, ids.toSet())
        for (g in all) for (i in g.second) assertTrue(data.reward(i.id) === i, "${i.id} is drawn as it was picked")
    }

    @Test
    fun rewardsAreSearchedByNameAndKeyword() {
        val found = data.rewardChoices("cof")
        assertTrue("coffee" in found.first { it.first == HabitArtData.TREATS }.second.map { it.id })
        assertEquals(emptyList(), data.rewardChoices("zzz"))
    }
}
