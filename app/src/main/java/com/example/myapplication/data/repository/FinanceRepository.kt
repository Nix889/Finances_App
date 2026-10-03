package com.example.myapplication.data.repository

/** The whole data layer; see `Repositories.kt` for the feature-sized interfaces it is made of. */
interface FinanceRepository :
    MonthRepository,
    WalletRepository,
    TransactionRepository,
    CatalogRepository,
    SavingsRepository,
    RecurringRepository,
    BackupRepository,
    StatsRepository
