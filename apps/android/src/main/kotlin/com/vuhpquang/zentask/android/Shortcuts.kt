package com.vuhpquang.zentask.android

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.vuhpquang.zentask.model.Project

/**
 * Launcher shortcuts: long-press the ZenTask icon for "Add task", "Today" and the lists put on the home screen
 * ("+ <list>" icons, list "…" → Add to home screen). Every add opens the floating [QuickAddActivity].
 * All three share one look: a white glyph on ZenTask's gradient tile (`res/drawable/shortcut_tile.xml`).
 */
object Shortcuts {
    /** One shortcut to publish; [projectId] for a list's. */
    data class Spec(val id: String, val label: String, val projectId: String? = null)

    private const val LIST = "list."
    /** Launchers show about four on long-press. */
    private const val MAX = 4

    private fun live(projects: List<Project>) = projects.filter { !it.deleted && !it.closed }.associateBy { it.id }

    /** Add task, Today, then the pinned lists that still exist, in pin order, at most four. */
    fun plan(pinnedIds: List<String>, projects: List<Project>): List<Spec> {
        val byId = live(projects)
        val lists = pinnedIds.filter { it.startsWith(LIST) }.mapNotNull { id -> byId[id.removePrefix(LIST)]?.let { Spec(id, "+ ${it.name}", it.id) } }
        return (listOf(Spec("add", "Add task"), Spec("today", "Today")) + lists).take(MAX)
    }

    /** Pinned list shortcuts whose list is gone (deleted, closed or never synced here): shown disabled. */
    fun stale(pinnedIds: List<String>, projects: List<Project>): List<String> {
        val byId = live(projects)
        return pinnedIds.filter { it.startsWith(LIST) && it.removePrefix(LIST) !in byId }
    }

    @Volatile private var lastSignature: String? = null

    /** Publishes the long-press shortcuts and keeps pinned list icons in step with renames, colours and deletes. */
    fun refresh(c: Context, projects: List<Project>) {
        val pinned = runCatching { ShortcutManagerCompat.getShortcuts(c, ShortcutManagerCompat.FLAG_MATCH_PINNED) }.getOrDefault(emptyList()).map { it.id }
        val byId = live(projects)
        val signature = pinned.joinToString() + "|" + pinned.mapNotNull { byId[it.removePrefix(LIST)] }.joinToString { it.name + it.color }
        if (signature == lastSignature) return
        lastSignature = signature
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(c, plan(pinned, projects).map { info(c, it, byId[it.projectId]) })
            val valid = pinned.filter { it.startsWith(LIST) && it.removePrefix(LIST) in byId }
            if (valid.isNotEmpty()) {
                val infos = valid.map { info(c, Spec(it, "+ ${byId.getValue(it.removePrefix(LIST)).name}", it.removePrefix(LIST)), byId[it.removePrefix(LIST)]) }
                ShortcutManagerCompat.enableShortcuts(c, infos)
                // Renamed or recoloured lists: the pinned home icons follow.
                ShortcutManagerCompat.updateShortcuts(c, infos)
            }
            stale(pinned, projects).takeIf { it.isNotEmpty() }?.let { ShortcutManagerCompat.disableShortcuts(c, it, "This list was deleted") }
        }
    }

    /** Asks the launcher to put "+ <list>" on the home screen; false if it can't. */
    fun pinList(c: Context, p: Project): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(c)) return false
        lastSignature = null
        return ShortcutManagerCompat.requestPinShortcut(c, info(c, Spec(LIST + p.id, "+ ${p.name}", p.id), p), null)
    }

    private fun info(c: Context, s: Spec, project: Project?): ShortcutInfoCompat {
        val (intent, icon) = when (s.id) {
            "add" -> QuickAddActivity.intent(c) to IconCompat.createWithResource(c, R.drawable.ic_shortcut_add)
            "today" -> Intent(c, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_OPEN_LIST, "smart:TODAY")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) to IconCompat.createWithResource(c, R.drawable.ic_shortcut_today)
            else -> QuickAddActivity.intent(c, s.projectId) to IconCompat.createWithAdaptiveBitmap(listIcon(c, project?.color))
        }
        return ShortcutInfoCompat.Builder(c, s.id).setShortLabel(s.label).setLongLabel(s.label).setIcon(icon).setIntent(intent).build()
    }

    /**
     * A list's icon (owner's pick, 2026-12-19: "brand tile"): ZenTask's blue → violet tile with a white ensō and "+",
     * like Add task, and a dot in the list's colour at the top left (the launcher's ZenTask badge sits bottom right).
     * Adaptive bitmap: 108 dp, art inside the 66 dp safe circle.
     */
    private fun listIcon(c: Context, color: String?): Bitmap {
        val size = (108 * c.resources.displayMetrics.density).toInt()
        val u = size / 108f
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), 0xFF6F74F2.toInt(), 0xFF8B5CF6.toInt(), Shader.TileMode.CLAMP)
        })
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3.75f * u; strokeCap = Paint.Cap.ROUND; this.color = android.graphics.Color.WHITE
        }
        val r = 17.5f * u
        val mid = 54f * u
        // Open ring (ensō): 83 % of a circle from 2 o'clock round, its gap at the top, as in Add task's glyph.
        canvas.drawArc(RectF(mid - r, mid - r, mid + r, mid + r), -60f, 299f, false, Paint(stroke).apply { alpha = 230 })
        canvas.drawLine(mid, 45.75f * u, mid, 62.25f * u, stroke)
        canvas.drawLine(45.75f * u, mid, 62.25f * u, mid, stroke)
        val dot = runCatching { android.graphics.Color.parseColor(color ?: "#5B5FE9") }.getOrDefault(0xFF5B5FE9.toInt())
        // Top left, clear of the ring and inside the 72 dp the launcher shows.
        val cx = 34.5f * u; val cy = 34.5f * u
        canvas.drawCircle(cx, cy, 7f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.WHITE })
        canvas.drawCircle(cx, cy, 4.75f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = dot })
        return out
    }
}
