package com.example.myapplication.data.backup

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType

/**
 * Before schema v13 (backup format v3) a transfer kept its destination wallet in `categoryId`.
 * Moves that value into `toWalletId` and clears `categoryId`. Rows already in the new shape are
 * returned unchanged, so this is safe to apply to any backup or import regardless of its version.
 */
fun Transaction.normalizeLegacyTransfer(): Transaction =
    if (type == TransactionType.TRANSFER && toWalletId == null && categoryId.isNotBlank()) {
        copy(toWalletId = categoryId, categoryId = "")
    } else this
