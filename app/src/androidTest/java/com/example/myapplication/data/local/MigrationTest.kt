package com.example.myapplication.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrate11To12_keepsOldSavingsAndAddsPots() {
        helper.createDatabase(dbName, 11).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance) VALUES ('w1', 'Cash', '#fff', 'Wallet', 0, 0.0)")
            execSQL("INSERT INTO saving_goals (id, name, targetAmount, currentAmount, deadline, savingCategoryId) VALUES ('g1', 'Trip', 500.0, 50.0, NULL, NULL)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId) VALUES ('t1', 10.0, '', 0, 'c', 'w1', 'EXPENSE', NULL, '2026-01', '', NULL, 'g1')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 12, true, MIGRATION_11_12)

        db.query("SELECT isSavings FROM wallets WHERE id = 'w1'").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
        // Old savings data is untouched until the user chooses "start fresh".
        db.query("SELECT COUNT(*) FROM saving_goals").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT savingGoalId FROM transactions WHERE id = 't1'").use { it.moveToFirst(); assertEquals("g1", it.getString(0)) }
        // New tables exist and are empty.
        db.query("SELECT COUNT(*) FROM saving_pots").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM saving_entries").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun migrate12To13_movesTransferDestinationOutOfCategoryId() {
        helper.createDatabase(dbName, 12).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('A', 'A', '#fff', 'Wallet', 0, 0.0, 0)")
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('B', 'B', '#fff', 'Wallet', 0, 0.0, 0)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId) VALUES ('tr', 40.0, '', 0, 'B', 'A', 'TRANSFER', NULL, '2026-01', 'Transfer', NULL, NULL)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId) VALUES ('ex', 10.0, '', 0, 'food', 'A', 'EXPENSE', NULL, '2026-01', '', NULL, NULL)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId) VALUES ('ln', 5.0, '', 0, '', 'A', 'LOAN_GIVEN', 'p', '2026-01', '', NULL, NULL)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 13, true, MIGRATION_12_13)

        db.query("SELECT categoryId, toWalletId FROM transactions WHERE id = 'tr'").use {
            it.moveToFirst()
            assertEquals("", it.getString(0))
            assertEquals("B", it.getString(1))
        }
        // Non-transfers keep their category and get no destination.
        db.query("SELECT categoryId, toWalletId FROM transactions WHERE id = 'ex'").use {
            it.moveToFirst()
            assertEquals("food", it.getString(0))
            assertEquals(true, it.isNull(1))
        }
        db.query("SELECT toWalletId FROM transactions WHERE id = 'ln'").use {
            it.moveToFirst()
            assertEquals(true, it.isNull(0))
        }
        // Re-running the data step is harmless: the transfer is already moved.
        db.execSQL(
            "UPDATE `transactions` SET `toWalletId` = `categoryId`, `categoryId` = '' " +
                "WHERE `type` = 'TRANSFER' AND `toWalletId` IS NULL AND `categoryId` != ''"
        )
        db.query("SELECT toWalletId FROM transactions WHERE id = 'tr'").use {
            it.moveToFirst()
            assertEquals("B", it.getString(0))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name IN ('index_transactions_toWalletId', 'index_transactions_dateTimestamp')").use {
            assertEquals(2, it.count)
        }
    }

    @Test
    fun migrate13To14_reducesDerivedRowsToCheckpointsWithoutChangingAnyBalance() {
        // Created 2026-01-15 (local), so January is the anchor month.
        val created = java.time.LocalDate.of(2026, 1, 15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        helper.createDatabase(dbName, 13).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('A', 'A', '#fff', 'Wallet', $created, 0.0, 0)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId, toWalletId) VALUES ('t1', 100.0, '', $created, 'c', 'A', 'INCOME', NULL, '2026-01', '', NULL, NULL, NULL)")
            // Consistent derived chain, then a March row the history cannot explain (900 instead of 600).
            execSQL("INSERT INTO wallet_monthly_configs (walletId, monthYear, initialBalance) VALUES ('A', '2026-01', 500.0)")
            execSQL("INSERT INTO wallet_monthly_configs (walletId, monthYear, initialBalance) VALUES ('A', '2026-02', 600.0)")
            execSQL("INSERT INTO wallet_monthly_configs (walletId, monthYear, initialBalance) VALUES ('A', '2026-03', 900.0)")
            execSQL("INSERT INTO wallet_monthly_configs (walletId, monthYear, initialBalance) VALUES ('A', '2026-04', 900.0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 14, true, MIGRATION_13_14)

        val kept = mutableMapOf<String, Double>()
        db.query("SELECT monthYear, initialBalance FROM wallet_monthly_configs WHERE walletId = 'A' ORDER BY monthYear").use {
            while (it.moveToNext()) kept[it.getString(0)] = it.getDouble(1)
        }
        // Anchor kept, consistent February dropped, unexplained March kept, April (explained by March) dropped.
        assertEquals(mapOf("2026-01" to 500.0, "2026-03" to 900.0), kept)
    }

    @Test
    fun migrate15To16_dropsLegacySavingsAndKeepsEveryTransactionWithItsPotLink() {
        helper.createDatabase(dbName, 15).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('A', 'A', '#fff', 'Wallet', 0, 0.0, 0)")
            execSQL("INSERT INTO saving_goals (id, name, targetAmount, currentAmount, deadline, savingCategoryId) VALUES ('g1', 'Old', 100.0, 0.0, NULL, NULL)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId, toWalletId) VALUES ('t1', 10.0, 'n', 5, 'c', 'A', 'EXPENSE', NULL, '2026-01', 'x', 's', 'pot1', NULL)")
            execSQL("INSERT INTO transactions (id, amount, note, dateTimestamp, categoryId, walletId, type, personId, monthYear, concept, subCategoryId, savingGoalId, toWalletId) VALUES ('t2', 20.0, '', 6, '', 'A', 'TRANSFER', NULL, '2026-01', '', NULL, NULL, 'B')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 16, true, MIGRATION_15_16)

        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name IN ('saving_goals', 'saving_categories', 'saving_category_budgets', 'monthly_saving_targets')")
            .use { assertEquals(0, it.count) }
        db.query("SELECT id, amount, savingPotId, toWalletId, concept FROM transactions ORDER BY id").use {
            assertEquals(2, it.count)
            it.moveToFirst()
            assertEquals("t1", it.getString(0)); assertEquals(10.0, it.getDouble(1), 0.0); assertEquals("pot1", it.getString(2)); assertEquals("x", it.getString(4))
            it.moveToNext()
            assertEquals("t2", it.getString(0)); assertEquals("B", it.getString(3))
        }
    }

    @Test
    fun migrate16To17_movesCategoryBudgetsToGeneralOnlyWhereNoSubcategoryHadOne() {
        helper.createDatabase(dbName, 16).apply {
            execSQL("INSERT INTO categories (id, name, iconName, colorHex, type) VALUES ('food', 'Food', 'x', '#fff', 'EXPENSE')")
            execSQL("INSERT INTO subcategories (id, categoryId, name, iconName) VALUES ('food-general', 'food', 'General', NULL)")
            execSQL("INSERT INTO subcategories (id, categoryId, name, iconName) VALUES ('food-lunch', 'food', 'Lunch', NULL)")
            // March: the category budget is all there is. April: a subcategory budget exists, so the category one was ignored.
            execSQL("INSERT INTO category_budgets (categoryId, monthYear, budgetAmount) VALUES ('food', '2026-03', 300.0)")
            execSQL("INSERT INTO category_budgets (categoryId, monthYear, budgetAmount) VALUES ('food', '2026-04', 999.0)")
            execSQL("INSERT INTO subcategory_budgets (subCategoryId, monthYear, budgetAmount, percentage) VALUES ('food-lunch', '2026-04', 120.0, 40.0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 17, true, MIGRATION_16_17)

        val budgets = mutableMapOf<Pair<String, String>, Pair<Double, Boolean>>()
        db.query("SELECT subCategoryId, monthYear, budgetAmount, percentage FROM subcategory_budgets").use {
            while (it.moveToNext()) budgets[it.getString(0) to it.getString(1)] = it.getDouble(2) to it.isNull(3)
        }
        assertEquals(
            mapOf(
                ("food-general" to "2026-03") to (300.0 to true),
                ("food-lunch" to "2026-04") to (120.0 to true)
            ),
            budgets
        )
        db.query("SELECT COUNT(*) FROM category_budgets").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun migrate17To18_addsTheArchivedFlagOffForEveryWallet() {
        helper.createDatabase(dbName, 17).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('A', 'A', '#fff', 'Wallet', 0, 0.0, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 18, true, MIGRATION_17_18)

        db.query("SELECT archived FROM wallets WHERE id = 'A'").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun migrate14To15_addsEmptyRecurringTablesAndKeepsExistingData() {
        helper.createDatabase(dbName, 14).apply {
            execSQL("INSERT INTO wallets (id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings) VALUES ('A', 'A', '#fff', 'Wallet', 0, 0.0, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 15, true, MIGRATION_14_15)

        db.query("SELECT COUNT(*) FROM wallets").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM recurring_rules").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM recurring_occurrences").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.execSQL("INSERT INTO recurring_rules (id, type, amount, walletId, toWalletId, categoryId, subCategoryId, concept, note, dayOfMonth, startMonth, endDate, paused) VALUES ('r', 'EXPENSE', 10.0, 'A', NULL, 'c', NULL, 'Rent', '', 1, '2026-01', NULL, 0)")
        db.execSQL("INSERT INTO recurring_occurrences (ruleId, monthYear, status, transactionId) VALUES ('r', '2026-01', 'SKIPPED', NULL)")
    }
}
