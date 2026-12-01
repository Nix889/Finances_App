# Developer Map: Where is Everything?

Use this map to find the specific files that control the features you want to modify.

## 1. Feature-to-File Index

| Feature | UI Screen (Compose) | Logic (ViewModel / Repository) |
| :--- | :--- | :--- |
| **Home Dashboard** | `ui/screen/HomeScreen.kt` (two columns when wide via `ui/components/Adaptive.kt`; hero, strip, alerts, quick add, savings, wallet carousel, recent) | `HomeViewModel` (state = `HomeReport` from `data/home/HomeReport.kt`; `reserveSuggested`, budget prompt via `domain/BudgetRollover.kt`) |
| **Transactions List** | `ui/screen/TransactionListScreen.kt`, `ui/screen/TransactionFilterSheet.kt` | `TransactionsViewModel` (`monthlyData`, `deleteTransaction`) |
| **Adding Transactions** | `ui/screen/TransactionEntryScreen.kt` (create, batch and edit; routes in `ui/navigation/Screen.kt`), form in `ui/screen/TransactionFormContent.kt`, keypad in `ui/components/NumericKeypad.kt` | `TransactionsViewModel#addTransactions` (batch), `updateTransaction`, `deleteTransaction` (all emit undo events), `recentCategoryIds` |
| **Transfers** | Transaction entry (TRANSFER type, `toWalletId`) | `TransactionsViewModel#addTransactions` -> `domain/RecordTransactions.kt` |
| **Recurring (suggestions)** | `ui/screen/RecurringScreen.kt` (route `recurring?fromTransaction=`; Due card on Home; "Make recurring" in the transaction long-press menu) | `RecurringViewModel`, `HomeViewModel#addDue/skipDue` -> `domain/Recurring.kt` (`ConfirmRecurring`, `ManageRecurring`, `RecurringSession`), pure rules in `data/recurring/RecurringMath.kt` |
| **Loans & Debts** | `ui/screen/LoanManagementScreen.kt` | `LoansViewModel` (`addPerson`, `deletePerson` - refuses while a balance is open, `allLoanTransactions`); balance rule `personLoanBalance` in `data/stats/StatsCalculators.kt` |
| **Statistics & Charts** | `ui/screen/StatisticsScreen.kt` (period chips, stepper, tabs), `ui/screen/StatisticsTabs.kt` (Overview, Spending, Budgets, Trends), `ui/components/charts/Charts.kt` (Vico wrappers), drill-down `ui/screen/PeriodTransactionsScreen.kt` | `StatisticsViewModel` (state = `StatisticsReport` from `data/stats/StatisticsReport.kt`), `PeriodTransactionsViewModel`; presets in `data/stats/PeriodPreset.kt`, budgets in `data/stats/BudgetForPeriod.kt` |
| **Balance history (checkpoints, untracked differences)** | `ui/screen/WalletHistoryScreen.kt` (route `wallet_history/{walletId}`); entry presets in `ui/screen/TransactionEntryScreen.kt` | `WalletHistoryViewModel` -> `domain/ManageBalanceHistory.kt`, `domain/BalanceSession`, pure logic in `data/balance/BalanceTimeline.kt` |
| **Wallets Management** | `ui/screen/WalletManagementScreen.kt` | `WalletsViewModel` (`addWallet`, `updateWallet`, `deleteWallet`) + `domain/UpdateWallet.kt` |
| **Categories, Subcategories & Budgets** | `ui/screen/CategoryManagementScreen.kt` | `CategoriesViewModel` (`updateCategoryBudget`, `addSubcategory`, `updateSubcategoryBudget`) |
| **Monthly budget carry-over offer** | `ui/components/BudgetDialogs.kt` (`BudgetRolloverDialog`, `BudgetAmountDialog`) | `HomeViewModel` (`checkMonthlyBudgetConfirmation`, `applyRollover`, `dismissRollover`) -> `domain/BudgetRollover.kt` |
| **Setup Wizard** (2 steps: wallets, categories) | `ui/screen/SetupWizardScreen.kt` | `WalletsViewModel#seedInitialData` |
| **Savings (pots)** | `ui/screen/SavingsScreen.kt`, pot controls in `ui/screen/TransactionFormContent.kt` (`PotLinkSection`) | `SavingsViewModel` (`savePot`, `allocateToPot`, `withdrawFromPot`, `archivePot`, `applySuggestions`, `plannedSavings`) via `domain/PotActions.kt`; rules in `data/savings/SavingsMath.kt` |
| **Settings** | `ui/screen/SettingsScreen.kt` | `SettingsViewModel`, `data/settings/*` |
| **Backup / export / import** | `ui/screen/SettingsScreen.kt` (Data section), `ui/screen/BackupUi.kt` (Backups section, restore dialog), `ui/components/BackupExport.kt`, `SetupWizardScreen.kt` (restore on first run) | `data/backup/BackupBundle.kt`, `BackupIntegrity.kt`, `SafetyBackups.kt`, `AutoBackupFiles.kt`, `BackupStore.kt`, `util/DeviceBackupFolder.kt`, `BackupViewModel` -> `domain/BackupService.kt` (`createBackupJson`, `createCsv`, `restore`) and `domain/AutoBackup.kt` |
| **App lock** | `ui/screen/LockScreens.kt`, `ui/screen/PatternLockScreen.kt`, `MainActivity.kt` | `domain/AppLock.kt` (rules), `util/AndroidLockManager.kt`, `util/PatternSecurity.kt`, `util/BiometricAuth.kt`, `util/ScreenLockGuard.kt` (picker grace) |

---

