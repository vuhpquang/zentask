package com.vuhpquang.zentask.sync

import kotlinx.serialization.Serializable

// Wire format between clients and the server (JSON via ZenJson). Field names are a protocol: add, never rename.

/** [scope]: `full` (a ZenTask app) or `mcp` (an AI client: only `/mcp`, never `/v1`). [platform]: one of [DevicePlatform]. */
@Serializable
data class LoginRequest(val password: String, val deviceName: String, val scope: String = "full", val platform: String? = null)

@Serializable
data class LoginResponse(val token: String, val deviceId: String)

/**
 * One signed-in device. [madeBy]: `password`, or `qr` when a phone let it in and the password was never typed on it
 * ([approvedBy] = that phone's id, also after the phone itself is gone). [letIn]: the signed-in devices that came in through
 * this one, directly or further down the chain. [current]: the device that asks.
 */
@Serializable
data class DeviceInfo(
    val id: String,
    val name: String,
    val createdAt: Long,
    val lastSeenAt: Long,
    val scope: String = "full",
    val platform: String? = null,
    val madeBy: String = MADE_BY_PASSWORD,
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val place: String? = null,
    val current: Boolean = false,
    val letIn: List<String> = emptyList(),
)

const val MADE_BY_PASSWORD = "password"
const val MADE_BY_QR = "qr"

/** What a device says it is. Decides the icon and the words, nothing else. */
object DevicePlatform {
    const val MAC = "mac"
    const val WINDOWS = "windows"
    const val LINUX = "linux"
    const val PHONE = "phone"
    const val TABLET = "tablet"
    const val WATCH = "watch"
    val all = setOf(MAC, WINDOWS, LINUX, PHONE, TABLET, WATCH)
}

/** `GET /v1/account`: everything the Devices screen shows. [phoneSignIn]: the switch "Sign in with a phone". */
@Serializable
data class AccountInfo(val devices: List<DeviceInfo>, val phoneSignIn: Boolean)

@Serializable
data class PhoneSignInRequest(val on: Boolean)

/** `POST /v1/auth/confirm`: the password typed on a device that came in by QR. */
@Serializable
data class PasswordRequest(val password: String)

// ---- Sign in by scanning a QR code (hub spec 2026-12-31-qr-sign-in-design.md) ----

/** `POST /v1/auth/qr`, by the new device. */
@Serializable
data class QrRequest(val name: String, val app: String, val platform: String? = null)

/** [secret] never leaves the new device's memory; [code] is what the QR says. [expiresIn] in ms, for a device whose clock is wrong. */
@Serializable
data class QrCreated(val id: String, val secret: String, val code: String, val expiresAt: Long, val expiresIn: Long)

/** `GET /v1/auth/qr/<id>`: [state] is one of [QrState]; [token] and [deviceId] come once, with `approved`. */
@Serializable
data class QrStatus(val state: String, val number: Int? = null, val token: String? = null, val deviceId: String? = null)

object QrState {
    const val WAITING = "waiting"
    const val SEEN = "seen"
    const val APPROVED = "approved"
    const val REFUSED = "refused"
    const val EXPIRED = "expired"
}

/** `POST /v1/auth/qr/open`, by a phone that is signed in. */
@Serializable
data class QrOpenRequest(val code: String)

/** Who is asking. [name] and [app] are what the new device says about itself; [place], [sameNetwork] and [at] are the server's. */
@Serializable
data class QrAsk(
    val id: String,
    val name: String,
    val app: String,
    val platform: String? = null,
    val place: String? = null,
    val sameNetwork: Boolean,
    val at: Long,
    val expiresIn: Long,
    val numbers: List<Int>,
)

/** `POST /v1/auth/qr/<id>/answer`, by the phone that opened it. */
@Serializable
data class QrAnswerRequest(val allow: Boolean, val number: Int? = null)

/** Push [changes] and pull everything the server has after [checkpoint]. */
@Serializable
data class SyncRequest(val checkpoint: Long, val changes: List<SyncRecord>)

/**
 * Server changes after the request's checkpoint (one page). [serverId] identifies the server database:
 * when it changes, the client re-uploads everything. More pages follow while [hasMore].
 * The server changes [serverId] itself when a client's checkpoint is ahead of its version (restored DB).
 */
@Serializable
data class SyncResponse(
    val serverId: String,
    val checkpoint: Long,
    val changes: List<SyncRecord>,
    val hasMore: Boolean,
    /** Pushed changes the server refused; every other pushed change was applied. */
    val rejected: List<RejectedChange> = emptyList(),
    /**
     * When a phone last let another device in (one the asking device neither is nor let in itself); 0 = not in the last [DEVICE_NEWS_MS]. A device that
     * signed in after it hears of it too: whoever came in may have signed the others out.
     */
    val deviceNews: Long = 0,
)

/** How long a device that came in is news. */
const val DEVICE_NEWS_MS: Long = 7 * 24 * 60 * 60 * 1000L

/** [reason]: `clock_skew` (re-stamp and resend) or `bad_request` (the client parks it). */
@Serializable
data class RejectedChange(val entity: String, val id: String, val reason: String)

/** Error body: `{"error": "<code>"}`. */
@Serializable
data class ApiError(val error: String)
