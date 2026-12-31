package com.vuhpquang.zentask.server.auth

import com.vuhpquang.zentask.server.store.ServerDb
import com.vuhpquang.zentask.sync.DevicePlatform
import com.vuhpquang.zentask.sync.MADE_BY_PASSWORD
import com.vuhpquang.zentask.sync.MADE_BY_QR
import com.vuhpquang.zentask.sync.QrAsk
import com.vuhpquang.zentask.sync.QrCreated
import com.vuhpquang.zentask.sync.QrRequest
import com.vuhpquang.zentask.sync.QrState
import com.vuhpquang.zentask.sync.QrStatus
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Sign-in by scanning a QR code (hub spec `2026-12-31-qr-sign-in-design.md`). A new device asks for a code, a phone that is signed in
 * opens it and picks the number the new device shows, and the new device collects its own session, once.
 *
 * Requests live in memory only: a restart means a new code. Kept of the secret and the code: their SHA-256. A request becomes the device
 * with the same id when it is collected, so "Sign it out" works from the moment the phone says yes.
 */
class QrRequests(private val db: ServerDb, private val now: () -> Long) {
    private class Entry(
        val id: String, val secretHash: String, val codeHash: String, val name: String, val app: String, val platform: String?,
        val place: String?, val network: String, val createdAt: Long,
    ) {
        var state = QrState.WAITING
        var numbers: List<Int> = emptyList()
        var number = 0
        /** The device id of the phone that opened it. */
        var phone: String? = null
        var approvedAt = 0L
        var polledAt = Long.MIN_VALUE / 2
        val open get() = state == QrState.WAITING || state == QrState.SEEN || state == QrState.APPROVED
    }

    sealed interface Asked {
        data class Created(val created: QrCreated) : Asked
        data object Off : Asked
        data object TooMany : Asked
    }

    sealed interface Polled {
        data class Status(val status: QrStatus) : Polled
        data object Unknown : Polled
        data object TooFast : Polled
    }

    sealed interface Opened {
        data class Ask(val ask: QrAsk) : Opened
        data object PasswordNeeded : Opened
        data object Gone : Opened
        data object Used : Opened
        data object TooMany : Opened
    }

    enum class Answered { DONE, WRONG_NUMBER, GONE }

    private val random = SecureRandom()
    private val entries = LinkedHashMap<String, Entry>()
    private val asked = Windows(ASK_PER_SOURCE)
    private val askedByAll = Windows(ASK_TOTAL)
    private val opened = Windows(OPEN_PER_SESSION)

    /** The switch "Sign in with a phone", kept in the database. Off: no new codes, and the waiting ones are refused. */
    @get:Synchronized
    @set:Synchronized
    var on: Boolean
        get() = db.setting(SWITCH) != "off"
        set(value) {
            db.setSetting(SWITCH, if (value) "on" else "off")
            if (!value) entries.values.filter { it.open }.forEach { it.state = QrState.REFUSED }
        }

