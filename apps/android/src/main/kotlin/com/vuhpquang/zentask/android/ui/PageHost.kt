package com.vuhpquang.zentask.android.ui

import android.animation.ValueAnimator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * How pages move, all of it: a new page comes in a short way from the right over the one it was opened from, and Back is the
 * same movement the other way. While the back gesture is held the page shrinks a little and shows the page behind it.
 * The system's "Remove animations" turns all of it off ([on]).
 */
object PageMotion {
    private const val OPEN_MS = 340
    private const val CLOSE_MS = 280
    /** The bottom tabs, side by side, only fade. */
    private const val TABS_MS = 180
    /** A page put back after a back gesture that was let go. */
    private const val PUT_BACK_MS = 200
    /** Material's "standard": a soft start and a softer landing. */
    private val EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** The page on top fades only while it moves fastest, so two pages of text are never read through each other for long. */
    private const val FADE_IN_MS = 110
    private const val FADE_OUT_MS = 120
    private const val FADE_OUT_AFTER_MS = 40

    /** How far the page on top travels. */
    val TRAVEL = 96.dp
    /** How far the page under it gives way. */
    val PARALLAX = 28.dp

    /** The back gesture at its end: the page is this much smaller, this far from the screen's edge, with these corners. */
    const val HELD_SCALE = 0.1f
    val HELD_MARGIN = 8.dp
    val HELD_CORNER = 28.dp
    /** The shade on the page behind while the gesture is held. */
    const val HELD_SHADE = 0.2f

    /** A sheet from the right ([PagePlace.Side]): the shade beside it, its corners, and how much of it a held back gesture pulls away. */
    const val SCRIM = 0.25f
    val SIDE_CORNER = 24.dp
    val SIDE_SHADOW = 12.dp
    const val HELD_SIDE = 0.12f

    val on: Boolean get() = ValueAnimator.areAnimatorsEnabled()
    val open: FiniteAnimationSpec<Float> get() = tween(OPEN_MS, easing = EASING)
    val close: FiniteAnimationSpec<Float> get() = tween(CLOSE_MS, easing = EASING)
    val fadeIn: FiniteAnimationSpec<Float> get() = tween(FADE_IN_MS, easing = LinearEasing)
    val fadeOut: FiniteAnimationSpec<Float> get() = tween(FADE_OUT_MS, FADE_OUT_AFTER_MS, LinearEasing)
    val putBack: FiniteAnimationSpec<Float> get() = tween(PUT_BACK_MS, easing = EASING)
    fun tabs(covered: Boolean): FiniteAnimationSpec<Float> = if (covered || !on) snap() else tween(TABS_MS)
}

/**
 * False on a page with another page on top of it (or one moving away). Such a page stays as it was, so what it shows
 * from outside the database (prefs) is read again when this turns true.
 */
val LocalPageActive = compositionLocalOf { true }

/** Where the page being drawn shows: a sheet or a column has a ✕ instead of a back arrow. */
val LocalPagePlace = compositionLocalOf { PagePlace.Full }

/** The colours of a page beside or over another one: it lies on the cards' colour. */
@Composable
internal fun sheetColors(): androidx.compose.material3.ColorScheme {
    val colors = MaterialTheme.colorScheme
    return remember(colors) { colors.copy(background = colors.surfaceContainer, surface = colors.surfaceContainer) }
}

/** Where a page shows. A phone only knows [Full]; a wide window has room for more ([pagePlace]). */
enum class PagePlace {
    /** Over the page it was opened from (beside the rail, if there is one). */
    Full,
    /** A sheet from the right edge; the page under it can be seen but not used. */
    Side,
    /** A column of its own: the page under it stays in use and leaves room for it. */
    Pane,
}

