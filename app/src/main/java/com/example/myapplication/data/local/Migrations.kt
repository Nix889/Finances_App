package com.example.myapplication.data.local

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myapplication.data.balance.WalletMonthDelta
import com.example.myapplication.data.balance.groupDeltas
import com.example.myapplication.data.balance.pruneToCheckpoints
import com.example.myapplication.data.model.WalletMonthlyConfig
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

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

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()
        db.execSQL("ALTER TABLE `wallets` ADD COLUMN `creationTimestamp` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `wallets` ADD COLUMN `initialBalance` REAL NOT NULL DEFAULT 0.0")
        db.execSQL("""
            UPDATE `wallets` SET `creationTimestamp` = (
                SELECT COALESCE(MIN(dateTimestamp), $now)
                FROM `transactions`
                WHERE `transactions`.`walletId` = `wallets`.`id`
            )
        """)
        db.execSQL("UPDATE `wallets` SET `creationTimestamp` = $now WHERE `creationTimestamp` = 0")
        db.execSQL("""
            UPDATE `wallets` SET `initialBalance` = IFNULL((
                SELECT initialBalance 
                FROM `wallet_monthly_configs` 
                WHERE `wallet_monthly_configs`.`walletId` = `wallets`.`id`
                ORDER BY `monthYear` ASC LIMIT 1
            ), 0.0)
        """)
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `subcategories` (
                `id` TEXT NOT NULL,
                `categoryId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `iconName` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON DELETE CASCADE
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_subcategories_categoryId` ON `subcategories` (`categoryId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `subcategory_budgets` (
                `subCategoryId` TEXT NOT NULL,
                `monthYear` TEXT NOT NULL,
                `budgetAmount` REAL NOT NULL,
                PRIMARY KEY(`subCategoryId`, `monthYear`)
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_subcategory_budgets_monthYear` ON `subcategory_budgets` (`monthYear`)")

        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `subCategoryId` TEXT DEFAULT NULL")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_subCategoryId` ON `transactions` (`subCategoryId`)")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Ensure every category has a 'General' subcategory
        db.execSQL("""
            INSERT INTO `subcategories` (`id`, `categoryId`, `name`, `iconName`)
            SELECT lower(hex(randomblob(16))), `id`, 'General', 'Category'
            FROM `categories`
            WHERE `id` NOT IN (
                SELECT `categoryId` FROM `subcategories` WHERE `name` = 'General'
            )
        """)

        // 2. Add percentage column to subcategory_budgets
        db.execSQL("ALTER TABLE `subcategory_budgets` ADD COLUMN `percentage` REAL DEFAULT NULL")

        // 3. Migrate legacy category_budgets to subcategory_budgets under General
        db.execSQL("""
            INSERT OR IGNORE INTO `subcategory_budgets` (`subCategoryId`, `monthYear`, `budgetAmount`, `percentage`)
            SELECT s.`id`, cb.`monthYear`, cb.`budgetAmount`, NULL
            FROM `category_budgets` cb
            JOIN `subcategories` s ON s.`categoryId` = cb.`categoryId` AND s.`name` = 'General'
            WHERE NOT EXISTS (
                SELECT 1 FROM `subcategory_budgets` sb
                JOIN `subcategories` s2 ON s2.`id` = sb.`subCategoryId`
                WHERE s2.`categoryId` = cb.`categoryId` AND sb.`monthYear` = cb.`monthYear`
            )
        """)

        // 4. Backfill NULL subCategoryId in transactions to the General subcategory
        db.execSQL("""
            UPDATE `transactions`
            SET `subCategoryId` = (
                SELECT `id` FROM `subcategories`
                WHERE `subcategories`.`categoryId` = `transactions`.`categoryId` AND `subcategories`.`name` = 'General'
                LIMIT 1
            )
            WHERE `subCategoryId` IS NULL AND `categoryId` IS NOT NULL AND `categoryId` != ''
        """)

        // 5. Create monthly_saving_targets table
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `monthly_saving_targets` (
                `goalId` TEXT NOT NULL,
                `monthYear` TEXT NOT NULL,
                `targetAmount` REAL NOT NULL,
                PRIMARY KEY(`goalId`, `monthYear`)
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_monthly_saving_targets_monthYear` ON `monthly_saving_targets` (`monthYear`)")

        // 6. Add savingGoalId to transactions
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `savingGoalId` TEXT DEFAULT NULL")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_savingGoalId` ON `transactions` (`savingGoalId`)")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Create saving_categories table
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `saving_categories` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `iconName` TEXT NOT NULL DEFAULT 'Savings',
                `colorHex` TEXT NOT NULL DEFAULT '#4CAF50',
                PRIMARY KEY(`id`)
            )
        """)

        // 2. Insert default saving categories
        db.execSQL("""
            INSERT OR IGNORE INTO `saving_categories` (`id`, `name`, `iconName`, `colorHex`) VALUES
            ('sc_emergency', 'Emergency Fund', 'Shield', '#F44336'),
            ('sc_investments', 'Investments', 'TrendingUp', '#4CAF50'),
            ('sc_shortterm', 'Short-Term Savings', 'Savings', '#2196F3')
        """)

        // 3. Create saving_category_budgets table
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `saving_category_budgets` (
                `savingCategoryId` TEXT NOT NULL,
                `monthYear` TEXT NOT NULL,
                `budgetAmount` REAL NOT NULL,
                `percentage` REAL DEFAULT NULL,
                PRIMARY KEY(`savingCategoryId`, `monthYear`)
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saving_category_budgets_monthYear` ON `saving_category_budgets` (`monthYear`)")

        // 4. Add savingCategoryId to saving_goals
        db.execSQL("ALTER TABLE `saving_goals` ADD COLUMN `savingCategoryId` TEXT DEFAULT NULL")
        db.execSQL("UPDATE `saving_goals` SET `savingCategoryId` = 'sc_shortterm' WHERE `savingCategoryId` IS NULL")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            INSERT OR IGNORE INTO `categories` (`id`, `name`, `iconName`, `colorHex`, `type`)
            VALUES ('cat_savings_system', 'Savings', 'Savings', '#4CAF50', 'EXPENSE')
        """)
        db.execSQL("""
            INSERT OR IGNORE INTO `subcategories` (`id`, `categoryId`, `name`, `iconName`)
            VALUES ('sub_savings_general', 'cat_savings_system', 'General', 'Savings')
        """)
    }
}

