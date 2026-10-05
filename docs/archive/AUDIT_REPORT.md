> **Archived 2026-10-05 - closed.** Audit of the August 2026 state of the app. Its fixes were applied (see `REMEDIATION_SUMMARY.md`); several findings describe code that no longer exists.

# Vibrant Finance Manager — Full Audit Report

**Date:** 2026-08-15
**Scope:** `app/` module — Kotlin + Jetpack Compose + Material 3 personal finance tracker (wallets, categorized transactions, transfers, loans/debts, saving goals, budgets vs. actuals, monthly statistics), backed by Room/SQLite with a legacy JSON-file migration path.
**Method:** Five independent audit passes, each briefed with full app context and given a distinct lens: **UI/UX** (benchmarked against transactional/fintech app conventions), **Database & Data-Layer Robustness**, **Cybersecurity**, **Functionality/QA** (live user-flow tracing), and **Architecture, Dependencies & Practicality**. Findings below are consolidated and de-duplicated — several of the most serious issues were independently rediscovered by two agents from different angles, which is a strong confidence signal rather than noise.

---

## Executive Summary

The app has real UI polish — a consistent Material 3 look, a working double-entry transfer engine, and a mostly-sound multi-wallet transaction model — but underneath that surface it is an **unfinished migration wearing a finished app's skin**. The original design (portable, user-owned monthly JSON files) was superseded by a Room/SQLite database, and that migration was never cleaned up: onboarding still makes a first-time user pick a storage folder for "portable, transparent JSON," but that folder is read exactly once and then permanently ignored, ~220 lines of the old JSON repository sit as dead code, and about a third of the Gradle dependency graph (networking, camera, location, DataStore) is unused weight carried for no reason, including a lingering `INTERNET` permission with nothing behind it.

More seriously, this "migration debt" caused real functional regressions: **deleting a category, a person, or a saving goal doesn't actually delete anything from the database** — the item reappears on the next data reload because the code path that should issue a `DELETE` was never wired up. The **monthly rollover feature the project's own planning doc claims is "COMPLETED" does not exist** — wallet balances silently reset to zero when the user navigates to a new month, with no visible warning. Multi-step database writes aren't wrapped in transactions, so a process death mid-write can permanently drop a month's transactions; and a "read a cached snapshot, then overwrite the whole month" pattern used throughout the ViewModel creates a real, easily-triggered race condition where a transaction a user just entered can be silently erased seconds later.

Security posture is weak for an app handling financial data specifically: the app-lock pattern is stored as **plaintext** in SharedPreferences, `android:allowBackup` is wide open with no exclusions (so that plaintext pattern *and* the entire unencrypted financial database are eligible for silent cloud backup), there's no `FLAG_SECURE` (so "Privacy Mode" doesn't actually stop screenshots or recordings), and release builds ship unobfuscated. None of this is exotic to fix — it's a checklist of well-known Android hardening steps that simply haven't been applied yet.

None of the above requires a rewrite. The recommended path is **subtractive and corrective**, not a rearchitecture: delete the dead JSON/legacy code and unused dependencies, wire up the missing `DELETE` calls, wrap the multi-step writes in transactions, rebuild balance continuity across months, and apply standard Android security hardening (hashed credential, backup exclusions, `FLAG_SECURE`, DB encryption, enabled minification).

---

## Priority Punch List (read this first)

| # | Severity | Issue | Domain |
|---|----------|-------|--------|
| 1 | 🔴 Critical | Deleting a category, person, or saving goal never actually deletes it from the database — it silently reappears | DB / Functionality |
| 2 | 🔴 Critical | Claimed "rollover" feature doesn't exist — wallet balances silently reset to $0 on every new month | Functionality / Architecture |
| 3 | 🔴 Critical | Room DB has no real migrations (`fallbackToDestructiveMigration`, already at schema v4) — the next schema bump wipes all user data | Database |
| 4 | 🔴 Critical | App-lock pattern stored in plaintext, unhashed, unsalted | Security |
| 5 | 🔴 Critical | `allowBackup` fully unrestricted — plaintext pattern + entire financial DB are cloud-backup-eligible | Security |
| 6 | 🟠 High | No `@Transaction` wrapping on multi-step DB writes → process death mid-save can permanently drop a month's data | Database |
| 7 | 🟠 High | Stale-snapshot race: a transaction just entered can be silently wiped seconds later by an unrelated edit (category/budget/goal) | Database / Functionality |
| 8 | 🟠 High | Deleting a wallet has no confirmation, no cascade — orphans its transactions and **silently deletes real money from Total Balance** | Functionality / UI-UX / Database |
| 9 | 🟠 High | Unencrypted SQLite DB at rest; no `FLAG_SECURE`; "Privacy Mode" is cosmetic text-only, doesn't block screenshots/recording | Security |
| 10 | 🟠 High | Mandatory pattern lock, no biometric option, no recovery if forgotten, no brute-force throttling | Security / UI-UX |
| 11 | 🟠 High | No confirmation dialog on **any** destructive action app-wide (wallets, categories, people, goals, transactions) | UI-UX / Functionality |
| 12 | 🟠 High | Onboarding forces a SAF folder picker and promises "portable JSON storage" that the app no longer delivers post-migration | UI-UX / Architecture |
| 13 | 🟠 High | Transaction-entry and setup-wizard form state lost on process death (`remember` instead of `rememberSaveable`) | Functionality |
| 14 | 🟠 High | Pattern-lock screen is a bare `Canvas` — completely inaccessible to screen readers, and gives no drag feedback during normal unlock | UI-UX |
| 15 | 🟡 Medium | ~9 unused dependencies (Retrofit/OkHttp, CameraX, Play Services Location, DataStore, Coil) + vestigial `INTERNET` permission | Security / Architecture |
| 16 | 🟡 Medium | Release build ships unminified/unobfuscated despite a (empty) ProGuard config being wired up | Security / Architecture |
| 17 | 🟡 Medium | Currency stored as `Double` with two inconsistent rounding implementations; zero test coverage of the money math | Database / Architecture |
| 18 | 🟡 Medium | No referential integrity anywhere — no foreign keys, no indices; deleted entities leave dangling IDs shown as "Unknown" | Database |
| 19 | 🟡 Medium | One-time JSON→Room migration is fire-and-forget, unordered-overwrite, and invisible to the user if it partially fails | Database / Security |
| 20 | 🟡 Medium | Loan/borrow transactions always display category "Unknown"; no dedicated repayment flow; saving-goal progress is fully manual/disconnected | Functionality |

