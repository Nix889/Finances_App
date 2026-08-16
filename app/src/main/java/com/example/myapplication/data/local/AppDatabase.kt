package com.example.myapplication.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.myapplication.data.model.*

@Database(
    entities = [
        Wallet::class,
        WalletMonthlyConfig::class,
        com.example.myapplication.data.model.Transaction::class,
        Category::class,
        Person::class,
        SavingGoal::class,
        CategoryBudget::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao
}
