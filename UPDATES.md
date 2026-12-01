# Updates

A running summary of what changed in the app, newest first. Commit hashes point to `git log`.
For how the app works today see `docs/App_Architecture.md`; closed plans and old analyses are in `docs/archive/`.

**Add a new section at the top whenever a batch of work is committed** (date, what changed, anything left undone).

## Versions at a glance

| Date | Room schema | Backup format | Notes |
| :--- | :--- | :--- | :--- |
| 2026-08/09 | 4 -> 5 | - | Audit remediation, Room replaces JSON files |
| 2026-10-01 | 11 | - | Transaction entry rework, settings, subcategories |
| 2026-10-02 | 12 -> 14 | 2 -> 4 | Saving pots, transfer column, computed balances |
| 2026-10-03 | 15 | 5 | Recurring transactions |
| 2026-10-05 | 16 | 6 | Legacy savings removed; stabilisation |

---

## 2026-12-01 - Fix: backup folder not recognised

Choosing a backup folder left the Home warning on and no copy was written to it: the folder's name was stored under a key that the backup bookkeeping also used and erased right after the choice, so the app believed no folder was set. The bookkeeping now has its own `auto_` keys and the folder keeps its name under `folder_display_name`; a folder chosen with the earlier build is recognised on the next launch (its name is read again) and gets its first copy on the next exit. A regression test checks that the two share the store without touching each other's keys.

---

## 2026-12-01 - Archived wallets and a smarter Privacy Mode

**Database v18** ("Archive wallets")
- A wallet can be archived instead of deleted: only when it is empty (balance 0) and has no active pots. It leaves the wallet pickers, the Home carousel and the shortcuts but keeps its history; the Wallets screen has an "Archived" list to bring it back or delete it for good. The delete warning now says that transfers and loans of the wallet go too, changing other balances and debts.

**Privacy Mode**
- It hides wallet and pot balances, net worth, income, loans, transfers and adjustments, and every expense above a limit (default 50, choosable in Settings). Budgets, what was spent against them (Home, Categories, Statistics > Budgets) and small expenses stay visible.

**Not done / limits**
- 463 unit tests pass and the debug build compiles; the migration test was only compiled and nothing ran on a device. The wallet card now has five icon buttons, which may be tight on a narrow screen.
- **Spanish / English (not done).** About 600 texts are written directly in the code and have to move to string resources, with a Spanish translation and a language choice in Settings, before the app can follow the phone's language. Until then the interface is in English; dates and numbers already follow the phone's locale.

---

## 2026-12-01 - Subcategory comparison

New **Compare** tab in Statistics: every category and subcategory's spending for the last 6 months side by side (up to the month on screen, whatever the period chosen), with the last month against the one before in the error or good colour. Names stay in place while the months scroll sideways; a category folds, and tapping a subcategory opens its transactions of the last month. Spending without a subcategory is shown as General.

**Not done / limits**
- 456 unit tests pass and the debug build compiles; the layout was not seen on a device (the table scrolls sideways on narrow screens).

---

## 2026-12-01 - Budgets per subcategory

**Database v17, backup format 7** ("Budget by subcategory")
- A category's budget is the sum of its subcategories' budgets, set in Categories. A category budget that was the only one of its month moves to the category's "General" subcategory (what the old rule already showed); the rest were ignored. Percentage budgets keep their amount but lose the percentage. Older backups are converted the same way when restored.
- Amounts are typed with the calculator keypad of the transaction form (`300+120`).
- A new month starts without budgets: Home lists last month's subcategory budgets with all of them ticked so the user keeps, changes or drops each one (nothing is asked when there is nothing to reuse). The old dialog showed the current month's figures as "previous" and ignored category budgets.
- Statistics > Budgets has an "Edit budgets" link and an insight: under the budget (money not spent), over it, the real saving (income minus expenses) and what went into pots.

**Not done / limits**
- 449 unit tests pass and the debug build compiles; the migration test was only compiled and nothing ran on a device. Back up before installing: the first launch migrates the database.

---

## 2026-12-01 - Faster transaction entry

- **Frequent shortcuts** on Home and in the form: one tap fills category, subcategory and wallet (and the type on Home); the amount and note are still typed, so amounts that vary are not a problem. Hold one to pin it. Suggestions come from the last 90 days.
- **Date and time**: after picking a day in the calendar the time picker opens; a separate chip edits only the time.
- **Today's data**: opening the form for a new transaction switches to the current month, so balances, transfer previews and pot limits are today's even after browsing a past month (the month also no longer stays on the old one across a month change). An edit shows the month of its transaction.