/** Where a page is: 0 = not there yet or gone, 1 = in place; and how far the back gesture is pulled. */
private class PageLook(start: Float) {
    val open = Animatable(start)
    val alpha = Animatable(start)
    val held = Animatable(0f)
    var edge by mutableStateOf(BackEventCompat.EDGE_LEFT)
    /** Nothing under it can be seen (for a [PagePlace.Side] or [PagePlace.Pane]: of the pages in the same place). */
    val covers: Boolean get() = open.value == 1f && alpha.value == 1f && held.value == 0f
}

/** The pages of one place in the app: the tabs and everything over them, all lists and a list, Settings and its pages… */
@Stable
class PageStack internal constructor(trail: PageTrail) {
    var trail by mutableStateOf(trail)
        private set
    val top: PageTrail.Page get() = trail.top
    /** A page is over the first one, or still leaving it. */
    val covered: Boolean get() = trail.pages.size > 1

    /** Where the page [key] shows over the full page [host]. */
    internal var place: (key: String, host: String) -> PagePlace = { _, _ -> PagePlace.Full }

    /** Where every page of the trail shows. */
    internal fun places(): List<PagePlace> {
        var host = trail.pages.first().key
        return trail.pages.mapIndexed { i, p -> if (i == 0) PagePlace.Full else place(p.key, host).also { if (it == PagePlace.Full && p.fate == PageTrail.Fate.Here) host = p.key } }
    }

    /** [id] can be used: it is on top, or the pages over it are beside it. */
    internal fun usable(id: Int): Boolean {
        val places = places()
        return trail.pages.withIndex().none { (i, p) -> p.id > id && i > 0 && p.fate == PageTrail.Fate.Here && places[i] != PagePlace.Pane }
    }

    /** A usable page asks for [key]: over it, or beside it instead of what is there. */
    internal fun openFrom(id: Int, key: String) {
        val at = trail.pages.indexOfFirst { it.id == id }
        when {
            top.id == id -> open(key, id)
            at < 0 || !usable(id) -> {}
            place(key, trail.pages[at].key) == PagePlace.Full -> open(key)
            else -> change(trail.beside(key, id))
        }
    }

    private val looks = HashMap<Int, PageLook>()
    private fun change(to: PageTrail, start: Float = 0f) {
        val known = trail.pages.mapTo(HashSet()) { it.id }
        for (p in to.pages) if (p.id !in known) looks[p.id] = PageLook(start)
        trail = to
        looks.keys.retainAll(to.pages.mapTo(HashSet()) { it.id })
    }

    /** [moving] false = simply there. */
    fun open(key: String, from: Int? = null, moving: Boolean = true) = change(trail.open(key, from), if (moving) 0f else 1f)
    /** [key] instead of the top page; [moving] false = no animation, for when something else moves already. */
    fun swap(key: String, moving: Boolean = true) = change(trail.swap(key), if (moving) 0f else 1f)
    /** False when there was nothing to go back from. */
    fun back(from: Int? = null): Boolean = trail.back(from).let { t -> (t != trail).also { change(t) } }
    fun home() = change(trail.home())

    internal fun settled(id: Int) = change(trail.settled(id))
    private fun look(id: Int) = looks.getOrPut(id) { PageLook(1f) }

