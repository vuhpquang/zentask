package com.vuhpquang.zentask.server.auth

import io.ktor.server.application.ApplicationCall
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Where a request comes from. The address itself is never stored or logged: it is looked up ([InetAddress]) for a place and
 * turned into a key ([NetworkKeys]) at once.
 *
 * `CF-Connecting-IP` is set by Cloudflare on every request (a client can't send its own) and is trusted only because nothing but
 * the tunnel on this machine reaches the server: docker-compose.yml publishes it on 127.0.0.1 (checked by `ComposeFileTest`).
 */
fun ApplicationCall.clientAddress(): InetAddress? =
    parseAddress(request.headers["CF-Connecting-IP"] ?: request.local.remoteAddress)

/** An address written as numbers, or null. Never asks DNS: only text that can't be a host name gets to the JDK. */
internal fun parseAddress(text: String?): InetAddress? {
    val t = text?.trim().orEmpty()
    val numbers = t.isNotEmpty() && t.length <= 45 && (DOTTED.matches(t) || (':' in t && t.all { it in "0123456789abcdefABCDEF:." }))
    return if (numbers) runCatching { InetAddress.getByName(t) }.getOrNull() else null
}

private val DOTTED = Regex("""\d{1,3}(\.\d{1,3}){3}""")

/** Turns an address into a key that says "the same network" and nothing else. The secret lives as long as the process. */
class NetworkKeys {
    private val secret = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "HmacSHA256")

    /** IPv4: the address. IPv6: its first 64 bits, which are the home's; the rest changes by device and by day. */
    fun of(address: InetAddress?): String {
        val bytes = when (address) {
            is Inet4Address -> address.address
            is Inet6Address -> address.address.copyOf(8)
            else -> return "unknown"
        }
        return Mac.getInstance("HmacSHA256").apply { init(secret) }.doFinal(bytes).take(16).joinToString("") { "%02x".format(it) }
    }
}
