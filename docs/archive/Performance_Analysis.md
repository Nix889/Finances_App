> **Archived 2026-10-05 - closed.** Analysis of an earlier build (before the computed-balance and ViewModel redesign). Its findings were addressed or superseded; kept for the measurements and reasoning only.

# Performance Analysis — Transaction Workflow

Scope: why the app feels slower since the transaction-workflow changes (unified entry screen, undo, list rework, drafts, goal links). No device was available, so this is **static analysis + two measurements** (Compose compiler reports, and a SQLite simulation of the balance-recalculation code). Every finding is tagged:

- **[Measured]** reproduced by a script/report in this session
- **[Code]** confirmed by reading the code, cost estimated by complexity
- **[Needs profiling]** plausible, must be confirmed on a device (see §5)

## 1. Summary

| # | Finding | Impact | Effort | Confidence |
|---|---|---|---|---|
| 1 | Balance recalculation always restarts at the wallet's *oldest* month and rewrites every month | **High** (every add / edit / delete / undo) | Medium | Measured |
| 2 | One save triggers several full `MonthlyData` re-emissions, with a transient inconsistent state | Medium-High | Low-Medium | Code |
| 3 | "Recent categories" loads 4 months of full rows per form and re-runs on every write | Medium | Low | Code |
| 4 | The form's viewport is resized every frame while the batch strip collapses / the keypad animates | Medium (scroll/animation jank) | Medium | Needs profiling |
| 5 | Debug build, no baseline profile, extended icon set | Medium (perceived slowness while developing) | Low | Code |
| 6 | First-open costs: eager icon table, SharedPreferences on main thread, per-row formatter/menu allocation | Low-Medium | Low | Code |
| 7 | List search/grouping runs on the main thread with linear lookups per keystroke | Low now, grows with data | Low | Code |
| 8 | `getWalletBalance` and `MathEvaluator` recomputed on every recomposition | Low | Low | Code |

What is **not** the problem: recomposition scope. The Compose compiler report shows every new composable (`TransactionEntryScreen`, `TransactionFormContent`, `AmountDisplay`, `BatchStrip`, `KeypadPanel`, `TransactionCard`, ...) is `restartable skippable`, and `TransactionDraft`, `Transaction`, `TransactionFilters`, `UndoEvent` are `stable`. Only `MonthlyData` is `unstable` (it holds `List`/`Map`), which under Kotlin 2.2's strong skipping just means instance equality — and since Room emits a new instance each time, anything reading it recomposes on every emission (see #2).

## 2. Findings

### 1. Balance chain recalculation is O(months), not O(months since the change) — **High** [Measured]
`RoomFinanceRepository.recalculateChain`:

```kotlin
val boundaryStart = oldestInDb?.let { YearMonth.parse(it) } ?: startMonth
val actualStart  = if (startMonth < boundaryStart) startMonth else boundaryStart   // = min(start, oldest)
...
while (!current.isAfter(actualEnd)) {                       // oldest month ... next month
    val recalculatedInitial = calculateInitialBalance(...)  // 3-4 queries
    dao.insertWalletConfig(...)                             // REPLACE, even if unchanged
}
```
`min(startMonth, oldest)` is always the **oldest** month, so editing today's coffee recomputes every month since the wallet was created. Months *before* the changed one cannot change at all. Each month costs ~4 reads (`getWalletById`, `getLatestConfigBefore`, `getWalletTransactionsForRange`, optionally `getConfigForWalletMonth`) plus one write.

Simulation with the same SQL, indices and loop structure, editing a transfer (2 wallets) in the current month:

| History | Statements today | Statements if started at the changed month | Desktop time today |
|---|---|---|---|
| 12 months, 30 tx/mo | 96 | 12 | 1.1 ms |
| 36 months, 30 tx/mo | 288 | 12 | 6.8 ms |
| 60 months, 40 tx/mo | 480 | 12 | 27.7 ms |