**Not done / limits**
- 437 unit tests pass and the debug build compiles; nothing here was run on a device. Pinned shortcuts are not part of backups.

---

## 2026-12-01 - Banner, loans and data fixes

**Banner.** The "Saved - Undo" message no longer hides the buttons to register another transaction: it sits above the keypad, action bar or side panel the screen reports (above the floating button elsewhere), lasts 5 seconds, can be swiped away, and a new message replaces the old one instead of queueing behind it (before, Save & new could pile them up for minutes).

**Loans.** A loan from a savings wallet remembers its pot (editing it used to undo the withdrawal silently); money paid back into a savings wallet can be reserved; the dashboard's net worth ignores loans made after the month on screen; the summary shows "owed to you" / "you owe" per person instead of totals inflated by repayments; the history uses the same signs, colours and privacy masking as the list; texts say Lend / Borrow. The colour choice for people shows every colour (a single row did not fit).

**Fixes**
- The date picker opened on tomorrow for evening transactions in timezones behind UTC, and OK shifted the date.
- The editor opened from Statistics for a transaction of another month showed a spinner forever.
- Day totals counted a positive balance adjustment as negative.
- The old JSON import could run on every launch and replace months with their old contents; each file is now imported once.
- The keypad refuses keys that would build a wrong amount (`1.2.3+4`, an operator first, a third decimal) and Save is disabled for an unfinished or impossible calculation (`12+`, `12/0`).
- Wallet balances accept negative numbers, and an edited balance cannot be left blank (it set the balance to 0).
- Resuming a paused recurring rule ignores the paused months instead of suggesting all of them.

**Not done / limits**
- 433 unit tests pass and the debug build compiles; the banner position and swipe, and the other screens, were not run on a device.
- Budgets, the entry form speed-ups, the month shown when registering, archiving wallets, Privacy Mode and the language are the next phases.

---

## 2026-12-01 - Automatic backups

There was only manual export, so losing the phone or the data meant losing everything.

**Backups** ("Add automatic backups")
- When the app is left after a change, a full backup is written to the app's storage and to a folder the user chooses (Settings > Backups). Each copy is read back to check it; one copy per day is kept for 5 days, and a much larger older copy is kept while recent ones are less than half its size. Empty data is never backed up.
- Settings lists every copy (app, folder, saved before a restore or erase) for restoring; the setup wizard offers "Restore from a backup". Home warns when there is no folder or the last copy failed.
- `BackupBundle` has a generated Moshi adapter, so backups keep their JSON keys in minified builds. An empty backup is refused, and an empty database no longer rotates out safety copies.

**Not done / limits**
- 416 unit tests pass and the release build compiles; the folder picker, saving on exit and restoring from the list were not run on a device.
- Copies are not encrypted. Data changed after the last time the app was left is not copied until the next exit.

---

## 2026-12-01 - App lock rework

A forgotten pattern, or a very long wait after a reboot, could end with all data erased from the lock screen.

**App lock** ("Rework the app lock")
- "Forgot pattern?" asks for a recovery password and sets a new pattern; nothing is erased from the lock screen. Existing installs create the password after the next unlock.
- The wait after wrong attempts (30 s to 5 min) restarts on reboot instead of stretching to days, no longer overflows, and strokes shorter than 4 dots do not count.
- A new pattern is drawn twice. Biometrics give way to the pattern after 3 days without using it. The lock is optional.
- Locking keeps the screen stack and unsaved drafts; rotating no longer locks; a file picker visit gets 2 minutes.
- "Erase all data" moved to Settings: verification, typing `ERASE` and a safety copy first. It also removes the legacy JSON files.

**Build**
- Android Gradle Plugin 9.4.1 -> 9.5.3.

**Not done / limits**
- 401 unit tests and the debug build pass; instrumented tests were not run. On-device results (state kept after locking, file pickers, wait after reboot) are not recorded.

---

## 2026-10-05 - Stabilisation after the first device test

The build installed on the phone crashed in Settings, the transaction form, both exports and when the statistics period was stepped quickly. All of it was traced from `adb logcat` and fixed; the user confirmed everything works on the phone.

