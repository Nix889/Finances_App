# App Architecture Guide: The "Blueprint"

This document explains how the app is built and how its different parts communicate. It is designed to help you understand the "logic flow" so you can guide modifications without breaking core functionality.

## 1. The Three-Layer Cake
The app follows a standard Android architectural pattern:

| Layer | Responsibility | Key Files |
| :--- | :--- | :--- |
| **UI (Compose)** | What the user sees and clicks. | `ui/screen/*.kt`, `MainActivity.kt` |
| **Logic (ViewModel)** | Processes user actions and prepares data. | `ui/viewmodel/FinanceViewModel.kt` |
| **Data (Repository & Room)** | Saves and retrieves data from the database. | `data/repository/*.kt`, `data/local/*.kt` |

---

## 2. The "Temporal" Data Model (Crucial!)
Unlike a simple list of transactions, this app organizes data **by month**.

### How it works:
1.  **Monthly Context**: Most screens only show data for a specific "Month-Year" (e.g., "2024-09").
2.  **The Seed Process**: When you navigate to a new month, the app runs `ensureMonthSeeded`. This "carries forward" the closing balance of the previous month to become the starting balance of the new month.
3.  **Balance Calculation**: Balances are **derived**. The app takes a starting "Initial Balance" for that month and adds/subtracts all transactions within that same month.

> [!IMPORTANT]
> Because balances are carried forward, changing a transaction in an *old* month will eventually require a "re-sync" of the initial balances for all subsequent months.

### Data entities (Room schema v11)
`Wallet`, `WalletMonthlyConfig`, `Transaction`, `Category`, `Subcategory` (FK to Category, cascade delete), `Person`, `SavingGoal`, `SavingCategory`, `CategoryBudget`, `SubcategoryBudget`, `SavingCategoryBudget`, `MonthlySavingTarget`.

- **Transaction types**: `INCOME`, `EXPENSE`, `TRANSFER`, `LOAN_GIVEN`, `LOAN_TAKEN`, `ADJUSTMENT` (adds to balance like income).
- **Transactions** carry optional `subCategoryId`, `savingGoalId`, `personId` and a `concept`; indexed on `monthYear`, `walletId`, `categoryId`, `subCategoryId`, `personId`, `savingGoalId`.
- **Budgets are per month**: category, subcategory (optionally as a percentage) and saving-category budgets, plus monthly saving-goal targets. On a new month the user is asked (`MonthlyBudgetConfirmationDialog`) whether to copy budgets from the previous month (`copyBudgetsFromPreviousMonth`).
- **Savings** are organised as `SavingCategory` -> `SavingGoal`, with their own budgets and targets (the "Savings rebuild").
- **Writes are targeted**: ViewModel mutators call single-entity repository/DAO methods inside `db.withTransaction`. Do not reintroduce the old "snapshot -> wipe month -> reinsert" pattern (it caused lost updates).
- **Migrations**: explicit `Migration`s 4->5 ... 10->11 in `Migrations.kt` (`ALL_MIGRATIONS`); schema JSONs live in `app/schemas/`. `fallbackToDestructiveMigration()` is not used.
- **`reconcileGeneralSubcategories()`** runs when a month is seeded, to keep the default "General" subcategories consistent.

---

## 3. State Management (StateFlow)
The app uses `StateFlow` to ensure the UI is always up-to-date.
- The **ViewModel** exposes a `monthlyData` flow.
- The **UI Screens** "collect" this flow.
- **Automatic Updates**: If a transaction is added to the database, the flow automatically emits the new data, and the screen refreshes instantly without needing a manual "reload" button.

---

## 4. Key Logic Concepts
- **Rounding**: All financial calculations MUST use the `.round()` extension (found in `Money.kt`). This prevents floating-point errors (e.g., getting `10.0000000004` instead of `10.00`).
- **Privacy Mode**: Controlled via `LocalPrivacyMode`. When enabled, it masks amounts (e.g., `$1,200` becomes `••••`) in the UI, but doesn't change the underlying data.
- **Math input**: the transaction keypad (`ui/components/NumericKeypad.kt`) accepts expressions (`+ - * /`) evaluated by `util/MathEvaluator.kt`; a malformed expression falls back to the plain number or 0.
- **Security Flag**: The app uses `FLAG_SECURE` in `MainActivity`, which prevents the Android system from taking screenshots or showing the app's content in the "Recents" screen.

