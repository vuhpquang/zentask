package com.vuhpquang.zentask.server.auth

import com.vuhpquang.zentask.server.store.ServerDb
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.ApiError
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.DevicePlatform
import com.vuhpquang.zentask.sync.LoginRequest
import com.vuhpquang.zentask.sync.LoginResponse
import com.vuhpquang.zentask.sync.MADE_BY_PASSWORD
import com.vuhpquang.zentask.sync.PasswordRequest
import com.vuhpquang.zentask.sync.PhoneSignInRequest
import com.vuhpquang.zentask.sync.QrAnswerRequest
import com.vuhpquang.zentask.sync.QrOpenRequest
import com.vuhpquang.zentask.sync.QrRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("ZenTask")

/** The one password, with its one limit on wrong tries (signing in and confirming share it). */
class PasswordGate(private val password: PasswordCheck, private val limiter: LoginLimiter) {
    enum class Result { OK, WRONG, TOO_MANY }

    fun check(typed: String): Result {
        val slot = limiter.reserve() ?: return Result.TOO_MANY
        if (!password.matches(typed)) return Result.WRONG
        limiter.succeeded(slot)
        return Result.OK
    }
}

/** Answers for a password that didn't pass; true when it did. */
private suspend fun ApplicationCall.passes(gate: PasswordGate, typed: String): Boolean {
    when (gate.check(typed)) {
        PasswordGate.Result.OK -> return true
        PasswordGate.Result.WRONG -> {
            log.warn("Login failed (wrong password)")
            respond(HttpStatusCode.Unauthorized, ApiError("unauthorized"))
        }
        PasswordGate.Result.TOO_MANY -> {
            log.warn("Login refused: too many failed attempts")
            respond(HttpStatusCode.TooManyRequests, ApiError("too_many_attempts"))
        }
    }
    return false
}

/** What a device that isn't signed in can call (under `/v1`): the password, and a code for a phone to scan. */
fun Route.signInRoutes(db: ServerDb, gate: PasswordGate, qr: QrRequests, networks: NetworkKeys, places: Places) {
    post("/auth/login") {
        val req = call.receive<LoginRequest>()
        if (!call.passes(gate, req.password)) return@post
        if (req.scope != SCOPE_FULL && req.scope != SCOPE_MCP) return@post call.respond(HttpStatusCode.BadRequest, ApiError("bad_request"))
        val token = Tokens.issue()
        val name = req.deviceName.trim().take(100).ifEmpty { "Unknown device" }
        val deviceId = db.createDevice(name, Tokens.hash(token), req.scope, platform = req.platform?.takeIf { it in DevicePlatform.all })
        log.info("Device logged in: $name ($deviceId)")
        call.respond(LoginResponse(token = token, deviceId = deviceId))
    }
    post("/auth/qr") {
        val req = call.receive<QrRequest>()
        val address = call.clientAddress()
        when (val asked = qr.ask(req, networks.of(address), places.of(address))) {
            is QrRequests.Asked.Created -> call.respond(HttpStatusCode.Created, asked.created)
            QrRequests.Asked.Off -> call.respond(HttpStatusCode.NotFound, ApiError("not_found"))
            QrRequests.Asked.TooMany -> call.respond(HttpStatusCode.TooManyRequests, ApiError("too_many_codes"))
        }
    }
    get("/auth/qr/{id}") {
        val secret = call.bearer() ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiError("unauthorized"))
        call.response.header(HttpHeaders.CacheControl, "no-store")
        when (val polled = qr.poll(call.parameters["id"].orEmpty(), secret)) {
            is QrRequests.Polled.Status -> {
                polled.status.deviceId?.let { log.info("Device let in by a phone: ${db.device(it)?.name} ($it)") }
                call.respond(polled.status)
            }
            QrRequests.Polled.Unknown -> call.respond(HttpStatusCode.NotFound, ApiError("not_found"))
            QrRequests.Polled.TooFast -> call.respond(HttpStatusCode.TooManyRequests, ApiError("too_fast"))
        }
    }
    delete("/auth/qr/{id}") {
        val secret = call.bearer() ?: return@delete call.respond(HttpStatusCode.Unauthorized, ApiError("unauthorized"))
        qr.close(call.parameters["id"].orEmpty(), secret)
        call.respond(HttpStatusCode.NoContent)
    }
}

