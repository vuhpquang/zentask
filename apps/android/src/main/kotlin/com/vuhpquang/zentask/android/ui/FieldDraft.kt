package com.vuhpquang.zentask.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue

/**
 * The text of a field that saves itself while typing. Untouched, it follows what is stored (an edit synced from another device);
 * once changed it is left alone and only its own changes are written. What it wrote shows up in the stored value a moment
 * later: until then the older value is still there, and must not come back into the field under the cursor.
 */
class FieldDraft(stored: String, text: String = stored) {
    var text by mutableStateOf(text)
    /** The text as last loaded or saved. */
    private var base = stored
    private var seen = stored
    private var written = emptyList<String>()

    val changed: Boolean get() = text != base

    /** [stored] is what the task says now. */
    fun follow(stored: String) {
        if (stored == seen) return
        seen = stored
        val ours = written.indexOf(stored)
        if (ours >= 0) { written = written.drop(ours + 1); return }
        if (text == base) { text = stored; base = stored }
    }

    /** The text is being saved, as [value]. */
    fun saved(value: String = text) { base = text; written = written + value }

    companion object {
        val Saver: Saver<FieldDraft, List<String>> = Saver({ listOf(it.base, it.text) }, { FieldDraft(it[0], it[1]) })
    }
}
