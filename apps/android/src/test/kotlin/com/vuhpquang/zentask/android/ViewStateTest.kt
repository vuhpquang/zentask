package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Tag
import com.vuhpquang.zentask.tasks.TaskIndex
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewStateTest {
    private val index = TaskIndex(
        tasks = emptyList(),
        projects = listOf(Project(id = "w", name = "Works"), Project(id = "g", name = "Old", deleted = true), Project(id = "t", name = "Trashed", trashedAt = 1L)),
        items = emptyList(), columns = emptyList(), tags = listOf(Tag(id = "work", name = "work")),
    )

    @Test fun aRememberedListIsShownOnlyWhileItExists() {
        assertTrue(ViewState.stillThere("project:w", index))
        for (gone in listOf("project:g", "project:t", "project:x", "tag:other", "custom:x")) assertFalse(ViewState.stillThere(gone, index), gone)
        assertTrue(ViewState.stillThere("tag:work", index))
    }

    @Test fun smartListsAndTheMatrixAreAlwaysThere() {
        for (key in listOf("smart:TODAY", "smart:NEXT_7_DAYS", "matrix:")) assertTrue(ViewState.stillThere(key, index), key)
    }
}
