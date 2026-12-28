package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.habits.HabitIcons
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// The drawn habit, reward and badge art (`art/habits/*.json`) as data: no Android classes, so it is unit tested.

/** One path in absolute M, L, Q, C and Z commands: an op per command, its numbers in [points]. */
class ArtPath(val ops: List<Char>, val points: FloatArray) {
    /** Calls back per command with where its numbers start in [points]. */
    inline fun walk(visit: (op: Char, at: Int) -> Unit) {
        var at = 0
        for (op in ops) { visit(op, at); at += numbers(op) }
    }

    companion object {
        fun numbers(op: Char): Int = when (op) { 'M', 'L' -> 2; 'Q' -> 4; 'C' -> 6; 'Z' -> 0; else -> error("Unknown path command $op") }

        /** Reads space-separated commands; numbers may repeat after one letter ("L 1 2 3 4"). */
        fun parse(text: String): ArtPath {
            val ops = mutableListOf<Char>()
            val points = ArrayList<Float>()
            val tokens = text.split(' ').filter { it.isNotEmpty() }
            var i = 0
            var op = ' '
            while (i < tokens.size) {
                val t = tokens[i]
                if (t[0].isLetter()) { op = t[0]; i++ } else if (op == 'M') op = 'L'
                val n = numbers(op)
                require(i + n <= tokens.size) { "Path ends inside $op" }
                ops += op
                repeat(n) { points += tokens[i++].toFloat() }
                // A number after Z has no command to belong to.
                require(op != 'Z' || i >= tokens.size || tokens[i][0].isLetter()) { "Number after Z" }
            }
            return ArtPath(ops, points.toFloatArray())
        }
    }
}

/** Which of a tone's colours a layer takes. */
enum class ArtInk { Main, Ink, Light }

/** A layer of an icon on the 48 grid: filled, or stroked with [width]. */
class ArtLayer(val path: ArtPath, val ink: ArtInk, val width: Float?) {
    /** The platform path, built on first use and kept. */
    internal val drawn: android.graphics.Path by lazy(LazyThreadSafetyMode.PUBLICATION) { path.toAndroidPath() }
}

/** An icon; [tone] and [price] are what its picker starts with. */
class ArtIcon(val id: String, val name: String, val tone: String, val price: Int, val layers: List<ArtLayer>)

/** A tone in one appearance (ARGB): pale tile, main, deep ink, and the light on top of main. */
class ArtTone(val tile: Int, val main: Int, val ink: Int, val light: Int)

/** A layer with its own colours (badges, coin, flame). */
class PictureLayer(val path: ArtPath, val fill: Int?, val stroke: Int?, val width: Float) {
    internal val drawn: android.graphics.Path by lazy(LazyThreadSafetyMode.PUBLICATION) { path.toAndroidPath() }
}

class Picture(val x: Float, val y: Float, val width: Float, val height: Float, private val light: List<PictureLayer>, private val dark: List<PictureLayer>) {
    fun layers(dark: Boolean): List<PictureLayer> = if (dark) this.dark else light
}

/** [number] is written on the tag at the bottom ("" = no tag). */
class ArtBadge(val id: String, val family: String, val number: String, val earned: Picture, val locked: Picture)

