package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.sync.DeviceInfo
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccountTextTest {
    private val server = "https://zen.example"

    @Test fun readsACodeFromWhatWasScannedOrTyped() {
        for (good in listOf("https://zen.example/link#H4TN9WKC", "HTTPS://ZEN.EXAMPLE/link#h4tn9wkc", " h4tn 9wkc ", "H4TN-9WKC", "zentask://link/H4TN9WKC"))
            assertEquals("H4TN9WKC", QrLink.code(good, server), good)
        for (bad in listOf("", "H4TN", "https://other.example/link#H4TN9WKC", "https://zen.example.evil.com/link#H4TN9WKC", "https://zen.example/link", "https://zen.example/link#H4TN", "WIFI:S:x;/#"))
            assertNull(QrLink.code(bad, server), bad)
    }

    @Test fun writesACode() {
        assertEquals("H4TN 9WKC", QrLink.spaced("H4TN9WKC"))
        assertEquals("$server/link#H4TN9WKC", QrLink.of("$server/", "H4TN9WKC"))
        assertEquals("H4TN9WKC", QrLink.tidy("h4tn-9wkc extra"))
        assertEquals("H4T", QrLink.tidy("h4 t0o1l"))
    }

    @Test fun knowsWhatOlderDevicesAre() {
        val kinds = mapOf(
            "Vu's MacBook Pro" to DeviceKind.MAC, "Mac mini" to DeviceKind.MAC, "Desktop · penguin" to DeviceKind.COMPUTER, "Google Pixel 9" to DeviceKind.PHONE,
            "Samsung SM-S928B" to DeviceKind.PHONE, "Samsung SM-X520" to DeviceKind.TABLET, "Samsung SM-L300" to DeviceKind.WATCH, "Google Pixel Watch 3" to DeviceKind.WATCH,
            "Google Pixel Tablet" to DeviceKind.TABLET, "studio" to DeviceKind.OTHER,
        )
        for ((name, kind) in kinds) assertEquals(kind, DeviceText.kind(null, name), name)
        assertEquals(DeviceKind.TABLET, DeviceText.kind("tablet", "Google Pixel 9"), "what it said itself comes first")
        assertEquals(DeviceKind.AI, DeviceText.kind(null, "Claude on MacBook", "mcp"))
    }

    @Test fun words() {
        assertEquals("Which number is on the Mac?", DeviceText.question("mac", "x"))
        assertEquals("Which number is on the computer?", DeviceText.question("linux", "x"))
        assertEquals("Which number is on the new device?", DeviceText.question(null, "x"))
        assertEquals("Da Lat, same network", DeviceText.where("Da Lat", true))
        assertEquals("Another network", DeviceText.where(null, false))
        val today = LocalDate(2027, 1, 1)
        assertEquals(listOf("Today", "Yesterday", "29 Dec 2026", "2 Feb"), listOf(today, LocalDate(2026, 12, 31), LocalDate(2026, 12, 29), LocalDate(2027, 2, 2)).map { DeviceText.day(it, today) })
        assertEquals(listOf("2:00", "1:48", "0:07", "0:00"), listOf(120_000L, 108_000L, 7_000L, -5L).map { DeviceText.left(it, now = 0) })
        fun d(name: String, place: String? = null, by: String? = null) = DeviceInfo(name, name, 0, 0, place = place, approvedByName = by)
        assertEquals("Da Lat, with Pixel 9", DeviceText.arrival(d("Mac", "Da Lat", "Pixel 9")))
        assertEquals("With Pixel 9", DeviceText.arrival(d("Mac", by = "Pixel 9")))
        assertEquals(listOf("", "A", "A and B", "A, B and C"), listOf(emptyList(), listOf("A"), listOf("A", "B"), listOf("A", "B", "C")).map { l -> DeviceText.names(l.map { d(it) }) })
    }
}