Full detail for every item (including ~15 additional Low-severity findings) follows by domain below.

---

## 1. Database & Data-Layer Robustness

### 🔴 Critical — Delete is broken for categories, people, and saving goals
`FinanceViewModel.deleteCategory` / `deleteSavingGoal` / `deletePerson` (`FinanceViewModel.kt:108-114, 144-150, 208-214`) filter the item out of an in-memory `MonthlyData` snapshot and call `saveMonthlyData(...)`. That flows into `RoomFinanceRepository.saveDataToSql()` (`RoomFinanceRepository.kt:85-132`), whose only `DELETE`s are month-scoped (transactions/wallet-configs/budgets) — the category/person/goal loops only ever `INSERT ... REPLACE` whatever remains in the filtered list. **No `DELETE FROM categories/persons/saving_goals` is ever issued.** `FinanceDao.kt` already defines the correct methods (`deleteCategoryById` line 73, `deletePersonById` line 83, `deleteSavingGoalById` line 96) — they are simply never called anywhere in the app.

**Effect:** tap delete on a category/person/goal, it may vanish for a frame, then reappears on the next Room Flow re-emission (any subsequent write, month switch, or app restart). This is a reproducible, 100%-of-the-time bug, not a race condition.

**Fix:** wire the ViewModel delete functions directly to the existing (already-written) DAO delete-by-id methods instead of routing through the list-filter + full-month-rewrite pattern.

### 🔴 Critical — No real Room migrations; next schema bump wipes user data
`MainActivity.kt:50-53` builds the DB with `.fallbackToDestructiveMigration()` and no `.addMigrations(...)`. `AppDatabase.kt:18` is already at `version = 4` — meaning every prior schema change already relied on destructive fallback, silently dropping and recreating every table. `exportSchema = false` (`AppDatabase.kt:19`) also means there's no schema-history artifact to even reconstruct proper migrations from later.

**Fix:** author explicit `Migration` objects going forward; set `exportSchema = true` and check schema JSONs into version control; treat any future destructive fallback as a last resort behind an explicit user warning/export prompt, not silent default behavior.

### 🟠 High — Multi-step writes aren't transactional
`RoomFinanceRepository.saveDataToSql()` (`RoomFinanceRepository.kt:85-132`) issues 3 unconditional `DELETE`s followed by up to 6 separate insert loops, each DAO call auto-committing independently — none of it wrapped in `@Transaction` / `db.withTransaction {}`. A process death, an uncaught exception mid-loop, or the OS killing the app between the delete and the reinsert leaves the database with the month's data deleted and only partially restored — permanent, on-disk data loss. This path runs on every single edit (`seedInitialData`, every category/person/goal mutation, budget updates).

**Fix:** wrap the entire body of `saveDataToSql` in `db.withTransaction { }` (requires exposing the `AppDatabase`, not just the DAO, to the repository).

### 🟠 High — Stale-snapshot race causes silent lost updates
Most ViewModel mutators (`updateCategory`, `deleteCategory`, `updateCategoryBudget`, `addSavingGoal`, `updateSavingGoal`, `addPerson`, `addCategory`, `seedInitialData`, `updateWallet`, etc. — `FinanceViewModel.kt`) read `monthlyData.value` (a `StateFlow` fed by `flatMapLatest` + `stateIn`), copy it, and call `saveMonthlyData(...)`, which — per the finding above — **wipes and rewrites the entire month's transactions**. Meanwhile `addTransaction`/`addTransfer` write directly to the DAO, bypassing the snapshot. There is **no mutex/serialization** on the Room path (the old `JsonFinanceRepository` had a `saveMutex`; it wasn't carried over).

**Concrete failure:** user adds a transaction (direct DAO write, committed). Within the same window — before the `combine()` Flow republishes `monthlyData.value` — the user edits a budget or category. That mutation reads the *stale* snapshot (missing the just-added transaction), and its `saveMonthlyData` call deletes-and-reinserts the month using the stale list — **the just-entered transaction is silently deleted with no error.** This needs no adversarial timing; "add a transaction, then immediately tweak a budget" is enough.

