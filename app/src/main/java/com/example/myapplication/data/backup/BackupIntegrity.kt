package com.example.myapplication.data.backup

/**
 * What a backup file's references look like before it replaces the data. [blocking] names a problem the
 * database would reject anyway (a subcategory without its category, a pot entry without its pot), so the
 * restore is refused with a clear message. Transactions that point at a wallet missing from the file are only
 * counted: an older version could leave them behind, and refusing would make such a backup unrestorable.
 */
data class BackupIntegrity(val blocking: String?, val orphanTransactions: Int)

fun BackupBundle.checkIntegrity(): BackupIntegrity {
    val categoryIds = categories.mapTo(HashSet()) { it.id }
    val potIds = savingPots.mapTo(HashSet()) { it.id }
    val walletIds = wallets.mapTo(HashSet()) { it.id }

    val subcategoriesWithoutCategory = subcategories.count { it.categoryId !in categoryIds }
    val entriesWithoutPot = savingEntries.count { it.potId !in potIds }
    val blocking = when {
        subcategoriesWithoutCategory > 0 -> "$subcategoriesWithoutCategory subcategories have no category"
        entriesWithoutPot > 0 -> "$entriesWithoutPot savings entries have no pot"
        else -> null
    }
    val orphans = transactions.count { tx ->
        tx.walletId !in walletIds || (tx.toWalletId != null && tx.toWalletId !in walletIds)
    }
    return BackupIntegrity(blocking, orphans)
}
