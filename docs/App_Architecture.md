# App Architecture Guide: The "Blueprint"

This document explains how the app is built and how its different parts communicate. It is designed to help you understand the "logic flow" so you can guide modifications without breaking core functionality.

## 1. The Three-Layer Cake
The app follows a standard Android architectural pattern:

| Layer | Responsibility | Key Files |
| :--- | :--- | :--- |
| **UI (Compose)** | What the user sees and clicks. | `ui/screen/*.kt`, `MainActivity.kt` |
| **Logic (ViewModel)** | Processes user actions and prepares data. | `ui/viewmodel/*ViewModel.kt` (thin, per feature) + `domain/` (sessions and use cases) |
| **Data (Repository & Room)** | Saves and retrieves data from the database. | `data/repository/*.kt`, `data/local/*.kt` |

---

## 2. The "Temporal" Data Model (Crucial!)
Unlike a simple list of transactions, this app organizes data **by month**.

### How it works:
1.  **Monthly Context**: Most screens only show data for a specific "Month-Year" (e.g., "2024-09").
2.  **Balance checkpoints**: `wallet_monthly_configs` holds user-asserted *checkpoints* ("at the start of month M this wallet held X"); a wallet's creation balance is its first one. Nothing else is stored.
3.  **Balance Calculation**: Balances are **computed on read** (`data/balance/WalletBalances.kt`): the opening balance of a month is the nearest checkpoint at or before it plus the net of the months in between (before the first checkpoint: derived backward from it). Reading any month, even in the future, writes nothing.

> [!IMPORTANT]
> Editing or deleting a transaction needs no re-sync: only the transaction changes. A later checkpoint pins every balance after it, so entering older history never moves today's balance; if a later checkpoint disagrees with what the history explains, the difference is an *untracked difference* (gap), exposed as `MonthlyData.walletGaps` (UI planned) instead of being hidden.
### Data entities (Room schema v18)
`Wallet`, `WalletMonthlyConfig`, `Transaction`, `Category`, `Subcategory` (FK to Category, cascade delete), `Person`, `CategoryBudget`, `SubcategoryBudget`, `SavingPot`, `SavingEntry` (FK to pot, cascade delete), `RecurringRule`, `RecurringOccurrence`.

- **Transfers** keep their source in `walletId` and their destination in `Transaction.toWalletId` (null for every other type); `categoryId` is `""` for transfers and loans. Before schema v13 the destination lived in `categoryId`; migration 12->13 moved it. Never read a transfer destination from `categoryId`.
- **Transaction types**: `INCOME`, `EXPENSE`, `TRANSFER`, `LOAN_GIVEN`, `LOAN_TAKEN`, `ADJUSTMENT` (adds to balance like income).
- **Transactions** carry optional `subCategoryId`, `savingPotId`, `personId` and a `concept`; indexed on `monthYear`, `dateTimestamp`, `walletId`, `toWalletId`, `categoryId`, `subCategoryId`, `personId`, `savingPotId`.
- **Budgets are per month and per subcategory**: a category's budget is the sum of its subcategories' (the "General" one stands for the category itself); amounts are typed with the calculator keypad (`BudgetAmountDialog`). `category_budgets` is a dead table since schema v17 (kept empty; `MIGRATION_16_17` and `BackupBundle.withCategoryBudgetsFolded` move old category budgets to General), and percentage budgets were dropped. Planned savings come from the pots' monthly rules, not from budget rows. A new month starts without budgets: while it is the real current month and not handled, Home offers last month's budgets in a list (`BudgetRolloverDialog`: keep, change or drop each) through `BudgetRollover.offer/confirm`; nothing is offered when the month already has budgets or the previous one had none. The Budgets tab of Statistics shows an insight (`BudgetInsight`): what was left of the budget or overspent, the real saving (income minus expenses) and what went into pots.
- **Savings** are saving pots on savings wallets (section 7).
- **Writes are targeted**: ViewModel mutators call single-entity repository/DAO methods inside `db.withTransaction`. Do not reintroduce the old "snapshot -> wipe month -> reinsert" pattern (it caused lost updates).
- **Migrations**: explicit `Migration`s 4->5 ... 17->18 in `Migrations.kt` (`ALL_MIGRATIONS`); schema JSONs live in `app/schemas/`. `fallbackToDestructiveMigration()` is not used.
- **`reconcileGeneralSubcategories()`** runs once when `MonthSession` is created, to keep the default "General" subcategories consistent.

