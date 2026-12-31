package com.vuhpquang.zentask.account

import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DEVICE_NEWS_MS
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.QrAnswerRequest
import com.vuhpquang.zentask.sync.QrAsk
import com.vuhpquang.zentask.sync.SyncApi
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What came of a scanned or typed code, on the phone. */
sealed interface QrOpened {
    data class Ask(val ask: QrAsk) : QrOpened
    /** Unknown, expired, or signing in with a phone is off. */
    data object Gone : QrOpened
    /** Another phone was first, or it was answered already. */
    data object Used : QrOpened
    /** This phone was let in by another one, and the password was never typed on it. */
    data object PasswordNeeded : QrOpened
    data class Failed(val message: String) : QrOpened
}

enum class QrAnswered { DONE, WRONG_NUMBER, GONE, FAILED }

enum class SwitchSet { DONE, PASSWORD_NEEDED, FAILED }

/** The devices that are signed in, and letting another one in. */
class Account internal constructor(private val api: SyncApi, private val server: String, private val store: ZenStore) {
    private val arrived = MutableSharedFlow<List<DeviceInfo>>(extraBufferCapacity = 8)

    /** Devices another phone let in since the last look: each app tells its owner. Never this device, nor one it let in itself. */
    val arrivals: SharedFlow<List<DeviceInfo>> = arrived.asSharedFlow()

    @Throws(Exception::class)
    suspend fun load(): AccountInfo = api.account()

    /** On again needs the password typed on this device once ([confirmPassword]); off never does. */
    suspend fun setPhoneSignIn(on: Boolean): SwitchSet = try {
        api.setPhoneSignIn(on)
        SwitchSet.DONE
    } catch (e: SyncException) {
        if (e.status == 403) SwitchSet.PASSWORD_NEEDED else SwitchSet.FAILED
    }

    /** [withLetIn]: also the devices that came in through it. Already gone is as good as signed out. */
    @Throws(Exception::class)
    suspend fun signOut(id: String, withLetIn: Boolean) {
        try {
            api.signOutDevice(id, withLetIn)
        } catch (e: SyncException) {
            if (e.status != 404) throw e
        }
    }

    @Throws(Exception::class)
    suspend fun signOutOthers() = api.signOutOthers()

    /** The code in what was scanned, typed or opened as a link; null = not a ZenTask code. */
    fun code(text: String): String? = QrLink.code(text, server)

    suspend fun open(code: String): QrOpened = try {
        QrOpened.Ask(api.qrOpen(code))
    } catch (e: SyncException) {
        when (e.status) {
            403 -> QrOpened.PasswordNeeded
            404 -> QrOpened.Gone
            409 -> QrOpened.Used
            429 -> QrOpened.Failed("Too many codes. Try again in a minute")
            else -> QrOpened.Failed(problem(e))
        }
    }

    suspend fun answer(id: String, allow: Boolean, number: Int?): QrAnswered = try {
        api.qrAnswer(id, QrAnswerRequest(allow, number))
        QrAnswered.DONE
    } catch (e: SyncException) {
        when (e.status) {
            422 -> QrAnswered.WRONG_NUMBER
            404, 409 -> QrAnswered.GONE
            else -> QrAnswered.FAILED
        }
    }

    /** null = right; else what to say. From then on this device can let others in. */
    suspend fun confirmPassword(password: String): String? = try {
        api.confirmPassword(password)
        null
    } catch (e: SyncException) {
        when (e.status) {
            422 -> "Wrong password"
            429 -> "Too many wrong passwords. Try again in 15 minutes"
            else -> problem(e)
        }
    }

    /**
     * After a sync: [news] is when a phone last let a device in, within the last week. Asks for the devices only when that is newer than the last look, or
     * right after signing in: a device that came in earlier is told of too, since it may be what signed this one out. Each device is told once.
     */
    internal suspend fun heard(news: Long) {
        if (news <= (store.deviceNewsSeen ?: 0)) return
        val devices = api.account().devices
        val me = devices.firstOrNull { it.current }
        val told = store.devicesTold
        // By the server's clock: this device was there a moment ago.
        val since = (me?.lastSeenAt ?: news) - DEVICE_NEWS_MS
        val fresh = devices.filter { it.approvedBy != null && it.approvedBy != me?.id && !it.current && it.createdAt > since && it.id !in told }
        store.devicesTold = devices.map { it.id }.filter { it in told }.toSet() + fresh.map { it.id }
        store.deviceNewsSeen = news
        if (fresh.isNotEmpty()) arrived.emit(fresh)
    }

    private fun problem(e: SyncException): String =
        if (e.kind == SyncErrorKind.NETWORK) "No connection to the server" else "The server didn't answer"
}