/**
 * Saving pots model. Only *adds* structures: the old savings tables are left untouched (the user
 * confirms "start fresh" in the app after being offered a backup), and `transactions.savingGoalId`
 * keeps its column.
 */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `wallets` ADD COLUMN `isSavings` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `saving_pots` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `targetAmount` REAL, `walletId` TEXT NOT NULL, `iconName` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `ruleType` TEXT NOT NULL, `ruleValue` REAL NOT NULL, `archived` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saving_pots_walletId` ON `saving_pots` (`walletId`)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `saving_entries` (`id` TEXT NOT NULL, `potId` TEXT NOT NULL, `amount` REAL NOT NULL, `timestamp` INTEGER NOT NULL, `monthYear` TEXT NOT NULL, `source` TEXT NOT NULL, `note` TEXT NOT NULL, `transactionId` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`potId`) REFERENCES `saving_pots`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saving_entries_potId` ON `saving_entries` (`potId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saving_entries_monthYear` ON `saving_entries` (`monthYear`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saving_entries_transactionId` ON `saving_entries` (`transactionId`)")
    }
}

/**
 * Transfers get their own destination column instead of reusing `categoryId`. The UPDATE only
 * touches TRANSFER rows that have not been moved yet, so running it twice is harmless.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `toWalletId` TEXT")
        db.execSQL(
            "UPDATE `transactions` SET `toWalletId` = `categoryId`, `categoryId` = '' " +
                "WHERE `type` = 'TRANSFER' AND `toWalletId` IS NULL AND `categoryId` != ''"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_toWalletId` ON `transactions` (`toWalletId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_dateTimestamp` ON `transactions` (`dateTimestamp`)")
    }
}

/**
 * Balances are now computed, so the derived month rows in `wallet_monthly_configs` are reduced to real
 * balance checkpoints. Per wallet the creation-month row is kept, plus any other stored row whose value
 * differs from what the checkpoints compute (see `pruneToCheckpoints`), so no balance shown before the
 * upgrade changes; kept mismatches become visible gaps and are logged under "BalanceMigration".
 * No schema change.
 */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val created = mutableMapOf<String, Long>()
        db.query("SELECT id, creationTimestamp FROM wallets").use { c ->
            while (c.moveToNext()) created[c.getString(0)] = c.getLong(1)
        }
        val stored = mutableListOf<WalletMonthlyConfig>()
        db.query("SELECT walletId, monthYear, initialBalance FROM wallet_monthly_configs").use { c ->
            while (c.moveToNext()) stored += WalletMonthlyConfig(c.getString(0), c.getString(1), c.getDouble(2))
        }
        val nets = mutableListOf<WalletMonthDelta>()
        db.query(WALLET_MONTH_DELTAS_SQL).use { c ->
            while (c.moveToNext()) nets += WalletMonthDelta(c.getString(0), c.getString(1), c.getDouble(2))
        }
        val netsByWallet = groupDeltas(nets)

        var dropped = 0
        var mismatches = 0
        for ((walletId, createdAt) in created) {
            val anchor = YearMonth.from(Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()))
            val result = pruneToCheckpoints(walletId, anchor, stored, netsByWallet[walletId].orEmpty())
            val keptMonths = result.kept.map { it.monthYear }.toSet()
            stored.filter { it.walletId == walletId && it.monthYear !in keptMonths }.forEach {
                db.execSQL("DELETE FROM wallet_monthly_configs WHERE walletId = ? AND monthYear = ?", arrayOf<Any>(it.walletId, it.monthYear))
                dropped++
            }
            result.mismatches.forEach {
                mismatches++
                Log.w("BalanceMigration", "wallet ${it.walletId} ${it.month}: stored ${it.stored} but computed ${it.computed}; kept as checkpoint")
            }
        }
        Log.i("BalanceMigration", "wallets=${created.size} rowsBefore=${stored.size} dropped=$dropped keptMismatches=$mismatches")
    }
}

