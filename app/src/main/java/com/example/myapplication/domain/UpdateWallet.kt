package com.example.myapplication.domain

import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.repository.WalletRepository
import com.example.myapplication.util.round
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Wallet edits that need a rule: pots keep a wallet a savings wallet, and a typed balance becomes an adjustment. */
class UpdateWallet(
    private val wallets: WalletRepository,
    private val transactions: TransactionRepository,
    private val events: AppEvents,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault()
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
                        dateTimestamp = adjustmentTimestamp(current.monthYear),
                        categoryId = "",
                        walletId = wallet.id,
                        type = TransactionType.ADJUSTMENT,
                        concept = "Balance Adjustment"
                    )
                )
            }
        }
    }

    /**
     * When the adjustment is dated: now for the running month, otherwise the end of the month on screen, so it lands
     * in the month whose balance was typed (dated today it would leave that month's balance as it was).
     */
    private fun adjustmentTimestamp(monthYear: String): Long {
        val shown = YearMonth.parse(monthYear)
        val nowMillis = now()
        if (shown == YearMonth.from(Instant.ofEpochMilli(nowMillis).atZone(zone))) return nowMillis
        return shown.atEndOfMonth().atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * Archives a wallet: it disappears from the places where money is moved and its history stays. Only a wallet
     * with nothing in it (balance 0 in [current]) and no active pots can be archived.
     *
     * @return false (with a message) when it was refused
     */
    suspend fun archive(walletId: String, current: MonthlyData): Boolean {
        if (current.getWalletBalance(walletId).round() != 0.0) {
            events.post("Move the money out of this wallet first: only an empty wallet can be archived.")
            return false
        }
        if (wallets.getSavingPotsForWallet(walletId).any { !it.archived }) {
            events.post("This wallet has savings pots. Archive or withdraw them before archiving it.")
            return false
        }
        wallets.setWalletArchived(walletId, true)
        events.post("Wallet archived. You can bring it back from the Archived list in Wallets.")
        return true
    }

    suspend fun unarchive(walletId: String) = wallets.setWalletArchived(walletId, false)

    /** Deletes a wallet unless it still hosts active pots. */
    suspend fun delete(walletId: String, alsoDeleteTransactions: Boolean) {
        if (wallets.getSavingPotsForWallet(walletId).any { !it.archived }) {
            events.post("This wallet has savings pots. Archive or withdraw them before deleting it.")
            return
        }
        wallets.deleteWallet(walletId, alsoDeleteTransactions)
    }
}
