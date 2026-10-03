package com.example.myapplication.ui.screen

import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.data.savings.PotLinkMode
import com.example.myapplication.data.savings.planPotEntries
import com.example.myapplication.data.savings.potLinkMode

/** Balance effect of a transaction on one wallet. */
internal fun effectOn(walletId: String, type: TransactionType, from: String, to: String, amount: Double): Double = when (type) {
    TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> if (from == walletId) amount else 0.0
    TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> if (from == walletId) -amount else 0.0
    TransactionType.TRANSFER -> (if (from == walletId) -amount else 0.0) + (if (to == walletId) amount else 0.0)
}

/**
 * Everything the entry form and the save step need to know about how one draft interacts with
 * saving pots. All numbers exclude what the transaction being edited has already caused, so they
 * describe the world as if it were new.
 */
internal data class PotLinkContext(
    val mode: PotLinkMode,
    /** The savings wallet whose pots are involved (destination for deposits, source for withdrawals). */
    val potWalletId: String?,
    val walletName: String?,
    val pots: List<SavingPot>,
    val balances: Map<String, Double>,
    val walletBalanceBefore: Double,
    val reservedBefore: Double
) {
    /** Pot entries the draft would produce for its current choice. */
    fun plan(draft: TransactionDraft): List<PotEntryPlan> = planPotEntries(
        mode, draft.type, draft.evaluatedAmount, draft.savingPotId, pots, balances, walletBalanceBefore, reservedBefore
    )
}

internal fun potLinkContext(
    draft: TransactionDraft,
    monthlyData: MonthlyData,
    allPots: List<SavingPot>,
    balances: Map<String, Double>,
    entries: List<SavingEntry>,
    reservedByWallet: Map<String, Double>,
    original: Transaction?
): PotLinkContext {
    val source = monthlyData.wallets.find { it.id == draft.walletId }
    val dest = if (draft.type == TransactionType.TRANSFER) monthlyData.wallets.find { it.id == draft.toWalletId } else null
    val mode = potLinkMode(draft.type, source?.isSavings == true, dest?.isSavings == true)
    val potWallet = when (mode) {
        PotLinkMode.DEPOSIT -> if (draft.type == TransactionType.TRANSFER) dest else source
        PotLinkMode.WITHDRAW -> source
        PotLinkMode.NONE -> null
    }
    if (potWallet == null) {
        return PotLinkContext(PotLinkMode.NONE, null, null, emptyList(), emptyMap(), 0.0, 0.0)
    }

    val walletPots = allPots.filter { it.walletId == potWallet.id && !it.archived }
    val own = if (original == null) emptyList() else entries.filter { it.transactionId == original.id }
    val ownByPot = own.groupBy { it.potId }.mapValues { (_, list) -> list.sumOf { it.amount } }
    val adjusted = balances.mapValues { (id, value) -> value - (ownByPot[id] ?: 0.0) }

    val savedEffect = original?.let { effectOn(potWallet.id, it.type, it.walletId, it.toWalletId.orEmpty(), it.amount) } ?: 0.0
    val reservedNow = reservedByWallet[potWallet.id] ?: 0.0
    val ownInWallet = own.filter { e -> walletPots.any { it.id == e.potId } }.sumOf { it.amount }

    return PotLinkContext(
        mode = mode,
        potWalletId = potWallet.id,
        walletName = potWallet.name,
        pots = walletPots,
        balances = adjusted,
        walletBalanceBefore = monthlyData.getWalletBalance(potWallet.id) - savedEffect,
        reservedBefore = reservedNow - ownInWallet
    )
}
