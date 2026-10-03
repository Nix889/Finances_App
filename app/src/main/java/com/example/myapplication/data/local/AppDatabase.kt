package com.example.myapplication.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.myapplication.data.model.*

@Database(
    entities = [
        Wallet::class,
        WalletMonthlyConfig::class,
        Transaction::class,
        Category::class,
        Subcategory::class,
        Person::class,
        SavingGoal::class,
        CategoryBudget::class,
        SubcategoryBudget::class,
        MonthlySavingTarget::class,
        SavingCategory::class,
        SavingCategoryBudget::class,
        SavingPot::class,
        SavingEntry::class,
        RecurringRule::class,
        RecurringOccurrence::class
    ],
    version = 15,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao
}
