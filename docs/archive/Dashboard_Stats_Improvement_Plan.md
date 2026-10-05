> **Archived 2026-10-05 - closed.** Plan closed: all seven phases were implemented (dashboard, statistics, balances, recurring transactions). The app now lives in `docs/App_Architecture.md`.

# Dashboard & Statistics Improvement Plan

Status: **Phases 1-7 implemented** (7 not yet committed), each with its own planning session. Based on a static review of the architecture docs, the data layer, `HomeScreen`, `StatisticsScreen` and `SavingsMath`. Nothing was run on a device, so runtime/performance points are inferred from the code.

## 1. Decisions taken

| Area | Decision |
| :--- | :--- |
| Sequencing | Fixes first, then build on a clean base |
| Statistics role | Analysis only; budget editing stays in Categories |
| New features | Safe-to-spend and pace, savings on Home, period comparison and income, recurring transactions |
| Loans and pots | Shown separately. Net worth includes loans; spending stats exclude loans and pot transfers |
| Architecture | Deep refactor; money stays `Double` with `.round()` (no Long minor units) |
| Balances | Computed with SQL (opening balance + sum of transactions up to a date) instead of the carry-forward chain |
| ViewModels | Split per feature, with use cases and shared pure calculators |
| Charts | Vico library |
| Recurring | Auto-posted on app open, with undo and a "posted for you" notice |
| Home hero | Safe-to-spend today |
| Delivery | Numbered phases, one tested commit each; the app works after every phase |

## 2. Findings that drive the plan

### Architecture
1. No read-side domain layer: every aggregate is computed inside composables, so none of it is unit-testable.
2. `MonthlyData` is domain model, UI state and legacy JSON format at once. Every transaction change re-emits all wallets, categories and persons, and as an unstable type (holds `List`s) it prevents recomposition skipping.
3. One 543-line `FinanceViewModel` serves every screen. It holds a `Context` and reads `SharedPreferences` ("finance_prefs") on the main thread, next to a second settings store (`app_settings`). No ViewModel tests.
4. Reads write: `ensureMonthSeeded` inserts balance rows when navigating to a month (including future ones). The materialised chain is also the cause of the rewrite cost in `Performance_Analysis.md`.
5. Overloaded columns: a transfer's destination wallet is stored in `categoryId`; the pot id is stored in `savingGoalId`.
6. Time is hard-wired to one month (`monthYear` string); there is no period concept.
7. Minor: 8-flow `combine` through `Array<Any>` casts, the literal route `"saving_goals"`, doc drift (schema v11 in docs vs v12 in code, `SavingContributionTest` listed but missing).

### Dashboard (`HomeScreen`)
- Recent list uses `reversed().take(10)` but `getTransactionsByMonth` has no `ORDER BY`, so back-dated entries appear in the wrong place.
- `Color.parseColor(wallet.colorHex)` is unguarded (crash risk on bad imported colours).
- `wallets.take(3)` silently hides wallets, with no "see all".
- The active month is not shown, yet Home displays whichever month was last picked elsewhere.
- "Total Balance" sums raw balances, so money reserved in pots counts as available; `spendableTotal()` exists but is unused. Loans are ignored in the headline.
- No spent / remaining / pace / per-day allowance, no savings presence, no alerts or insights, no recurring transactions.
- Statistics is reached through a `History` (clock) icon.

### Statistics (`StatisticsScreen`)
- **Range mode mixes periods**: actuals use the range, budgets / Global card / Balance Summary use only the current month. `getBudgetsForRange` exists but is unused.
- Two budget numbers on one screen: rows read `categoryBudgets[id]`, the Global card uses `getTotalExpenseBudget()` (sum of subcategory budgets when present).
- Budget dialog: `toDoubleOrNull()` turns "12,5" into 0.0 (silently wipes the budget), pre-fills `"1200.0"`, has no Cancel, and its state is not keyed to the category.
- "Balance Summary" labels (current - opening) as Profit/Loss, but that figure includes transfers, loans, adjustments and income, and ignores the selected range.
- The donut animation never runs (`animateFloatAsState(targetValue = 1f)` starts at 1f). Fixed 40 px stroke with round caps, subcategory slices coloured by parent, truncated percentages, no interaction, no accessibility labels, empty months skipped in the trend.
- "General" subcategory cannot be budgeted (budget hard-coded to 0.0, empty click handler).
- Only `EXPENSE` is analysed: no income, cash flow, savings rate, comparison, averages, pace, top concepts, per-wallet / per-person view, drill-down or export. Loans and pots are absent.
- Aggregations run in the composable body on every recomposition (`groupBy`, `sortedByDescending`, `find{}` in loops) and range mode loads all raw rows instead of SQL aggregates.

