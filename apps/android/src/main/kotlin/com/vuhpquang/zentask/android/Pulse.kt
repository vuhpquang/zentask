package com.vuhpquang.zentask.android

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/*
 * Anonymous usage events to Pulse (`pulse.vuhpquang.com`, spec: the hub's
 * `projects/pulse/docs/superpowers/specs/2026-12-20-pulse-design.md`, "Wire format" + "Clients batch").
 * Same rules as app-shell's TelemetryKit on the Mac. This file is plain JVM (unit tested); the Android glue
 * (preferences, HTTP, scheduling, activity lifecycle) is `Telemetry.kt`.
 */

/** The client's small state (the app's SharedPreferences `zentask.pulse`; a map in tests). */
interface PulseStore {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/** Network seam. Returns the HTTP status; throws on network errors. */
fun interface PulseTransport {
    fun post(body: String, userAgent: String): Int
}

/** Send to Pulse, write the payload to the log instead (debug builds), or drop everything. */
enum class PulseDelivery { SEND, LOG, DISCARD }

/** Facts about the install sent with every batch (`client`). [id] is a random install UUID, never a hardware id. */
data class PulseClientInfo(
    val id: String,
    val version: String,
    val build: String,
    val os: String,
    val osVersion: String,
    val model: String,
    val arch: String?,
    val locale: String,
    val tz: String,
    /** Screen size in dp, short side first ("412x915"). */
    val screen: String?,
)

/** A queued event. [id] only lives in the queue file (to remove exactly what was sent), never in the payload. */
data class PulseEvent(val id: String, val name: String, val at: Long, val props: Map<String, JsonPrimitive> = emptyMap())

/** The Pulse wire rules, checked before an event is queued so bad data never reaches the server. */
object PulseValidation {
    const val MAX_PROPS = 16
    const val MAX_STRING = 200
    private val NAME = Regex("^[a-z][a-z0-9_]{1,47}$")
    private val KEY = Regex("^[a-zA-Z][a-zA-Z0-9_]{0,31}$")
    private val SOURCE = Regex("^[a-z][a-z0-9-]{0,39}$")

    fun isValidName(name: String) = NAME.matches(name)
    fun isValidKey(key: String) = KEY.matches(key)
    fun isValidSource(source: String) = SOURCE.matches(source)

    /** props = null when the event is dropped (bad name). */
    data class Result(val props: Map<String, JsonPrimitive>?, val problems: List<String>)

    /**
     * Bad name → dropped. Bad keys, values that aren't a string / finite number / boolean, and keys beyond 16 (by sorted
     * key) are dropped; strings are cut to 200 characters.
     */
    fun check(name: String, props: Map<String, Any?>): Result {
        if (!isValidName(name)) return Result(null, listOf("invalid event name \"$name\""))
        val problems = mutableListOf<String>()
        val kept = sortedMapOf<String, JsonPrimitive>()
        for (key in props.keys.sorted()) {
            if (!isValidKey(key)) { problems += "invalid prop key \"$key\" in $name"; continue }
            if (kept.size >= MAX_PROPS) { problems += "more than $MAX_PROPS props in $name"; break }
            when (val v = props[key]) {
                is String -> kept[key] = JsonPrimitive(cut(v))
                is Boolean -> kept[key] = JsonPrimitive(v)
                is Int, is Long, is Short, is Byte -> kept[key] = JsonPrimitive((v as Number).toLong())
                is Double, is Float -> {
                    val d = (v as Number).toDouble()
                    if (d.isFinite()) kept[key] = JsonPrimitive(d) else problems += "non-finite number for \"$key\" in $name"
                }
                else -> problems += "unsupported value for \"$key\" in $name"
            }
        }
        return Result(kept, problems)
    }