    /** One page's place in the pile, and the gesture on it. */
    internal inner class Layer(val page: PageTrail.Page, val place: PagePlace, above: List<Pair<PageTrail.Page, PagePlace>>) {
        private val look = look(page.id)
        private val over = above.filter { it.second == PagePlace.Full || it.second == place }.map { look(it.first.id) }
        private val full = above.filter { it.second == PagePlace.Full }.map { look(it.first.id) }
        /** Covered, or gone: then it isn't placed, so taps reach the page that is seen. */
        val hidden by derivedStateOf { over.any { it.covers } || (page.fate == PageTrail.Fate.Leaving && (if (place == PagePlace.Side) look.open.value else look.alpha.value) == 0f) }
        /** Pages in the same place under a [PagePlace.Side] share its shade. */
        val open: Float get() = look.open.value * (1f - look.held.value / 2)
        val travel: Float get() = 1f - look.open.value
        val give: Float get() = full.maxOfOrNull { it.open.value } ?: 0f
        val alpha: Float get() = look.alpha.value
        val held: Float get() = look.held.value
        val fromLeft: Boolean get() = look.edge == BackEventCompat.EDGE_LEFT
        val shade: Float get() = if (look.held.value > 0f) PageMotion.HELD_SHADE * look.open.value else 0f

        suspend fun arrive() {
            val to = when (page.fate) {
                PageTrail.Fate.Here -> 1f
                PageTrail.Fate.Leaving -> 0f
                PageTrail.Fate.Replaced -> return
            }
            if (!PageMotion.on) { look.open.snapTo(to); look.alpha.snapTo(to) }
            else coroutineScope {
                val here = to == 1f
                if (look.alpha.value != to) launch { look.alpha.animateTo(to, if (here) PageMotion.fadeIn else PageMotion.fadeOut) }
                if (look.open.value != to) look.open.animateTo(to, if (here) PageMotion.open else PageMotion.close)
            }
            settled(page.id)
        }
    }

    internal suspend fun pull(id: Int, by: BackEventCompat) {
        if (!PageMotion.on) return
        look(id).edge = by.swipeEdge
        look(id).held.snapTo(by.progress)
    }
    internal suspend fun putBack(id: Int) { look(id).held.animateTo(0f, PageMotion.putBack) }

    companion object {
        internal val Saver = listSaver<PageStack, String>({ it.trail.save() }, { PageStack(PageTrail.restore(it)) })
    }
}

/** A stack that starts with these pages (keys, the first at the bottom), kept across rotation and restarts of the process. */
@Composable
fun rememberPageStack(vararg start: String): PageStack = rememberSaveable(saver = PageStack.Saver) { PageStack(PageTrail(start.toList())) }

/** What a page can do. Both only work while the page is in use, so a second tap does nothing. */
class PageScope internal constructor(private val stack: PageStack, private val id: Int, val key: String) {
    fun open(key: String) = stack.openFrom(id, key)
    fun back() { stack.back(id) }
}

/** Sizes of the places in a wide window: the room the rail takes, the sheet from the right, the column beside the page. */
@Immutable
data class PageRoom(val rail: Dp = 0.dp, val side: Dp = 0.dp, val pane: Dp = 0.dp)

/**
 * Shows [stack] and moves between its pages ([PageMotion]), Back and the back gesture included: pages inside must not have a
 * Back handler of their own for leaving. Pages under the top one stay alive but aren't drawn, so they keep their scroll
 * position and what was typed, and coming back has nothing to load.
 */