(The 12 for the fixed variant excludes the months up to "next month" that the real loop also covers; the real number is a handful more.) Room adds suspend/dispatch/cursor/entity overhead per statement on a phone, typically 0.2–1 ms, so **~100–500 ms per save on a mid-range device with 3–5 years of data**, all inside one `db.withTransaction`, which also blocks every other DB read (including the list refresh) until it finishes. It is paid on **add, batch add, edit, delete, undo, Save & new, delete wallet**, so the new undo flow and Save & new multiply it. Since Phase 1 the transfer fix correctly recalculates the destination wallet too — right, but it doubles the cost of the already-slow loop.

**Recommendation**
1. Start at `startMonth` (clamped up to the wallet's creation month), not at the oldest config.
2. Do it in one pass in memory: one query for the wallet's transactions from `startMonth` onward, group by month, carry a running balance, then write.
3. Write a `WalletMonthlyConfig` only when its value actually changed (skips most `REPLACE` writes and the invalidation they cause).
4. Keep `recalculationStartMonths` (it is already correct); add a repository test that asserts the number of writes for a current-month edit.

### 2. Re-emission storm and transient wrong balances after a save — Medium-High [Code]
`getMonthlyData` is a `combine` of **12** Room flows. One save invalidates `transactions` and (via #1) `wallet_monthly_configs`; Room re-queries every flow that observes those tables and each re-query emits separately, so `combine` produces **at least two** `MonthlyData` values per save: first with the new transaction but the *old* wallet config, then the corrected one. Consequences: the whole UI that reads `monthlyData` (entry form, list, home, wallet chips, `getWalletBalance`) recomposes twice, and balances can flash an incorrect value for a frame.

Also observing the `transactions` table at the same time: `getTransactionsForRange` per open form (#3), `getAllLoanTransactions`, `getAllSavingGoalTransactions`, and Statistics/Home range queries — each is re-run on every write.

**Recommendation**: after #1 (fewer config writes), add `.debounce(30–50 ms)` or `.conflate()` on the `combine` result so one save yields one UI update; consider merging wallet configs and transactions into a single DAO query for the month (`@Transaction` + `@Relation`/join) so they emit together.

### 3. "Recent categories" query — Medium [Code]
`FinanceViewModel.recentCategoryIds` selects **all columns of every transaction in the last 4 months**, then filters/groups in Kotlin. The form creates one such flow per form instance (`remember(draft.type)`) and a new one on every type switch; each re-runs after every transactions write — including the user's own save while the screen is closing.

**Recommendation**: a single aggregate query, e.g.
`SELECT categoryId FROM transactions WHERE type = :type AND dateTimestamp >= :cutoff GROUP BY categoryId ORDER BY COUNT(*) DESC LIMIT 5`,
exposed from the ViewModel as a cached `StateFlow<Map<TransactionType, List<String>>>` (one subscription, shared by all forms). Add an index on `(type, dateTimestamp)` only if the table grows large.

### 4. Layout churn while the strip collapses and the keypad animates — Medium [Needs profiling]
The batch strip uses a `layout {}` modifier whose height shrinks with the scroll offset, and the keypad uses `AnimatedVisibility(expandVertically)`. Both change the **height of the pager viewport every frame**, so the whole form column (a non-lazy `FlowRow` of ~30–40 `FilterChip`s plus `LazyRow`s) is re-measured every frame for the duration of the scroll/animation (~16–30 frames for the strip, ~300 ms for the keypad). Chips are among the heavier Material3 composables to measure. This is the same approach Material's own collapsing app bars use, but their content is usually a lazy list.

**Recommendation** (try in this order, measuring jank each time): (a) move the strip with `graphicsLayer { translationY }` over a constant-size pager that has top content padding, so no re-measure happens; (b) animate the keypad with a fixed-height slot (`Modifier.offset`/translation) instead of expanding; (c) replace the category/subcategory `FlowRow`s with a `LazyRow`/horizontal-scroll layout when there are many categories.

### 5. Build type, baseline profile, icons — Medium (perceived) [Code]
- Debug builds run Compose with no R8 and without a **baseline profile**; the first open of the entry screen is mostly class loading + interpreted code. `debugImplementation(ui-tooling)` also adds inspection hooks. Judge performance on the **release** (minified) build — the earlier audit already made release work (2.6 MB).
- `material-icons-extended` (used for ~25 icons) is a very large dependency; it is shrunk away in release but is costly in debug.
- There is no Baseline Profile / Macrobenchmark module.

**Recommendation**: add a `benchmark` build type (release-like, signed with debug key), a Baseline Profile generator covering "open app → add transaction → open list", and a Macrobenchmark with `FrameTimingMetric` (see §5). Typical gain: 20–30% faster first render and fewer janky frames on first use.

### 6. First-open and per-row costs — Low-Medium [Code]
- `CategoryIcons.iconList` builds 20 `ImageVector`s eagerly on first access (main thread) and `getIconByName` does a linear scan per chip. Use a `by lazy` map from name to a lambda.
- `EntryDefaults` is created in composition; `getSharedPreferences(...).getString` loads the XML on the main thread the first time. Read it once in the ViewModel on an IO dispatcher (or `lazy`).
- `TransactionCard` and `DayHeader` call `DateTimeFormatter.ofPattern(...)` per row per composition; make them top-level constants.
- Every list row hosts its own `DropdownMenu` (allocates a `MutableTransitionState` per row). Hoist one menu and anchor it to the selected row.
- `rememberSaveable` with the draft saver is cheap (runs on stop only) — no action.

### 7. List search and grouping — Low now, grows with data [Code]
Each keystroke re-runs, on the main thread, a filter over all month transactions that does per-item `find` over categories, wallets and subcategories plus `NumberFormat.format` (`O(T·(C+W+S))`), then `groupBy`. Fine at a few hundred rows, noticeable at thousands.

**Recommendation**: precompute `id → name` maps once per `MonthlyData` (`remember(monthlyData)`), precompute each transaction's searchable text once, debounce the query ~150 ms, and run the filter in `produceState`/`Dispatchers.Default`.

### 8. Repeated cheap computations — Low [Code]
- `MonthlyData.getWalletBalance` filters the whole month's list on every call; it is called per wallet chip (several times per form), in `TransferPreview` on every keystroke while a transfer is edited, and on Home/Statistics. Make it a lazily built `Map<walletId, Double>` on `MonthlyData` (`by lazy`).
- `TransactionDraft.evaluatedAmount` re-tokenises on each read, and `isValid`/`firstProblem` read it several times per recomposition (`ActionBar`, `BatchStrip`, hint). Cache it with `derivedStateOf`.

## 3. Things verified as fine
- Recomposition: all new composables skippable; draft/transaction/filter classes stable.
- `HorizontalPager` composes only the current page (default `beyondViewportPageCount = 0`).
- Existing indices cover the hot `transactions` filters (`monthYear`, `walletId`, `categoryId`, `savingPotId`...); `wallet_monthly_configs` primary key `(walletId, monthYear)` covers the chain lookups.
- DB access is on Room's executors; no blocking DB calls found on the main thread.
- `LazyColumn` uses stable keys for rows and sticky headers.

## 4. Suggested order of work
1. **#1 chain recalculation** (+ write-only-if-changed, + test). Biggest win, contained in one file.
2. **#3 recent categories aggregate query** and **#2 debounce/conflate** (small, low risk).
3. **#5 benchmark build + Baseline Profile + Macrobenchmark** so every later change is measured, not guessed.
4. **#6, #7, #8** micro-optimisations (an hour of work together).
5. **#4 layout churn**, guided by what the trace shows after 1–4.

## 5. How to verify on a device
1. Seed a realistic dataset (e.g. 3–5 years, 2–3 wallets, 30–40 tx/month incl. transfers) — a debug-only seeder or an instrumented test helper.
2. **DB cost per save**: in a debug build, wrap `RoomFinanceRepository.insertTransactions` in `android.os.Trace.beginSection("insertTx")` and register `RoomDatabase.Builder.setQueryCallback` to count statements; compare before/after #1 (expect ~25× fewer statements for a current-month edit).
3. **Jank**: Macrobenchmark with `FrameTimingMetric` for (a) scroll the entry form with the strip collapsing, (b) open/close keypad, (c) scroll the list; or `adb shell dumpsys gfxinfo com.example.myapplication framestats`.
4. **Recomposition counts**: Android Studio Layout Inspector → Recomposition counts while typing on the keypad and after saving; expect `TransactionFormContent` to stay at 0–1 per keypress and `MonthlyData` consumers to recompose once per save after #2.
5. **Startup/first open**: `StartupTimingMetric` (cold start) and a custom trace for "navigate to entry screen → first frame", with and without a Baseline Profile.
6. Always compare on the **release/benchmark** build, not debug.

Compose compiler reports used for this analysis can be regenerated by adding to `app/build.gradle.kts`:
```kotlin
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_reports")
    metricsDestination = layout.buildDirectory.dir("compose_reports")
}
```
(and running `:app:compileDebugKotlin`); the temporary change used here was reverted.

## 6. Corrections reported on a Galaxy A55 (added after the first analysis)

| # | Problem | Cause | Fix |
|---|---|---|---|
| C1 | Tapping the amount after tapping Concept leaves Concept focused (cursor/selection, system keyboard) | The amount is a clickable `Surface`, not a text field, so it never takes focus away from Concept | `openKeypad()` clears focus (`clearFocus(force = true)`) and hides the system keyboard before showing the keypad; tapping empty form space also clears focus |
| C2 | Confirm bar floats above the system keyboard | Not reproducible from code. Likely window-inset double counting: no `windowSoftInputMode` and a `statusBars + navigationBars + ime` chain on One UI | `android:windowSoftInputMode="adjustResize"`, one `windowInsetsPadding(WindowInsets.safeDrawing)` on the screen root, and a **debug-only** readout (`ime= nav= status=`, top-right of the entry screen) to verify on the device. **Needs confirmation on the A55** |
| C3 | Landscape: amount card + Confirm leave little room for the form | Both were stacked above/below the form (full-width) | Side-rail layout: form pane plus a rail (side from Settings) holding batch navigation, amount, hint and Confirm; keypad opens inside the rail on short screens, permanent on tablets |
| C4 | Keypad size fixed | - | Size presets (Compact/Default/Large), position (full/left/right) and haptics toggle in Settings |

## 7. Implementation status

| Finding | Status |
|---|---|
| #1 balance chain | Superseded (phase 3a): balances are computed from checkpoints on read (`data/balance/WalletBalances.kt`); there is no chain, and no writes on navigation or edit. The earlier incremental chain (`BalanceChain.kt`) is kept only as a test oracle (`LegacyChainOracle`). |
| #2 re-emission | Done: `debounce(40)` on the combined monthly flow; fewer config writes comes from #1 |
| #3 recent categories | Done: one aggregate query, shared flow per type in the ViewModel |
| #4 layout churn | **Not changed.** A translation-based strip could not be verified without a device and risks visual regressions; the current resize-based strip is kept. Re-evaluate with `adb shell dumpsys gfxinfo` on the `benchmark` build |
| #5 tooling | Done in part: `benchmark` build type, a debug-only SQL statement counter (`DbStats`, `adb logcat -s DbStats`) and a hand-written baseline profile (`app/src/main/baseline-prof.txt`, `profileinstaller`). No generator/macrobenchmark module: the baseline-profile Gradle plugin does not support AGP 9 yet |
| #6 first-open | Done: lazy icon map, hoisted date formatters, one hoisted row menu. `EntryDefaults` needs no change (`finance_prefs` is already loaded asynchronously by `getSharedPreferences` in `onCreate`) |
| #7 list search | Done: lowercase search index built on `Dispatchers.Default`, 150 ms debounce |
| #8 repeated work | Done: cached per-wallet balances in `MonthlyData`, `derivedStateOf` for `TransactionDraft.evaluatedAmount` |

### Behaviour change found while rewriting #1
The old chain recomputed the wallet's *creation month* from its own stored opening balance minus any transactions dated before the wallet was created. That is not idempotent: every later save subtracted them again (drift), and it ran on every save because the chain always started at the oldest month. The new code leaves the creation month's stored opening balance untouched and derives months **before** it backwards from it. A backdated transaction therefore now changes the wallet balance like any other (previously its effect was absorbed into the opening balance on the first save, then drifted).

### Measuring
`adb logcat -s DbStats` prints `insertTransactions(n=…): <statements> statements, <ms> ms` in debug builds. Build the release-like variant with `./gradlew :app:assembleBenchmark`.
