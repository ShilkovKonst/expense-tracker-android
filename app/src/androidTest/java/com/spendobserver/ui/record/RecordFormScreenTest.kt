package com.spendobserver.ui.record

import com.spendobserver.data.local.entity.TrackerEntity
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spendobserver.R
import com.spendobserver.domain.model.Record
import com.spendobserver.domain.model.RecordDraft
import com.spendobserver.domain.model.RecordType
import com.spendobserver.domain.model.Tag
import com.spendobserver.domain.model.Tracker
import com.spendobserver.data.repository.RecordRepository
import com.spendobserver.data.repository.TagRepository
import com.spendobserver.domain.record.PartDraft
import com.spendobserver.domain.text.MAX_DESCRIPTION_LENGTH
import com.spendobserver.testing.amount
import com.spendobserver.testing.string
import com.spendobserver.testing.waitFor
import com.spendobserver.testing.waitForNode
import com.spendobserver.testing.waitForText
import com.spendobserver.testing.InMemoryDatabaseRule
import com.spendobserver.ui.navigation.RecordChange
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecordFormScreenTest {

    @get:Rule(order = 0)
    val dbRule = InMemoryDatabaseRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val db get() = dbRule.db
    private lateinit var recordRepository: RecordRepository
    private lateinit var tagRepository: TagRepository
    private var trackerId: Long = 0
    private var savedCount = 0
    private var lastChange: RecordChange? = null

    @Before
    fun setUp() = runBlocking {
        recordRepository = RecordRepository(db)
        tagRepository = TagRepository(db.tagDao(), RecordRepository(db)::deleteTag)

        trackerId = db.trackerDao().insert(TrackerEntity(title = "Family", createdAt = 0, updatedAt = 0))
        savedCount = 0
        lastChange = null
    }

    private fun setContent(recordId: Long? = null) {
        composeRule.setContent {
            RecordFormScreen(
                trackerId = trackerId,
                recordId = recordId,
                recordRepository = recordRepository,
                tagRepository = tagRepository,
                onSaved = { savedCount++; lastChange = it },
                onBackClick = {},
            )
        }
    }

    @Test
    fun overlongDescription_isCutToTheLimit() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("1")
        composeRule.onNodeWithTag("descriptionInput").performTextInput("a".repeat(MAX_DESCRIPTION_LENGTH + 50))
        composeRule.onNodeWithTag("descriptionInput").performTextInput("b")
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        val saved = runBlocking { recordRepository.observeAll(trackerId).first() }.single()
        assertEquals("a".repeat(MAX_DESCRIPTION_LENGTH), saved.description)
    }

    @Test
    fun creatingRecord_savesAmountTypeAndDescription() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("12.50")
        composeRule.onNodeWithText(string(R.string.record_type_income)).performClick()
        composeRule.onNodeWithTag("descriptionInput").performTextInput("salary")
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        assertEquals(1, savedCount)
        val list = runBlocking { recordRepository.observeAll(trackerId).first() }
        assertEquals(1, list.size)
        assertEquals(1250L, list[0].amountCents)
        assertEquals(RecordType.INCOME, list[0].type)
        assertEquals("salary", list[0].description)
    }

    @Test
    fun tappingSaveTwice_storesOneRecord() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("12.50")
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount >= 1 }
        // The form stays on screen here: a late second tap is the case being tested.
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitForIdle()

        assertEquals(1, savedCount)
        assertEquals(1, runBlocking { recordRepository.observeAll(trackerId).first() }.size)
    }

    @Test
    fun amountField_evaluatesAlgebraically_andFiltersWhatIsTyped() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("120+50/2")
        composeRule.waitForText("= " + amount(14500))

        composeRule.onNodeWithTag("amountInput").performTextReplacement("(2++*3) €")
        composeRule.onNodeWithTag("amountInput").assertTextContains("(2*3)")
        composeRule.waitForText("= " + amount(600))
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        val saved = runBlocking { recordRepository.observeAll(trackerId).first() }.single()
        assertEquals(600L, saved.amountCents)
    }

    @Test
    fun invalidAmount_showsErrorAndDoesNotSave() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitForText(string(R.string.error_amount))

        composeRule.onNodeWithText(string(R.string.error_amount)).assertExists()
        assertEquals(0, savedCount)
    }

    @Test
    fun editingRecord_prefillsAmountDescriptionAndTag() {
        val tagId = runBlocking { tagRepository.insertTag(Tag(trackerId = trackerId, name = "rent")) }
        val recordId = runBlocking {
            recordRepository.insertRecord(
                RecordDraft(
                    trackerId = trackerId,
                    date = LocalDate(2026, 3, 15),
                    type = RecordType.COST,
                    description = "monthly rent",
                ),
                emptySet(),
                listOf(PartDraft(45000, setOf(tagId))),
            )
        }

        setContent(recordId = recordId)
        composeRule.waitForText("450.00")
        composeRule.waitForNode(hasText("rent") and isSelected())

        composeRule.onNodeWithTag("amountInput").assertExists()
        composeRule.onNodeWithText("450.00").assertExists()
        composeRule.onNodeWithText("monthly rent").assertExists()
        composeRule.onNodeWithText("rent").assertIsSelected()
    }

    @Test
    fun editingRecord_andSaving_updatesItInPlace() {
        val shopId = runBlocking { tagRepository.insertTag(Tag(trackerId = trackerId, name = "shop", isGlobal = true)) }
        val rentId = runBlocking { tagRepository.insertTag(Tag(trackerId = trackerId, name = "rent")) }
        val recordId = runBlocking {
            recordRepository.insertRecord(
                RecordDraft(trackerId = trackerId, date = LocalDate(2026, 3, 15), type = RecordType.COST, description = "monthly rent"),
                setOf(shopId),
                listOf(PartDraft(45000, setOf(rentId))),
            )
        }

        setContent(recordId = recordId)
        composeRule.waitForText("450.00")
        composeRule.waitForNode(hasText("rent") and isSelected())

        composeRule.onNodeWithTag("amountInput").performTextReplacement("300.00")
        composeRule.onNodeWithText(string(R.string.record_type_income)).performClick()
        composeRule.onNodeWithTag("descriptionInput").performTextReplacement("deposit")
        composeRule.onNodeWithText("rent").performClick()
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        assertEquals(RecordChange(recordId = recordId, year = 2026, month = 3, deleted = false), lastChange)
        val saved = runBlocking { recordRepository.observeAll(trackerId).first() }.single()
        assertEquals(recordId, saved.id)
        assertEquals(30000L, saved.amountCents)
        assertEquals(RecordType.INCOME, saved.type)
        assertEquals("deposit", saved.description)
        assertEquals(listOf(shopId), saved.tags.map { it.id })
        assertTrue(saved.parts.single().tags.isEmpty())
    }

    @Test
    fun deletingRecord_removesItAndCallsOnSaved() {
        val recordId = runBlocking {
            recordRepository.insertRecord(
                RecordDraft(
                    trackerId = trackerId,
                    date = LocalDate(2026, 3, 15),
                    type = RecordType.COST,
                    description = null,
                ),
                emptySet(),
                listOf(PartDraft(1000, emptySet())),
            )
        }

        setContent(recordId = recordId)
        composeRule.waitForText("10.00") // delete is a no-op until the record has loaded

        composeRule.onNodeWithTag("deleteRecordButton").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitFor { savedCount == 1 }

        assertEquals(1, savedCount)
        assertEquals(RecordChange(recordId = recordId, year = 2026, month = 3, deleted = true), lastChange)
        val remaining = runBlocking { recordRepository.getRecord(recordId) }
        assertNull(remaining)
    }

    @Test
    fun creatingTagOnTheFly_addsItSelectedAndPersisted() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("newTagChip").performClick()
        composeRule.onNodeWithTag("tagNameInput").performTextInput("groceries")
        composeRule.onNodeWithText(string(R.string.action_create)).performClick()
        composeRule.waitForNode(hasText("groceries") and isSelected())

        composeRule.onNodeWithText("groceries").assertIsSelected()
        val tags = runBlocking { tagRepository.observeTags(trackerId).first() }
        assertTrue(tags.any { it.name == "groceries" })
    }

    @Test
    fun togglingTagSelection_deselectsIt() {
        runBlocking { tagRepository.insertTag(Tag(trackerId = trackerId, name = "fuel")) }

        setContent()
        composeRule.waitForText("fuel")

        composeRule.onNodeWithText("fuel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("fuel").assertIsSelected()

        composeRule.onNodeWithText("fuel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("fuel").assertIsNotSelected()
    }

    @Test
    fun tags_areShownAlphabetically_ignoringCase() {
        // The database alone would give "Boucherie, Zara, aldi": SQLite compares bytes, capitals first.
        runBlocking {
            for (name in listOf("Zara", "aldi", "Boucherie")) tagRepository.insertTag(Tag(trackerId = trackerId, name = name))
        }

        setContent()
        composeRule.waitForText("Zara")

        // Chips wrap in rows: reading order is top to bottom, then left to right.
        val shown = listOf("Zara", "aldi", "Boucherie").sortedWith(
            compareBy(
                { composeRule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top },
                { composeRule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.left },
            ),
        )
        assertEquals(listOf("aldi", "Boucherie", "Zara"), shown)
    }

    @Test
    fun selectingAnotherGlobalTag_replacesTheSelectedOne() {
        runBlocking {
            tagRepository.insertTag(Tag(trackerId = trackerId, name = "aldi", isGlobal = true))
            tagRepository.insertTag(Tag(trackerId = trackerId, name = "g20", isGlobal = true))
        }

        setContent()
        composeRule.waitForText("aldi")

        composeRule.onNodeWithText("aldi").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("g20").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("aldi").assertIsNotSelected()
        composeRule.onNodeWithText("g20").assertIsSelected()

        composeRule.onNodeWithText("g20").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("g20").assertIsNotSelected()
    }

    @Test
    fun splitReceipt_savesOneRecordWithTypedPartsAndComputedRemainder() {
        val (shop, groceries, alcohol) = runBlocking {
            Triple(
                tagRepository.insertTag(Tag(trackerId = trackerId, name = "Ашан", isGlobal = true)),
                tagRepository.insertTag(Tag(trackerId = trackerId, name = "продукты")),
                tagRepository.insertTag(Tag(trackerId = trackerId, name = "алко")),
            )
        }
        setContent()
        composeRule.waitForText("алко")

        composeRule.onNodeWithTag("amountInput").performTextInput("3450")
        composeRule.onNodeWithTag("splitButton").performClick()
        composeRule.onNodeWithText("Ашан").performScrollTo().performClick()
        composeRule.onNodeWithTag("partAmountInput-0").performScrollTo().performTextInput("800")
        // Part 0's chips come first, the remainder's second. performScrollTo on a chip only moves
        // its own chip list, so the form is scrolled first: the keyboard is up and covers the chip.
        composeRule.onNodeWithTag("partCard-1").performScrollTo()
        composeRule.onAllNodesWithText("алко")[0].performClick()
        // Scrolled past it first: a chip only just in view sits under the floating Cancel/Save.
        composeRule.onNodeWithTag("descriptionInput").performScrollTo()
        composeRule.onAllNodesWithText("продукты")[1].performClick()
        composeRule.onNodeWithTag("remainderAmount").performScrollTo().assertTextEquals(amount(265000))
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        assertEquals(1, savedCount)
        val saved = runBlocking { recordRepository.observeAll(trackerId).first().single() }
        assertEquals(listOf(shop), saved.tags.map { it.id })
        assertEquals(
            listOf(80000L to setOf(alcohol), 265000L to setOf(groceries)),
            saved.parts.map { p -> p.amountCents to p.tags.map { it.id }.toSet() },
        )
    }

    @Test
    fun unsplit_withEmptyParts_returnsAtOnceWithTheAmount() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("100")
        composeRule.onNodeWithTag("splitButton").performClick()
        composeRule.onNodeWithTag("unsplitButton").performScrollTo().performClick()

        composeRule.onNodeWithTag("confirmUnsplitButton").assertDoesNotExist()
        composeRule.onNodeWithTag("amountInput").assertTextContains("100")
    }

    @Test
    fun unsplit_withPartData_warnsThenResetsToTheReceiptTotal() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("100")
        composeRule.onNodeWithTag("splitButton").performClick()
        composeRule.onNodeWithTag("partAmountInput-0").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("unsplitButton").performScrollTo().performClick()

        // Cancel keeps the parts.
        composeRule.onNodeWithTag("cancelUnsplitButton").performClick()
        composeRule.onNodeWithTag("partAmountInput-0").assertExists()

        composeRule.onNodeWithTag("unsplitButton").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirmUnsplitButton").performClick()
        composeRule.onNodeWithTag("partAmountInput-0").assertDoesNotExist()
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        val saved = runBlocking { recordRepository.observeAll(trackerId).first().single() }
        assertEquals(listOf(10000L), saved.parts.map { it.amountCents })
    }

    @Test
    fun newTagFromAPart_inSplitMode_isLocalAndSelectedOnlyOnThatPart() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("100")
        composeRule.onNodeWithTag("splitButton").performClick()
        composeRule.onNodeWithTag("partAmountInput-0").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("newTagChip-0").performScrollTo().performClick()
        composeRule.onNodeWithTag("tagNameInput").performTextInput("кино")
        composeRule.onNodeWithText(string(R.string.action_create)).performClick()
        composeRule.waitForNode(hasText("кино") and isSelected())

        // Part 0's chips come first, the remainder's second.
        composeRule.onAllNodesWithText("кино")[0].assertIsSelected()
        composeRule.onAllNodesWithText("кино")[1].assertIsNotSelected()
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        val saved = runBlocking { recordRepository.observeAll(trackerId).first().single() }
        assertTrue(saved.tags.isEmpty())
        assertEquals(
            listOf(3000L to listOf("кино"), 7000L to emptyList()),
            saved.parts.map { p -> p.amountCents to p.tags.map { it.name } },
        )
        assertFalse(saved.parts[0].tags.single().isGlobal)
    }

    @Test
    fun partsExceedingReceiptTotal_showErrorAndDoNotSave() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("amountInput").performTextInput("100")
        composeRule.onNodeWithTag("splitButton").performClick()
        composeRule.onNodeWithTag("partAmountInput-0").performScrollTo().performTextInput("150")
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitForText(string(R.string.error_parts_exceed_total))

        composeRule.onNodeWithText(string(R.string.error_parts_exceed_total)).assertExists()
        assertEquals(0, savedCount)
    }

    @Test
    fun editingMultiPartRecord_showsEveryPartAndTheTotal() {
        val recordId = runBlocking {
            val groceries = tagRepository.insertTag(Tag(trackerId = trackerId, name = "продукты"))
            recordRepository.insertRecord(
                RecordDraft(trackerId = trackerId, date = LocalDate(2026, 3, 15), type = RecordType.COST, description = null),
                emptySet(),
                listOf(PartDraft(80000, emptySet()), PartDraft(235000, setOf(groceries))),
            )
        }
        setContent(recordId = recordId)
        composeRule.waitForText("800.00")

        composeRule.onNodeWithTag("partAmountInput-0").assertTextContains("800.00")
        composeRule.onNodeWithTag("partAmountInput-1").performScrollTo().assertTextContains("2350.00")
        composeRule.onNodeWithTag("recordTotal").performScrollTo().assertTextEquals(string(R.string.record_total, amount(315000)))
    }

    @Test
    fun newGlobalTag_isCreatedGlobalAndSelectedOnTheRecord() {
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("newGlobalTagChip").performClick()
        composeRule.onNodeWithTag("tagNameInput").performTextInput("Ашан")
        composeRule.onNodeWithText(string(R.string.action_create)).performClick()
        composeRule.waitForNode(hasText("Ашан") and isSelected())
        composeRule.onNodeWithTag("amountInput").performTextInput("100")
        composeRule.onNodeWithTag("saveButton").performClick()
        composeRule.waitFor { savedCount == 1 }

        val saved = runBlocking { recordRepository.observeAll(trackerId).first().single() }
        assertEquals(listOf("Ашан"), saved.tags.map { it.name })
        assertTrue(saved.tags.single().isGlobal)
        assertTrue(saved.parts.single().tags.isEmpty())
    }

    @Test
    fun creatingTagWithAnExistingName_onEitherLevelOrCase_showsErrorAndKeepsDialogOpen() {
        runBlocking { tagRepository.insertTag(Tag(trackerId = trackerId, name = "Ашан", isGlobal = true)) }
        setContent()
        composeRule.waitForText("Ашан")

        // A local tag can't reuse a global tag's name, even in another case.
        composeRule.onNodeWithTag("newTagChip").performClick()
        composeRule.onNodeWithTag("tagNameInput").performTextInput(" АШАН ")
        composeRule.onNodeWithTag("tagNameConfirmButton").performClick()
        composeRule.waitForText(string(R.string.error_tag_name_taken))
        composeRule.onNodeWithTag("tagNameInput").assertExists()
        assertEquals(1, runBlocking { tagRepository.observeTags(trackerId).first() }.size)
    }

    @Test
    fun noTagsYet_eachLevelShowsAPlaceholder_untilATagIsCreated() {
        setContent()
        composeRule.waitForIdle()

        assertEquals(2, composeRule.onAllNodesWithText(string(R.string.tags_none)).fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("newGlobalTagChip").performClick()
        composeRule.onNodeWithTag("tagNameInput").performTextInput("Ашан")
        composeRule.onNodeWithTag("tagNameConfirmButton").performClick()
        // The chip, not the dialog's input that also holds "Ашан": a new tag comes selected.
        composeRule.waitForNode(hasText("Ашан") and isSelected())

        // Only the local level is still empty.
        assertEquals(1, composeRule.onAllNodesWithText(string(R.string.tags_none)).fetchSemanticsNodes().size)
    }
}
