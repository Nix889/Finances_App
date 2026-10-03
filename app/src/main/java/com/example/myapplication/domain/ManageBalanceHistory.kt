package com.example.myapplication.domain

import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.balance.planGapSettlement
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.repository.WalletRepository
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.round
import java.time.ZoneId

/**
 * Edits to a wallet's balance checkpoints and the settling of untracked differences. Undo runs on
 * [AppScope] so it still works after the history screen has been closed.
 */
class ManageBalanceHistory(
    private val wallets: WalletRepository,
    private val transactions: TransactionRepository,
    private val events: AppEvents,
    private val scope: AppScope,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    /** Asserts that [walletId] held [balance] at the start of [monthYear] ("yyyy-MM"); replaces a checkpoint of that month. */
    suspend fun setCheckpoint(walletId: String, monthYear: String, balance: Double) {
        wallets.setBalanceCheckpoint(walletId, monthYear, balance.round())
    }

    /** @return false (with a message) when it is the wallet's last checkpoint, which must stay. */
    suspend fun removeCheckpoint(walletId: String, monthYear: String): Boolean {
        val removed = wallets.removeBalanceCheckpoint(walletId, monthYear)
        if (!removed) events.post("A wallet needs at least one starting balance, so the last one cannot be removed.")
        return removed
    }

    /** Records the ADJUSTMENT that makes the history agree with the later checkpoint; Undo deletes it again. */
    suspend fun settleGap(gap: BalanceGap) {
        val adjustment = planGapSettlement(gap, zone)
        transactions.insertTransaction(adjustment)
        events.post(UndoEvent("Settled untracked difference of ${formatCurrency(gap.amount)}") {
            scope.launch { transactions.deleteTransaction(adjustment.id) }
        })
    }
}
