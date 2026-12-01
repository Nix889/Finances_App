package com.example.myapplication.ui.screen

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaverScope
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionDraftTest {

    private fun validExpense() = TransactionDraft(
        initialType = TransactionType.EXPENSE,
        initialWalletId = "w1",
        initialCategoryId = "c1",
        initialSubCategoryId = "s1",
        initialAmount = "12.50",
        initialConcept = "Lunch",
        initialNote = "with team"
    )

    // ---- validation -------------------------------------------------------------------------

    @Test
    fun `valid expense has no problem`() {
        val d = validExpense()
        assertNull(d.firstProblem)
        assertTrue(d.isValid)
    }

    @Test
    fun `missing amount is reported first`() {
        val d = validExpense().apply { amountExpression = "" }
        assertEquals("Enter an amount", d.firstProblem)
        assertFalse(d.isValid)
    }

    @Test
    fun `an unfinished or impossible amount blocks saving`() {
        assertEquals("Finish the amount", validExpense().apply { amountExpression = "12+" }.firstProblem)
        assertEquals("Finish the amount", validExpense().apply { amountExpression = "12/0" }.firstProblem)
        assertNull(validExpense().apply { amountExpression = "12+8" }.firstProblem)
    }

    @Test
    fun `missing wallet is reported`() {
        assertEquals("Choose a wallet", validExpense().apply { walletId = "" }.firstProblem)
    }

    @Test
    fun `missing category is reported for expense`() {
        assertEquals("Choose a category", validExpense().apply { categoryId = "" }.firstProblem)
    }

    @Test
    fun `transfer needs a different destination`() {
        val d = validExpense().apply { type = TransactionType.TRANSFER; toWalletId = "" }
        assertEquals("Choose the destination wallet", d.firstProblem)
        d.toWalletId = "w1"
        assertEquals("Source and destination must differ", d.firstProblem)
        d.toWalletId = "w2"
        assertNull(d.firstProblem)
    }

    @Test
    fun `loan needs a person but not a category`() {
        val d = validExpense().apply { type = TransactionType.LOAN_GIVEN; categoryId = "" }
        assertEquals("Choose a person", d.firstProblem)
        d.personId = "p1"
        assertNull(d.firstProblem)
    }

    @Test
    fun `concept is optional`() {
        assertTrue(validExpense().apply { concept = "" }.isValid)
    }

    @Test
    fun `expression amounts are evaluated`() {
        assertEquals(20.0, validExpense().apply { amountExpression = "12+8" }.evaluatedAmount, 0.0)
    }

    // ---- conversion -------------------------------------------------------------------------

    @Test
    fun `expense converts to transaction`() {
        val tx = validExpense().toTransaction()
        assertEquals(TransactionType.EXPENSE, tx.type)
        assertEquals(12.5, tx.amount, 0.0)
        assertEquals("c1", tx.categoryId)
        assertEquals("s1", tx.subCategoryId)
        assertEquals("Lunch", tx.concept)
        assertNull(tx.personId)
    }

    @Test
    fun `blank concept falls back to the provided name`() {
        val tx = validExpense().apply { concept = "" }.toTransaction(fallbackConcept = "Food")
        assertEquals("Food", tx.concept)
    }

    @Test
    fun `transfer stores destination wallet in toWalletId and no category`() {
        val d = validExpense().apply { type = TransactionType.TRANSFER; toWalletId = "w2" }
        val tx = d.toTransaction()
        assertEquals("w2", tx.toWalletId)
        assertEquals("", tx.categoryId)
        assertEquals("w1", tx.walletId)
        assertNull(tx.subCategoryId)
    }

    @Test
    fun `loan keeps person and clears category`() {
        val d = validExpense().apply { type = TransactionType.LOAN_TAKEN; personId = "p1"; savingPotId = "g1" }
        val tx = d.toTransaction()
        assertEquals("", tx.categoryId)
        assertEquals("p1", tx.personId)
        // A loan from a savings wallet may take money from a pot; editing it later must not forget which.
        assertEquals("g1", tx.savingPotId)
    }

    @Test
    fun `editing preserves id and writes back type and person`() {
        val existing = Transaction(
            id = "t-1", amount = 1.0, note = "", dateTimestamp = 0L, categoryId = "c1",
            walletId = "w1", type = TransactionType.EXPENSE, monthYear = "2026-01"
        )
        val d = TransactionDraft.from(existing).apply {
            type = TransactionType.LOAN_GIVEN
            personId = "p9"
            amountExpression = "40"
        }
        val updated = d.toTransaction(existing)
        assertEquals("t-1", updated.id)
        assertEquals(TransactionType.LOAN_GIVEN, updated.type)
        assertEquals("p9", updated.personId)
        assertEquals(40.0, updated.amount, 0.0)
    }

    @Test
    fun `from then toTransaction round trips every type`() {
        val base = Transaction(
            id = "t", amount = 25.75, note = "n", dateTimestamp = 1234L, categoryId = "c", walletId = "w",
            type = TransactionType.EXPENSE, subCategoryId = "s", concept = "k", monthYear = "2026-01"
        )
        val cases = listOf(
            base,
            base.copy(type = TransactionType.INCOME),
            base.copy(type = TransactionType.TRANSFER, categoryId = "", toWalletId = "w2", subCategoryId = null),
            base.copy(type = TransactionType.LOAN_GIVEN, categoryId = "", subCategoryId = null, personId = "p"),
            base.copy(type = TransactionType.LOAN_TAKEN, categoryId = "", subCategoryId = null, personId = "p")
        )
        cases.forEach { original ->
            val back = TransactionDraft.from(original).toTransaction(original)
            assertEquals(original.type, back.type)
            assertEquals(original.amount, back.amount, 0.0)
            assertEquals(original.categoryId, back.categoryId)
            assertEquals(original.subCategoryId, back.subCategoryId)
            assertEquals(original.personId, back.personId)
            assertEquals(original.walletId, back.walletId)
            assertEquals(original.concept, back.concept)
            assertEquals(original.dateTimestamp, back.dateTimestamp)
        }
    }

    @Test
    fun `large amounts are not rendered in scientific notation`() {
        val existing = Transaction(
            amount = 10_000_000.0, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w",
            type = TransactionType.EXPENSE
        )
        assertEquals("10000000", TransactionDraft.from(existing).amountExpression)
    }

    @Test
    fun `hasInput reflects typed amount or note`() {
        assertFalse(TransactionDraft().hasInput)
        assertTrue(TransactionDraft(initialAmount = "1").hasInput)
        assertTrue(TransactionDraft(initialNote = "x").hasInput)
    }

    // ---- saver ------------------------------------------------------------------------------

    @Test
    fun `saver round trips a batch of drafts`() {
        val list = mutableStateListOf(
            validExpense(),
            validExpense().apply { type = TransactionType.TRANSFER; toWalletId = "w2"; savingPotId = "g1"; subCategoryId = null }
        )
        val saved = with(TransactionDraftListSaver) { SaverScope { true }.save(list) }
        assertNotNull(saved)
        val restored = TransactionDraftListSaver.restore(saved!!)!!
        assertEquals(2, restored.size)
        assertEquals("12.50", restored[0].amountExpression)
        assertEquals("s1", restored[0].subCategoryId)
        assertEquals(TransactionType.TRANSFER, restored[1].type)
        assertEquals("w2", restored[1].toWalletId)
        assertEquals("g1", restored[1].savingPotId)
        assertNull(restored[1].subCategoryId) // null survives as null
    }
}