    @Synchronized
    fun ask(request: QrRequest, network: String, place: String?): Asked {
        if (!on) return Asked.Off
        val t = now()
        settle(t)
        // The total first: once it is used up, a flood from many addresses adds nothing more to remember.
        if (!askedByAll.room("", t) || entries.values.count { it.open } >= OPEN_AT_ONCE || !asked.take(network, t)) return Asked.TooMany
        askedByAll.take("", t)
        val id = bytes(16).joinToString("") { "%02x".format(it) }
        val secret = Tokens.issue()
        var code: String
        do code = (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("") while (byCode(code) != null)
        entries[id] = Entry(
            id, Tokens.hash(secret), Tokens.hash(code), plain(request.name).ifEmpty { "Unknown device" }, plain(request.app).ifEmpty { "ZenTask" },
            request.platform?.takeIf { it in DevicePlatform.all }, place, network, t,
        )
        return Asked.Created(QrCreated(id, secret, code, t + LIFE_MS, LIFE_MS))
    }

    /** The new device asks how it stands. `approved` makes the session and ends the request. */
    @Synchronized
    fun poll(id: String, secret: String): Polled {
        val t = now()
        settle(t)
        val e = mine(id, secret) ?: return Polled.Unknown
        if (t - e.polledAt < POLL_MS) return Polled.TooFast
        e.polledAt = t
        if (e.state != QrState.APPROVED) return Polled.Status(QrStatus(e.state, number = e.number.takeIf { e.state == QrState.SEEN }))
        // The phone may have been signed out in the seconds since it said yes.
        val phone = e.phone?.let(db::device)
        if (phone == null || phone.revokedAt != null) {
            e.state = QrState.REFUSED
            return Polled.Status(QrStatus(QrState.REFUSED))
        }
        entries.remove(e.id)
        val token = Tokens.issue()
        db.createDevice(e.name, Tokens.hash(token), SCOPE_FULL, id = e.id, platform = e.platform, madeBy = MADE_BY_QR, approvedBy = phone.id, place = e.place)
        return Polled.Status(QrStatus(QrState.APPROVED, token = token, deviceId = e.id))
    }

    /** The new device's screen closed. */
    @Synchronized
    fun close(id: String, secret: String) {
        mine(id, secret)?.let { entries.remove(it.id) }
    }

    /** [phone] scanned or typed [code]. Says nothing about the request to a session that may not approve. */
    @Synchronized
    fun open(code: String, phone: String, network: String): Opened {
        val t = now()
        settle(t)
        if (!opened.take(phone, t)) return Opened.TooMany
        if (db.device(phone)?.madeBy != MADE_BY_PASSWORD) return Opened.PasswordNeeded
        val e = byCode(code.uppercase().filter { it.isLetterOrDigit() })
        if (!on || e == null || e.state == QrState.EXPIRED) return Opened.Gone
        if (e.state == QrState.WAITING) {
            e.state = QrState.SEEN
            e.phone = phone
            e.numbers = numbers()
            e.number = e.numbers[random.nextInt(e.numbers.size)]
        } else if (e.state != QrState.SEEN || e.phone != phone) {
            return Opened.Used
        }
        return Opened.Ask(QrAsk(e.id, e.name, e.app, e.platform, e.place, e.network == network, e.createdAt, e.createdAt + LIFE_MS - t, e.numbers))
    }

    /** Only the phone that opened it can answer, once. A wrong number refuses the request. */
    @Synchronized
    fun answer(id: String, phone: String, allow: Boolean, number: Int?): Answered {
        val t = now()
        settle(t)
        val e = entries[id]?.takeIf { it.phone == phone && it.state == QrState.SEEN } ?: return Answered.GONE
        if (!allow) {
            e.state = QrState.REFUSED
            return Answered.DONE
        }
        if (db.device(phone)?.madeBy != MADE_BY_PASSWORD) return Answered.GONE
        if (number != e.number) {
            e.state = QrState.REFUSED
            return Answered.WRONG_NUMBER
        }
        e.state = QrState.APPROVED
        e.approvedAt = t
        return Answered.DONE
    }

    /** "Sign it out" before the new device came for its session: true when there was something to drop. */
    @Synchronized
    fun drop(id: String): Boolean {
        val e = entries[id]?.takeIf { it.state == QrState.APPROVED } ?: return false
        e.state = QrState.REFUSED
        return true
    }

    /** "Sign out all other devices": nobody who was let in a moment ago slips through. */
    @Synchronized
    fun dropAll() = entries.values.filter { it.state == QrState.APPROVED }.forEach { it.state = QrState.REFUSED }

    private fun mine(id: String, secret: String): Entry? =
        entries[id]?.takeIf { MessageDigest.isEqual(it.secretHash.toByteArray(), Tokens.hash(secret).toByteArray()) }

    private fun byCode(code: String): Entry? = Tokens.hash(code).let { h -> entries.values.firstOrNull { it.codeHash == h } }

    /** Ends what is over, and forgets it a minute later (until then the new device can still hear how it ended). */
    private fun settle(t: Long) {
        for (e in entries.values) {
            val over = if (e.state == QrState.APPROVED) t >= e.approvedAt + COLLECT_MS else t >= e.createdAt + LIFE_MS
            if (e.open && over) e.state = QrState.EXPIRED
        }
        entries.values.removeAll { t >= it.createdAt + LIFE_MS + COLLECT_MS + FORGET_MS }
    }

    private fun numbers(): List<Int> = buildSet { while (size < 3) add(10 + random.nextInt(90)) }.shuffled(random)

    private fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)

    /** What a device says about itself is shown on the phone: one short line, no control or direction characters. */
    private fun plain(text: String): String =
        text.filter { !it.isISOControl() && it.category !in HIDDEN }.replace(Regex("""\s+"""), " ").trim().take(MAX_NAME)

    /** At most [max] in a minute per key. */
    private class Windows(private val max: Int) {
        private val times = HashMap<String, ArrayDeque<Long>>()

        fun room(key: String, t: Long): Boolean {
            times.values.forEach { q -> while (q.isNotEmpty() && t - q.first() >= MINUTE_MS) q.removeFirst() }
            times.values.removeAll { it.isEmpty() }
            return (times[key]?.size ?: 0) < max
        }

        fun take(key: String, t: Long): Boolean = room(key, t).also { if (it) times.getOrPut(key) { ArrayDeque() }.addLast(t) }
    }

    companion object {
        /** Nightgrain's alphabet: no 0, 1, I, L, O. */
        const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        const val CODE_LENGTH = 8
        const val LIFE_MS = 120_000L
        const val COLLECT_MS = 30_000L
        const val POLL_MS = 1_000L
        const val ASK_PER_SOURCE = 6
        const val ASK_TOTAL = 60
        const val OPEN_AT_ONCE = 50
        const val OPEN_PER_SESSION = 10
        private const val FORGET_MS = 60_000L
        private const val MINUTE_MS = 60_000L
        private const val MAX_NAME = 60
        private const val SWITCH = "qrSignIn"
        private val HIDDEN = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR, CharCategory.PRIVATE_USE, CharCategory.UNASSIGNED)
    }
}