## 3. Accounting rules (to be encoded once, in the calculators)
- **Spending stats**: `EXPENSE` only. Loans and pot deposits/withdrawals excluded.
- **Cash flow**: income minus expenses for the period; transfers excluded.
- **Savings rate**: (income - expenses) / income for the period.
- **Net worth**: all wallet balances + loans owed to the user - loans the user owes. Pot reserves are shown as a split of savings-wallet balances, not as spending.
- **Spendable**: normal wallets in full + savings wallets minus reserved (existing `spendableTotal`).
- **Safe-to-spend today**: remaining expense budget for the month, minus expected recurring expenses still due, divided by days left (exact formula to be fixed in Phase 2 with tests).

## 4. Phases

### Phase 1: correctness fixes
- `ORDER BY dateTimestamp DESC` on transaction queries.
- One shared safe colour parser, used by Home, Statistics and charts.
- Locale-aware budget input, Cancel button, dialog state keyed to the category.
- One budget function used by both rows and Global card.
- Active month shown on Home.
- Dead donut animation removed.
- Stopgap for range mode: hide budget cards (replaced properly in Phase 4).
- Tests for the parser and budget consistency.

### Phase 2: foundations
- `Period` type: month, month range, calendar year, year-to-date (rolling days dropped). Selected by timestamp bounds with a new `dateTimestamp` index.
- Pure calculators in `data/stats/` with unit tests: cash flow, savings rate, category breakdown, previous-period comparison, pace and safe-to-spend, top concepts.
- SQL aggregate queries (`GROUP BY monthYear, categoryId`, etc.) behind the repository.
- `toWalletId` column on transactions (migration 12->13 moves the destination out of `categoryId`), backup format v3, v1/v2 files normalised on restore.
- Accounting rules from section 3 implemented and tested.

### Phase 3a: computed balances (done); 3b: ViewModel split (done); 3c: legacy history hub (done)
- SQL-computed balances replace `ensureMonthSeeded` and the chain rewrites; old and new results compared on existing repository tests (and real data) before removing the old path.
- `FinanceViewModel` split into `HomeViewModel`, `StatisticsViewModel`, `SavingsViewModel`, `TransactionsViewModel` plus use cases.
- `Context` / `SharedPreferences` removed from ViewModels.
- ViewModel tests added (`coroutines-test` is already a dependency).

### Phase 4: Statistics redesign
- Analysis only, tabs: Overview, Spending, Budgets (read-only), Trends.
- Period presets (3M, 6M, YTD, 12M) with validation; comparison with the previous period.
- Vico charts with tap selection and accessibility labels.
- Drill-down from a category to the filtered transaction list.

### Phase 5: Dashboard redesign
- Hero: safe-to-spend today with a pace marker.
- Spendable / reserved / net worth strip.
- Savings pots strip with suggestions.
- Insight and alert cards; wallet carousel with "see all"; visible month switcher.

### Phase 6: recurring transactions
- Schedule entity, migration, management screen, backup support.
- **Done, changed from the original idea:** recurring items are only suggestions (Add / Adjust / Skip with Undo), never auto-posted; monthly on day N only; missed months are all listed and asked about.
- Scheduled amounts feed the pace / safe-to-spend forecast.

### Phase 7: cleanup (done)
- Dropped the legacy savings tables and renamed `savingGoalId` to `savingPotId` (schema v16, backup v6). Rows in the old tables could not be converted: **export a backup before updating if you still had old goals.**
- Hand-written baseline profile + `profileinstaller`; the generator module was not added because the baseline-profile Gradle plugin does not support AGP 9 yet.
- Wide layouts: navigation rail, width cap, two-column Home. Side-by-side Statistics was not built (tabs stay single column, capped width).
- Docs updated.

## 5. Open questions
1. ~~Backups (Phase 2)~~ **Closed**: v3 format; v1/v2 and legacy single-month JSON are normalised on read.
2. ~~Risk of SQL balances~~ **Closed**: balances are computed from user-asserted checkpoints on read; the migration preserves every displayed balance (kept mismatches become gaps) and is audited/logged; a differential test compares the formula with the old chain. Legacy history entry (checkpoint wizard + reconcile) is Phase 3c.
3. ~~Recurrence rules (Phase 6)~~ **Closed**: monthly on day N only (clamped to month end); missed occurrences are listed one by one (12-month look-back) and nothing is added without a tap.
4. ~~Safe-to-spend formula~~ **Closed**: `min(max(0, budget - spent - upcomingRecurring), max(0, spendable)) / daysLeft`; planned pot savings are not subtracted; null when there is no budget.
5. **Vico:** confirm the version and check Compose BOM compatibility before Phase 4.
