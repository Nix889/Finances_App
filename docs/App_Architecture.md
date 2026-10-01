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
- **Layout (narrow)**: pinned app bar -> collapsing batch strip (create mode; hides on scroll down, returns on scroll up) -> pager of forms -> docked keypad -> action bar (hidden while the keypad is open). **Wide (>= 600dp)**: the keypad is a permanent panel to the right of the form.
- **Amount visibility rule**: each form pins its `AmountDisplay` above the scrolling fields, and the keypad is a *sibling of the pager*, never an overlay. Do not turn it back into an overlay.
- **Keyboards**: amount uses the custom `NumericKeypad` (digits, `+ - x`, `=`, optional *Save & new*, haptic ticks) with `MathEvaluator`; Concept/Note use the system keyboard (`imePadding()` on the screen) and focusing them hides the keypad.
- **Drafts**: `TransactionDraft` holds form state and is persisted across rotation/process death with `TransactionDraftListSaver` (`rememberSaveable`). `TransactionDraft.from(tx)` / `toTransaction(existing, fallbackConcept)` are the only draft <-> `Transaction` conversions. `firstProblem` explains why Save is disabled.
- **Defaults**: `util/EntryDefaults` remembers the last wallet and type for *new* transactions. The form also offers a "Recent" category row (`FinanceViewModel#recentCategoryIds`).
- **Undo**: `FinanceViewModel` emits an `UndoEvent` after add/edit/delete; `MainActivity` shows one app-wide snackbar and runs the undo. Anything that mutates a transaction from the UI should go through the ViewModel methods that emit it.
- **Discard prompt**: only for a batch of 2+ drafts with input.
- **Saving goals**: a transaction can link to a goal (`savingGoalId`); goal progress shown = manual `currentAmount` + net linked transactions (`savedPerGoal()`, `FinanceViewModel#savingGoalContributions`).
- **ADJUSTMENT** transactions open read-only (delete only).

### Balance recalculation rule
Any insert/update/delete of a transaction must recalculate the carry-forward chain of **every wallet it touched before or after the change**, including a transfer's destination wallet. `data/repository/TransactionImpact.kt` (`recalculationStartMonths`) is the single place that decides this; `RoomFinanceRepository` insert/delete/deleteWallet all use it.

### Transaction list
Grouped by day (sticky headers with that day's net total, transfers excluded), month selector with arrows, search + a Filters bottom sheet (type, wallet, category, subcategory; badge shows active count), collapsible daily chart, long-press menu (Duplicate / Delete with undo).

See `docs/Transaction_UX_Review.md` for the review and what was implemented or skipped.