---

## 3. State Management (container, sessions, ViewModels)
- **One container per process.** `FinanceApp` (an `Application`, declared in the manifest) builds the Room database once and an `AppContainer` (`app/AppContainer.kt`) that owns the repository, the shared sessions and the use cases. `MainActivity` takes the container from the application, so a rotation no longer rebuilds anything.
- **Shared sessions** (`domain/Sessions.kt`, app-lifetime scope, collection stops 5 s after the last observer): `MonthSession` holds the selected month and its `monthlyData` (the month is global, so Home, Transactions and Statistics always agree) and `SavingsSession` holds pots, entries, balances, reserved money and planned savings. `AppEvents` is the app-wide snackbar/undo bus that `MainApp` collects.
- **Thin ViewModels per feature** (`ui/viewmodel/`: Home, Transactions, Wallets, Categories, Loans, Savings, Statistics, Backup, plus Settings) are created per navigation destination by `AppViewModelFactory`. They expose the sessions' `StateFlow`s and forward user actions.
- **Writes and Undo run on `AppScope`, never on `viewModelScope`.** A destination's ViewModel is cleared when its screen closes, which would cancel a save-then-navigate-back or an Undo run later from the snackbar. `domain/` use cases (`RecordTransactions`, `UpdateWallet`, `BudgetRollover`, `PotActions`, `BackupService`) hold the rules and are unit-tested with small fakes; trivial CRUD is a one-line repository call from the ViewModel.
- **Narrow repositories**: `data/repository/Repositories.kt` splits the data layer into feature interfaces; `FinanceRepository` extends them all and `RoomFinanceRepository` implements it once.
- **Automatic updates**: the sessions collect Room flows, so adding a transaction re-emits `monthlyData` and every screen refreshes without a manual reload.

---
### Dashboard
`HomeViewModel` exposes one `HomeUiState` built off the main thread by the pure `buildHomeReport` (`data/home/HomeReport.kt`) from the month's `MonthlyData`, the savings session, the balance gaps and the loans; `HomeScreen` only renders it.
- **Hero:** for the running month with a budget, *safe to spend today* (`safeToSpend`: remaining budget over the days left, capped by spendable money) with a pace bar; the running month without a budget asks for one and shows spendable money; any other month shows a summary (spent, budget, income, net).
- **Strip:** spendable / reserved / net worth (`netWorth`, loans included, only those dated up to the end of the month on screen, because the wallet balances are those of that month).
- **Loans:** a repayment is the opposite kind (someone pays you back: Borrow; you pay: Lend). `loanPositions` nets each person and gives "owed to you" and "you owe"; a loan from a savings wallet can use a pot, and money received into one can be reserved.
- **Alerts** (at most three, most important first): a category over budget or at 80%, spending ahead of pace, savings suggestions waiting (one-tap *Reserve*, applied as a single batch with Undo through `PotActions`), a goal reached in the last week, and untracked differences. Budget, pace and suggestion alerts exist only for the running month.
- **Below:** quick add (Expense, Income, Transfer, which open the entry screen preset to that type through `transaction_entry?type=`), the savings pots, a carousel with every wallet, and the five latest transactions.