---

## 5. Transaction Entry Flow
Adding (single or batch), editing and duplicating share one screen, `TransactionEntryScreen`, which hosts one `TransactionFormContent` per draft in a `HorizontalPager`.

- **Routes** (`Screen.TransactionEntry`): `transaction_entry` creates; `...?transactionId={id}` edits (`edit(id)`); `...?duplicateId={id}` creates a copy dated now (`duplicate(id)`). The list opens edit on tap and duplicate from its long-press menu.
- **Layout (narrow portrait)**: pinned app bar -> collapsing batch strip (create mode; hides on scroll down, returns on scroll up) -> pager of forms -> docked keypad (full width or 82% left/right, see Settings) -> action bar (hidden while the keypad is open).
- **Layout (rail)**: used when height < 480dp (landscape phone) or width >= 600dp (tablet). A form pane (fields only) plus a 320dp rail on the side chosen in Settings; the rail holds batch navigation, `AmountDisplay`, the validation hint, Confirm and - when opened - the keypad. Tablets (tall) keep the keypad permanently open; short landscape screens open it by tapping the amount.
- **Amount visibility rule**: each form pins its `AmountDisplay` above the scrolling fields, and the keypad is a *sibling of the pager*, never an overlay. Do not turn it back into an overlay.
- **Insets**: the screen root uses a single `windowInsetsPadding(WindowInsets.safeDrawing)`; `MainActivity` declares `adjustResize`. Do not stack `statusBarsPadding`/`navigationBarsPadding`/`imePadding` again. Debug builds show an inset readout.
- **Focus**: tapping the amount calls `openKeypad()` which clears focus and hides the system keyboard; text fields hide the keypad when focused.
- **Keyboards**: amount uses the custom `NumericKeypad` (digits, `+ - x`, `=`, optional *Save & new*, haptic ticks) with `MathEvaluator`; Concept/Note use the system keyboard (`imePadding()` on the screen) and focusing them hides the keypad.
- **Drafts**: `TransactionDraft` holds form state and is persisted across rotation/process death with `TransactionDraftListSaver` (`rememberSaveable`). `TransactionDraft.from(tx)` / `toTransaction(existing, fallbackConcept)` are the only draft <-> `Transaction` conversions. `firstProblem` explains why Save is disabled.
- **Defaults**: `util/EntryDefaults` remembers the last wallet and type for *new* transactions. The form also offers a "Recent" category row (`FinanceViewModel#recentCategoryIds`).
- **Undo**: `FinanceViewModel` emits an `UndoEvent` after add/edit/delete; `MainActivity` shows one app-wide snackbar and runs the undo. Anything that mutates a transaction from the UI should go through the ViewModel methods that emit it.
- **Discard prompt**: only for a batch of 2+ drafts with input.
- **Saving goals**: a transaction can link to a goal (`savingGoalId`); goal progress shown = manual `currentAmount` + net linked transactions (`savedPerGoal()`, `FinanceViewModel#savingGoalContributions`).
- **ADJUSTMENT** transactions open read-only (delete only).

### Balance recalculation rule
Any insert/update/delete of a transaction must recalculate the carry-forward chain of **every wallet it touched before or after the change**, including a transfer's destination wallet. `recalculateChain` starts at the changed month, carries balances forward in memory (`BalanceChain.kt`) and writes only months whose value changed; the wallet creation month keeps its stored opening balance. `data/repository/TransactionImpact.kt` (`recalculationStartMonths`) is the single place that decides this; `RoomFinanceRepository` insert/delete/deleteWallet all use it.

