package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round

/**
 * Transactions summed per (month, type, category, subcategory, wallet). Statistics calculators work
 * only on these rows. The database returns them with one `GROUP BY` query (`FinanceDao#getStatRows`)
 * and [toStatRows] builds the same rows from a list, so both paths share one set of rules.
 *
 * Room maps the query's columns onto this class by name, so the property names must match.
 */
data class StatRow(
    val monthYear: String,
    val type: TransactionType,
    val categoryId: String,
    val subCategoryId: String?,
    val walletId: String,
    val total: Double,
    val count: Int
)

/** Sum of [transactions] per (month, type, category, subcategory, wallet), mirroring the SQL aggregate. */
fun List<Transaction>.toStatRows(): List<StatRow> =
    groupBy { listOf(it.monthYear, it.type, it.categoryId, it.subCategoryId, it.walletId) }
        .map { (_, group) ->
            val first = group.first()
            StatRow(
                monthYear = first.monthYear,
                type = first.type,
                categoryId = first.categoryId,
                subCategoryId = first.subCategoryId,
                walletId = first.walletId,
                total = group.sumOf { it.amount }.round(),
                count = group.size
            )
        }

/** A free-text `concept` (merchant / description) with what was spent on it. */
data class ConceptTotal(val concept: String, val total: Double, val count: Int)