/** What a signed-in app can call (behind device auth, full scope): letting another device in, and the devices themselves. */
fun Route.accountRoutes(db: ServerDb, gate: PasswordGate, qr: QrRequests, networks: NetworkKeys) {
    post("/auth/qr/open") {
        val req = call.receive<QrOpenRequest>()
        when (val opened = qr.open(req.code, call.device(), networks.of(call.clientAddress()))) {
            is QrRequests.Opened.Ask -> call.respond(opened.ask)
            QrRequests.Opened.PasswordNeeded -> call.respond(HttpStatusCode.Forbidden, ApiError("password_needed"))
            QrRequests.Opened.Gone -> call.respond(HttpStatusCode.NotFound, ApiError("code_gone"))
            QrRequests.Opened.Used -> call.respond(HttpStatusCode.Conflict, ApiError("code_used"))
            QrRequests.Opened.TooMany -> call.respond(HttpStatusCode.TooManyRequests, ApiError("too_many_codes"))
        }
    }
    post("/auth/qr/{id}/answer") {
        val req = call.receive<QrAnswerRequest>()
        when (qr.answer(call.parameters["id"].orEmpty(), call.device(), req.allow, req.number)) {
            QrRequests.Answered.DONE -> call.respond(HttpStatusCode.NoContent)
            QrRequests.Answered.WRONG_NUMBER -> call.respond(HttpStatusCode.UnprocessableEntity, ApiError("wrong_number"))
            QrRequests.Answered.GONE -> call.respond(HttpStatusCode.Conflict, ApiError("code_gone"))
        }
    }
    // The password typed on a device that came in by QR: from now on it can let others in.
    post("/auth/confirm") {
        // Not 401 for a wrong password: this device stays signed in, and its app reads 401 as "signed out".
        when (gate.check(call.receive<PasswordRequest>().password)) {
            PasswordGate.Result.OK -> {
                db.passwordTyped(call.device())
                call.respond(HttpStatusCode.NoContent)
            }
            PasswordGate.Result.WRONG -> call.respond(HttpStatusCode.UnprocessableEntity, ApiError("wrong_password"))
            PasswordGate.Result.TOO_MANY -> call.respond(HttpStatusCode.TooManyRequests, ApiError("too_many_attempts"))
        }
    }

    get("/devices") { call.respond(db.devicesFor(call.device())) }
    get("/account") { call.respond(AccountInfo(db.devicesFor(call.device()), qr.on)) }
    // Off from any device, so a doubt can be acted on at once; on again only where the password was typed.
    put("/account/phone-sign-in") {
        val on = call.receive<PhoneSignInRequest>().on
        if (on && db.device(call.device())?.madeBy != MADE_BY_PASSWORD) return@put call.respond(HttpStatusCode.Forbidden, ApiError("password_needed"))
        qr.on = on
        call.respond(HttpStatusCode.NoContent)
    }
    // Every other device, AI clients included.
    delete("/devices") {
        val me = call.device()
        qr.dropAll()
        db.listDevices().filter { it.id != me }.forEach { db.revoke(it.id) }
        call.respond(HttpStatusCode.NoContent)
    }
    // `current` = the device that asks. `letIn=true`: also what came in through it, down the chain.
    delete("/devices/{id}") {
        val id = call.parameters["id"].orEmpty().let { if (it == "current") call.device() else it }
        val others = if (call.request.queryParameters["letIn"] == "true") db.letIn()[id].orEmpty() else emptySet()
        // A device the phone said yes to a moment ago may not have come for its session yet.
        val gone = qr.drop(id) or db.revoke(id)
        others.forEach { db.revoke(it) }
        if (gone) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound, ApiError("not_found"))
    }
}

private fun ApplicationCall.device(): String = principal<DevicePrincipal>()!!.deviceId

private fun ApplicationCall.bearer(): String? =
    request.headers[HttpHeaders.Authorization]?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.drop(7)?.trim()?.takeIf { it.isNotEmpty() }

private fun ServerDb.devicesFor(me: String): List<DeviceInfo> {
    val devices = listDevices()
    val signedIn = devices.map { it.id }.toSet()
    val chains = letIn()
    return devices.map { d ->
        DeviceInfo(
            d.id, d.name, d.createdAt, d.lastSeenAt, d.scope, d.platform, d.madeBy, d.approvedBy, d.approvedBy?.let { device(it)?.name }, d.place,
            current = d.id == me, letIn = chains[d.id].orEmpty().filter { it in signedIn },
        )
    }
}
