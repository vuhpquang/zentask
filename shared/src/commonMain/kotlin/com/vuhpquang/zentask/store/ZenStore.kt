package com.vuhpquang.zentask.store

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import com.vuhpquang.zentask.db.Record
import com.vuhpquang.zentask.db.ZenTaskDatabase
import com.vuhpquang.zentask.model.Entity
import com.vuhpquang.zentask.model.EntityType
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.model.fromFields
import com.vuhpquang.zentask.model.toFields
import com.vuhpquang.zentask.sync.CLOCK_CLAMP_MS
import com.vuhpquang.zentask.sync.Hlc
import com.vuhpquang.zentask.sync.HlcClock
import com.vuhpquang.zentask.sync.SyncRecord
import com.vuhpquang.zentask.sync.isDeleted
import com.vuhpquang.zentask.sync.maxClock
import com.vuhpquang.zentask.sync.merge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * The client's local database. Every local write lands in the record table and the outbox in one
 * transaction (offline first); the sync engine drains the outbox and feeds server changes back
 * through [applyRemote]. Thread-safe: calls are serialised by one re-entrant lock.
 */
class ZenStore(
    private val driver: SqlDriver,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    /** A pending local change as handed to the sync engine; [seq] identifies this version of it. */
    data class Outgoing(val record: SyncRecord, val seq: Long)

    private val db = ZenTaskDatabase(driver)
    private val lock = StoreLock()
    private val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Ticks after every local write that changed something (not after [applyRemote]). */
    val changes: SharedFlow<Unit> = localChanges.asSharedFlow()

    /** This device's HLC node id, generated once per database. */
    val nodeId: String
    private val hlc: HlcClock

    init {
        nodeId = meta(KEY_NODE) ?: Uuid.random().toHexString().take(12).also { setMeta(KEY_NODE, it) }
        hlc = HlcClock(nodeId, wall, meta(KEY_HLC)?.let(Hlc::parse))
    }

    // ---- Typed API (UI) ----

    /**
     * Saves [value]. Fields that differ from the stored record get a new clock; `updatedAt` is set by the
     * store (and `createdAt` on a new record left at 0). Saving an unchanged value is a no-op. Fields this
     * client doesn't know (written by a newer client) are kept.
     *
     * Pass [base] — the value the edit started from — whenever [value] is an edited copy: only the fields
     * the edit changed are written, so a stale copy can't revert newer edits from other devices. Without
     * [base] every differing field is written (creating, importing). Prefer [update] for edits.
     *
     * [force] names fields that must share one clock whenever the record is written (e.g. a check-in's
     * value and status): they are stamped even when unchanged, so per-field merge can't pair one device's
     * value with another device's status.
     */
    fun <T : Entity> put(type: EntityType<T>, value: T, base: T? = null, force: Set<String> = emptySet()): Unit = lock.withLock {
        require(type.clientWritable) { "${type.name} is server-owned" }
        var changed = false
        db.transaction {
            val existing = rawRecord(type.name, value.id)
            val incoming = type.toFields(value)
            val baseFields = base?.let { type.toFields(it) }
            val changedKeys = incoming.keys.filter {
                it != UPDATED_AT && existing?.fields?.get(it) != incoming[it] &&
                    (baseFields == null || baseFields[it] != incoming[it])
            }
            if (changedKeys.isEmpty()) return@transaction
            val written = changedKeys + force.filter { it in incoming && it !in changedKeys }
            val now = wall()
            val clock = hlc.tick().encode()
            val fields = LinkedHashMap(existing?.fields.orEmpty())
            val clocks = LinkedHashMap(existing?.clocks.orEmpty())
            for (key in written) {
                fields[key] = incoming.getValue(key)
                clocks[key] = clock
            }
            if (existing == null && (incoming[CREATED_AT] as? JsonPrimitive)?.content == "0") {
                fields[CREATED_AT] = JsonPrimitive(now)
            }
            fields[UPDATED_AT] = JsonPrimitive(now)
            clocks[UPDATED_AT] = clock
            write(SyncRecord(type.name, value.id, fields, clocks))
            markPending(type.name, value.id)
            saveClock()
            changed = true
        }
        if (changed) localChanges.tryEmit(Unit)
    }

    /**
     * Saves a [value] that was picked because none is known here, and that must not replace one from another device which hasn't arrived yet. It counts
     * here at once, but is only sent once a sync has told all the server has ([firsts]); one that comes from there takes its place ([applyRemote]).
     * Its clock is the oldest there is, so it also loses against one that reaches the server just before it. Picking again meanwhile replaces the pick.
     *
     * False, with nothing saved, when a record is there that isn't such a pick: then it is known, and changing it is an [update].
     */
    fun <T : Entity> putFirst(type: EntityType<T>, value: T): Boolean = lock.withLock {
        require(type.clientWritable) { "${type.name} is server-owned" }
        val done = db.transactionWithResult {
            val existing = rawRecord(type.name, value.id)
            if (existing != null && !isFirst(type.name, value.id)) return@transactionWithResult false
            val now = JsonPrimitive(wall())
            val fields = type.toFields(value) + mapOf(CREATED_AT to (existing?.fields?.get(CREATED_AT) ?: now), UPDATED_AT to now)
            val clock = Hlc(0, (existing?.maxClock()?.counter ?: -1) + 1, nodeId).encode()
            write(SyncRecord(type.name, value.id, fields, fields.mapValues { clock }))
            val seq = nextSeq()
            db.outboxQueries.mark(type.name, value.id, seq)
            db.outboxQueries.park(FIRST, type.name, value.id, seq)
            true
        }
        if (done) localChanges.tryEmit(Unit)
        done
    }

    /** Applies [transform] to the current value atomically; null when the record is missing or undecodable. */
    fun <T : Entity> update(type: EntityType<T>, id: String, force: Set<String> = emptySet(), transform: (T) -> T): T? = lock.withLock {
        val current = get(type, id) ?: return@withLock null
        put(type, transform(current), base = current, force = force)
        get(type, id)
    }

    /** Permanently deletes (tombstone). Moving to Trash is a normal [put] of `trashedAt`. */
    fun <T : Entity> delete(type: EntityType<T>, id: String): Unit = lock.withLock {
        val current = get(type, id) ?: return@withLock
        val fields = type.toFields(current).toMutableMap()
        fields[DELETED] = JsonPrimitive(true)
        put(type, type.fromFields(fields), base = current)
    }

    /** The record, including a tombstone; null when missing or not decodable by this client. */
    fun <T : Entity> get(type: EntityType<T>, id: String): T? =
        rawRecord(type.name, id)?.let { decode(type, it.fields) }

    /** Live (not deleted) records; rows this client can't decode are skipped, never dropped. */
    fun <T : Entity> list(type: EntityType<T>): List<T> =
        db.recordQueries.live(type.name).executeAsList().mapNotNull { cached(type, it.id, it.fields) }

    /**
     * Live records whose `start`..`end` fields overlap [from]..[until] (epoch millis), filtered by SQLite so a
     * calendar window decodes only its own events, not every event ever synced.
     */
    fun <T : Entity> listOverlapping(type: EntityType<T>, from: Long, until: Long): List<T> =
        db.recordQueries.liveOverlapping(type.name, until, from).executeAsList().mapNotNull { cached(type, it.id, it.fields) }

    fun <T : Entity> observe(type: EntityType<T>): Flow<List<T>> =
        db.recordQueries.live(type.name).asFlow().mapToList(Dispatchers.Default)
            .map { rows -> rows.mapNotNull { decode(type, parseFields(it.fields)) } }

    /** Ids of live records of [type] whose [field] equals [value], found by SQLite without decoding every row. */
    fun <T : Entity> idsWhere(type: EntityType<T>, field: String, value: String): List<String> =
        db.recordQueries.idsByField(type.name, "$.$field", value).executeAsList()

    /** Emits after any change to any record, local or from sync (drives UI reloads). */
    fun recordChanges(): Flow<Unit> = db.recordQueries.live("").asFlow().map { }

    // ---- Sync-facing API ----

    var checkpoint: Long
        get() = meta(KEY_CHECKPOINT)?.toLongOrNull() ?: 0L
        set(value) = setMeta(KEY_CHECKPOINT, value.toString())

    var serverId: String?
        get() = meta(KEY_SERVER_ID)
        set(value) = setMeta(KEY_SERVER_ID, value.orEmpty())

    /** The newest "a phone let a device in" whose devices were all told of here; null = none since this device signed in. */
    var deviceNewsSeen: Long?
        get() = meta(KEY_DEVICE_NEWS)?.toLongOrNull()
        set(value) = setMeta(KEY_DEVICE_NEWS, value?.toString().orEmpty())

    /** Ids of the devices the owner was told of here (the ones that are still signed in). Outlives signing out. */
    var devicesTold: Set<String>
        get() = meta(KEY_DEVICES_TOLD).orEmpty().split(',').filter { it.isNotEmpty() }.toSet()
        set(value) = setMeta(KEY_DEVICES_TOLD, value.joinToString(","))

    fun rawRecord(entity: String, id: String): SyncRecord? =
        db.recordQueries.byId(entity, id).executeAsOneOrNull()?.toSyncRecord()

    fun pending(limit: Int): List<Outgoing> = lock.withLock {
        db.outboxQueries.pending(limit.toLong()).executeAsList().map {
            Outgoing(SyncRecord(it.entity, it.id, parseFields(it.fields), parseClocks(it.clocks)), it.seq)
        }
    }

    /** Clears outbox entries the server accepted, unless the record changed again since ([Outgoing.seq]). */
    fun markSynced(items: List<Outgoing>): Unit = lock.withLock {
        db.transaction { items.forEach { db.outboxQueries.clear(it.record.entity, it.record.id, it.seq) } }
    }

    /** What [putFirst] holds back: to be sent in a sync that has pulled everything and found none there. */
    fun firsts(): List<Outgoing> = lock.withLock {
        db.outboxQueries.parkedFor(FIRST).executeAsList().map {
            Outgoing(SyncRecord(it.entity, it.id, parseFields(it.fields), parseClocks(it.clocks)), it.seq)
        }
    }

    private fun isFirst(entity: String, id: String): Boolean = db.outboxQueries.reasonOf(entity, id).executeAsOneOrNull()?.parked == FIRST

    /** Merges server records into the local database. Doesn't touch the outbox, but for a first pick ([putFirst]) that turns out not to be the first. */
    fun applyRemote(records: List<SyncRecord>): Unit = lock.withLock {
        db.transaction {
            for (remote in records) {
                val existing = rawRecord(remote.entity, remote.id)
                val first = existing != null && isFirst(remote.entity, remote.id)
                // This device's own pick, whose answer got lost: what was picked here since then is the newer one.
                val own = first && remote.maxClock()?.let { it.millis == 0L && it.node == nodeId } == true
                val merged = if (existing == null || first && !own) merge(remote, remote) else merge(existing, remote)
                if (merged != existing) write(merged)
                if (own) db.outboxQueries.unparkOne(remote.entity, remote.id) else if (first) db.outboxQueries.drop(remote.entity, remote.id)
                remote.maxClock()?.let(hlc::observe)
            }
            saveClock()
        }
    }

    /** Queues every client-writable record for upload. */
    fun markAllPending() {
        lock.withLock { db.transaction { db.outboxQueries.markAll(nextSeq(), WRITABLE, FIRST) } }
    }

    /**
     * The server's database was replaced (new [newServerId]): queue everything for upload and pull from
     * the start — in one transaction, so a crash can't leave the new id stored without the re-upload.
     */
    fun resetForNewServer(newServerId: String) {
        lock.withLock {
            db.transaction {
                db.outboxQueries.markAll(nextSeq(), WRITABLE, FIRST)
                setMeta(KEY_CHECKPOINT, "0")
                setMeta(KEY_SERVER_ID, newServerId)
            }
        }
    }

    /** The server refused this change: keep it, stop sending it until the record is edited again. */
    fun park(item: Outgoing, reason: String) {
        lock.withLock { db.outboxQueries.park(reason, item.record.entity, item.record.id, item.seq) }
    }

    /** Queues the changes parked for [reason] again. */
    fun unpark(reason: String) {
        lock.withLock { db.outboxQueries.unpark(reason) }
    }

    /** Refused changes with the server's reason. */
    fun parked(): List<Pair<SyncRecord, String>> = lock.withLock {
        db.outboxQueries.parked(FIRST).executeAsList().map {
            SyncRecord(it.entity, it.id, parseFields(it.fields), parseClocks(it.clocks)) to it.parked.orEmpty()
        }
    }

    /**
     * Gives fields whose clock is far in the future (a device clock that was wrong) a fresh clock, keeping
     * their values, and queues the record — the answer to a `clock_skew` rejection. False if nothing to do.
     */
    fun restampFuture(entity: String, id: String): Boolean = lock.withLock {
        var done = false
        db.transaction {
            val rec = rawRecord(entity, id) ?: return@transaction
            val limit = wall() + CLOCK_CLAMP_MS
            val future = rec.clocks.filterValues { (Hlc.parse(it)?.millis ?: 0) > limit }.keys
            if (future.isEmpty()) return@transaction
            val clock = hlc.tick().encode()
            write(rec.copy(clocks = rec.clocks + future.associateWith { clock }))
            markPending(entity, id)
            saveClock()
            done = true
        }
        done
    }

    fun close() = driver.close()

    /** Runs [block] under the store lock inside one transaction (for other modules of `shared`, e.g. TickTick sync). */
    internal fun <R> inTransaction(block: (ZenTaskDatabase) -> R): R = lock.withLock {
        db.transactionWithResult { block(db) }
    }

    // ---- Internals ----

    private fun write(r: SyncRecord) {
        db.recordQueries.upsert(
            r.entity, r.id,
            ZenJson.encodeToString(JsonObject.serializer(), JsonObject(r.fields)),
            ZenJson.encodeToString(CLOCKS, r.clocks),
            if (r.isDeleted) 1L else 0L,
        )
    }

    private fun markPending(entity: String, id: String) {
        db.outboxQueries.mark(entity, id, nextSeq())
    }

    private fun nextSeq(): Long {
        val next = (meta(KEY_OUTBOX_SEQ)?.toLongOrNull() ?: 0L) + 1
        setMeta(KEY_OUTBOX_SEQ, next.toString())
        return next
    }

    private fun saveClock() {
        hlc.last?.let { setMeta(KEY_HLC, it.encode()) }
    }

    private fun meta(key: String): String? = db.syncMetaQueries.valueOf(key).executeAsOneOrNull()?.takeIf { it.isNotEmpty() }

    private fun setMeta(key: String, value: String) {
        db.syncMetaQueries.put(key, value)
    }

    /**
     * Decoded values by (entity, id), reused while the row's JSON text is unchanged: after one edit, a reload
     * decodes one record instead of every record of the type. Entities are immutable data classes.
     */
    private val decoded = HashMap<String, Pair<String, Entity>>()
    private val decodedLock = StoreLock()

    private fun <T : Entity> cached(type: EntityType<T>, id: String, fields: String): T? {
        val key = type.name + "/" + id
        decodedLock.withLock { decoded[key] }?.let { (text, value) ->
            @Suppress("UNCHECKED_CAST")
            if (text == fields) return value as T
        }
        val value = decode(type, parseFields(fields)) ?: return null
        decodedLock.withLock { decoded[key] = fields to value }
        return value
    }

    private fun <T : Entity> decode(type: EntityType<T>, fields: Map<String, JsonElement>): T? =
        try {
            type.fromFields(fields)
        } catch (_: IllegalArgumentException) {
            null // SerializationException is an IllegalArgumentException: a newer/odd record, keep the row.
        }

    private fun Record.toSyncRecord() = SyncRecord(entity, id, parseFields(fields), parseClocks(clocks))

    private companion object {
        /** The outbox's word for what [putFirst] holds back. Stored: never rename. */
        const val FIRST = "first"
        const val KEY_NODE = "nodeId"
        const val KEY_HLC = "hlc"
        const val KEY_CHECKPOINT = "checkpoint"
        const val KEY_SERVER_ID = "serverId"
        const val KEY_DEVICE_NEWS = "deviceNewsSeen"
        const val KEY_DEVICES_TOLD = "devicesTold"
        const val KEY_OUTBOX_SEQ = "outboxSeq"
        const val CREATED_AT = "createdAt"
        const val UPDATED_AT = "updatedAt"
        const val DELETED = "deleted"
        val CLOCKS = MapSerializer(String.serializer(), String.serializer())
        val WRITABLE = EntityTypes.all.filter { it.clientWritable }.map { it.name }

        fun parseFields(text: String): Map<String, JsonElement> = ZenJson.parseToJsonElement(text).jsonObject
        fun parseClocks(text: String): Map<String, String> = ZenJson.decodeFromString(CLOCKS, text)
    }
}
