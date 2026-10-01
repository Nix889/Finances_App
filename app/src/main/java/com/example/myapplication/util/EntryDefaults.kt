package com.example.myapplication.util

import android.content.Context
import com.example.myapplication.data.model.TransactionType

/**
 * Remembers the wallet and type used for the last saved transaction so the next new one starts
 * there. Only applied to *new* transactions, never when editing.
 */
class EntryDefaults(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    var lastWalletId: String
        get() = prefs.getString(KEY_WALLET, "") ?: ""
        private set(value) { prefs.edit().putString(KEY_WALLET, value).apply() }

    var lastType: TransactionType
        get() = prefs.getString(KEY_TYPE, null)
            ?.let { name -> TransactionType.values().firstOrNull { it.name == name } }
            ?.takeIf { it != TransactionType.ADJUSTMENT }
            ?: TransactionType.EXPENSE
        private set(value) { prefs.edit().putString(KEY_TYPE, value.name).apply() }

    fun remember(walletId: String, type: TransactionType) {
        if (walletId.isNotEmpty()) lastWalletId = walletId
        if (type != TransactionType.ADJUSTMENT) lastType = type
    }

    private companion object {
        const val KEY_WALLET = "entry_last_wallet_id"
        const val KEY_TYPE = "entry_last_type"
    }
}
