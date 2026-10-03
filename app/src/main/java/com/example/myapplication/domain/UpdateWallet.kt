package com.example.myapplication.domain

import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.repository.WalletRepository
import com.example.myapplication.util.round

/** Wallet edits that need a rule: pots keep a wallet a savings wallet, and a typed balance becomes an adjustment. */
class UpdateWallet(
    private val wallets: WalletRepository,
    private val transactions: TransactionRepository,
    private val events: AppEvents,
    private val now: () -> Long = System::currentTimeMillis
) {

    /**
     * Saves [wallet]. A wallet that still hosts active pots stays a savings wallet. When
     * [currentBalance] is given and differs from the balance shown in [current], an `ADJUSTMENT`
     * transaction for the difference is recorded.
     */
    suspend fun update(wallet: Wallet, currentBalance: Double?, current: MonthlyData) {
        var toSave = wallet
        val before = current.wallets.find { it.id == wallet.id }
        if (before?.isSavings == true && !wallet.isSavings &&
            wallets.getSavingPotsForWallet(wallet.id).any { !it.archived }
        ) {
            toSave = wallet.copy(isSavings = true)
            events.post("This wallet still has savings pots. Archive them before it stops being a savings wallet.")
        }
        wallets.updateWallet(toSave)

        if (currentBalance != null) {
            val diff = currentBalance.round() - current.getWalletBalance(wallet.id)
            if (diff != 0.0) {
                transactions.insertTransaction(
                    Transaction(
                        amount = diff.round(),
                        note = "Manual Balance Adjustment",
                        dateTimestamp = now(),
                        categoryId = "",
                        walletId = wallet.id,
                        type = TransactionType.ADJUSTMENT,
                        concept = "Balance Adjustment"
                    )
                )
            }
        }
    }

    /** Deletes a wallet unless it still hosts active pots. */
    suspend fun delete(walletId: String, alsoDeleteTransactions: Boolean) {
        if (wallets.getSavingPotsForWallet(walletId).any { !it.archived }) {
            events.post("This wallet has savings pots. Archive or withdraw them before deleting it.")
            return
        }
        wallets.deleteWallet(walletId, alsoDeleteTransactions)
    }
}
