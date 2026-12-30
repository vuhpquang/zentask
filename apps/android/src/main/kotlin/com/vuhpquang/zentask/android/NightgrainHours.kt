package com.vuhpquang.zentask.android

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A window of one day, epoch milliseconds. */
data class HourWindow(val start: Long, val end: Long)

/** What Nightgrain, the owner's sleep app, shares about one day: hours only, nothing about sleep. */
data class SharedHours(val date: LocalDate, val best: HourWindow?, val weakest: HourWindow?, val bedtime: Long?, val mark: Boolean, val suggest: Boolean) {
    /** One row of the provider. */
    data class Row(val kind: String, val date: String, val start: Long, val end: Long, val mark: Boolean, val suggest: Boolean)

    companion object {
        /** Rows of other days and rows that make no sense are left out; null when nothing is left. */
        fun of(rows: List<Row>, day: LocalDate, zone: ZoneId): SharedHours? {
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            // A bedtime may be after midnight and still belong to this day.
            val to = day.plusDays(1).atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
            val own = rows.filter { it.date == day.toString() && it.start in from until to && it.end in it.start..to }
            fun window(kind: String) = own.firstOrNull { it.kind == kind && it.end > it.start }?.let { HourWindow(it.start, it.end) }
            val best = window("best")
            val weakest = window("weakest")
            val bedtime = own.firstOrNull { it.kind == "bedtime" }?.start
            if (best == null && weakest == null && bedtime == null) return null
            return SharedHours(day, best, weakest, bedtime, own.any { it.mark }, own.any { it.suggest })
        }
    }
}

/**
 * Reads the hours while Nightgrain's own switch (Settings → ZenTask) is on. Nothing is stored or synced: switched off or
 * uninstalled there, they are gone here. Its provider answers only an app signed like this one.
 */
class NightgrainHours(private val context: Context, private val scope: CoroutineScope) {
    private val _today = MutableStateFlow<SharedHours?>(null)
    val today: StateFlow<SharedHours?> = _today.asStateFlow()
    private var watching = false
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val nightgrain = if (debug) "com.vuhpquang.nightgrain.dev" else "com.vuhpquang.nightgrain"
    private val uri: Uri = Uri.parse("content://$nightgrain.hours/hours")

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    /** Called whenever the app comes to the front: Nightgrain may have been installed, removed or updated meanwhile. */
    fun refresh() {
        scope.launch(Dispatchers.IO) {
            val source = context.packageManager.resolveContentProvider("$nightgrain.hours", 0)?.takeIf { it.packageName == nightgrain && trusted(it.packageName) }
            if (source == null) {
                _today.value = null
                return@launch
            }
            if (!watching) {
                watching = true
                runCatching { context.contentResolver.registerContentObserver(uri, true, observer) }.onFailure { watching = false }
            }
            _today.value = SharedHours.of(read(), LocalDate.now(), ZoneId.systemDefault())
        }
    }

    /** Debug builds only ([DebugSeedReceiver]): kept until the app comes to the front again. */
    internal fun pretend(hours: SharedHours?) { if (debug) _today.value = hours }

    private fun read(): List<SharedHours.Row> = try {
        context.contentResolver.query(uri, COLUMNS, null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(SharedHours.Row(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getInt(4) != 0, c.getInt(5) != 0)) }
        }.orEmpty()
    } catch (e: Exception) {
        // Another app's fault (refused, killed, an older format) must never reach Today. No values in the log.
        Log.w("ZenTask", "Nightgrain's hours can't be read: ${e.javaClass.simpleName}")
        emptyList()
    }

    /** Release builds take hours only from the real Nightgrain. */
    private fun trusted(name: String): Boolean =
        debug || context.packageManager.hasSigningCertificate(name, SIGNER.chunked(2) { it.toString().toInt(16).toByte() }.toByteArray(), PackageManager.CERT_INPUT_SHA256)

    private companion object {
        val COLUMNS = arrayOf("kind", "date", "start", "end", "mark_today", "suggest")
        /** Nightgrain's release certificate (its repo: android/scripts/release-signer.sha256). */
        const val SIGNER = "15671ff558aa5991ac68dee613fd924150945ebead32cc2386846c6b4c64febb"
    }
}

/** Minutes after midnight of [day], past 1440 for the night after it. */
fun HourWindow.minutes(day: LocalDate, zone: ZoneId): IntRange {
    fun minute(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).let { t -> (t.toLocalDate().toEpochDay() - day.toEpochDay()).toInt() * 1440 + t.hour * 60 + t.minute }
    return minute(start)..minute(end)
}
