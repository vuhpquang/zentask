package com.vuhpquang.zentask.server.auth

import com.maxmind.db.Reader
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.Path

/**
 * The city an address belongs to, from a database file on this machine (DB-IP Lite, CC BY 4.0, which Pulse keeps fresh on vps1). No address goes
 * to another company, and none is kept. Without the file there is no place.
 */
class Places(private val file: Path?) {
    private var reader: Reader? = null
    private var stamp = 0L

    @Synchronized
    fun of(address: InetAddress?): String? {
        if (address == null || address.isLoopbackAddress || address.isSiteLocalAddress) return null
        return try {
            open()?.get(address, Map::class.java)?.let { place ->
                english(place["city"])?.let(::plainCity) ?: english(place["country"])
            }
        } catch (e: Exception) {
            // A place is only a hint: signing in goes on without it.
            log.warn("No place: {}", e.javaClass.simpleName)
            null
        }
    }

    /** Mapped, not read into memory (it is 120 MB), and opened again once Pulse has fetched a newer one. */
    private fun open(): Reader? {
        val path = file?.takeIf { Files.isReadable(it) } ?: return null
        val changed = Files.getLastModifiedTime(path).toMillis()
        if (reader == null || changed != stamp) {
            reader?.close()
            reader = Reader(path.toFile(), Reader.FileMode.MEMORY_MAPPED)
            stamp = changed
        }
        return reader
    }

    private fun english(of: Any?): String? = ((of as? Map<*, *>)?.get("names") as? Map<*, *>)?.get("en")?.toString()?.takeIf { it.isNotBlank() }?.take(60)

    /** "Ho Chi Minh City (District 1)" is more than the phone needs to say, and more than the file really knows. */
    private fun plainCity(name: String): String = name.replace(Regex("""\s*\([^)]*\)\s*$"""), "").ifEmpty { name }

    private companion object {
        val log = LoggerFactory.getLogger("ZenTask")
    }
}
