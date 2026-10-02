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
}
