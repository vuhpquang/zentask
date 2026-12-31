package com.vuhpquang.zentask.server.auth

import io.ktor.http.ContentType
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.security.MessageDigest
import java.util.Base64

/**
 * What a QR code points at. On a phone with ZenTask, Android opens the app instead (`assetlinks.json` says which app may); everybody else gets a
 * static page. The code is in the address's fragment, which browsers never send, so it is in no log.
 */
fun Route.linkPages() {
    val html = QrRequests::class.java.classLoader.getResource("public/link.html")?.readText() ?: error("missing resource public/link.html")
    val script = html.substringAfter("<script>").substringBefore("</script>")
    val scriptHash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(script.toByteArray()))
    get("/link") {
        call.response.header(
            "Content-Security-Policy",
            "default-src 'none'; style-src 'unsafe-inline'; img-src data:; script-src 'sha256-$scriptHash'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
        )
        call.response.header("Referrer-Policy", "no-referrer")
        call.response.header("X-Content-Type-Options", "nosniff")
        call.respondText(html, ContentType.Text.Html)
    }
    get("/.well-known/assetlinks.json") { call.respondText(ASSET_LINKS, ContentType.Application.Json) }
}

/** The certificate ZenTask's releases are signed with (public; `docs/app-depot-apps.json` in the hub has the same). Debug builds aren't listed. */
const val RELEASE_SIGNER = "96:FB:F9:91:46:64:FC:A1:45:CB:30:4B:78:BB:F1:E5:CE:2F:F9:A5:42:CA:6A:CE:B3:49:47:88:ED:55:13:26"

private val ASSET_LINKS = """
    [{
      "relation": ["delegate_permission/common.handle_all_urls"],
      "target": { "namespace": "android_app", "package_name": "com.vuhpquang.zentask", "sha256_cert_fingerprints": ["$RELEASE_SIGNER"] }
    }]
""".trimIndent()
