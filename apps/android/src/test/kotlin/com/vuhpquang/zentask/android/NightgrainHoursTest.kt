package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.freeSpot
import com.vuhpquang.zentask.tasks.MinuteSpan
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NightgrainHoursTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val day = LocalDate.of(2026, 12, 29)
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private fun row(kind: String, start: String, end: String, date: String = "2026-12-29", mark: Boolean = true, suggest: Boolean = true) =
        SharedHours.Row(kind, date, ms(start), ms(end), mark, suggest)

    @Test
    fun readsTheDaysOwnHours() {
        val hours = SharedHours.of(
            listOf(
                row("best", "2026-12-29T17:15", "2026-12-29T19:15"), row("weakest", "2026-12-29T12:30", "2026-12-29T14:30"),
                row("bedtime", "2026-12-30T00:15", "2026-12-30T00:15"), row("best", "2026-12-30T16:00", "2026-12-30T18:00", date = "2026-12-30"),
            ), day, zone,
        )!!
        assertEquals(1035..1155, hours.best!!.minutes(day, zone))
        assertEquals(750..870, hours.weakest!!.minutes(day, zone))
        assertEquals(1455, HourWindow(hours.bedtime!!, hours.bedtime!!).minutes(day, zone).first)
        assertEquals(true to true, hours.mark to hours.suggest)
    }

    @Test
    fun nothingSharedOrNonsenseIsNothing() {
        assertNull(SharedHours.of(emptyList(), day, zone))
        assertNull(SharedHours.of(listOf(row("best", "2026-12-29T19:15", "2026-12-29T17:15"), row("best", "2026-12-20T09:00", "2026-12-20T11:00"), row("score", "2026-12-29T09:00", "2026-12-29T11:00")), day, zone))
    }

    @Test
    fun theTitleStandsWhereNoBlockCoversIt() {
        fun spot(vararg busy: MinuteSpan) = freeSpot(1035, 1155, 25, busy.toList())
        assertEquals(1035, spot(MinuteSpan(600, 1035)))
        assertEquals(1050, spot(MinuteSpan(1140, 1260), MinuteSpan(1020, 1050)))
        assertEquals(1110, spot(MinuteSpan(1050, 1110)))
        assertNull(spot(MinuteSpan(1050, 1140)))
        assertNull(spot(MinuteSpan(900, 1200)))
    }
}
