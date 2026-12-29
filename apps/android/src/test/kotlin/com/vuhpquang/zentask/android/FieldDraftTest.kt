package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.FieldDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FieldDraftTest {
    @Test fun anUntouchedFieldFollowsWhatIsStored() {
        val f = FieldDraft("a")
        f.follow("b")
        assertEquals("b", f.text)
        assertFalse(f.changed)
    }

    @Test fun aChangedFieldIsLeftAlone() {
        val f = FieldDraft("a")
        f.text = "a and more"
        f.follow("from the Mac")
        assertEquals("a and more", f.text)
        assertTrue(f.changed)
    }

    @Test fun theOldValueDoesNotComeBackWhileASaveIsOnItsWay() {
        val f = FieldDraft("")
        f.text = "hi"
        f.saved()
        f.follow("")
        assertEquals("hi", f.text)
        f.text = "hi there"
        f.follow("hi")
        assertEquals("hi there", f.text)
        assertTrue(f.changed)
    }

    @Test fun anEarlierSaveArrivingLateChangesNothing() {
        val f = FieldDraft("")
        f.text = "a"; f.saved()
        f.text = "ab"; f.saved()
        f.follow("a")
        assertEquals("ab", f.text)
        f.follow("ab")
        assertEquals("ab", f.text)
        f.follow("from the Mac")
        assertEquals("from the Mac", f.text)
    }

    @Test fun aTrimmedTitleKeepsItsSpaceWhileTyping() {
        val f = FieldDraft("Buy")
        f.text = "Buy milk "
        f.saved("Buy milk")
        f.follow("Buy milk")
        assertEquals("Buy milk ", f.text)
        assertFalse(f.changed)
    }
}