A concrete instance of the same root cause: the Setup Wizard's "Finish Setup" fires `seedInitialData(...)` and a per-wallet `updateWalletConfig(...)` as two independent fire-and-forget coroutines (`SetupWizardScreen.kt:126-134`); if the config write lands before `seedInitialData`'s delete-then-reinsert finishes, the user's entered initial balance gets silently wiped back to $0.

**Fix:** replace the "read snapshot → filter/copy → wipe month → reinsert everything" pattern with targeted DAO calls that only touch the rows actually changing; if the snapshot-rewrite pattern must stay, guard all writes with a single `Mutex`.

### 🟠 High — No referential integrity anywhere
No `@Entity` in `data/model/` defines `@ForeignKey` or `@Index`. Deleting a wallet (`RoomFinanceRepository.kt:77-79`) only deletes the wallet row — `transactions.walletId/categoryId` and `wallet_monthly_configs.walletId` referencing it are left dangling. The UI degrades this gracefully to an `"Unknown"` label (`HomeScreen.kt:113-115`, `TransactionListScreen.kt:125-131`, `WalletManagementScreen.kt:102/106,186/196`) rather than crashing, but historical records become permanently mislabeled with no cleanup or reassignment path. There are also no indices on the columns every query filters by (`monthYear`, `walletId`, `categoryId`) — a full table scan on every query as data grows.

**Fix:** add `@Index` on filtered columns at minimum; add `@ForeignKey(onDelete = CASCADE or SET_NULL)` for transaction/budget references to wallets/categories/people, plus an explicit orphan-cleanup step on deletion.

### 🟡 Medium — Migration is fire-and-forget, unordered, and lies about success
`MigratingFinanceRepository.migrateData()` (`MigratingFinanceRepository.kt:29-65`) runs in an untracked `CoroutineScope(Dispatchers.IO).launch` from `init{}` with no completion signal exposed to the UI. It scans 3 sources in order (internal `finance_data/`, root filesDir, SAF-picked directory) and for any month present in more than one, **the later source silently overwrites the earlier one with no merge or conflict warning**. The `is_migrated_to_sql_v2` flag is set unconditionally at the end even if individual file imports threw (each swallowed via `printStackTrace()`), so a partially-failed migration can never be retried or detected.

**Fix:** make migration awaitable/observable by the UI, track per-file success, only mark "migrated" after full success, and surface (or resolve) conflicting-month collisions instead of silently picking the last source scanned.

### 🟡 Medium — Currency as `Double`, two inconsistent rounding strategies, zero test coverage
`Transaction.amount`, wallet balances, `CategoryBudget.budgetAmount`, and `SavingGoal` amounts are all `Double`. `FinanceViewModel.kt:20-23` defines a `BigDecimal`-via-string `round()`, but `MonthlyData.getWalletBalance()` (`MonthlyData.kt:31`) and the legacy-balance migration math (`RoomFinanceRepository.kt:115`) independently reimplement `Math.round(x*100.0)/100.0` — a different, less precise approach. `getWalletBalance()` re-sums the *entire* transaction history for a wallet on every call, so small binary floating-point drift compounds over a long-lived wallet's history. None of this arithmetic — transfer symmetry, rounding, the legacy-delta reconstruction — has any unit test coverage (`app/src/test/.../ExampleUnitTest.kt` is still the untouched Android Studio template stub).

**Fix:** store amounts as integer minor units (`Long` cents) or use `BigDecimal` end-to-end; consolidate to one rounding utility; add unit tests for transfer double-entry correctness and rounding edge cases — these are pure functions, so tests are cheap.

### 🟢 Low
- **`exportSchema = false`** (`AppDatabase.kt:19`) — no schema-history artifact for Room's own migration-testing workflow.
- **`CategoryBudget.kt` missing `@JsonClass(generateAdapter = true)`** while every other model has it — currently inert (this class is never Moshi-serialized directly) but fragile if that changes, especially once minification is enabled.
- **`Wallet`'s dual-constructor `@Ignore`d `legacyBalance`** pattern currently works (verified against KSP-generated `FinanceDao_Impl.kt`) but is an implicit, fragile trick rather than an explicit, documented one.
- **`JsonFinanceRepository` is dead code** — instantiated as `MigratingFinanceRepository`'s private field, never called after construction (see also Architecture §5).

---

## 2. Security

### 🔴 Critical — App-lock pattern stored in plaintext
`MainActivity.kt:95` — `prefs.edit().putString("app_pattern", pattern).apply()` stores the raw digit string (e.g. `"0125"`) in plain `SharedPreferences` (`finance_prefs.xml`), unhashed and unsalted, compared later via simple string equality (`PatternLockScreen.kt:76`). The app never needs the plaintext value back — only equality — so there's no functional reason to store it reversibly. Anything with file-level access to app-private storage (root, a storage-permission bug in another app, or a restored backup — see next finding) recovers the exact unlock pattern instantly.

**Fix:** generate a random per-install salt, store a `PBKDF2`/SHA-256 hash of `salt + pattern`, compare hashes on unlock. Better: derive an `AndroidKeyStore`-backed encryption key from the pattern instead of a comparable secret.

