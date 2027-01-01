package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.tasks.QuickAddParser

/** A well-known service, or a kind of bill: what it looks like here and where it is cancelled. Never its logo. */
class SubService internal constructor(
    val name: String,
    /** A drawn icon, or null for the first letter of the name. */
    val iconId: String?,
    val tone: String,
    /** The page to cancel on; null = there is none to know. */
    val cancelUrl: String?,
    /** What its name has to contain, as whole words without accents, one of them. */
    internal val words: List<String>,
) {
    val letter: String get() = SubLook.letter(name)
}

/**
 * The table of services. A cancel page is only an address to open: it is checked by hand, and the owner can give another one.
 * An entry here also changes subscriptions that were added before, unless an icon or a tone was picked for them.
 */
object SubServices {
    private fun s(name: String, icon: String?, tone: String, url: String?, vararg words: String) =
        SubService(name, icon, tone, url, words.toList().ifEmpty { listOf(name.lowercase()) })

    /** What an empty page offers, in this order. */
    val START: List<SubService> = listOf(
        s("Netflix", null, "pink", "https://www.netflix.com/cancelplan"),
        s("Spotify", "music", "green", "https://www.spotify.com/account/cancel/"),
        s("YouTube Premium", "tv", "violet", "https://www.youtube.com/paid_memberships", "youtube"),
        s("iCloud+", "drive", "teal", "https://support.apple.com/108318", "icloud", "icloud+"),
        s("Claude", null, "amber", "https://claude.ai/settings/billing", "claude"),
        s("ChatGPT", "chat", "green", "https://chatgpt.com/#settings/Subscription", "chatgpt", "openai"),
        s("Internet", "house", "blue", null, "internet", "wifi", "wi-fi", "fpt", "cap quang"),
        s("Gym", "dumbbell", "pink", null, "gym", "fitness", "phong tap"),
        s("Mobile plan", "phone", "blue", null, "mobile plan", "mobile", "phone plan", "sim", "viettel", "vinaphone", "mobifone", "goi cuoc", "dien thoai"),
        s("Figma", null, "violet", "https://www.figma.com/settings"),
        s("Office 365", null, "amber", "https://account.microsoft.com/services", "office 365", "office365", "microsoft 365"),
        s("JetBrains", "code", "teal", "https://account.jetbrains.com/licenses", "jetbrains", "intellij"),
    )

    private val ALL: List<SubService> = START + listOf(
        s("Notion", null, "gold", "https://www.notion.so/my-account"),
        s("Duolingo", null, "green", "https://www.duolingo.com/settings/super"),
        s("Canva", null, "blue", "https://www.canva.com/settings/billing-and-teams"),
        s("Google One", "drive", "blue", "https://one.google.com/settings", "google one", "google drive"),
        s("Google Play", "game", "green", "https://play.google.com/store/account/subscriptions", "google play"),
        s("Dropbox", "drive", "blue", "https://www.dropbox.com/account/plan"),
        s("Adobe", "palette", "amber", "https://account.adobe.com/plans", "adobe", "photoshop", "lightroom"),
        s("LinkedIn", "briefcase", "blue", "https://www.linkedin.com/premium/manage/"),
        s("Apple Music", "music", "pink", "https://support.apple.com/118428", "apple music"),
        s("Apple TV", "tv", "blue", "https://support.apple.com/118428", "apple tv", "apple tv+"),
        s("Medium", null, "amber", null),
        s("Library card", "book", "amber", null, "library", "thu vien"),
        s("Electricity", "bolt", "gold", null, "electricity", "tien dien"),
        s("Water", "drop", "blue", null, "water bill", "tien nuoc"),
        s("Rent", "house", "teal", null, "rent", "tien nha", "thue nha"),
        s("Insurance", "medkit", "green", null, "insurance", "bao hiem"),
        s("Parking", "car", "blue", null, "parking", "gui xe"),
    )

    private val SPLIT = Regex("[^\\p{L}\\p{N}+-]+")

    /** The one [name] means: "Netflix Premium" is Netflix, "iCloud+ 2 TB" is iCloud+. The longest match wins. */
    fun of(name: String): SubService? {
        val text = " " + QuickAddParser.fold(name.lowercase()).split(SPLIT).filter { it.isNotEmpty() }.joinToString(" ") + " "
        return ALL.flatMap { s -> s.words.filter { " $it " in text }.map { it.length to s } }.maxByOrNull { it.first }?.second
    }

    /** Where [sub] is cancelled: its own link, else the one known here. A record from another device or the server is checked here too. */
    fun cancelUrl(sub: Sub): String? = if (sub.cancelUrl != null) link(sub.cancelUrl) else of(sub.name)?.cancelUrl

    /**
     * [url] when it is a plain https link whose host can be read in only one way: no name or password before the host ("https://netflix.com@other.site"),
     * no backslash (a browser reads it as a slash), no spaces or control characters. Null otherwise, so the host on screen is always the one that opens.
     */
    fun link(url: String): String? = url.takeIf { it.length <= MAX_LINK && LINK.matches(it) }

    /** "netflix.com"; empty for what isn't a [link]. */
    fun host(url: String): String = link(url)?.let { LINK.matchEntire(it)!!.groupValues[1].lowercase().removePrefix("www.") }.orEmpty()

    private const val MAX_LINK = 2000
    private const val LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
    private val LINK = Regex("""[Hh][Tt][Tt][Pp][Ss]://($LABEL(?:\.$LABEL)+)(?::[0-9]{1,5})?(?:[/?#][^\s\\\u0000-\u001f\u007f-\u009f]*)?""")
}