@Composable
fun PageHost(
    stack: PageStack, modifier: Modifier = Modifier, room: PageRoom = PageRoom(), place: (key: String, host: String) -> PagePlace = { _, _ -> PagePlace.Full },
    rail: @Composable () -> Unit = {}, content: @Composable PageScope.() -> Unit,
) {
    stack.place = place
    val trail = stack.trail
    val places = stack.places()
    val active = LocalPageActive.current
    val outer = LocalPagePlace.current
    val background = MaterialTheme.colorScheme.background
    val saved = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Before the pages: a Back handler inside the top page (closing its sheet, its own pages) comes first.
    PredictiveBackHandler(enabled = active && trail.depth > 1) { gesture ->
        val page = stack.top.id
        try {
            gesture.collect { stack.pull(page, it) }
            // The page may have changed under the finger (a notification opened another one).
            if (!stack.back(page)) scope.launch { stack.putBack(page) }
        } catch (e: CancellationException) {
            scope.launch { stack.putBack(page) }
            throw e
        }
    }
    // Also before the pages: the keyboard of the page left goes away, then a new page may ask for it.
    var topSeen by remember { mutableStateOf(trail.top.id) }
    LaunchedEffect(trail.top.id) { if (topSeen != trail.top.id) { topSeen = trail.top.id; focus.clearFocus() } }

    val colors = MaterialTheme.colorScheme
    val sheet = sheetColors()
    val scrim = colors.scrim
    Box(modifier.fillMaxSize().background(background)) {
        if (room.rail > 0.dp) Box(Modifier.width(room.rail).fillMaxHeight()) { rail() }
        trail.pages.forEachIndexed { i, page ->
            key(page.id) {
                val at = places[i]
                val above = trail.pages.indices.drop(i + 1).map { trail.pages[it] to places[it] }
                val layer = remember(page, at, above) { stack.Layer(page, at, above) }
                val inUse = active && page.fate == PageTrail.Fate.Here && stack.usable(page.id)
                LaunchedEffect(page.fate) { layer.arrive() }
                // One shade for all sheets on top of each other; a tap on it is Back.
                if (at == PagePlace.Side && places.subList(0, i).none { it == PagePlace.Side }) Box(
                    Modifier.fillMaxSize().drawBehind { drawRect(scrim, alpha = PageMotion.SCRIM * layer.open) }
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToUp() && !keepsOpen(stack.top.key)) stack.back(stack.top.id); it.consume() } } },
                )
                Box(
                    when (at) {
                        PagePlace.Full -> Modifier.fillMaxSize().then(if (room.rail > 0.dp) Modifier.padding(start = room.rail).clipToBounds() else Modifier)
                        PagePlace.Side -> Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(room.side)
                        PagePlace.Pane -> Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(room.pane)
                    }
                        .layout { m, c ->
                            val p = m.measure(c)
                            layout(p.width, p.height) { if (!layer.hidden) p.place(0, 0) }
                        }
                        .drawBehind { layer.shade.let { if (it > 0f && at == PagePlace.Full) drawRect(Color.Black, alpha = it) } }
                        .graphicsLayer {
                            val forward = if (rtl) -1f else 1f
                            val held = layer.held
                            if (at == PagePlace.Side) {
                                translationX = forward * size.width * (layer.travel + (1f - layer.travel) * PageMotion.HELD_SIDE * held)
                                shape = RoundedCornerShape(topStart = PageMotion.SIDE_CORNER, bottomStart = PageMotion.SIDE_CORNER)
                                clip = true
                                shadowElevation = PageMotion.SIDE_SHADOW.toPx()
                                return@graphicsLayer
                            }
                            alpha = layer.alpha
                            if (at == PagePlace.Pane) return@graphicsLayer
                            translationX = forward * (layer.travel * PageMotion.TRAVEL.toPx() - layer.give * PageMotion.PARALLAX.toPx())
                            if (held > 0f) {
                                scaleX = 1f - PageMotion.HELD_SCALE * held
                                scaleY = scaleX
                                // Towards the edge it leaves by; a gesture from that edge itself keeps it in the middle.
                                if (layer.fromLeft == (forward > 0)) translationX += forward * held * (size.width * PageMotion.HELD_SCALE / 2 - PageMotion.HELD_MARGIN.toPx())
                                shape = RoundedCornerShape(PageMotion.HELD_CORNER * held)
                                clip = true
                            }
                        }
                        .background(if (at == PagePlace.Full) background else sheet.background)
                        .then(if (inUse || !active && page.id == trail.top.id) Modifier else Modifier.pointerInput(Unit) {
                            awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                        }),
                ) {
                    // Beside or over another page the colours are a card's, like the Mac's detail column.
                    MaterialTheme(if (at == PagePlace.Full) colors else sheet) {
                        CompositionLocalProvider(LocalPageActive provides inUse, LocalPagePlace provides if (i == 0) outer else at) {
                            saved.SaveableStateProvider(page.id) { remember(page.id) { PageScope(stack, page.id, page.key) }.content() }
                        }
                    }
                }
            }
        }
    }
    // What a page saved goes with it.
    val known = remember { HashSet<Int>() }
    LaunchedEffect(trail) {
        val now = trail.pages.mapTo(HashSet()) { it.id }
        for (id in known - now) saved.removeState(id)
        known.clear(); known.addAll(now)
    }
}