### Statistics
Analysis-only (budgets are edited in Categories). `StatisticsViewModel` keeps the selected `PeriodPreset` (Month, 3M, 6M, 12M, YTD, Year), the tab and the trend category; the *anchor month* is the shared `MonthSession` month, so the stepper agrees with Home and Transactions. `resolvePeriod` turns preset + anchor into a `Period`; one `StatisticsReport` (`buildStatisticsReport`, pure) is built off the main thread from `getStatRows` for the period and the one before it, top concepts, the period's budgets, the categories and the balance timeline. A **Compare** tab (`buildSubcategoryComparison`, `data/stats/SubcategoryComparison.kt`, always the last 6 months up to the one on screen whatever the preset) lists every category and subcategory's spending month by month with the last month against the one before; tap a subcategory for its transactions of that month. Tabs: **Overview** (income, expenses, net, savings rate with change vs the previous period, income-vs-expense columns, biggest movers, adjustment and untracked-difference notes), **Spending** (ranked category bars with percents that add to 100, subcategories, top concepts), **Budgets** (`budgetForPeriod` sums each month's budget with the subcategory-sum rule; month-end pace while the running month is shown), **Trends** (net, savings rate, total balance at each month start, one category over time). Rows and income/expense cards open `PeriodTransactionsScreen` (route `period_transactions?period=<token>&...`), backed by `getTransactionsForPeriod`. Charts are Vico (`ui/components/charts`) with screen-reader summaries and hidden values in privacy mode.

## 4. Key Logic Concepts
- **Rounding**: All financial calculations MUST use the `.round()` extension (found in `Money.kt`). This prevents floating-point errors (e.g., getting `10.0000000004` instead of `10.00`).
- **Privacy Mode**: Controlled via `LocalPrivacyMode`. When enabled it masks wallet and pot balances, net worth, income, loans, transfers, adjustments and every expense above the limit chosen in Settings (default 50, `AppSettings.privacySmallAmount`, rule in `hiddenInPrivacyMode`); budgets, what was spent against them and small expenses stay visible. It doesn't change the underlying data.
- **Archived wallets** (`Wallet.archived`, schema v18): only an empty wallet without active pots can be archived (`UpdateWallet.archive`). It leaves the wallet pickers, the Home carousel and the shortcuts (`MonthlyData.activeWallets`), keeps its history and statistics, and is listed under "Archived" in Wallets, where it can be brought back or deleted.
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
- **Amount rules**: `AmountInput` (`util/MathEvaluator.kt`) refuses keys that would build a wrong expression (operator without a number, second decimal point, more than 2 decimals or 12 digits); `firstProblem` says "Finish the amount" for a trailing operator or a division by zero. The editor loads its transaction by id (`TransactionsViewModel.transactionById`), so it opens from any month.
- **Keyboards**: amount uses the custom `NumericKeypad` (digits, `+ - x`, `=`, optional *Save & new*, haptic ticks) with `MathEvaluator`; Concept/Note use the system keyboard (`imePadding()` on the screen) and focusing them hides the keypad.
- **Drafts**: `TransactionDraft` holds form state and is persisted across rotation/process death with `TransactionDraftListSaver` (`rememberSaveable`). `TransactionDraft.from(tx)` / `toTransaction(existing, fallbackConcept)` are the only draft <-> `Transaction` conversions. `firstProblem` explains why Save is disabled.
- **Defaults**: `util/EntryDefaults` remembers the last wallet and type for *new* transactions. The form also offers a "Recent" category row (`TransactionsViewModel#recentCategoryIds`).
- **Frequent shortcuts**: `domain/QuickPicks` offers up to 8 (type, category, subcategory, wallet) combinations: the pinned ones first (held in the `quick_picks` preferences, not in backups), then the most used in the last 90 days (`FinanceDao#getFrequentCombos`). They appear on Home (tap opens the form preset through `Screen.TransactionEntry.quickPick`) and in the form (tap fills category, subcategory and wallet); hold to pin.
- **Date and time**: the date chip opens the calendar and then a time picker; the time chip edits only the time. A new transaction switches the shared month to the current one, so balances, transfer previews and pot limits are those of today; an edit switches to its transaction's month.
- **Undo**: `domain/RecordTransactions` posts an `UndoEvent` on `AppEvents` after add/edit/delete; `MainApp` shows one app-wide banner for 5 seconds and runs the undo (on `AppScope`, so it works after the screen is closed). A new message replaces the one on screen (`collectLatest`), so Undo always refers to the last action; the banner can be swiped away and sits above whatever controls the screen reports with `bannerStaysAbove()` / `ReserveBannerSide` (`ui/components/BannerLift.kt`: the entry screen's keypad and action bar, or its side rail), or above a floating action button when none is reported. Anything that mutates a transaction from the UI goes through `TransactionsViewModel`, which calls that use case.
- **Discard prompt**: only for a batch of 2+ drafts with input.
- **ADJUSTMENT** transactions open read-only (delete only).

### Balance rule
The wallet balance effect of a transaction is defined once: `signedEffect` in `data/balance/WalletBalances.kt`, mirrored by the SQL in `FinanceDao#getWalletMonthDeltas` (`WALLET_MONTH_DELTAS_SQL`) and `MonthlyData.walletBalances`. Income, loan taken and adjustment add; expense, loan given and the source side of a transfer subtract; a transfer adds to its `toWalletId`. Change all three together. `getMonthlyData` combines the checkpoints with these monthly nets (`openingBalances`, `balanceGaps`), so there is no chain to recalculate.

### Balance history (legacy transactions)
`WalletHistoryScreen` (route `wallet_history/{walletId}`, opened from the wallet card or the Home card) is the one place to manage a wallet's checkpoints. It is built on `BalanceTimeline` (`data/balance/BalanceTimeline.kt`, emitted by `WalletRepository.getBalanceTimeline()` and shared through `BalanceSession`):
- **Add a starting balance for any month** ("on 1 Jan 2025 this wallet held X"), edit one, or remove one (never the last). A checkpoint before the first one cannot change today's balance; a later one can, so the screen first shows the resulting current balance (`checkpointImpact`) and asks to confirm.
- **Enter old transactions** with the regular batch entry screen: the hub opens `transaction_entry?walletId=..&month=..`, which presets the wallet and the date (last day of that month) and keeps the date on "Save & new". Because the later checkpoint pins every balance after it, history entered before it never moves today's balance; the entry form says so when a draft is dated before the wallet's first checkpoint.
- **Untracked differences** (`BalanceGap`) are shown per period: opening, recorded net, what that explains, what the next checkpoint says. "Settle as adjustment" records an `ADJUSTMENT` of the signed gap dated the last instant of the month before the later checkpoint (`planGapSettlement`), which closes the gap and is excluded from income, expense and the savings rate; Undo deletes it. Unsettled gaps also show as a badge on the wallet card, a card on Home and a footnote on Statistics.

On upgrade to schema v14 the old derived month rows were reduced to checkpoints without changing any displayed balance (`MIGRATION_13_14`, log tag `BalanceMigration`); backup format v4 stores checkpoints, and older files are reduced on restore (`BackupBundle.normalized`).

### Dashboard and statistics
- **Home** (`HomeScreen`) shows a `MonthStepper` (`ui/components/SharedComponents.kt`, also used by the transaction list); the month is the shared `MonthSession.currentMonthYear`, so it changes every screen. "Recent transactions" are the first five of `monthlyData.transactions`, which `getTransactionsByMonth` returns newest-first (`ORDER BY dateTimestamp DESC`).
- **Statistics** is read-only for budgets: tapping a category/subcategory row opens Categories, where budgets are edited. Budget figures use `MonthlyData.getCategoryTotalBudget` / `budgetForPeriod`. Another screen can open it on a given tab (`statistics?tab=BUDGETS`, used by the budget alerts).
- Typed amounts go through `util/AmountParser.kt` and stored colours through `util/ColorUtils.kt` (see `docs/Developer_Map.md`).

### Transaction list
Grouped by day (sticky headers with that day's net total, transfers excluded), month selector with arrows, search + a Filters bottom sheet (type, wallet, category, subcategory; badge shows active count), collapsible daily chart, long-press menu (Duplicate / Delete with undo).

The original UX review is archived in `docs/archive/Transaction_UX_Review.md`.

## 6. Settings
`data/settings/AppSettings.kt` (+ `SettingsRepository`, backed by its own SharedPreferences file `app_settings`, which a full app reset does **not** clear) holds: keypad size / position / haptics, landscape rail side, auto-lock timeout, biometric toggle, privacy-on-launch, theme mode, dynamic colour and currency. `MainActivity` collects it, applies theme and `CurrencyConfig.set(...)`, and provides it to the tree as `LocalAppSettings` (a *static* CompositionLocal, so a change recomposes everything - which is what a currency/theme change needs). Read settings in composables through `LocalAppSettings.current`; write them through `SettingsViewModel.update { ... }`. `ui/screen/SettingsScreen.kt` is the single scrolling screen (drawer item "Settings").

### Currency
`util/CurrencyFormat.kt` (`CurrencyConfig`): symbol and fraction digits come from `java.util.Currency`, separators from the device locale. Display only - stored amounts are never converted. Use `formatCurrency` / `CurrencyConfig.symbol`; never hard-code `$`.

### Backup and export
`data/backup/BackupBundle.kt`: a table-level snapshot (`BackupBundle`) serialised with Moshi; `BackupRepository.readBackup/restoreBackup` (restore is one all-or-nothing transaction that replaces everything). Only full backups restore; the old single-month import was removed (`saveMonthlyData` remains for the one-time legacy file migration).

`BackupService.restore` (`restoreFromText` is its message) does, in order: parse (a non-backup file is refused), refuse files from a newer format, `checkIntegrity` (`data/backup/BackupIntegrity.kt`: a subcategory without its category or a pot entry without its pot blocks the restore; transactions of a wallet missing from the file are restored and counted in the message), refuse an empty backup, save a safety copy of the current data unless it is empty (`data/backup/SafetyBackups.kt`, `filesDir/safety-backups/`, newest three kept; if it cannot be written nothing is restored), then restore. `BackupBundle` has a generated Moshi adapter so its JSON keys survive R8.

**Automatic copies.** `domain/AutoBackup.kt` writes a full backup to `filesDir/backups/` (`FileBackupStore`) and to the folder the user chose (`util/DeviceBackupFolder.kt`, a `DocumentsContract` tree: no storage permission, no extra dependency). `MainActivity.onStop` runs it on `AppScope` (not on rotation). A change is detected by a SHA-256 of the data without the export time; each copy is read back before it counts; rotation is the pure `autoBackupsToDelete` (`data/backup/AutoBackupFiles.kt`: the file name holds the time and the transaction count, one copy per day for 5 days, plus the largest copy while recent ones are less than half its size). Its state (last copy, failures, the folder) is in `backup_prefs`, which a full app reset does not clear. `AutoBackup.copies()` lists the app copies, the folder copies and the safety copies for the restore dialogs (Settings and the setup wizard); `BackupStatus.warning` drives the Home card.

CSV (`BackupCodec.toCsv`) is formula-injection safe for text columns; amounts are plain decimals (`csvAmount`, no exponent, negatives stay numbers). Backups are **not encrypted**.

### App lock
The rules are in `domain/AppLock.kt` (`LockManager` over a `LockStore`; `util/AndroidLockManager.kt` wires it to the `finance_prefs` preferences, the clocks and the boot count). `MainActivity` is the gate: set pattern -> `LockScreen` -> create recovery password -> setup wizard -> security flow -> `MainApp`. It records the time away in `onStop` (not on configuration changes) and asks `consumeShouldLock` in `onStart`. `MainApp` sits inside a `SaveableStateProvider`, so locking or running a security flow keeps the navigation stack and drafts. Settings actions (`SecurityAction`: change pattern or password, turn the lock on or off, erase all data) run in `SecurityFlowScreen`. Work started before a system file picker (export, CSV, restore) runs through `BackupViewModel.runDetached`, so a lock does not cancel it.

## 7. Savings (pots)
- **Model** (`data/model/SavingPot.kt`, `SavingEntry.kt`, `Wallet.isSavings`, Room v12): a savings wallet's balance is split into **reserved** (sum of its pots) and **unreserved** (spendable). A pot's balance is the sum of its `SavingEntry` rows (positive = reserved, negative = released/taken); entries linked to a transaction carry `transactionId`.
- **Rules** (`data/savings/SavingsMath.kt`, pure + unit-tested): `potBalances`, `walletReserved`, `outflowGuard`, `proportionalSplit`, `suggestions`, `plannedSavings`, `availableToSave`, `potLinkMode`, `planPotEntries`. Change savings behaviour there first.
- **Transactions**: `Transaction.savingPotId` holds the chosen pot, or `SPLIT_ACROSS_POTS`. The entry form builds a `PotLinkContext` (`ui/screen/PotLinking.kt`) and the screen turns it into `PotEntryPlan`s; `TransactionsViewModel.addTransactions/updateTransaction` (-> `RecordTransactions`) pass them to `insertTransactionsWithEntries`, which stores/replaces the linked entries atomically. Deleting a transaction (or wallet) removes its entries; Undo restores both.
- **Wallet guards**: a wallet with active pots cannot be deleted or un-flagged.
- **Legacy (removed, schema v16)**: the pre-pots tables (`saving_goals`, `saving_categories`, `saving_category_budgets`, `monthly_saving_targets`) were dropped by `MIGRATION_15_16`, which logs the row count under `LegacySavings`; those rows could not be converted. The same migration renamed `transactions.savingGoalId` to `savingPotId` by rebuilding the table.
- **Backups** are format v7 (v7: budgets on subcategories only, older files are folded on read; v6 dropped the legacy savings lists, older files that carry them still parse; v5 recurring rules + occurrences; v2 added `pots`, `entries`; v3 transfers use `toWalletId`; v4 `walletConfigs` are balance checkpoints). v1/v2 files still restore: `BackupCodec.fromJson` and `restoreBackup` run every transaction through `normalizeLegacyTransfer()` (`data/backup/LegacyTransfers.kt`); files newer than the app's format are refused.

## 8. Statistics foundations (`data/stats/`)
Pure, unit-tested statistics rules; nothing here touches Android or the database directly.
- **`Period`** (`Month`, `MonthRange`, `Year`, `YearToDate`) resolves to `[startMillis, endMillis)` in the device time zone (`bounds()`), lists its months and knows its `previous()` period (same length, immediately before).
- **`StatRow`**: transactions summed per month/type/category/subcategory/wallet. `FinanceDao#getStatRows` produces them with one `GROUP BY` over `dateTimestamp` (indexed); `List<Transaction>.toStatRows()` builds the same rows in memory. `FinanceRepository#getStatRows(period)` / `getTopConcepts(period, limit)` expose them.
- **`StatsCalculators.kt`**: `cashFlow`, `monthlyCashFlow`, `categoryBreakdown`, `subcategoryBreakdown`, `roundedPercentages` (adds to exactly 100), `periodComparison`, `categoryDeltas`, `monthPace`, `safeToSpend`, `netWorth`.
- **Accounting rules** (defined once, in the header of `StatsCalculators.kt`): income = `INCOME`, expense = `EXPENSE`; transfers are never income/expense; loans are not spending and only appear in net worth (netted per person); `ADJUSTMENT` is reported apart (`CashFlow.adjustments`) and never enters income, expense or the savings rate; pot movements are `SavingEntry` rows, so they need no rule.
- **Safe-to-spend** = `min(max(0, budget - spent - upcomingRecurring), max(0, spendable)) / daysLeft` (today included). Both it and `monthPace` return null without a budget or outside the running month.

## 9. Recurring transactions (suggestions only)
- **Model** (`data/model/RecurringRule.kt`, Room v15, unchanged in v16): `recurring_rules` are monthly templates (expense, income or transfer; day of month, start month, optional end date, paused). `recurring_occurrences` (primary key rule + month) records what the user did with a month's occurrence (ADDED with the transaction id, or SKIPPED). An occurrence with no row is *pending* once its date has arrived. No foreign key: rules are saved with REPLACE, which would cascade-delete the history; the repository deletes occurrences explicitly (also when a wallet is deleted).
- **Nothing is ever posted automatically.** `domain/Recurring.kt` `ConfirmRecurring` is the only code that turns a rule into a transaction, on an explicit Add, Adjust (other amount/date) or Add all; each has one Undo on `AppScope`. The transaction id is deterministic (`rec-<rule>-<yyyy-MM>`), so a repeated tap replaces instead of duplicating.
- **Rules** (`data/recurring/RecurringMath.kt`, pure + unit-tested): `occurrenceDate` (day clamped to month end), `isActiveIn`, `pendingOccurrences` (oldest first, 12-month look-back), `upcomingOccurrences`, `nextOccurrenceDate`, `plannedTransaction`, `expectedRecurringExpenses`, `ruleFromTransaction`.
- **Forecast**: `buildHomeReport` passes `expectedRecurringExpenses` (pending + later-this-month expenses; income and transfers never count) as `upcomingRecurring` to `safeToSpend`. `HomeReport.due` holds up to three due items, `dueCount` the total.
- **UI**: Home "Due" cards and the Recurring screen share `DueItemCard` / `AdjustDueDialog`; "Make recurring" opens the form prefilled (starting next month).

## 10. Adaptive layouts and startup
- **Width classes** (`ui/components/Adaptive.kt`): `WindowWidth` Compact (<600dp), Medium (600-839), Expanded (840+) from `LocalConfiguration.screenWidthDp`; `isWide` = not Compact. Landscape phones count as wide.
- **Navigation**: `MainActivity.navTargets` is the single destination list used by the drawer and, when wide, by a scrollable `NavigationRail` beside the content (the menu button still opens the drawer).
- **Width cap**: the `NavHost` sits in `CenteredContent`: 1200dp on Home and the entry form, 840dp elsewhere, so lists and statistics do not stretch on tablets.
- **Home**: two independent columns when wide (month, hero, strip, due, alerts, quick add | savings, wallets, recent); one `LazyColumn` otherwise. Statistics keeps its tabs (capped width); a side-by-side statistics layout was not built.
- **Baseline profile**: `app/src/main/baseline-prof.txt` is hand-written (wildcard rules for the app's own packages) and `profileinstaller` is a dependency. The `androidx.baselineprofile` Gradle plugin (1.4.1) does not support this AGP 9 project ("not a supported android module"), so there is no generator module; regenerate the profile from Android Studio's Baseline Profile Generator when the plugin supports AGP 9.

## 11. Reliability rules (learned from device crashes)
- **Compose versions must match at compile and run time.** Vico pulls a newer Compose BOM at runtime than the one the code compiles against, which crashed on the device with `NoSuchMethodError` (`FlowRow`). `verifyComposeVersionAlignment` (`app/build.gradle.kts`, runs before every build) fails when the two classpaths disagree: raise `composeBom` in `gradle/libs.versions.toml` instead of ignoring it. `androidx.fragment` is pinned (1.8.x) because `biometric` pulls an old fragment that rejects `activity-compose` request codes (file pickers crashed).
- **Chart axis labels are never empty** (`axisLabel` in `ui/components/charts/Charts.kt`): Vico throws on `""`, and during a quick period change the labels and the model can briefly disagree. Charts are keyed on their labels.
- **Loading is explicit.** `MonthSession.monthlyData` starts as an empty stand-in; `MonthSession.isPlaceholder` lets `HomeViewModel` stay in `Loading` until the database answers. Home also re-reads the date every minute (`dateTicks`) so days left and due items move on at midnight.
- **Recurring occurrences follow their transaction.** `FinanceDao.getRecurringOccurrences` only returns an ADDED occurrence while its transaction exists, so deleting that transaction makes the suggestion pending again and Undo brings both back.
- **Deleting things:** a person with an open loan balance cannot be deleted (`LoansViewModel.deletePerson` returns false; net worth would still count the loans). Deleting a category also deletes its subcategory budgets and clears it from transactions' subcategories and recurring rules (`RoomFinanceRepository.deleteCategory`).
- **Balance adjustments** typed while viewing another month are dated at the end of that month (`UpdateWallet`), so that month's balance is the one that changes.
- **Auto-lock and file pickers.** Launching a system picker arms `screenLockGuard` (`util/ScreenLockGuard.kt`); the next `onStop` within 10 s is recorded as a picker visit, which gets at least 2 minutes before locking, even with "Immediately".
- **Navigation** from Home and lists uses `navigateSingleTop`; drawer/rail destinations use `navigateTopLevel`.
- **State collection** in screens uses `collectAsStateWithLifecycle`, so flows stop while the app is in the background.
- **Background errors**: the app-wide scope has a `CoroutineExceptionHandler` that logs instead of crashing; a flow that fails stays stopped until the app restarts.
- **Instrumented tests wipe app data.** `connectedAndroidTest` uninstalls the app afterwards. Never run it on a device that holds real data; use an emulator.
