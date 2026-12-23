package com.spendobserver.domain.backup

import com.spendobserver.domain.text.MAX_NAME_LENGTH
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportPlanTest {

    @Test
    fun copyTitle_startsAtTwo() {
        assertEquals("домашний (2)", copyTitle("домашний", listOf("домашний")))
    }

    @Test
    fun copyTitle_skipsTakenNumbers_ignoringCase() {
        val taken = listOf("Дом", "дом (2)", "ДОМ (3)", "Работа (4)")

        assertEquals("Дом (4)", copyTitle("Дом", taken))
    }

    @Test
    fun longTitle_isCutToKeepTheCopysNameWithinTheLimit() {
        val title = "д".repeat(MAX_NAME_LENGTH)

        assertEquals("д".repeat(MAX_NAME_LENGTH - 4) + " (2)", copyTitle(title, listOf(title)))
    }
}