### 🔴 Critical — Unrestricted backup exposes the plaintext pattern and the entire financial DB
`AndroidManifest.xml:8-10` sets `android:allowBackup="true"`; both `backup_rules.xml` and `data_extraction_rules.xml` have all `<include>`/`<exclude>` content commented out — the unrestricted default. This makes the **entire app-private storage** — `finance_prefs.xml` (the plaintext pattern, `storage_uri`, `is_setup_complete`) and the full Room `finance-db` SQLite file (every wallet, transaction, budget, loan) — eligible for Android Auto Backup to the user's Google account, and extractable via `adb backup` on rooted/debuggable/pre-Android-12 devices. Compromise of the user's Google account (credential stuffing, token theft, SIM swap) is enough to obtain both the unlock pattern and the complete transaction history, with no on-device access ever required.

**Fix:** prefer `android:allowBackup="false"` for a finance app; if backup stays on, explicitly exclude `sharedpref` path `finance_prefs.xml` and `database` path `finance-db` (+ `-wal`/`-shm`) from both `<cloud-backup>` and `<device-transfer>`.

### 🟠 High — Database unencrypted at rest
`Room.databaseBuilder(...)` (`MainActivity.kt:50-53`) has no passphrase/`SupportFactory` — `finance-db` is a plain SQLite file. Combined with the backup exposure above, this is cleartext financial data recoverable by anything with root/forensic/backup access.

**Fix:** adopt SQLCipher for Android with a `SupportFactory` keyed by a passphrase generated and wrapped via `AndroidKeyStore` (e.g., an AES key in Keystore encrypting a random DB passphrase held in `EncryptedSharedPreferences`).

### 🟠 High — No `FLAG_SECURE`; "Privacy Mode" doesn't actually protect anything
Zero matches for `FLAG_SECURE` anywhere in the codebase. `LocalPrivacyMode` (`MainActivity.kt:69,106,109,126`) only swaps rendered text (`"$••••"` vs. the real amount) — it has no relationship to the window's screen-capture eligibility. Backgrounding the app leaves a real, unredacted balance screenshot in the OS Recents thumbnail regardless of Privacy Mode state, and screen-recording malware or accessibility-service spyware captures the live screen unimpeded. (This finding pairs with UI/UX §4 below: Privacy Mode is *also* not consistently applied even at the text-substitution level it does control — it's skipped entirely on the Loans and Category-budget screens.)

**Fix:** set `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, ...)` in `MainActivity.onCreate`, either unconditionally or toggled alongside Privacy Mode via a `SideEffect`.

### 🟠 High — No brute-force throttling, no biometric fallback, no pattern-recovery path
`PatternLockScreen.kt:75-83` — a wrong pattern only sets an error flag and resets; there's no attempt counter, delay, or lockout, so an on-device attacker (or an Accessibility-Service-scripted malicious app) can retry indefinitely against a bounded keyspace (9 dots, minimum 4, no "no-skip" rule enforced). There is no `BiometricPrompt` anywhere in the app, and no recovery flow if a user forgets their pattern — the only way back in is clearing app data, which destroys the sole local data store.

**Fix:** add exponential backoff after repeated failures (mirroring AOSP `LockPatternUtils`); add `androidx.biometric.BiometricPrompt` as a primary/alternate factor; add an explicit, clearly-labeled "reset" recovery path.

### 🟡 Medium — ~9 unused dependencies + vestigial `INTERNET` permission
`AndroidManifest.xml:5` declares `INTERNET`, but a full-tree grep found **zero** networking call sites despite `retrofit`, `converter-moshi`, `okhttp`, and `logging-interceptor` all being dependencies. Same story for `androidx.camera.*` (4 artifacts), `play-services-location`, `accompanist-permissions`, `androidx.datastore.preferences`, and `coil-compose` — all present in `build.gradle.kts`, none used anywhere in `src/main`. No CAMERA/location permissions are even declared, confirming these are fully inert, not just unused at runtime. This is unjustified attack surface (third-party CVE exposure for code that does nothing) and undermines the app's own "offline, local-only" trust story — `INTERNET` is exactly the permission a privacy-conscious user would flag first.

**Fix:** remove all of the above dependencies and the `INTERNET` permission. Keep plain `moshi.kotlin` + `moshi.kotlin.codegen` (still used for local JSON serialization) — do not confuse this with `converter-moshi` (the dead Retrofit converter).

### 🟡 Medium — Release build unobfuscated
`app/build.gradle.kts:27` — `isMinifyEnabled = false` in `release`, with `proguard-rules.pro` containing only unused template comments. The release APK decompiles cleanly, directly exposing the exact SharedPreferences keys, Room schema, and auth-gate logic that the other findings above rely on being hard to find.

**Fix:** set `isMinifyEnabled = true` and `isShrinkResources = true`; verify Moshi/Room's KSP-generated adapters still resolve post-shrink (should be safe since only `@JsonClass(generateAdapter = true)` codegen is used, no runtime reflection).

