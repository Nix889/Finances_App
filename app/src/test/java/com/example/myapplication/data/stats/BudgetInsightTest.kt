package com.example.myapplication.data.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetInsightTest {

    private fun insight(budget: Double, spent: Double, income: Double = 0.0, pots: Double = 0.0) =
        BudgetInsight(budget = budget, spent = spent, income = income, reservedInPots = pots, ongoing = false)

    @Test
    fun `spending under the budget leaves a positive difference`() {
        val i = insight(budget = 1000.0, spent = 850.0)
        assertEquals(150.0, i.difference, 0.0)
        assertEquals(0.15, i.differenceShare, 1e-9)
    }

    @Test
    fun `spending over the budget gives a negative difference with its share`() {
        val i = insight(budget = 400.0, spent = 500.0)
        assertEquals(-100.0, i.difference, 0.0)
        assertEquals(0.25, i.differenceShare, 1e-9)
    }

    @Test
    fun `real saving is income minus spending, whatever the budget said`() {
        assertEquals(300.0, insight(budget = 1000.0, spent = 700.0, income = 1000.0).netSaved, 0.0)
        assertEquals(-50.0, insight(budget = 1000.0, spent = 950.0, income = 900.0).netSaved, 0.0)
    }

    @Test
    fun `the difference is rounded to cents`() {
        assertEquals(0.1, insight(budget = 0.3, spent = 0.2).difference, 0.0)
    }
}
