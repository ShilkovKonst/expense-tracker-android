package com.spendobserver.ui.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportFileTest {

    @Test
    fun textUpToTheLimit_isReadWhole() {
        // Longer than one read buffer, with two-byte letters across its edge.
        val text = "a" + "д".repeat(10_000)

        assertEquals(text, text.byteInputStream().readTextUpTo(20_001))
    }

    @Test
    fun oneByteOver_isRefused() {
        assertNull("abcd".byteInputStream().readTextUpTo(3))
    }
}