**Database v16** (`4f84f31`)
- `MIGRATION_15_16` drops the pre-pots savings tables (`saving_goals`, `saving_categories`, `saving_category_budgets`, `monthly_saving_targets`; their row count is logged under `LegacySavings`) and rebuilds `transactions` with `savingGoalId` renamed to `savingPotId`. Wallets, categories, persons, loans and transactions are copied unchanged.
- Backup format v6 drops the legacy savings lists; older files still restore.
- Adds adaptive layout helpers (`Adaptive.kt`: two-column Home on wide screens, navigation rail), `profileinstaller` and a hand-written baseline profile.

**Crash fixes** (`495c0d9`)
- Compose compile/runtime mismatch (compiled against 1.7.2, ran on 1.8.2 through Vico): `NoSuchMethodError FlowRow` in Settings, the transaction form (dashboard "+" and quick-add buttons) and the filter sheet. Compose BOM raised to `2025.05.01`.
- `fragment 1.5.4` (from `biometric`) rejected request codes, so JSON and CSV export crashed. `androidx.fragment` pinned to 1.8.6.
- Vico threw on an empty axis label when the period changed quickly (statistics crash). Labels are never empty and each chart is keyed on its labels.
- New build check `verifyComposeVersionAlignment` fails the build if compile and runtime Compose versions differ.

**Data safety** (`ad4f162`)
- Restore saves a copy of the current data in the app's private storage first (`filesDir/safety-backups/`, newest three kept) and does nothing if that fails.
- A backup the database would reject (subcategory without category, pot entry without pot) is refused with a clear message; transactions of a wallet missing from the file are restored and counted.
- The single-month import was removed; only full backups restore.
- A person with an open loan balance cannot be deleted (it hid the debt while net worth still counted it).
- Deleting a category also deletes its subcategory budgets and clears it from transactions' subcategories and recurring rules.

**Behaviour fixes** (`ef78278`)
- Dashboard stays in loading until the database answers instead of flashing "Add a wallet to start"; it re-reads the date each minute so "days left" and due items move on at midnight.
- A recurring occurrence counts only while its transaction exists: deleting the transaction makes the suggestion pending again, Undo restores both.
- A balance adjustment typed while viewing a past month is dated at the end of that month.
- CSV amounts are plain decimals (no `1.0E7`) and negatives stay numbers.
- Opening a file picker no longer auto-locks the app on return with "Immediately".
- Home navigation is single-top (no duplicate screens on a double tap); budget alerts open Statistics on the Budgets tab.
- Background coroutine errors are logged instead of killing the app.

**Cleanup** (`9872b66`)
- Removed unused DAO queries, `MonthlyData` helpers, spacing constants and `SettingsViewModelFactory`.
- "Saving Goals" is now "Savings" (`SavingsScreen`, `Screen.Savings`, drawer label).
- Screens use `collectAsStateWithLifecycle`; the debug SQL statement counter only runs in debuggable builds.
- `finance-db*` (database copies pulled from the phone) and `.artifacts/` are git-ignored.

**Documentation**
- `docs/` now keeps only the documents that describe the current app (`App_Architecture`, `Developer_Map`, `Security_Specs`, `Agent_Playbooks`), updated for all of the above; plans, reviews and analyses moved to `docs/archive/` with a "closed" banner, together with the August audit report, its remediation summary and the original build plan.
- This file was created.

**Not done / limits**
- The safety copies have no screen in the app (retrieve with `adb run-as`).
- Shared flows have no per-flow `catch`: the new app-wide handler logs a failure, but that flow stays stopped until restart.
- The new instrumented tests (`CategoryDeleteTest`, `RecurringOccurrenceTest`) compile but have not been run: running them on the phone would uninstall the app and wipe its data, and no emulator is set up.
- Backup and restore have not been tested on a minified (release) build; the release build compiles.
- Open ideas from the transaction UX review and the loan repayment model (a repayment is a loan of the opposite kind) were not scheduled.

---

## 2026-10-03 - Recurring transactions, dashboard and statistics redesign

- **Recurring transactions as suggestions** (`54a4e33`, schema v15, backup v5): monthly rules for expenses, income and transfers with a day, start month, optional end date and pause. Nothing is posted automatically: due items appear on Home and the Recurring screen and the user adds, adjusts or skips each one (single Undo). "Make recurring" from a transaction; expected recurring expenses feed safe-to-spend.
- **Dashboard** (`13c74e2`): one `HomeReport` (pure, tested) drives the screen: a hero (safe to spend today with a pace bar, or a prompt for a budget, or a month summary), a spendable / reserved / net worth strip, up to three alerts (over budget, pace, savings waiting, goal reached, untracked difference), quick add (Expense / Income / Transfer), savings pots, wallet carousel and the five latest transactions.
- **Statistics** (`962ae96`): period presets (Month, 3M, 6M, 12M, YTD, Year) with a stepper tied to the shared month; tabs Overview, Spending, Budgets and Trends from one `StatisticsReport`; multi-month budgets summed correctly; Vico charts with screen-reader summaries and privacy masking; drill-down to the transactions behind a number.

