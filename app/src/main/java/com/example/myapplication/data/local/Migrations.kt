package com.example.myapplication.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v4 -> v5: adds indices on columns every query filters by (monthYear/walletId/categoryId/personId)
 * so lookups don't full-scan as transaction history grows. No column/table shape changes,
 * so this is purely additive and safe to run against existing data.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_monthYear` ON `transactions` (`monthYear`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_walletId` ON `transactions` (`walletId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_personId` ON `transactions` (`personId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_wallet_monthly_configs_monthYear` ON `wallet_monthly_configs` (`monthYear`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_budgets_monthYear` ON `category_budgets` (`monthYear`)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `concept` TEXT NOT NULL DEFAULT ''")
    }
}

val ALL_MIGRATIONS = arrayOf(MIGRATION_4_5, MIGRATION_5_6)