    /** ≤ 200 UTF-16 units (what the server counts), without splitting a surrogate pair. */
    private fun cut(s: String): String {
        if (s.length <= MAX_STRING) return s
        val end = if (Character.isHighSurrogate(s[MAX_STRING - 1])) MAX_STRING - 1 else MAX_STRING
        return s.substring(0, end)
    }
}

/**
 * The queue (≤ 1000 events on disk, oldest dropped), the daily cap (≤ 500 per install per local day), batching
 * (≤ 100 per request) and retry (2xx = sent, 4xx except 429 = dropped, anything else = kept and backed off
 * 1 min → 6 h). Off = nothing queued and the queue file deleted. Not thread-safe on purpose: the app calls it from
 * one background thread only.
 */
class PulseClient(
    val source: String,
    val version: String,
    private val store: PulseStore,
    private val queueFile: File,
    private val transport: PulseTransport,
    private val delivery: () -> PulseDelivery,
    private val clientInfo: (installId: String) -> PulseClientInfo,
    private val userAgent: String,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val log: (String) -> Unit = {},
) {
    private var queue: MutableList<PulseEvent> = if (isEnabled) loadQueue(queueFile).toMutableList() else mutableListOf()

    /** Current backoff (0 = none) and when the next send may start. */
    var retryDelayMs = 0L
        private set
    var nextAttemptAt: Long? = null
        private set
    private var lastFlushAt: Long? = null

    init {
        if (!isEnabled) queueFile.delete()
        if (!PulseValidation.isValidSource(source)) log("invalid source \"$source\"")
    }

    val queued: List<PulseEvent> get() = queue.toList()

    val isEnabled: Boolean get() = enabled(store)

    /** A random UUID made on first use; never a hardware id. */
    val installId: String
        get() {
            store.get(KEY_INSTALL_ID)?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }?.let { return it }
            return UUID.randomUUID().toString().also { store.set(KEY_INSTALL_ID, it) }
        }

    /** Once per process start: `app_launched`, then `app_updated {from, to}` when the version changed (first run: nothing). */
    fun recordLaunch() {
        val last = store.get(KEY_LAST_VERSION)
        store.set(KEY_LAST_VERSION, version)
        track("app_launched")
        if (last != null && last != version) track("app_updated", mapOf("from" to last, "to" to version))
    }

    /** Queues one event (see [PulseValidation] for what is kept). */
    fun track(name: String, props: Map<String, Any?> = emptyMap()) {
        if (!isEnabled) return
        val checked = PulseValidation.check(name, props)
        checked.problems.forEach(log)
        val kept = checked.props ?: return
        if (delivery() == PulseDelivery.DISCARD || !takeDailySlot()) return
        queue += PulseEvent(UUID.randomUUID().toString(), name, now(), kept)
        if (queue.size > MAX_QUEUE) queue.subList(0, queue.size - MAX_QUEUE).clear()
        save()
    }

    /** The switch was turned off: forget everything queued. (Turning it on needs nothing.) */
    fun enabledChanged() {
        if (isEnabled) return
        queue.clear()
        retryDelayMs = 0
        nextAttemptAt = null
        queueFile.delete()
    }

    /**
     * Sends the queue in batches, unless it was sent less than 60 s ago or a retry is still backing off.
     * Returns the delay (ms) after which a retry should run, or null when nothing needs retrying.
     */
    fun flush(): Long? {
        val mode = delivery()
        if (!isEnabled || mode == PulseDelivery.DISCARD || queue.isEmpty()) return null
        val t = now()
        nextAttemptAt?.let { if (t < it) return null }
        lastFlushAt?.let { if (t - it < MIN_FLUSH_INTERVAL_MS) return null }
        lastFlushAt = t
        var retry: Long? = null
        while (isEnabled) {
            val batch = queue.take(BATCH_SIZE)
            if (batch.isEmpty()) break
            val body = payload(batch)
            if (mode == PulseDelivery.LOG) {
                log("POST $ENDPOINT $body")
                remove(batch)
                continue
            }
            val status = try {
                transport.post(body, userAgent)
            } catch (e: Exception) {
                retry = backOff()
                break
            }
            if (isDone(status)) {
                remove(batch)
                if (status in 200..299) { retryDelayMs = 0; nextAttemptAt = null }
            } else {
                retry = backOff()
                break
            }
        }
        save()
        return retry
    }

