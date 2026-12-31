package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.DevicePlatform
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** What a device is, for its icon and for the question on the phone. */
enum class DeviceKind { MAC, COMPUTER, PHONE, TABLET, WATCH, AI, OTHER }

/** The words about devices that every app shares. Times are added by each app, in its own clock format. */
object DeviceText {
    /** Over the password, for `SignedOut.ALREADY_OUT`. */
    const val ALREADY_OUT = "This device was already signed out. Sign in again to check the devices it let in"

    /** Devices that signed in before they said what they are: their name tells (it was made by the app from the maker and model). */
    fun kind(platform: String?, name: String, scope: String = "full"): DeviceKind = when {
        scope == "mcp" -> DeviceKind.AI
        platform == DevicePlatform.MAC -> DeviceKind.MAC
        platform == DevicePlatform.WINDOWS || platform == DevicePlatform.LINUX -> DeviceKind.COMPUTER
        platform == DevicePlatform.PHONE -> DeviceKind.PHONE
        platform == DevicePlatform.TABLET -> DeviceKind.TABLET
        platform == DevicePlatform.WATCH -> DeviceKind.WATCH
        name.startsWith("Desktop") -> DeviceKind.COMPUTER
        WATCH.containsMatchIn(name) -> DeviceKind.WATCH
        TABLET.containsMatchIn(name) -> DeviceKind.TABLET
        PHONE.containsMatchIn(name) -> DeviceKind.PHONE
        MAC.containsMatchIn(name) -> DeviceKind.MAC
        else -> DeviceKind.OTHER
    }

    fun kind(device: DeviceInfo): DeviceKind = kind(device.platform, device.name, device.scope)

    /** "Which number is on the Mac?" */
    fun question(platform: String?, name: String): String = "Which number is on the " + when (kind(platform, name)) {
        DeviceKind.MAC -> "Mac"
        DeviceKind.COMPUTER -> "computer"
        DeviceKind.TABLET -> "tablet"
        DeviceKind.WATCH -> "watch"
        DeviceKind.PHONE -> "phone"
        DeviceKind.AI, DeviceKind.OTHER -> "new device"
    } + "?"

    /** "Da Lat, same network", "Another network" when the place isn't known. */
    fun where(place: String?, sameNetwork: Boolean): String {
        val network = if (sameNetwork) "same network" else "another network"
        return if (place == null) network.replaceFirstChar { it.uppercase() } else "$place, $network"
    }

    /** "Today", "Yesterday", "29 Dec", "29 Dec 2025": the day part of when a device was last here. */
    fun day(day: LocalDate, today: LocalDate): String = when {
        day == today -> "Today"
        day == today.minus(1, DateTimeUnit.DAY) -> "Yesterday"
        else -> "${day.day} ${MONTHS[day.month.ordinal]}" + if (day.year == today.year) "" else " ${day.year}"
    }

    /** The same for a moment, on this device's calendar. */
    fun day(at: Long, now: Long = Clock.System.now().toEpochMilliseconds()): String {
        val zone = TimeZone.currentSystemDefault()
        fun date(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date
        return day(date(at), date(now))
    }

    /** "1:48" until [until]; never below "0:00". */
    fun left(until: Long, now: Long = Clock.System.now().toEpochMilliseconds()): String {
        val s = ((until - now).coerceAtLeast(0) + 500) / 1000
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** "Da Lat, with Pixel 9": the line under "MacBook signed in". */
    fun arrival(device: DeviceInfo): String =
        listOfNotNull(device.place, device.approvedByName?.let { "with $it" }).joinToString(", ").replaceFirstChar { it.uppercase() }

    /** "MacBook", "MacBook and Pixel Watch", "MacBook, Tab S10 and Pixel Watch". */
    fun names(devices: List<DeviceInfo>): String =
        if (devices.size < 2) devices.joinToString("") { it.name } else devices.dropLast(1).joinToString(", ") { it.name } + " and " + devices.last().name

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val WATCH = Regex("""\bWatch|\bSM-[LR]\d""", RegexOption.IGNORE_CASE)
    private val TABLET = Regex("""\bTab(let)?\b|\bSM-[XT]\d""", RegexOption.IGNORE_CASE)
    private val PHONE = Regex("""\bPixel\b|\bPhone\b|^Samsung\b|^Google\b|^Xiaomi\b|^OnePlus\b|^Oppo\b|^Vivo\b|^Sony\b|^Motorola\b""", RegexOption.IGNORE_CASE)
    private val MAC = Regex("""\biMac\b|\bMac(Book)?\b""", RegexOption.IGNORE_CASE)
}
