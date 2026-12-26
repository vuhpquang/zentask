package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.Priority
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Tag
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * What to offer while `~list`, `!priority` or `#tag` is being typed (Mac composer and Android add card alike).
 * Lists and tags match on the start of any word, ignoring case, diacritics and emoji: "~w" finds "🏢Works" and
 * "🛍️Want to Buy".
 */
object QuickAddSuggest {
    /** The word being typed: from [start] (its `~`, `!` or `#`) to the cursor. */
    data class Token(val kind: QuickAdd.Kind, val start: Int, val query: String)

    data class Choice(
        val kind: QuickAdd.Kind,
        /** Project id, tag name or priority number. */
        val id: String,
        val label: String,
        val color: String?,
        val priority: Int = 0,
        /** A tag that doesn't exist yet. */
        val isNew: Boolean = false,
    )

    /** [before] is the text up to the cursor. */
    fun token(before: String): Token? {
        val at = before.indexOfLast { it.isWhitespace() } + 1
        val kind = when (before.getOrNull(at)) {
            '~', '^' -> QuickAdd.Kind.LIST
            '!' -> QuickAdd.Kind.PRIORITY
            '#' -> QuickAdd.Kind.TAG
            else -> return null
        }
        return Token(kind, at, before.substring(at + 1))
    }

    fun choices(token: Token, projects: List<Project>, tags: List<Tag>, limit: Int = 8): List<Choice> {
        val q = QuickAddParser.fold(token.query.lowercase())
        return when (token.kind) {
            QuickAdd.Kind.LIST -> {
                val inbox = projects.firstOrNull { it.isInbox || it.id == Project.INBOX_ID } ?: Project(id = Project.INBOX_ID, name = "Inbox", isInbox = true)
                val lists = listOf(inbox) + projects.filter { it.id != inbox.id && !it.closed && !it.deleted && it.trashedAt == null }.sortedBy { it.sortOrder }
                lists.mapNotNull { p -> rank(p.name, q)?.let { it to p } }.sortedBy { it.first }
                    .map { (_, p) -> Choice(token.kind, p.id, p.name, p.color) }
            }
            QuickAdd.Kind.PRIORITY -> PRIORITIES.filter { (p, name) -> rank(name, q) != null || q == p.toString() }
                .map { (p, name) -> Choice(token.kind, p.toString(), name, null, p) }
            QuickAdd.Kind.TAG -> {
                val live = tags.filter { !it.deleted }
                val found = live.mapNotNull { t -> (rank(t.label.ifBlank { t.name }, q) ?: rank(t.name, q))?.let { it to t } }.sortedBy { it.first }
                    .map { (_, t) -> Choice(token.kind, t.name, t.label.ifBlank { t.name }, t.color) }.take(limit - 1)
                val typed = token.query.lowercase()
                val fresh = typed.isNotEmpty() && typed.first().isLetter() && live.none { QuickAddParser.fold(it.name.lowercase()) == q }
                if (fresh) found + Choice(token.kind, typed, typed, null, isNew = true) else found
            }
            QuickAdd.Kind.DATE -> emptyList()
        }.take(limit)
    }

    /** The text without the typed token (its value moves to the When / List / Priority tiles). */
    fun remove(text: String, token: Token): String {
        val before = text.take(token.start).trimEnd()
        val after = text.drop(token.start + 1 + token.query.length).trimStart()
        return if (before.isEmpty()) after else "$before $after"
    }

    /** The text without its recognised words of [kind]: picking a value in a tile replaces what was typed. */
    fun strip(text: String, parsed: QuickAdd, kind: QuickAdd.Kind): String {
        val drop = parsed.tokens.filter { it.kind == kind }
        if (drop.isEmpty()) return text
        val out = StringBuilder()
        var last = 0
        for (t in drop) { out.append(text, last, t.start); last = t.end }
        out.append(text, last, text.length)
        return out.toString().replace(Regex("""\s+"""), " ").trimStart()
    }

    /** When a new task is due: [at] in epoch millis (a local midnight when [allDay]), or null for no date. */
    data class Time(val at: Long?, val allDay: Boolean)

    /**
     * The typed words win over the When tile ([day] = a local midnight, [minute] after it), but they complete each
     * other: "9am" keeps the tile's later day, "tomorrow" keeps the tile's time.
     */
    fun time(parsed: QuickAdd, day: Long?, minute: Int?, now: Instant, zone: TimeZone): Time {
        fun date(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date
        fun at(d: LocalDate, m: Int) = LocalDateTime(d, LocalTime(m / 60, m % 60)).toInstant(zone).toEpochMilliseconds()
        val due = parsed.due ?: return when {
            day == null -> Time(null, true)
            minute == null -> Time(day, true)
            else -> Time(at(date(day), minute), false)
        }
        return when {
            parsed.allDay && minute != null -> Time(at(date(due), minute), false)
            !parsed.allDay && !parsed.hasDay && day != null && date(day) > now.toLocalDateTime(zone).date -> {
                val t = Instant.fromEpochMilliseconds(due).toLocalDateTime(zone).time
                Time(at(date(day), t.hour * 60 + t.minute), false)
            }
            else -> Time(due, parsed.allDay)
        }
    }

    private val PRIORITIES = listOf(Priority.HIGH to "High", Priority.MEDIUM to "Medium", Priority.LOW to "Low", Priority.NONE to "None")

    /** 0 = the name starts with [q], 1 = a later word does, null = no match. */
    internal fun rank(name: String, q: String): Int? {
        val words = QuickAddParser.fold(name.lowercase()).split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        return when {
            q.isEmpty() || words.joinToString(" ").startsWith(q) || words.joinToString("").startsWith(q) -> 0
            words.any { it.startsWith(q) } -> 1
            else -> null
        }
    }
}
