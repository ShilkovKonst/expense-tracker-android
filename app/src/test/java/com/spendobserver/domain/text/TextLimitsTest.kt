package com.spendobserver.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLimitsTest {

    @Test
    fun withinTheLimit_everyEditPasses() {
        assertEquals("abcde", limitedEdit("abcd", "abcde", 5))
    }

    @Test
    fun insertingIntoAFullField_changesNothing() {
        assertEquals("abcde", limitedEdit("abcde", "abXcde", 5))
    }

    @Test
    fun pasteWithRoomLeft_isCutToFit() {
        assertEquals("abcde", limitedEdit("ab", "abcdefgh", 5))
    }

    @Test
    fun textAlreadyOverTheLimit_canBeShortened_butNotGrown() {
        assertEquals("abcdefg", limitedEdit("abcdefgh", "abcdefg", 5))
        assertEquals("abcdefgh", limitedEdit("abcdefgh", "abcdefghi", 5))
    }

    @Test
    fun cut_neverSplitsAnEmoji() {
        assertEquals("ab", "ab😀".takeWholeChars(3))
        assertEquals("ab😀", "ab😀".takeWholeChars(4))
    }
}