## 1b. Wiring (who owns what)
- `app/FinanceApp.kt` (declared in the manifest) builds Room and an `app/AppContainer.kt` once per process; `MainActivity` reads it from the Application.
- `domain/`: `AppEvents` (snackbar/undo bus), `AppScope` (work that must outlive a screen), `MonthSession` (selected month + `monthlyData`), `SavingsSession` (pots, balances, reserved, planned), and the use cases `RecordTransactions`, `UpdateWallet`, `BudgetRollover`, `PotActions`, `BackupService`.
- `ui/viewmodel/`: one thin ViewModel per feature, created per navigation destination by `app/AppViewModelFactory.kt`. **Writes and Undo run on `AppScope`, never `viewModelScope`.**
- `data/repository/Repositories.kt`: narrow interfaces (`MonthRepository`, `WalletRepository`, `TransactionRepository`, `CatalogRepository`, `SavingsRepository`, `BackupRepository`, `StatsRepository`); `FinanceRepository` extends them all.
- Tests for this layer: `app/src/test/.../domain/*` with fakes in `app/src/test/.../fakes/Fakes.kt`.

---

## 2. Shared Utilities
These files provide "helper" functions used across the whole app:
- **Currency Formatting**: `util/CurrencyFormat.kt` — Controls how money amounts look (e.g., "$1,000.00").
- **Currency**: `util/CurrencyFormat.kt` (`CurrencyConfig`, `formatCurrency`, `PRIVACY_MASK`).
- **Debug SQL counter**: `util/DbStats.kt` (`adb logcat -s DbStats`).
- **Entry defaults**: `util/EntryDefaults.kt` - last-used wallet/type for new transactions.
- **Balances**: `data/balance/WalletBalances.kt` - checkpoints, computed openings, gaps and the migration/backup pruning; no chain, no writes on read.
- **Expression Evaluator**: `util/MathEvaluator.kt` parses `+ - * /` for the keypad; `ui/components/NumericKeypad.kt` is its UI.
- **Category Icons**: `util/CategoryIcons.kt` maps icon names to vector icons.
- **App Reset**: `util/AppReset.kt` does the full local wipe (used only by Settings > "Erase all data").
- **Money Math**: `util/Money.kt` — Contains the `.round()` extension used for all math.
- **Amount input**: `util/AmountParser.kt` (`parseAmountOrNull`, `formatAmountInput`) is the single rule for typed amounts (accepts `12.5` and `12,5`; junk returns null so Save stays disabled). Never use `toDoubleOrNull()` on an amount field.
- **Colours from hex**: `util/ColorUtils.kt` (`colorFromHex`, `parseHexColorOrNull`); never call `android.graphics.Color.parseColor` on stored data.
- **Shared UI Parts**: `ui/components/SharedComponents.kt` — Reusable buttons, cards, and headers.
- **Navigation**: `ui/navigation/Screen.kt` — Defines the "routes" between different screens (`Screen.Savings`, `Screen.Statistics` with an optional `tab`).
- **Screen lock guard**: `util/ScreenLockGuard.kt` - arm it before launching a system file picker so the visit gets a grace period before auto-lock.

---

## 3. Data Storage (The "Brain")
- **Database Definition**: `data/local/AppDatabase.kt` (version 16, schemas exported to `app/schemas/`)
- **Migrations**: `data/local/Migrations.kt`. Add a new `Migration` and append it to `ALL_MIGRATIONS` on every schema bump.
- **Models**: `data/model/*.kt` (`MonthlyData.kt` holds the derived-balance logic).
- **Statistics rules**: `data/stats/Period.kt`, `StatRow.kt`, `StatsCalculators.kt` (see `docs/App_Architecture.md` section 8); SQL aggregates `getStatRows` / `getTopConcepts` in `FinanceDao.kt`.
- **Legacy transfers**: `data/backup/LegacyTransfers.kt` converts pre-v13 transfers (destination in `categoryId`) on restore/import.
- **Legacy JSON import**: `data/repository/MigratingFinanceRepository.kt` wraps `RoomFinanceRepository` and does the one-time import of old JSON files.
- **Tests**: unit - `MoneyTest`, `MonthlyDataTest`, `PatternSecurityTest`, `MathEvaluatorTest`, `AmountParserTest`, `ColorUtilsTest`, `HomeReportTest`, `HomeViewModelTest`, `PeriodPresetTest`, `BudgetForPeriodTest`, `StatisticsReportTest`, `StatisticsViewModelTest`, `BalanceTimelineTest`, `WalletBalancesTest`, `WalletBalancesDifferentialTest`, `PruneToCheckpointsTest`, `PeriodTest`, `StatRowTest`, `StatsCalculatorsTest`, `LegacyTransfersTest`, `TransactionDraftTest`, `BackupCodecTest`, `CurrencyConfigTest`, `SavingsMathTest`, `PotLinkTest`, `RecurringMathTest`, `RecurringTest`, `AdaptiveTest`, `BackupAndSessionsTest` (restore, safety copy), `AutoBackupTest`, `AppLockTest`, `BackupIntegrityTest`, `SafetyBackupsTest`, `LoansViewModelTest`, `ScreenLockGuardTest`, `UpdateWalletTest`; instrumented (`app/src/androidTest`, need a device/emulator) - `RoomFinanceRepositoryTest` (in-memory Room), `SettingsRepositoryTest`, `SavingsRepositoryTest`, `MigrationTest`, `SavingsScreenTest`, `TransactionEntryScreenTest` (Compose, incl. focus, keypad size, landscape rail), `CategoryDeleteTest`, `RecurringOccurrenceTest`. Run these on an emulator only: they uninstall the app afterwards, which wipes a phone's data.
- **SQL Queries**: `data/local/FinanceDao.kt` — Where the raw database commands live.
- **Repository Implementation**: `data/repository/RoomFinanceRepository.kt` — Orchestrates how data is saved (including the "seed/roll forward" logic).
