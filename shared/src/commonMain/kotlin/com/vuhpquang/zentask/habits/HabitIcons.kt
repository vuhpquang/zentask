package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit

/** One of the drawn habit icons. The drawing is in `art/habits/habit-icons.json`; this is what's needed to pick it. */
data class HabitIcon(val id: String, val name: String, val group: String, val tone: String, val keywords: String, val emoji: String)

/**
 * The habit icons and the seven tones. Older habits only have an emoji (or a TickTick icon name): they get the icon
 * drawn for it, so nothing has to be edited. An emoji without a drawing stays an emoji.
 */
object HabitIcons {
    val ALL: List<HabitIcon> get() = HABIT_ICONS
    val GROUPS: List<String> by lazy { HABIT_ICONS.map { it.group }.distinct() }

    /** Tone name → hex kept in [Habit.color] for clients that don't know tones. */
    val TONE_HEX: Map<String, String> = linkedMapOf(
        "amber" to "#E39A52", "gold" to "#E0AE48", "green" to "#6CBF7A", "teal" to "#4FB3A6",
        "blue" to "#5F8FE0", "violet" to "#9479E0", "pink" to "#DD78A8",
    )
    val TONES: List<String> = TONE_HEX.keys.toList()

    private const val DEFAULT = "clip"
    private val byId by lazy { HABIT_ICONS.associateBy { it.id } }
    private val byEmoji by lazy { HABIT_ICONS.flatMap { i -> i.emoji.split(' ').filter { it.isNotEmpty() }.map { it to i.id } }.toMap() }

    /** Words in a name (English and Vietnamese) → icon, for habits without an emoji. First hit wins. */
    private val WORDS = listOf(
        "read" to "book", "book" to "book", "đọc" to "book", "water" to "glass", "drink" to "glass", "nước" to "glass",
        "run" to "shoe", "chạy" to "shoe", "walk" to "steps", "đi bộ" to "steps", "gym" to "dumbbell", "exercise" to "dumbbell",
        "workout" to "dumbbell", "tập" to "dumbbell", "swim" to "swim", "bơi" to "swim", "sleep" to "bed", "ngủ" to "bed",
        "wake" to "alarm", "dậy" to "alarm", "meditat" to "calm", "thiền" to "calm", "english" to "speak", "learn" to "cap",
        "study" to "cap", "học" to "cap", "code" to "code", "write" to "pen", "viết" to "pen", "journal" to "pen",
        "fruit" to "apple", "eat" to "plate", "ăn" to "plate", "vitamin" to "pill", "money" to "save", "tiết kiệm" to "save",
        "phone" to "phone", "smile" to "smile", "clean" to "broom", "dọn" to "broom", "news" to "news", "game" to "game",
    )

    fun byId(id: String?): HabitIcon? = id?.let(byId::get)

    /** The icon to draw, or null when only the emoji in [Habit.icon] says what it is. */
    fun idFor(h: Habit): String? {
        byId(h.iconId)?.let { return it.id }
        val raw = h.icon?.trim().orEmpty()
        forEmoji(raw)?.let { return it }
        if (isEmoji(raw)) return null
        val text = (raw + " " + h.name).lowercase()
        return WORDS.firstOrNull { it.first in text }?.second ?: DEFAULT
    }

    /** The drawn icon for an emoji; variation selectors, skin tones and gender signs don't matter. */
    fun forEmoji(emoji: String): String? = byEmoji[plain(emoji)] ?: byEmoji[plain(emoji).substringBefore('\u200D')]

    /** An emoji for clients that can't draw [iconId]. */
    fun emojiFor(iconId: String): String? = byId(iconId)?.emoji?.substringBefore(' ')?.takeIf { it.isNotEmpty() }

    /** The habit's tone: picked, else the nearest to its old colour, else its icon's own. */
    fun toneFor(h: Habit): String {
        h.tone?.takeIf { it in TONE_HEX }?.let { return it }
        h.color?.let(::nearestTone)?.let { return it }
        return byId(idFor(h))?.tone ?: "violet"
    }

    /** Icons whose name, group or words match [text] (all of them for a blank one). */
    fun search(text: String): List<HabitIcon> {
        val q = text.trim().lowercase()
        if (q.isEmpty()) return HABIT_ICONS
        return HABIT_ICONS.filter { i -> q in i.name.lowercase() || q in i.group.lowercase() || i.keywords.split(' ').any { it.startsWith(q) } }
    }

    fun nearestTone(hex: String): String? {
        val v = hex.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16) ?: return null
        val hue = hue(v) ?: return "blue" // grey
        return TONE_HEX.minBy { (_, h) ->
            val d = kotlin.math.abs(hue(h.removePrefix("#").toInt(16))!! - hue)
            minOf(d, 360 - d)
        }.key
    }

    private fun hue(rgb: Int): Double? {
        val r = (rgb shr 16 and 0xFF) / 255.0
        val g = (rgb shr 8 and 0xFF) / 255.0
        val b = (rgb and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val d = max - minOf(r, g, b)
        if (d < 0.08) return null
        val h = when (max) {
            r -> ((g - b) / d).mod(6.0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        }
        return h * 60
    }

    private fun isEmoji(s: String): Boolean = s.isNotEmpty() && s.first().code > 0x2000

    private fun plain(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\uFE0F' -> i++
                c == '\uD83C' && i + 1 < s.length && s[i + 1] in '\uDFFB'..'\uDFFF' -> i += 2 // skin tone
                c == '\u200D' && i + 1 < s.length && s[i + 1] in "\u2640\u2642" -> i += 2 // woman, man
                else -> { append(c); i++ }
            }
        }
    }
}
