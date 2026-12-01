package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class SubcategoryComparisonTest {

    private val months = listOf(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 3))
    private val food = Category("food", "Food", "x", "#FF0000", TransactionType.EXPENSE)
    private val fun_ = Category("fun", "Fun", "x", "#00FF00", TransactionType.EXPENSE)
    private val foodGeneral = Subcategory("food-general", "food", "General", "Category")
    private val lunch = Subcategory("food-lunch", "food", "Lunch", "Category")
    private val movies = Subcategory("fun-movies", "fun", "Movies", "Category")
    private val categories = listOf(food, fun_)
    private val subcategories = listOf(foodGeneral, lunch, movies)

    private fun row(month: String, category: String, sub: String?, total: Double, type: TransactionType = TransactionType.EXPENSE) =
        StatRow(month, type, category, sub, "w1", total, 1)

    private fun compare(vararg rows: StatRow) = buildSubcategoryComparison(months, rows.toList(), categories, subcategories)

    @Test
    fun `each subcategory gets one value per month, zero where nothing was spent`() {
        val result = compare(row("2026-01", "food", "food-lunch", 40.0), row("2026-03", "food", "food-lunch", 60.0))
        val lunchRow = result.categories.single().subcategories.single()
        assertEquals(listOf(40.0, 0.0, 60.0), lunchRow.values)
        assertEquals(100.0, lunchRow.total, 0.0)
    }

    @Test
    fun `a category adds up its subcategories month by month`() {
        val result = compare(
            row("2026-02", "food", "food-lunch", 40.0),
            row("2026-02", "food", "food-general", 10.0),
            row("2026-03", "food", "food-lunch", 25.0)
        )
        assertEquals(listOf(0.0, 50.0, 25.0), result.categories.single().values)
    }

    @Test
    fun `spending without a subcategory counts as general`() {
        val result = compare(row("2026-03", "food", null, 30.0), row("2026-03", "food", "food-general", 20.0))
        val subs = result.categories.single().subcategories
        assertEquals(listOf("General"), subs.map { it.name })
        assertEquals(50.0, subs.single().values.last(), 0.0)
    }

    @Test
    fun `only expenses inside the months count`() {
        val result = compare(
            row("2026-03", "food", "food-lunch", 30.0, TransactionType.INCOME),
            row("2025-12", "food", "food-lunch", 99.0),
            row("2026-03", "food", "food-lunch", 10.0)
        )
        assertEquals(10.0, result.categories.single().total, 0.0)
    }

    @Test
    fun `the biggest spenders come first and empty ones are left out`() {
        val result = compare(
            row("2026-03", "food", "food-lunch", 10.0),
            row("2026-03", "fun", "fun-movies", 90.0),
            row("2026-02", "food", "food-general", 0.0)
        )
        assertEquals(listOf("Fun", "Food"), result.categories.map { it.name })
        assertEquals(listOf("Lunch"), result.categories.last().subcategories.map { it.name })
    }

    @Test
    fun `the change compares the last month with the one before`() {
        val lunchRow = compare(row("2026-02", "food", "food-lunch", 40.0), row("2026-03", "food", "food-lunch", 50.0))
            .categories.single().subcategories.single()
        assertEquals(10.0, lunchRow.change.change, 0.0)
        assertEquals(25.0, lunchRow.change.changePercent!!, 1e-9)
    }

    @Test
    fun `no spending gives no categories`() {
        assertTrue(compare().categories.isEmpty())
    }
}
