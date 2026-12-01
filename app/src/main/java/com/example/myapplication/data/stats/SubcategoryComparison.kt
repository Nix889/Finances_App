package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round
import java.time.YearMonth

/** What one subcategory spent in each month of the comparison, oldest first. */
data class ComparisonRow(val subCategoryId: String?, val name: String, val values: List<Double>) {
    val total: Double get() = values.sumOf { it }.round()

    /** The last month against the one before it. */
    val change: Delta get() = Delta(values.lastOrNull() ?: 0.0, values.dropLast(1).lastOrNull() ?: 0.0)
}

data class ComparisonCategory(
    val categoryId: String,
    val name: String,
    val colorHex: String,
    val values: List<Double>,
    val subcategories: List<ComparisonRow>
) {
    val total: Double get() = values.sumOf { it }.round()
    val change: Delta get() = Delta(values.lastOrNull() ?: 0.0, values.dropLast(1).lastOrNull() ?: 0.0)
}

/** Spending per category and subcategory over the last months, to see how each one moves from month to month. */
data class SubcategoryComparison(val months: List<YearMonth>, val categories: List<ComparisonCategory>)

private const val UNCATEGORIZED = "Uncategorized"
private const val UNCATEGORIZED_COLOR = "#9E9E9E"
private const val GENERAL = "General"

/**
 * Expenses of [months] per category and subcategory, from [rows]. Spending without a subcategory counts as the
 * category's "General" one. Categories and subcategories without any spending in the months are left out; the
 * biggest spenders come first.
 */
fun buildSubcategoryComparison(
    months: List<YearMonth>,
    rows: List<StatRow>,
    categories: List<Category>,
    subcategories: List<Subcategory>
): SubcategoryComparison {
    val monthKeys = months.map { it.toString() }
    val categoryById = categories.associateBy { it.id }
    val generalOf = subcategories.filter { it.name == GENERAL }.associate { it.categoryId to it.id }
    val subNames = subcategories.associate { it.id to it.name }

    // (category, subcategory with "none" folded into General) -> month -> total
    val spending = rows
        .filter { it.type == TransactionType.EXPENSE && it.monthYear in monthKeys }
        .groupBy { it.categoryId to (it.subCategoryId ?: generalOf[it.categoryId]) }

    fun perMonth(group: List<StatRow>): List<Double> {
        val byMonth = group.groupBy { it.monthYear }
        return monthKeys.map { key -> byMonth[key].orEmpty().sumOf { it.total }.round() }
    }

    val result = spending.entries.groupBy({ it.key.first }, { it.key.second to perMonth(it.value) })
        .mapNotNull { (categoryId, subs) ->
            val subRows = subs
                .map { (subId, values) -> ComparisonRow(subId, subId?.let { subNames[it] } ?: GENERAL, values) }
                .filter { row -> row.values.any { it != 0.0 } }
                .sortedWith(compareByDescending<ComparisonRow> { it.total }.thenBy { it.name })
            if (subRows.isEmpty()) return@mapNotNull null
            val totals = monthKeys.indices.map { index -> subRows.sumOf { it.values[index] }.round() }
            ComparisonCategory(
                categoryId = categoryId,
                name = categoryById[categoryId]?.name ?: UNCATEGORIZED,
                colorHex = categoryById[categoryId]?.colorHex ?: UNCATEGORIZED_COLOR,
                values = totals,
                subcategories = subRows
            )
        }
        .sortedWith(compareByDescending<ComparisonCategory> { it.total }.thenBy { it.name })

    return SubcategoryComparison(months, result)
}
