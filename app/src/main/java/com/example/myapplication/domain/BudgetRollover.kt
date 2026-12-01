package com.example.myapplication.domain

import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.repository.CatalogRepository
import java.time.YearMonth

/** Remembers the last month whose budget offer was handled (backed by SharedPreferences in the app). */
interface BudgetRolloverStore {
    fun lastConfirmedMonth(): String?
    fun setLastConfirmedMonth(month: String)
}

/**
 * The once-a-month "reuse last month's budgets?" offer. A new month starts without budgets; while the real current
 * month is on screen and was not handled yet, the user may pick which subcategory budgets of the previous month
 * to carry over (and change their amounts).
 */
class BudgetRollover(
    private val catalog: CatalogRepository,
    private val store: BudgetRolloverStore,
    private val realMonth: () -> String = { YearMonth.now().toString() }
) {
    fun shouldPrompt(selectedMonth: String): Boolean {
        val real = realMonth()
        return selectedMonth == real && store.lastConfirmedMonth() != real
    }

    /**
     * The budgets of the month before [month] that could be reused. Empty (nothing to offer) when that month had
     * none, or when [month] already has budgets of its own.
     */
    suspend fun offer(month: String): List<SubcategoryBudget> {
        val previous = runCatching { YearMonth.parse(month).minusMonths(1).toString() }.getOrNull() ?: return emptyList()
        if (catalog.getSubcategoryBudgets(month).any { it.budgetAmount > 0.0 }) return emptyList()
        return catalog.getSubcategoryBudgets(previous).filter { it.budgetAmount > 0.0 }
    }

    /** Marks [month] as handled and sets the chosen budgets (subcategory id -> amount). */
    suspend fun confirm(month: String, amounts: Map<String, Double>) {
        store.setLastConfirmedMonth(month)
        if (amounts.isNotEmpty()) catalog.setSubcategoryBudgets(month, amounts)
    }

    fun dismiss(month: String) {
        store.setLastConfirmedMonth(month)
    }
}