### Dashboard and statistics
- **Home** (`HomeScreen`) shows a `MonthStepper` (`ui/components/SharedComponents.kt`, also used by the transaction list) above the balance card; the month is the shared `FinanceViewModel#currentMonthYear`, so it changes every screen. "Recent transactions" are the first 10 of `monthlyData.transactions`, which `getTransactionsByMonth` returns newest-first (`ORDER BY dateTimestamp DESC`).
- **Statistics** (`StatisticsScreen`) is read-only for budgets: tapping a category/subcategory row opens Categories, where budgets are edited. Rows use `MonthlyData.getCategoryTotalBudget`, the same function behind the Global budget card. In range mode only actuals are shown (budgets and the balance summary are single-month figures).
- Typed amounts go through `util/AmountParser.kt` and stored colours through `util/ColorUtils.kt` (see `docs/Developer_Map.md`).

### Transaction list
Grouped by day (sticky headers with that day's net total, transfers excluded), month selector with arrows, search + a Filters bottom sheet (type, wallet, category, subcategory; badge shows active count), collapsible daily chart, long-press menu (Duplicate / Delete with undo).

See `docs/Transaction_UX_Review.md` for the review and what was implemented or skipped.

## 6. Settings
`data/settings/AppSettings.kt` (+ `SettingsRepository`, backed by its own SharedPreferences file `app_settings`, which a full app reset does **not** clear) holds: keypad size / position / haptics, landscape rail side, auto-lock timeout, biometric toggle, privacy-on-launch, theme mode, dynamic colour and currency. `MainActivity` collects it, applies theme and `CurrencyConfig.set(...)`, and provides it to the tree as `LocalAppSettings` (a *static* CompositionLocal, so a change recomposes everything - which is what a currency/theme change needs). Read settings in composables through `LocalAppSettings.current`; write them through `SettingsViewModel.update { ... }`. `ui/screen/SettingsScreen.kt` is the single scrolling screen (drawer item "Settings").

### Currency
`util/CurrencyFormat.kt` (`CurrencyConfig`): symbol and fraction digits come from `java.util.Currency`, separators from the device locale. Display only - stored amounts are never converted. Use `formatCurrency` / `CurrencyConfig.symbol`; never hard-code `$`.

### Backup and export
`data/backup/BackupBundle.kt`: a table-level snapshot (`BackupBundle`) serialised with Moshi; `FinanceRepository.readBackup/restoreBackup` (restore is one all-or-nothing transaction that replaces everything). The older per-month `MonthlyData` JSON cannot carry savings categories or budgets across months, so it is only accepted on import for compatibility (merged into that month). CSV export (`BackupCodec.toCsv`) is formula-injection safe. Backups are **not encrypted**.

### Change pattern
`MainActivity` runs `PatternLockScreen` twice (stage 1 verify the current pattern with the same lockout counters, stage 2 `correctHash = null` to store a new salted hash).

## 7. Savings (pots)
- **Model** (`data/model/SavingPot.kt`, `SavingEntry.kt`, `Wallet.isSavings`, Room v12): a savings wallet's balance is split into **reserved** (sum of its pots) and **unreserved** (spendable). A pot's balance is the sum of its `SavingEntry` rows (positive = reserved, negative = released/taken); entries linked to a transaction carry `transactionId`.
- **Rules** (`data/savings/SavingsMath.kt`, pure + unit-tested): `potBalances`, `walletReserved`, `outflowGuard`, `proportionalSplit`, `suggestions`, `plannedSavings`, `availableToSave`, `potLinkMode`, `planPotEntries`. Change savings behaviour there first.
- **Transactions**: `Transaction.savingPotId` (column still named `savingGoalId`) holds the chosen pot, or `SPLIT_ACROSS_POTS`. The entry form builds a `PotLinkContext` (`ui/screen/PotLinking.kt`) and the screen turns it into `PotEntryPlan`s; `FinanceViewModel.addTransactions/updateTransaction` pass them to `insertTransactionsWithEntries`, which stores/replaces the linked entries atomically. Deleting a transaction (or wallet) removes its entries; Undo restores both.
- **Wallet guards**: a wallet with active pots cannot be deleted or un-flagged.
- **Legacy**: the old goals/subcategories/allocations tables (`saving_goals`, `saving_categories`, `saving_category_budgets`, `monthly_saving_targets`) still exist but are unused; `SavingsRedesignIntro` offers a backup then `startFreshSavings()` clears them. A future migration can drop them.
- **Backups** are format v2 (`pots`, `entries`); v1 files still restore.