/** Recurring-transaction suggestions: the rule templates and what was done with each month's occurrence. */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `recurring_rules` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `amount` REAL NOT NULL, `walletId` TEXT NOT NULL, `toWalletId` TEXT, `categoryId` TEXT NOT NULL, `subCategoryId` TEXT, `concept` TEXT NOT NULL, `note` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `startMonth` TEXT NOT NULL, `endDate` TEXT, `paused` INTEGER NOT NULL, PRIMARY KEY(`id`))
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_walletId` ON `recurring_rules` (`walletId`)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `recurring_occurrences` (`ruleId` TEXT NOT NULL, `monthYear` TEXT NOT NULL, `status` TEXT NOT NULL, `transactionId` TEXT, PRIMARY KEY(`ruleId`, `monthYear`))
        """)
    }
}

/**
 * Drops the pre-pots savings tables (their rows cannot be converted; the count is logged under
 * "LegacySavings") and renames `transactions.savingGoalId` to `savingPotId` by rebuilding the table
 * (SQLite on minSdk 26 cannot rename a column in place): copy every row, swap, recreate the indices.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        var legacyRows = 0
        for (table in listOf("saving_goals", "saving_categories", "saving_category_budgets", "monthly_saving_targets")) {
            db.query("SELECT COUNT(*) FROM `$table`").use { c -> if (c.moveToFirst()) legacyRows += c.getInt(0) }
            db.execSQL("DROP TABLE IF EXISTS `$table`")
        }
        Log.i("LegacySavings", "dropped $legacyRows legacy savings rows")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `transactions_new` (`id` TEXT NOT NULL, `amount` REAL NOT NULL, `note` TEXT NOT NULL, `dateTimestamp` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `walletId` TEXT NOT NULL, `type` TEXT NOT NULL, `personId` TEXT, `monthYear` TEXT NOT NULL, `concept` TEXT NOT NULL, `subCategoryId` TEXT, `savingPotId` TEXT, `toWalletId` TEXT, PRIMARY KEY(`id`))
        """)
        db.execSQL(
            "INSERT INTO `transactions_new` (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingPotId, toWalletId) " +
                "SELECT id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId, toWalletId FROM `transactions`"
        )
        db.execSQL("DROP TABLE `transactions`")
        db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")
        for (column in listOf("monthYear", "walletId", "categoryId", "subCategoryId", "personId", "savingPotId", "toWalletId", "dateTimestamp")) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_$column` ON `transactions` (`$column`)")
        }
    }
}

/**
 * Budgets now live only on subcategories (a category's budget is the sum of its subcategories'). A category budget
 * of a month in which none of the category's subcategories has one becomes the budget of its "General" subcategory,
 * which is exactly what the sum rule used to show; every other category budget was already ignored. The table stays
 * (empty) and percentage budgets keep their computed amount but lose the percentage.
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT OR REPLACE INTO `subcategory_budgets` (`subCategoryId`, `monthYear`, `budgetAmount`, `percentage`) " +
                "SELECT s.`id`, cb.`monthYear`, cb.`budgetAmount`, NULL FROM `category_budgets` cb " +
                "JOIN `subcategories` s ON s.`categoryId` = cb.`categoryId` AND s.`name` = 'General' " +
                "WHERE cb.`budgetAmount` > 0 AND NOT EXISTS (" +
                "SELECT 1 FROM `subcategory_budgets` sb JOIN `subcategories` s2 ON s2.`id` = sb.`subCategoryId` " +
                "WHERE s2.`categoryId` = cb.`categoryId` AND sb.`monthYear` = cb.`monthYear` AND sb.`budgetAmount` > 0)"
        )
        db.execSQL("DELETE FROM `category_budgets`")
        db.execSQL("UPDATE `subcategory_budgets` SET `percentage` = NULL")
    }
}

/** Wallets can be archived: hidden from the places where money is moved, with their history kept. */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `wallets` ADD COLUMN `archived` INTEGER NOT NULL DEFAULT 0")
    }
}

val ALL_MIGRATIONS = arrayOf(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18)
