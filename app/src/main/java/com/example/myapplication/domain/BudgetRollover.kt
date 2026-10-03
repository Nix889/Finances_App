package com.example.myapplication.domain

import com.example.myapplication.data.repository.CatalogRepository
import java.time.YearMonth

/** Remembers the last month whose budgets the user confirmed (backed by SharedPreferences in the app). */
interface BudgetRolloverStore {
    fun lastConfirmedMonth(): String?
    fun setLastConfirmedMonth(month: String)
}

/**
 * The once-a-month "copy last month's budgets?" prompt: it is due only while the real current month
 * is on screen and has not been confirmed or dismissed yet.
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

    /** Marks [month] as handled and, when asked, copies the previous month's budgets into it. */
    suspend fun confirm(month: String, copyFromPreviousMonth: Boolean) {
        store.setLastConfirmedMonth(month)
        if (copyFromPreviousMonth) {
            val previous = runCatching { YearMonth.parse(month).minusMonths(1).toString() }.getOrDefault("")
            if (previous.isNotBlank()) catalog.copyBudgetsFromPreviousMonth(previous, month)
        }
    }

    fun dismiss(month: String) {
        store.setLastConfirmedMonth(month)
    }
}
