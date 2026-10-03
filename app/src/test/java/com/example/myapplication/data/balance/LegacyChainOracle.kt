package com.example.myapplication.data.balance

// TEST ORACLE: the carry-forward chain that production code used before balances became computed
// from checkpoints (kept verbatim apart from the transfer column). WalletBalancesDifferentialTest
// checks the new formula against it.

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round
import java.time.YearMonth

/** Balance after applying every transaction in [transactions] that touches [walletId]. */
internal fun applyDelta(initial: Double, walletId: String, transactions: List<Transaction>): Double {
    var current = initial
    transactions.forEach { tx ->
        if (tx.walletId == walletId || tx.toWalletId == walletId) {
            when (tx.type) {
                TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> current += tx.amount
                TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> current -= tx.amount
                TransactionType.TRANSFER -> {
                    if (tx.walletId == walletId) current -= tx.amount
                    if (tx.toWalletId == walletId) current += tx.amount
                }
            }
        }
    }
    return current.round()
}

/** Inverse of [applyDelta]: the balance *before* the transactions were applied. */
internal fun applyDeltaInverse(baseBalance: Double, walletId: String, transactions: List<Transaction>): Double {
    var current = baseBalance
    transactions.forEach { tx ->
        if (tx.walletId == walletId || tx.toWalletId == walletId) {
            when (tx.type) {
                TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> current -= tx.amount
                TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> current += tx.amount
                TransactionType.TRANSFER -> {
                    if (tx.walletId == walletId) current += tx.amount
                    if (tx.toWalletId == walletId) current -= tx.amount
                }
            }
        }
    }
    return current.round()
}

/**
 * Opening balances for the months *after* [baseMonth] up to and including [endMonth], carrying the
 * balance forward in memory: opening(m + 1) = opening(m) + net effect of month m's transactions.
 * [baseInitial] is the known opening balance of [baseMonth]. Pure - no database access.
 */
internal fun forwardOpeningBalances(
    walletId: String,
    baseMonth: YearMonth,
    baseInitial: Double,
    transactions: List<Transaction>,
    endMonth: YearMonth
): Map<YearMonth, Double> {
    val byMonth = transactions.groupBy { YearMonth.parse(it.monthYear) }
    val result = LinkedHashMap<YearMonth, Double>()
    var balance = baseInitial
    var month = baseMonth
    while (month < endMonth) {
        balance = applyDelta(balance, walletId, byMonth[month].orEmpty())
        month = month.plusMonths(1)
        result[month] = balance
    }
    return result
}

/**
 * Opening balances for the months *before* [anchorMonth] down to [startMonth] (used when a
 * transaction is backdated to before the wallet existed): opening(m) = opening(m + 1) - month m's
 * net effect. [anchorInitial] is the known opening balance of [anchorMonth]. Pure.
 */
internal fun backwardOpeningBalances(
    walletId: String,
    anchorMonth: YearMonth,
    anchorInitial: Double,
    transactions: List<Transaction>,
    startMonth: YearMonth
): Map<YearMonth, Double> {
    val byMonth = transactions.groupBy { YearMonth.parse(it.monthYear) }
    val result = LinkedHashMap<YearMonth, Double>()
    var balance = anchorInitial
    var month = anchorMonth.minusMonths(1)
    while (month >= startMonth) {
        balance = applyDeltaInverse(balance, walletId, byMonth[month].orEmpty())
        result[month] = balance
        month = month.minusMonths(1)
    }
    return result
}