## 2026-10-02 - Savings pots, computed balances, architecture

- **Savings pots** (`e4f1638`, `1522d77`, `09bfd7e`, `6192f3c`, `353ba2a`, schema v12, backup v2): savings wallets with pots (goal or open); a pot's balance is the sum of its entries and a wallet's reserved amount is the sum of its pots. Savings screen, pot detail with reserve/release, pots in the transaction form (deposit, gain, "take from pot", split), per-pot rules (percent of income, percent of what is left, fixed monthly), suggestions with one Undo, planned savings in budgets. Old savings code paths removed.
- **Dashboard and statistics fixes** (`37b1a37`): month list newest first, safe colour parsing, locale-safe amount parser, Home month stepper, statistics budgets use one total.
- **Statistics foundations** (`8a95027`, schema v13, backup v3): transfers keep their destination in `toWalletId`; pure `Period`, `StatRow` and calculators (cash flow, breakdowns, percentages that add to 100, pace, safe-to-spend, net worth) with the accounting rules defined once.
- **Computed balances** (`3174726`, schema v14, backup v4): balances are computed on read from user-asserted checkpoints plus monthly nets; nothing is written on read or on edit; differences between a checkpoint and what history explains are exposed as gaps. Migration 13->14 kept every displayed balance.
- **Architecture** (`338ef48`): `FinanceApp` owns one `AppContainer` (database, repository, shared sessions, use cases); `FinanceViewModel` split into thin per-feature ViewModels; writes and Undo run on an app-lifetime scope; narrow repository interfaces.
- **Balance history hub** (`bd73cd5`): per wallet add/edit/remove starting balances, review untracked differences and settle them as adjustments, enter old transactions with the month and wallet preset.

## 2026-10-01 - Transaction entry, settings, performance

- **Unified entry screen** (`5dbf02b`, `b7a68d8`): one screen for create, batch and edit; amount pinned above the form with the keypad docked below; collapsing batch strip; fixes for edit losing type/person, subcategory reset and transfer edit/delete balances.
- **Faster entry** (`efed1af`): remembers last wallet and type, recent categories, `=` key, Save & new, haptics, hint for a disabled Save, discard prompt, app-wide snackbar with Undo, transfer preview with overdraft warning, inline "New person".
- **Form structure** (`5affa04`): collapsible date/time and note, real "General" subcategory, adjustments open read-only.
- **Transaction list** (`b154195`): day groups with daily net, filters sheet, daily chart, month arrows, long-press Duplicate / Delete.
- **Accessibility, drafts, wide layout** (`d3ed22a`): live-region amount, drafts survive rotation and process death, keypad beside the form on wide screens.
- **Focus and insets** (`2068766`): tapping the amount hides the system keyboard; a single `safeDrawing` inset with `adjustResize`.
- **Settings** (`7a6264f`, `04b5ce0`): keypad size/position/haptics with live preview, landscape rail side, auto-lock timeout, biometric toggle, privacy on launch, change pattern, theme and dynamic colour, currency picker, full JSON backup/restore, CSV export, file-picker import.
- **Performance** (`004bce6`): balance chain starting at the changed month, debounced monthly flow, aggregate SQL for recent categories, cached per-wallet balances, search index off the main thread, debug SQL counter, release-like `benchmark` build type.
- **Savings rebuild and expense subcategories** (`4ee398b`): the first savings model (goals, saving categories, allocations), later replaced by pots.

## 2026-08-15 to 2026-09-17 - Audit and remediation

- Initial checkpoint (`105de35`), then the audit remediation (`b33f2f0` and two unversioned commits): data-loss and correctness fixes (real deletes, balances carried forward, writes wrapped in transactions, real Room migration replacing destructive fallback), security (salted pattern hash, `FLAG_SECURE`, `allowBackup=false`, lockout with backoff, biometrics, "Forgot pattern?" wipe, monotonic re-lock timer, minified release, `INTERNET` permission and unused libraries removed) and UX (confirmation dialogs, consistent privacy masking, shared currency formatting, accessible pattern lock). Details are in `docs/archive/AUDIT_REPORT.md` and `docs/archive/REMEDIATION_SUMMARY.md`.
