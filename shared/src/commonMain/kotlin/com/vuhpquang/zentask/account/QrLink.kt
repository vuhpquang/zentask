package com.vuhpquang.zentask.account

/** What a QR code for signing in says, and how a typed code is read. */
object QrLink {
    /** No 0, 1, I, L, O (the server makes codes from the same letters). */
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 8

    /** The code sits in the fragment, which a browser never sends, so it ends up in no log. */
    fun of(server: String, code: String): String = server.trimEnd('/') + "/link#" + code

    /** "H4TN9WKC" → "H4TN 9WKC". */
    fun spaced(code: String): String = code.chunked(4).joinToString(" ")

    /** The code in a scanned or typed [text], or null: a link of another server or another app is not one of ours. */
    fun code(text: String, server: String): String? {
        val t = text.trim()
        val typed = when {
            t.startsWith(server.trimEnd('/') + "/link#", ignoreCase = true) -> t.substringAfter('#')
            t.startsWith("zentask://link/", ignoreCase = true) -> t.substringAfterLast('/')
            "/" in t || "#" in t -> return null
            else -> t
        }
        return tidy(typed).takeIf { it.length == LENGTH }
    }

    /** What stays of a code while it is typed: capital letters of the alphabet, at most eight. */
    fun tidy(typed: String): String = typed.uppercase().filter { it in ALPHABET }.take(LENGTH)
}