### 🟢 Low
- **Re-lock timer uses wall-clock time**: `System.currentTimeMillis()` (`MainActivity.kt:39-40,74-89,117-123`) is otherwise correctly implemented (persists across process death, re-locks properly on resume) but is manipulable by rolling the device clock back. Swap to `SystemClock.elapsedRealtime()`.
- **Exceptions silently swallowed via `printStackTrace()`** at 9+ sites across the repository layer (`JsonFinanceRepository.kt`, `MigratingFinanceRepository.kt`, `FinanceViewModel.kt`) — minor logcat info-disclosure on debuggable devices, and more importantly masks failures of security/data-integrity-relevant operations (a failed SAF write silently falls back to internal-only storage with no user-visible signal). Replace with `Log.e` gated by `BuildConfig.DEBUG` and surface failures as UI-visible error state.
- **SAF/DocumentFile handling verified clean**: `takePersistableUriPermission` is called correctly with both read+write flags (`SetupWizardScreen.kt:161-166`); `monthYear` used in filename construction is always machine-generated (`yyyy-MM`), never raw user text — no path-traversal exposure today. Worth preserving as a constraint (never wire free text into `monthYear`).

---

## 3. Functional Correctness

*(The DB-mechanics side of findings #1–#2 below is detailed in §1; this section captures the user-facing repro and additional functional-only bugs.)*

### 🔴 Critical — Claimed rollover feature does not exist; balances silently reset each month
`FinanceViewModel.closeMonthAndRollover()` (`FinanceViewModel.kt:64-66`) is a literal empty stub (`// Feature removed - functionality integrated into dynamic range loading`), confirmed to have zero call sites anywhere in the UI — so at least there's no dead button, but nothing replaced the capability either. `MonthlyData.getWalletBalance()` derives balance strictly from that month's `WalletMonthlyConfig.initialBalance`, and nothing ever copies a previous month's ending balance forward when a new month is created. `.agent/plan.md:19,53` claims this was completed as "Monthly Ledger & Rollover."

**Repro:** Finish setup with Wallet "Cash" = $500. Add a $100 expense (balance correctly shows $400). Navigate to next month via Statistics' month chevron. The new month has no `WalletMonthlyConfig` row for Cash, so balance resets to $0 — the $400 continuity is lost, with no "you're viewing a past/future month" indicator anywhere to warn the user.

**Fix:** on first read of a month with no wallet config, seed `initialBalance` from the previous month's derived ending balance; add a visible current-month indicator.

### 🟠 High — Deleting a wallet has no confirmation and silently deletes money from Total Balance
`WalletManagementScreen.kt:74,158-159` wires the delete icon directly to `viewModel.deleteWallet(...)` with no confirmation dialog. Because there are no foreign keys (§1), the delete doesn't cascade, and because Total Balance sums only over *surviving* wallets while Statistics sums income/expense over *all* historical transactions:

**Repro:** Wallet A=$100, B=$0. Transfer $50 A→B (double-entry verified correct: A=$50, B=$50, Total=$100). Delete Wallet B (one tap, no confirmation). Total Balance now reads $50 — **$50 of net worth vanishes with no expense transaction anywhere to explain it** — while B's old transactions still show up elsewhere labeled "Unknown" wallet instead of being cleaned up or flagged.

**Fix:** add a confirmation dialog warning about referencing transaction count; block deletion of a wallet with nonzero balance/history, or offer reassignment/archival instead of a silent hard delete.

### 🟠 High — Form state lost on process death
Project-wide, `rememberSaveable` is used only for `isUnlocked`/`isPrivacyMode` in `MainActivity.kt`. `TransactionEntryScreen.kt:34-40` (amount, note, type, wallet/category/person selection) and `SetupWizardScreen.kt:37,42-44` (wizard step, entered wallets, selected categories) all use plain `remember`, so a half-typed transaction or in-progress onboarding is silently discarded if the OS reclaims the process while backgrounded (a very ordinary occurrence, not an edge case).

**Fix:** switch these to `rememberSaveable` (with a custom `Saver` for the `Wallet`/`Category` lists as needed).

### 🟡 Medium — Loan transactions always display category "Unknown"
`TransactionEntryScreen.kt:238` hardcodes `categoryId = "LOAN"` — a literal string that matches no real `Category.id` — for `LOAN_GIVEN`/`LOAN_TAKEN`. Every category lookup elsewhere falls back to `"Unknown"` since nothing ever matches. **Fix:** introduce a real synthetic category per loan direction, or special-case rendering the same way `TRANSFER` already is (`HomeScreen.kt:224`).

### 🟡 Medium — No dedicated loan-repayment flow
`LoanManagementScreen.kt` only supports Add/Delete Person; a repayment must be recorded as a fresh, oppositely-directed loan transaction against the same person, which nets the balance correctly but permanently mislabels the repayment as a new loan in history. **Fix:** add an explicit "Record Repayment" action or a dedicated transaction type.

### 🟡 Medium — Saving-goal progress is fully manual and unvalidated
`SavingGoal.currentAmount` is only ever changed via a manual "Update Progress" dialog (`SavingGoalsScreen.kt:135-144,176-202`) with no bounds validation (can be set arbitrarily high or negative) and no connection to actual transactions/wallet balances. **Fix:** either link goal progress to real transaction/wallet data, or clearly label it as manual and add basic input bounds.

### 🟢 Low
- **No delete confirmation anywhere** — see UI/UX §4 for the consolidated cross-app finding.
- **Edit dialogs skip validation that creation dialogs enforce**: `WalletEditDialog`/`CategoryEditDialog` allow blank names (`WalletManagementScreen.kt:262-266`, `CategoryManagementScreen.kt:272-276`); `TransactionEditDialog` (`TransactionListScreen.kt:409-421`) has no `amount > 0` gate, unlike creation. Mirror creation-time validation in the edit paths.
- **`TransactionEditDialog` allows re-picking the same wallet as a transfer's own destination** (`TransactionListScreen.kt:374-382`) — nets to a harmless no-op given the symmetric math, but should be rejected as invalid input rather than silently accepted.

### ✅ Verified clean (functionality)
Double-entry transfer math is symmetric and can't create/destroy money, including for self-transfers; zero/negative amounts are correctly blocked at creation time; every `!!` non-null assertion found in `ui/screen/` is immediately preceded by a same-scope null check and is not a realistic crash path; no unguarded list-index access was found.

---

## 4. UI/UX (benchmarked against transactional/fintech app conventions)

### 🟠 High — No confirmation on any destructive action, anywhere
Every delete (wallet, category, person, saving goal, transaction) fires immediately on a single icon tap with no "Are you sure?" and no undo — `WalletManagementScreen.kt:74,158`, `CategoryManagementScreen.kt:85,167`, `SavingGoalsScreen.kt:60,109`, `LoanManagementScreen.kt:78,161`, `TransactionListScreen.kt:149,398-404`. Given this is irreversible financial record-keeping, this is the single most consequential UX gap. **Fix:** wrap every delete in a shared `AlertDialog` confirmation (the app already uses `AlertDialog` extensively elsewhere) or add swipe-to-delete with an undo snackbar.

### 🟠 High — Mandatory pattern lock, no biometric, no recovery path
Every established finance app offers biometric unlock as the primary friction-reducer with PIN/pattern as fallback; this app inverts that (see Security §10) with zero fallback and no in-app recovery if forgotten — the only way back in is clearing app data, destroying the entire local database.

### 🟠 High — Pattern-lock screen is fully inaccessible to screen readers, and gives no feedback during normal unlock
The entire pattern grid is a single `Canvas` (`PatternLockScreen.kt:88`) with no semantics/`contentDescription` — the one screen every user must pass through is unusable via TalkBack. Separately, during a normal (correct) unlock, path/dot rendering is deliberately suppressed (`:104-105,134`) so the user gets **zero visual feedback while dragging**, only finding out their input registered after lifting their finger — stricter than even AOSP's own pattern lock, which shows the path while still hiding the underlying grid values. **Fix:** add an accessible alternative input path; show drag feedback during unlock, reserving "no feedback" only where truly needed for security.

### 🟠 High — Privacy Mode is inconsistently honored
`LocalPrivacyMode` masking is applied on Home, Saving Goals, Statistics, Wallet Management, and shared transaction-amount components — but **not on Loans & Debts** (net balance and per-person "Owes you $X" — `LoanManagementScreen.kt:140-141`) or **Category budgets** (`CategoryManagementScreen.kt:185`). A user who enables Privacy Mode before showing their screen to someone still leaks exact numbers on two full feature areas. **Fix:** route these displays through the same masking pattern already used elsewhere (`StandardTransactionAmount` / `SharedComponents.kt:37`).

### 🟠 High — Onboarding promises storage the app no longer delivers, and blocks progress on it
`SetupWizardScreen.kt:173` tells the user their data is *"saved as monthly JSON files… select a folder to keep them portable and transparent,"* and the `Next` button is disabled until a folder is picked (`:141`) — but per Architecture §1 below, that folder is read once during migration and never touched again; Room is the real store. A non-technical first-time user is forced through Android's SAF folder-picker dialog for a promise the app doesn't keep. **Fix:** either make this step optional/remove it entirely, or rewrite the copy to accurately describe today's behavior.

### 🟡 Medium — Raw JSON paste-import box exposed as a normal feature
A multi-line "paste your monthly data JSON here" `AlertDialog` sits behind a `FileDownload` icon in the main Statistics toolbar (`StatisticsScreen.kt:95-96,211-242`) with no format guidance or validation feedback — reads as a leftover developer/debug affordance shipped to production. **Fix:** remove from the main toolbar or move behind an explicit "Advanced" section with documentation.

### 🟡 Medium — Non-functional color pickers
In `AddPersonDialog` (`LoanManagementScreen.kt:189-203`), the color swatches have no `.clickable` modifier — `selectedColor` can never actually change from the default, so "Select Color" is a broken affordance every user will notice. `WalletListScreen`'s `AddWalletDialog` (`:151-161`) has the same issue plus an explicit "simplified for now" comment (this screen is also dead/unreachable — see next finding). **Fix:** add `.clickable { selectedColor = color }`, matching the already-working pattern in `WalletEditDialog`/`CategoryEditDialog`.

### 🟡 Medium — Dead, unreachable screen that bypasses Privacy Mode
`WalletListScreen.kt` is registered in the `NavHost` (`MainActivity.kt:288-293`) but nothing navigates to it — the drawer and Home both route to `WalletManagementScreen` instead. It shows raw unmasked balances with no `LocalPrivacyMode` check and the broken color picker above. **Fix:** delete the file, or if a lightweight read-only view is wanted, wire it up properly and apply the same privacy/color-picker fixes.

### 🟡 Medium — 19-color personalization palette has no contrast safety net
Several palette entries (`#FFEB3B` yellow, `#CDDC39` lime, `#8BC34A` light green — defined per-screen around `WalletManagementScreen.kt:222-225`) are used as backgrounds under white icon/text with no luminance check — computed contrast for white-on-`#FFEB3B` is ~1.22:1 (needs ≥3:1 for icons, ≥4.5:1 for text). Since users pick these colors themselves for every wallet/category/person, a portion of the palette guarantees illegible UI. **Fix:** compute relative luminance per swatch and switch to a dark foreground on light backgrounds, or curate the palette to swatches that all pass contrast against a fixed white foreground.

### 🟡 Medium — No locale-aware currency formatting; inconsistent even internally
Every screen hand-builds `"$" + String.format(...)` with a hardcoded `$` (`SharedComponents.kt:55` and repeated across `HomeScreen.kt`, `StatisticsScreen.kt`, `WalletManagementScreen.kt`, `LoanManagementScreen.kt`) — zero use of `NumberFormat`/`Currency` anywhere, so no non-USD currency is possible. `CategoryManagementScreen.kt:185` uniquely uses `Locale.getDefault()` instead of `Locale.US` like every other screen, so on an EU-locale device the app would render `"$12,50"` on one screen and `"$12.50"` on the adjacent one. **Fix:** introduce one shared currency-formatting utility using `NumberFormat.getCurrencyInstance()`.

### 🟡 Medium — Missing empty states on 4 of 6 list screens
The shared `EmptyState` component is used on Home and Saving Goals but absent from Transaction List, Wallet Management, Category Management, and Loan Management — a first-run user or a filtered-to-zero-results state on these screens shows a bare header with nothing below it, looking broken rather than intentional. **Fix:** reuse the existing `EmptyState` component consistently.

### 🟢 Low
- Auto-lock timeout (5 min) is hardcoded, not user-configurable (`MainActivity.kt:40`) — no settings screen exists at all besides the Privacy Mode toggle.
- Transaction search only matches the note field (`TransactionListScreen.kt:117`) — searching a category or wallet name or amount returns nothing.
- Loan balance summary card uses income/expense green/red color vocabulary for "owed to you / you owe" with no inline label at the summary level (per-person rows do label it) — a quick color-only read could be misinterpreted.

---

## 5. Architecture, Dependencies & Practicality

### 🔴 High — Storage architecture is internally contradictory (root cause of UI/UX §"onboarding" finding above)
Onboarding's SAF folder picker (`SetupWizardScreen.kt:159-173`) and its "portable JSON" copy describe an architecture that no longer exists. `MigratingFinanceRepository.kt:22-27,63,83-85` confirms the picked directory is read exactly once (gated by `is_migrated_to_sql_v2`) and that every actual write, forever after, goes through `roomRepository.saveMonthlyData` — the SAF directory is never touched again. **Fix:** remove the onboarding storage step and its SAF plumbing entirely (recommended, since Room is now the real source of truth), or build a genuine ongoing export/sync if portability is still a real goal.

### 🟠 High — `JsonFinanceRepository.kt` is ~220 lines of fully dead code
Constructed as `MigratingFinanceRepository`'s private `jsonRepository` field (`MigratingFinanceRepository.kt:19`) but never called after construction — confirmed via full-repo grep. Also allocates a `CoroutineScope`, `Mutex`, and `MutableStateFlow` on every app start for zero benefit. **Fix:** delete the file and the field; the one-time migration logic already reads/parses JSON directly via `moshi`, independent of this class.

### 🟠 High — ~9 unused dependencies (duplicate of Security §7 — architectural framing)
Same finding as Security §"unused dependencies," from the build-hygiene angle: retrofit, converter-moshi, okhttp, logging-interceptor, all 4 androidx.camera artifacts, play-services-location, accompanist-permissions, androidx.datastore.preferences, and coil-compose are declared with zero usage anywhere in `src/main` — inflating APK size and build time for nothing. **Fix:** remove all of them (keep plain `moshi.kotlin`/`moshi.kotlin.codegen`).

### 🟡 Medium — `importFromJson`, `closeMonthAndRollover`, `clearMonthData` are dead/no-op interface members
`FinanceRepository.importFromJson()` is implemented by all three repository classes but never called anywhere — the one real "import JSON" feature (`StatisticsScreen.kt:211-235` → `FinanceViewModel.importDataFromJson`) bypasses the interface method entirely and duplicates its logic inline. `RoomFinanceRepository.importFromJson` in particular is a silent no-op landmine if anyone ever does call it. `FinanceViewModel.closeMonthAndRollover()` (empty stub, contradicts `.agent/plan.md`'s "COMPLETED" rollover claim — see Functionality §1) and `RoomFinanceRepository.clearMonthData()` (empty stub, zero callers) round out the pattern. **Fix:** delete all three; keep the working import logic where it actually lives.

### 🟡 Medium — Release build ships unminified (duplicate of Security §"release build" — architectural framing)
`isMinifyEnabled = false` despite a ProGuard file being wired up (containing only unused template comments) — gives a false impression that shrinking is configured when it's both disabled and empty. **Fix:** enable minification with real `-keep` rules, or remove the scaffolding until it's used.

### 🟡 Medium — Zero real test coverage of money-math logic
`ExampleUnitTest.kt`/`ExampleInstrumentedTest.kt` are still the untouched Android Studio template stubs. `MonthlyData.getWalletBalance()`, `Double.round()`, and the legacy-balance-delta migration math are all untested pure functions handling exactly the kind of arithmetic where silent off-by-cent or sign errors are most damaging and least visible. **Fix:** add unit tests for transfer double-entry correctness, rounding edge cases, and migration math — cheap ROI, no Android framework dependency needed.

### 🟡 Medium — `FinanceRepository` abstraction has one live implementation with an inconsistently-honored contract
Now that `JsonFinanceRepository` is dead, the interface abstracts over a single real backend (Room via `MigratingFinanceRepository`) — ~380 lines of indirection for one implementation. Worse, the two concrete repos give the *same* `saveMonthlyData` method meaningfully different semantics: JSON's version did an in-place single-field patch; Room's version does a full delete-and-reinsert of the entire month (root cause of the stale-snapshot race in §1). **Fix:** collapse to a single Room-backed repository, or explicitly document `saveMonthlyData`'s full-month-replace contract so a future implementation can't silently diverge again.

### 🟢 Low
- Systemic `catch (e: Exception) { e.printStackTrace() }` pattern (9+ sites in the data layer) — silently absorbs I/O/parse failures with no user-facing error state; consolidate into propagated `Result`/error-flow handling (see also Security §"exceptions swallowed").
- `StatisticsScreen.kt` (551 lines) mixes chart composables, aggregation logic, color-parsing helpers, and the JSON-import dialog in one file; `FinanceViewModel.kt` (247 lines) handles every entity type with no per-feature separation — not unmanageable at current scope (~30 files total) but no natural extension seam for the next entity type.
- `CategoryBudget.kt` missing `@JsonClass` and `Wallet`'s dual-constructor trick — see §1 Database, Low.
- Stray unused import of `JsonFinanceRepository` in `MainActivity.kt:26` — corroborates the broader leftover-JSON-path pattern.

---

## Recommended Remediation Roadmap

**Phase 1 — Stop the data loss (do first, these are active bugs, not hardening):**
1. Wire up `deleteCategoryById`/`deletePersonById`/`deleteSavingGoalById` to the corresponding ViewModel delete functions.
2. Wrap `RoomFinanceRepository.saveDataToSql()` in `db.withTransaction { }`.
3. Replace the "snapshot → wipe month → reinsert everything" pattern with targeted DAO writes, or guard it behind a single `Mutex`.
4. Rebuild month-to-month balance continuity (seed each new month's `WalletMonthlyConfig` from the prior month's ending balance).
5. Add confirmation dialogs to every destructive action.
6. Add a real `Migration` path and stop relying on `fallbackToDestructiveMigration()`.

**Phase 2 — Security hardening (well-known checklist, no exotic work):**
1. Replace plaintext pattern storage with a salted hash (or Keystore-derived key).
2. Add backup exclusions for `finance_prefs.xml` and `finance-db` (or disable `allowBackup`).
3. Set `FLAG_SECURE` on the window.
4. Encrypt the Room database (SQLCipher + Keystore-wrapped passphrase).
5. Add biometric unlock + brute-force throttling + a recovery path for the pattern lock.
6. Enable `isMinifyEnabled` for release with real keep rules.

**Phase 3 — Cleanup (subtractive, low risk):**
1. Delete `JsonFinanceRepository.kt`, the SAF onboarding step, and the empty-stub methods (`closeMonthAndRollover`, `clearMonthData`, `importFromJson`).
2. Remove the ~9 unused dependencies and the `INTERNET` permission.
3. Add unit tests for the money-math functions.
4. Move currency amounts to `Long` cents or `BigDecimal`; unify rounding.

**Phase 4 — UX polish:**
1. Consistent Privacy Mode coverage across all screens.
2. Fix non-functional color pickers; add missing empty states.
3. Locale-aware currency formatting via `NumberFormat`.
4. Accessibility pass on the pattern-lock screen; contrast-check the personalization palette.
5. Add foreign keys/indices once the delete-cascade behavior above is decided.

---

## What's Already Working Well

- Material 3 visual language is consistent across screens (shared card shapes, section headers, `StandardTransactionAmount` component).
- Double-entry transfer math (`MonthlyData.kt:25-28`) is symmetric and cannot create or destroy money, including for self-transfers.
- Input validation on transaction *creation* (as opposed to editing) correctly blocks zero/negative amounts.
- SAF `takePersistableUriPermission` is called correctly with the right flags; no path-traversal exposure in JSON filename construction.
- The re-lock timeout logic correctly survives process death (persisted `lastBackgroundTime`, re-checked on resume) — its only real gap is using wall-clock instead of monotonic time.
- No unguarded `!!`/list-index crash risks were found in the UI layer — the app is stable even where it's functionally wrong.