class HabitArtData(
    val icons: Map<String, ArtIcon>,
    /** In picker order, without the shield (it isn't something to buy for yourself). */
    val rewards: List<ArtIcon>,
    val shield: ArtIcon,
    private val tonesLight: Map<String, ArtTone>,
    private val tonesDark: Map<String, ArtTone>,
    val badges: Map<String, ArtBadge>,
    val coin: Picture,
    val flame: Picture,
) {
    fun tone(name: String, dark: Boolean): ArtTone = (if (dark) tonesDark else tonesLight).let { it[name] ?: it.getValue(FALLBACK_TONE) }

    /** Reward icons first, then habit icons: most reward ids are drawn for both. */
    fun reward(id: String): ArtIcon? = if (id == SHIELD) shield else rewards.firstOrNull { it.id == id } ?: icons[id]

    /** What a reward can look like, by group: the drawings made for rewards first, then every habit icon that isn't one of them. */
    fun rewardChoices(query: String): List<Pair<String, List<ArtIcon>>> {
        val q = query.trim().lowercase()
        val found = if (q.isEmpty()) HabitIcons.ALL else HabitIcons.search(q)
        val ids = found.mapTo(HashSet()) { it.id }
        val treats = rewards.filter { q in it.name.lowercase() || q in TREATS.lowercase() || it.id in ids }
        val own = rewards.mapTo(HashSet()) { it.id }
        val rest = HabitIcons.GROUPS.map { g -> g to found.filter { it.group == g && it.id !in own }.mapNotNull { icons[it.id] } }
        return (listOf(TREATS to treats) + rest).filter { it.second.isNotEmpty() }
    }

    companion object {
        const val TREATS = "Treats"
        const val SHIELD = "shield"
        const val FALLBACK_TONE = "blue"

        fun parse(habitIcons: String, rewardIcons: String, art: String): HabitArtData {
            val h = Json.parseToJsonElement(habitIcons).jsonObject
            val r = Json.parseToJsonElement(rewardIcons).jsonObject
            val a = Json.parseToJsonElement(art).jsonObject
            fun tones(key: String) = h.obj("tones").mapValues { (_, t) ->
                t.jsonObject.obj(key).let { ArtTone(color(it.text("tile"))!!, color(it.text("main"))!!, color(it.text("ink"))!!, color(it.text("light"))!!) }
            }
            val rewards = r.list("icons").map { icon(it.jsonObject) }
            val badges = a.obj("badges")
            return HabitArtData(
                icons = h.list("icons").map { icon(it.jsonObject) }.associateBy { it.id },
                rewards = rewards.filter { it.id != SHIELD }, shield = rewards.first { it.id == SHIELD },
                tonesLight = tones("light"), tonesDark = tones("dark"),
                badges = badges.list("items").map { it.jsonObject }.associate { b ->
                    b.text("id") to ArtBadge(b.text("id"), b.text("family"), b.text("number"), picture(b.obj("earned"), badges.list("viewBox")), picture(b.obj("locked"), badges.list("viewBox")))
                },
                coin = a.obj("coin").let { picture(it, it.list("viewBox")) },
                flame = a.obj("flame").let { picture(it, it.list("viewBox")) },
            )
        }

        private fun icon(o: JsonObject): ArtIcon {
            val l = o.obj("layers")
            // Drawn in this order: fills, then round strokes.
            val fills = listOf("k0" to ArtInk.Ink, "m" to ArtInk.Main, "k" to ArtInk.Ink, "l" to ArtInk.Light).map { Triple(it.first, it.second, null as String?) }
            val strokes = listOf(Triple("sm", ArtInk.Main, "wm"), Triple("sk", ArtInk.Ink, "wk"), Triple("sl", ArtInk.Light, "wl"))
            return ArtIcon(
                o.text("id"), o.text("name"), o.text("tone"), o["price"]?.jsonPrimitive?.intOrNull ?: 0,
                (fills + strokes).filter { l.text(it.first).isNotEmpty() }.map { (key, ink, width) ->
                    ArtLayer(ArtPath.parse(l.text(key)), ink, width?.let { l.number(it) })
                },
            )
        }

        private fun picture(o: JsonObject, box: JsonArray): Picture {
            fun layers(key: String) = o.list(key).map { it.jsonObject }.map { PictureLayer(ArtPath.parse(it.text("path")), color(it.text("fill")), color(it.text("stroke")), it.number("width")) }
            val (x, y, w, h) = box.map { it.jsonPrimitive.doubleOrNull!!.toFloat() }
            return Picture(x, y, w, h, layers("light"), layers("dark"))
        }

        /** `#RRGGBB` as opaque ARGB; null when there is none. */
        fun color(hex: String): Int? = hex.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }

        private fun JsonObject.obj(key: String) = getValue(key).jsonObject
        private fun JsonObject.list(key: String) = getValue(key).jsonArray
        private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
        private fun JsonObject.number(key: String) = this[key]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f
    }
}

/** For the renderer: the same commands on Android's path. */
internal fun ArtPath.toAndroidPath(): android.graphics.Path = android.graphics.Path().also { p ->
    val v = points
    walk { op, i ->
        when (op) {
            'M' -> p.moveTo(v[i], v[i + 1])
            'L' -> p.lineTo(v[i], v[i + 1])
            'Q' -> p.quadTo(v[i], v[i + 1], v[i + 2], v[i + 3])
            'C' -> p.cubicTo(v[i], v[i + 1], v[i + 2], v[i + 3], v[i + 4], v[i + 5])
            'Z' -> p.close()
        }
    }
}
