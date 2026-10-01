package com.example.myapplication.data.repository

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType

/**
 * Every wallet whose balance a transaction touches: its own wallet, plus the destination wallet
 * for a transfer (a transfer stores the destination wallet id in `categoryId`).
 */
internal fun Transaction.affectedWalletIds(): Set<String> = buildSet {
    add(walletId)
    if (type == TransactionType.TRANSFER && categoryId.isNotBlank()) add(categoryId)
}

/**
 * For a set of changes (`old` = row before, `new` = row after; either may be null for an
 * insert/delete), returns walletId -> earliest month ("yyyy-MM") whose carry-forward balance chain
 * must be recalculated. A wallet is included when it is touched by the old OR the new version, so
 * moving a transfer's destination, or deleting a transfer, also refreshes the destination wallet.
 */
internal fun recalculationStartMonths(changes: List<Pair<Transaction?, Transaction?>>): Map<String, String> {
    val result = mutableMapOf<String, String>()
    for ((old, new) in changes) {
        val earliest = listOfNotNull(old?.monthYear, new?.monthYear).minOrNull() ?: continue
        val wallets = (old?.affectedWalletIds().orEmpty()) + (new?.affectedWalletIds().orEmpty())
        for (walletId in wallets) {
            val current = result[walletId]
            if (current == null || earliest < current) result[walletId] = earliest
        }
    }
    return result
}
