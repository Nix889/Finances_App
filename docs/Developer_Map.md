# Developer Map: Where is Everything?

Use this map to find the specific files that control the features you want to modify.

## 1. Feature-to-File Index

| Feature | UI Screen (Compose) | Logic (ViewModel / Repository) |
| :--- | :--- | :--- |
| **Home Dashboard** | `ui/screen/HomeScreen.kt` | `FinanceViewModel#monthlyData` |
| **Transactions List** | `ui/screen/TransactionListScreen.kt`, `ui/screen/TransactionFilterSheet.kt` | `FinanceViewModel#getTransactionsForRange` |
| **Adding Transactions** | `ui/screen/TransactionEntryScreen.kt` (create, batch and edit; routes in `ui/navigation/Screen.kt`), form in `ui/screen/TransactionFormContent.kt`, keypad in `ui/components/NumericKeypad.kt` | `FinanceViewModel#addTransactions` (batch), `updateTransaction`, `deleteTransaction` (all emit undo events), `recentCategoryIds` |
| **Transfers** | Transaction entry (TRANSFER type) | `FinanceViewModel#addTransfer` |
| **Loans & Debts** | `ui/screen/LoanManagementScreen.kt` | `FinanceViewModel#addPerson`, `deletePerson` |
| **Statistics & Charts** | `ui/screen/StatisticsScreen.kt` | `FinanceViewModel#monthlyData` |
| **Wallets Management** | `ui/screen/WalletManagementScreen.kt` | `FinanceViewModel#addWallet`, `deleteWallet` |
| **Categories, Subcategories & Budgets** | `ui/screen/CategoryManagementScreen.kt` | `FinanceViewModel#updateCategoryBudget`, `addSubcategory`, `updateSubcategoryBudget` |
| **Savings (categories, goals, targets)** | `ui/screen/SavingGoalsScreen.kt` (route `saving_goals`) | `FinanceViewModel#addSavingCategory`, `addSavingGoal`, `updateSavingCategoryBudget`, `updateMonthlySavingTarget` |
| **Monthly budget carry-over prompt** | `ui/components/MonthlyBudgetConfirmationDialog.kt` | `FinanceViewModel#checkMonthlyBudgetConfirmation`, `confirmMonthlyBudget` |
| **Setup Wizard** (2 steps: wallets, categories) | `ui/screen/SetupWizardScreen.kt` | `FinanceViewModel#seedInitialData` |
| **Savings (pots)** | `ui/screen/SavingGoalsScreen.kt`, `ui/screen/SavingsRedesignIntro.kt`, pot controls in `ui/screen/TransactionFormContent.kt` (`PotLinkSection`) | `FinanceViewModel#savePot`, `allocateToPot`, `withdrawFromPot`, `archivePot`, `applySuggestions`, `plannedSavings`; rules in `data/savings/SavingsMath.kt` |
| **Settings** | `ui/screen/SettingsScreen.kt` | `SettingsViewModel`, `data/settings/*` |
| **Backup / export / import** | `ui/screen/SettingsScreen.kt` (Data section) | `data/backup/BackupBundle.kt`, `FinanceViewModel#createBackupJson`, `createCsv`, `restoreFromText` |
| **App lock** | `ui/screen/PatternLockScreen.kt`, `MainActivity.kt` | `util/PatternSecurity.kt`, `util/BiometricAuth.kt` |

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
- **App Reset**: `util/AppReset.kt` does the full local wipe (used by "Forgot pattern?").
- **Money Math**: `util/Money.kt` — Contains the `.round()` extension used for all math.
- **Amount input**: `util/AmountParser.kt` (`parseAmountOrNull`, `formatAmountInput`) is the single rule for typed amounts (accepts `12.5` and `12,5`; junk returns null so Save stays disabled). Never use `toDoubleOrNull()` on an amount field.
- **Colours from hex**: `util/ColorUtils.kt` (`colorFromHex`, `parseHexColorOrNull`); never call `android.graphics.Color.parseColor` on stored data.
- **Shared UI Parts**: `ui/components/SharedComponents.kt` — Reusable buttons, cards, and headers.
- **Navigation**: `ui/navigation/Screen.kt` — Defines the "routes" between different screens.

---

## 3. Data Storage (The "Brain")
- **Database Definition**: `data/local/AppDatabase.kt` (version 14, schemas exported to `app/schemas/`)
- **Migrations**: `data/local/Migrations.kt`. Add a new `Migration` and append it to `ALL_MIGRATIONS` on every schema bump.
- **Models**: `data/model/*.kt` (`MonthlyData.kt` holds the derived-balance logic).
- **Statistics rules**: `data/stats/Period.kt`, `StatRow.kt`, `StatsCalculators.kt` (see `docs/App_Architecture.md` section 8); SQL aggregates `getStatRows` / `getTopConcepts` in `FinanceDao.kt`.
- **Legacy transfers**: `data/backup/LegacyTransfers.kt` converts pre-v13 transfers (destination in `categoryId`) on restore/import.
- **Legacy JSON import**: `data/repository/MigratingFinanceRepository.kt` wraps `RoomFinanceRepository` and does the one-time import of old JSON files.
- **Tests**: unit - `MoneyTest`, `MonthlyDataTest`, `PatternSecurityTest`, `MathEvaluatorTest`, `AmountParserTest`, `ColorUtilsTest`, `WalletBalancesTest`, `WalletBalancesDifferentialTest`, `PruneToCheckpointsTest`, `WalletBalancesTest`, `WalletBalancesDifferentialTest`, `PruneToCheckpointsTest`, `PeriodTest`, `StatRowTest`, `StatsCalculatorsTest`, `LegacyTransfersTest`, `TransactionDraftTest`, `BackupCodecTest`, `CurrencyConfigTest`, `SavingsMathTest`, `PotLinkTest`; instrumented (`app/src/androidTest`, need a device/emulator) - `RoomFinanceRepositoryTest` (in-memory Room), `SettingsRepositoryTest`, `SavingsRepositoryTest`, `MigrationTest`, `SavingsScreenTest`, `TransactionEntryScreenTest` (Compose, incl. focus, keypad size, landscape rail).
- **SQL Queries**: `data/local/FinanceDao.kt` — Where the raw database commands live.
- **Repository Implementation**: `data/repository/RoomFinanceRepository.kt` — Orchestrates how data is saved (including the "seed/roll forward" logic).
