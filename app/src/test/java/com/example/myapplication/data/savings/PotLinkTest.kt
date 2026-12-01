package com.example.myapplication.data.savings

import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PotLinkTest {

    private fun pot(id: String, archived: Boolean = false) = SavingPot(id = id, name = id, walletId = "S", archived = archived)

    // ---- mode -------------------------------------------------------------------------------

    @Test
    fun `income into a savings wallet is a deposit, elsewhere nothing`() {
        assertEquals(PotLinkMode.DEPOSIT, potLinkMode(TransactionType.INCOME, sourceIsSavings = true, destIsSavings = false))
        assertEquals(PotLinkMode.NONE, potLinkMode(TransactionType.INCOME, false, false))
        assertEquals(PotLinkMode.DEPOSIT, potLinkMode(TransactionType.ADJUSTMENT, true, false))
    }

    @Test
    fun `spending from a savings wallet is a withdrawal`() {
        assertEquals(PotLinkMode.WITHDRAW, potLinkMode(TransactionType.EXPENSE, true, false))
        assertEquals(PotLinkMode.WITHDRAW, potLinkMode(TransactionType.LOAN_GIVEN, true, false))
        assertEquals(PotLinkMode.NONE, potLinkMode(TransactionType.EXPENSE, false, false))
    }

    @Test
    fun `money received from a loan can be reserved like income`() {
        assertEquals(PotLinkMode.DEPOSIT, potLinkMode(TransactionType.LOAN_TAKEN, true, false))
        assertEquals(PotLinkMode.NONE, potLinkMode(TransactionType.LOAN_TAKEN, false, false))
    }

    @Test
    fun `transfer direction decides, and savings to savings is not linked`() {
        assertEquals(PotLinkMode.DEPOSIT, potLinkMode(TransactionType.TRANSFER, sourceIsSavings = false, destIsSavings = true))
        assertEquals(PotLinkMode.WITHDRAW, potLinkMode(TransactionType.TRANSFER, sourceIsSavings = true, destIsSavings = false))
        assertEquals(PotLinkMode.NONE, potLinkMode(TransactionType.TRANSFER, true, true))
        assertEquals(PotLinkMode.NONE, potLinkMode(TransactionType.TRANSFER, false, false))
    }

    // ---- deposits ---------------------------------------------------------------------------

    @Test
    fun `deposit to a chosen pot reserves the whole amount`() {
        val plan = planPotEntries(PotLinkMode.DEPOSIT, TransactionType.TRANSFER, 300.0, "a", listOf(pot("a"), pot("b")), emptyMap(), 0.0, 0.0)
        assertEquals(listOf(PotEntryPlan("a", 300.0, EntrySource.ALLOCATION)), plan)
    }

    @Test
    fun `income deposits are recorded as gains`() {
        val plan = planPotEntries(PotLinkMode.DEPOSIT, TransactionType.INCOME, 50.0, "a", listOf(pot("a")), emptyMap(), 0.0, 0.0)
        assertEquals(EntrySource.GAIN, plan.single().source)
    }

    @Test
    fun `no pot chosen means no entries`() {
        assertTrue(planPotEntries(PotLinkMode.DEPOSIT, TransactionType.TRANSFER, 300.0, null, listOf(pot("a")), emptyMap(), 0.0, 0.0).isEmpty())
    }

    @Test
    fun `split divides by balance and adds up`() {
        val pots = listOf(pot("a"), pot("b"))
        val plan = planPotEntries(
            PotLinkMode.DEPOSIT, TransactionType.INCOME, 100.0, SPLIT_ACROSS_POTS, pots,
            mapOf("a" to 300.0, "b" to 100.0), 0.0, 0.0
        )
        assertEquals(mapOf("a" to 75.0, "b" to 25.0), plan.associate { it.potId to it.amount })
        assertEquals(100.0, plan.sumOf { it.amount }, 0.0)
    }

    @Test
    fun `archived or foreign pots are ignored`() {
        val plan = planPotEntries(PotLinkMode.DEPOSIT, TransactionType.TRANSFER, 10.0, "gone", listOf(pot("a"), pot("x", archived = true)), emptyMap(), 0.0, 0.0)
        assertTrue(plan.isEmpty())
        val archivedChosen = planPotEntries(PotLinkMode.DEPOSIT, TransactionType.TRANSFER, 10.0, "x", listOf(pot("x", archived = true)), emptyMap(), 0.0, 0.0)
        assertTrue(archivedChosen.isEmpty())
    }

    // ---- withdrawals ------------------------------------------------------------------------

    @Test
    fun `withdrawal takes exactly the dip from the chosen pot`() {
        // balance 1000, reserved 600 (pot a holds 600); spending 500 dips 100.
        val plan = planPotEntries(PotLinkMode.WITHDRAW, TransactionType.EXPENSE, 500.0, "a", listOf(pot("a")), mapOf("a" to 600.0), 1000.0, 600.0)
        assertEquals(listOf(PotEntryPlan("a", -100.0, EntrySource.WITHDRAWAL)), plan)
    }

    @Test
    fun `no entry when the outflow stays within the unreserved part`() {
        assertTrue(planPotEntries(PotLinkMode.WITHDRAW, TransactionType.EXPENSE, 300.0, "a", listOf(pot("a")), mapOf("a" to 600.0), 1000.0, 600.0).isEmpty())
    }

    @Test
    fun `withdrawal is capped at the pot balance`() {
        // dip of 400 but the chosen pot only holds 150 (the rest comes from another pot)
        val plan = planPotEntries(PotLinkMode.WITHDRAW, TransactionType.EXPENSE, 500.0, "a", listOf(pot("a"), pot("b")), mapOf("a" to 150.0, "b" to 450.0), 600.0, 600.0)
        assertEquals(-150.0, plan.single().amount, 0.0)
    }

    @Test
    fun `split is not a valid withdrawal choice`() {
        assertTrue(planPotEntries(PotLinkMode.WITHDRAW, TransactionType.EXPENSE, 500.0, SPLIT_ACROSS_POTS, listOf(pot("a")), mapOf("a" to 600.0), 1000.0, 600.0).isEmpty())
    }

    @Test
    fun `mode none never plans`() {
        assertTrue(planPotEntries(PotLinkMode.NONE, TransactionType.EXPENSE, 10.0, "a", listOf(pot("a")), mapOf("a" to 1.0), 5.0, 1.0).isEmpty())
    }
}
