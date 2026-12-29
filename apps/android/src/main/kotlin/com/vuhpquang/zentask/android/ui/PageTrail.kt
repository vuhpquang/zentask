package com.vuhpquang.zentask.android.ui

/**
 * The pages of one [PageHost], from the one at the bottom to the one on top, with those still moving away. Pure: what a
 * tap, Back and the end of an animation do to them.
 *
 * Every page has its own [Page.id], and a page only acts while it is the top one ([open] and [back] say who asks). A second
 * tap, or Back pressed twice on a page that is already leaving, does nothing instead of taking the next page with it.
 */
data class PageTrail(val pages: List<Page>, private val next: Int) {
    enum class Fate {
        Here,
        /** Popped: moving away, then gone. */
        Leaving,
        /** Another page took its place: stays under it until that one covers it. */
        Replaced,
    }

    data class Page(val id: Int, val key: String, val fate: Fate = Fate.Here)

    constructor(keys: List<String>) : this(keys.mapIndexed { i, k -> Page(i, k) }, keys.size)

    val top: Page get() = pages.last { it.fate == Fate.Here }
    /** How many pages there are to go back through, the first included. */
    val depth: Int get() = pages.count { it.fate == Fate.Here }

    /** [key] on top. [from] = the page that asks (null: a notification, a shortcut…). */
    fun open(key: String, from: Int? = null): PageTrail =
        if (from != null && from != top.id || top.key == key) this else PageTrail(pages + Page(next, key), next + 1)

    /** [key] instead of the top page; the first page stays under it. */
    fun swap(key: String): PageTrail = when {
        top.key == key -> this
        depth == 1 -> open(key)
        else -> { val old = top.id; PageTrail(pages.map { if (it.id == old) it.copy(fate = Fate.Replaced) else it } + Page(next, key), next + 1) }
    }

    /**
     * [key] beside the page [from], which is still in use under the pages shown next to it (a wide window): those make way.
     * The one on top stays under the new page until that one covers it.
     */
    fun beside(key: String, from: Int): PageTrail {
        val old = top
        if (old.id == from) return open(key, from)
        val at = pages.indexOfFirst { it.id == from }
        if (at < 0 || old.key == key) return this
        return PageTrail(pages.mapIndexedNotNull { i, p ->
            when {
                i <= at || p.fate == Fate.Leaving -> p
                p.id == old.id -> p.copy(fate = Fate.Replaced)
                else -> null
            }
        } + Page(next, key), next + 1)
    }

    /** One page back; the first page stays. */
    fun back(from: Int? = null): PageTrail {
        val leaving = top.id
        if (depth == 1 || from != null && from != leaving) return this
        // A page it was still covering would be left on top: that one goes now.
        return copy(pages = pages.filter { it.fate != Fate.Replaced }.map { if (it.id == leaving) it.copy(fate = Fate.Leaving) else it })
    }

    /** Back to the first page at once: the top page moves away, those between them can't be seen and go now. */
    fun home(): PageTrail {
        if (depth == 1) return this
        val first = pages.first { it.fate == Fate.Here }.id
        val last = top.id
        return copy(pages = pages.mapNotNull {
            when {
                it.id == first || it.fate == Fate.Leaving -> it
                it.id == last -> it.copy(fate = Fate.Leaving)
                else -> null
            }
        })
    }

    /** The page's animation ended: one that left goes, one that arrived drops the page it replaced. */
    fun settled(id: Int): PageTrail {
        val at = pages.indexOfFirst { it.id == id }
        return when (pages.getOrNull(at)?.fate) {
            Fate.Leaving -> copy(pages = pages.filter { it.id != id })
            Fate.Here -> if (pages.take(at).none { it.fate == Fate.Replaced }) this
                else copy(pages = pages.filterIndexed { i, p -> i >= at || p.fate != Fate.Replaced })
            else -> this
        }
    }

    /** For saving: the pages without those moving away, and the next id. */
    fun save(): List<String> = listOf("$next") + pages.filter { it.fate == Fate.Here }.map { "${it.id} ${it.key}" }

    companion object {
        fun restore(saved: List<String>): PageTrail =
            PageTrail(saved.drop(1).map { Page(it.substringBefore(' ').toInt(), it.substringAfter(' ')) }, saved.first().toInt())
    }
}
