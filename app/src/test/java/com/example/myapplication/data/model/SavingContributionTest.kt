package com.example.myapplication.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavingContributionTest {

    private fun tx(amount: Double, type: TransactionType, goal: String?) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w",
        type = type, savingGoalId = goal, monthYear = "2026-01"
    )

    @Test
    fun `expense and transfer add to a goal, income withdraws`() {
        assertEquals(50.0, tx(50.0, TransactionType.EXPENSE, "g").savingContribution(), 0.0)
        assertEquals(50.0, tx(50.0, TransactionType.TRANSFER, "g").savingContribution(), 0.0)
        assertEquals(-20.0, tx(20.0, TransactionType.INCOME, "g").savingContribution(), 0.0)
    }

    @Test
    fun `savedPerGoal sums per goal and ignores unlinked transactions`() {
        val result = listOf(
            tx(50.0, TransactionType.EXPENSE, "a"),
            tx(30.0, TransactionType.TRANSFER, "a"),
            tx(10.0, TransactionType.INCOME, "a"),
            tx(5.0, TransactionType.EXPENSE, "b"),
            tx(99.0, TransactionType.EXPENSE, null)
        ).savedPerGoal()
        assertEquals(70.0, result["a"]!!, 0.0)
        assertEquals(5.0, result["b"]!!, 0.0)
        assertNull(result[""])
        assertEquals(2, result.size)
    }
}