    /** `POST /e` body: `{source, client, events: [{name, at, props}]}`. */
    fun payload(events: List<PulseEvent>): String {
        val c = clientInfo(installId)
        return buildJsonObject {
            put("source", source)
            put("client", buildJsonObject {
                put("id", c.id); put("version", c.version); put("build", c.build); put("os", c.os)
                put("osVersion", c.osVersion); put("model", c.model)
                c.arch?.let { put("arch", it) }
                put("locale", c.locale); put("tz", c.tz)
                c.screen?.let { put("screen", it) }
            })
            put("events", buildJsonArray {
                for (e in events) add(buildJsonObject {
                    put("name", e.name)
                    put("at", isoTime(e.at))
                    if (e.props.isNotEmpty()) put("props", JsonObject(e.props.toSortedMap()))
                })
            })
        }.toString()
    }

    private fun takeDailySlot(): Boolean {
        val day = LocalDate.ofInstant(Instant.ofEpochMilli(now()), zone()).toString()
        var count = if (store.get(KEY_DAY) == day) store.get(KEY_DAY_COUNT)?.toIntOrNull() ?: 0 else 0
        if (count >= MAX_PER_DAY) return false
        count += 1
        store.set(KEY_DAY, day)
        store.set(KEY_DAY_COUNT, count.toString())
        return true
    }

    private fun backOff(): Long {
        retryDelayMs = if (retryDelayMs == 0L) FIRST_RETRY_MS else minOf(retryDelayMs * 2, MAX_RETRY_MS)
        nextAttemptAt = now() + retryDelayMs
        return retryDelayMs
    }

    private fun remove(batch: List<PulseEvent>) {
        val ids = batch.mapTo(HashSet()) { it.id }
        queue.removeAll { it.id in ids }
    }

    private fun save() = saveQueue(queueFile, queue)

    companion object {
        const val ENDPOINT = "https://pulse.vuhpquang.com/e"
        const val MAX_QUEUE = 1000
        const val MAX_PER_DAY = 500
        const val BATCH_SIZE = 100
        const val MIN_FLUSH_INTERVAL_MS = 60_000L
        const val FIRST_FLUSH_DELAY_MS = 10_000L
        const val FLUSH_INTERVAL_MS = 3_600_000L
        const val FIRST_RETRY_MS = 60_000L
        const val MAX_RETRY_MS = 6 * 3_600_000L

        const val KEY_ENABLED = "enabled"
        const val KEY_INSTALL_ID = "installId"
        const val KEY_LAST_VERSION = "lastVersion"
        const val KEY_DAY = "day"
        const val KEY_DAY_COUNT = "dayCount"

        /** "Share anonymous usage data": on unless turned off. */
        fun enabled(store: PulseStore) = store.get(KEY_ENABLED) != "false"
        fun setEnabled(store: PulseStore, on: Boolean) = store.set(KEY_ENABLED, if (on) "true" else "false")

        /** 2xx = delivered; 4xx except 429 = the server will never take it (dropped). Anything else retries. */
        fun isDone(status: Int) = status in 200..299 || (status in 400..499 && status != 429)

        private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

        /** `2026-12-20T06:00:00.000Z`. */
        fun isoTime(ms: Long): String = ISO.format(Instant.ofEpochMilli(ms))

        /** Missing or damaged file = empty queue. */
        fun loadQueue(file: File): List<PulseEvent> = runCatching {
            if (!file.exists()) return emptyList()
            (Json.parseToJsonElement(file.readText()) as JsonArray).mapNotNull { el ->
                val o = el.jsonObject
                val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val at = o["at"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.contentOrNull ?: UUID.randomUUID().toString()
                val props = (o["props"] as? JsonObject)?.mapValues { (_, v) -> v.jsonPrimitive }.orEmpty()
                PulseEvent(id, name, at, props)
            }
        }.getOrDefault(emptyList())

        /** Written whole through a temp file (an interrupted write never leaves half a queue). Empty = deleted. */
        fun saveQueue(file: File, events: List<PulseEvent>) {
            if (events.isEmpty()) { file.delete(); return }
            runCatching {
                file.parentFile?.mkdirs()
                val json = buildJsonArray {
                    for (e in events) add(buildJsonObject {
                        put("id", e.id); put("name", e.name); put("at", e.at)
                        if (e.props.isNotEmpty()) put("props", JsonObject(e.props))
                    })
                }.toString()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json)
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            }
        }
    }
}
