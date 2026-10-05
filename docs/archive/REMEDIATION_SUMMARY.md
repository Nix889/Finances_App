> **Archived 2026-10-05 - closed.** Describes the state right after the audit remediation (Room schema v5). Superseded by `UPDATES.md` and `docs/App_Architecture.md`.

# Remediation Summary — Vibrant Finance Manager

> **Status note (2026-10-01):** this summary reflects the state right after the audit remediation (Room schema v5). Later work (expense subcategories, the savings rebuild, per-month budgets, batch transaction entry; schema now v11) is documented in `docs/`. Git history is no longer the single "remediation" commit described below.

Implements the fixes from `AUDIT_REPORT.md`. 42 files changed (+1652/-957 lines). Verified with:
`./gradlew assembleDebug assembleRelease testDebugUnitTest lintDebug` — all pass, 0 lint errors, 13/13 unit tests pass.
Debug APK: 20.2MB. **Release APK (minified): 2.6MB** — down from an unminified build that would have shipped ~9 unused libraries.

Changes are staged in git (not committed) at a repo initialized specifically for this session, with the pre-remediation state preserved in the first commit (`git log` / `git diff HEAD` to review everything).

## Fixed

**Data loss / correctness (Critical & High)**
- Deleting a category, person, or saving goal now actually deletes the row — wired the existing-but-unused DAO delete methods into the repository/ViewModel instead of the list-filter-and-full-rewrite pattern that silently no-op'd them.
- Wallet balances now carry forward month to month (`FinanceRepository.ensureMonthSeeded`) instead of resetting to $0 on navigation — this is the "rollover" the project brief claimed was done but wasn't.
- `RoomFinanceRepository`'s multi-step writes are wrapped in `db.withTransaction {}` — a process death mid-save can no longer leave a month half-deleted.
- Replaced the "read a StateFlow snapshot → wipe the month → reinsert everything" pattern (root cause of a lost-update race with direct transaction inserts) with targeted single-entity DAO calls for every category/person/goal/budget mutation.
- Wallet delete now checks for referencing transactions first and requires explicit confirmation naming the count; confirmed cascades delete *both* legs of any transfer touching that wallet (previously deleting a wallet with a transfer partner made money vanish from Total Balance with no explaining transaction).
- Added real Room `Migration(4, 5)` (adds indices on `monthYear`/`walletId`/`categoryId`/`personId`) and removed `fallbackToDestructiveMigration()` — the next schema change no longer wipes user data. `exportSchema = true` now, with schemas checked into `app/schemas/`.
- Legacy-JSON migration now tracks per-file success and only marks itself "done" if every file imported cleanly (previously a partial failure was silently marked complete and could never retry).

**Security (Critical & High)**
- App-lock pattern is now a salted PBKDF2 hash (`util/PatternSecurity.kt`), never stored in plaintext. Any existing plaintext pattern is transparently migrated to a hash on first launch after the update.
- `android:allowBackup="false"` — the plaintext-pattern-turned-hash and the full financial database are no longer eligible for Android Auto Backup or `adb backup`. (Trade-off: no automatic OS-level backup across device changes; see Deferred.)
- `FLAG_SECURE` set on the window — balances no longer appear in the Recents-app thumbnail or screen recordings, independent of the Privacy Mode toggle.
- Added brute-force lockout (exponential backoff starting at 30s after 5 wrong attempts, capped at 5 minutes) and biometric unlock (`BiometricPrompt`) as an alternative to the pattern.
- Added a "Forgot pattern?" recovery flow — a full local wipe with explicit double-confirmation, since a hashed pattern can no longer be recovered in place.
- Re-lock timer now uses `SystemClock.elapsedRealtime()` instead of wall-clock time (no longer defeatable by changing the device clock).
- `isMinifyEnabled = true` / `isShrinkResources = true` for release builds, with real ProGuard rules for Moshi; verified `assembleRelease` succeeds.
- Removed the `INTERNET` permission and 9 unused dependencies (Retrofit, OkHttp, CameraX ×4, Play Services Location, Accompanist Permissions, DataStore, classic Material Components, Coil) that had zero usage anywhere in the app — this is what took the release APK from bloated-and-unminified down to 2.6MB.

**Functionality / UX**
- Confirmation dialogs added before every destructive action (wallet, category, person, saving goal, transaction delete) — previously all fired immediately on tap.
- Privacy Mode now consistently masks amounts on the Loans & Debts and Category budget screens (previously skipped there).
- Loan transactions (`LOAN_GIVEN`/`LOAN_TAKEN`) no longer display category "Unknown" — removed the hardcoded `"LOAN"` categoryId literal and added a shared `transactionDisplayLabel()` used everywhere a transaction is shown, so transfers and loans get real labels instead of a failed category lookup.
- Fixed two non-functional color pickers (`AddPersonDialog` swatches had no `.clickable`) and deleted `WalletListScreen.kt` (dead, unreachable, showed unmasked balances).
- Setup wizard: removed the "pick a storage folder" step entirely — it promised portable JSON storage the app hasn't delivered on since migrating to Room, and blocked onboarding on a folder picker that's just confusing for a first-time user. Wizard is now 2 steps instead of 3. The wizard's "Finish" now does one atomic `seedInitialData` call instead of two racing fire-and-forget writes (previously could silently zero out a wallet's entered starting balance).
- `TransactionEntryScreen` form state now survives rotation/process death (`rememberSaveable` instead of `remember`).
- Pattern-lock screen: each dot is now an independently focusable/tappable element with a screen-reader label (previously a bare `Canvas` gesture, fully inaccessible to TalkBack); drag now shows feedback during normal unlock too, not just during setup.
- Unified all currency display through one `formatCurrency()`/`formatCurrencyOrMask()` utility (`NumberFormat`-based) — fixes a real Locale.US-vs-Locale.getDefault() inconsistency that could show `$12.50` on one screen and `$12,50` on the next.
- Added a `readableForegroundOn()` contrast check so wallet/person icons and initials switch to a dark foreground on light swatches (yellow/lime/light-green) instead of unreadable white-on-light.
- Added missing empty states (Transaction List, Wallet Management, Category Management, Loan Management).
- Moved the raw-JSON paste-import feature out of the main Statistics toolbar into a labeled "Advanced" section at the bottom of the screen.
- `TransactionEditDialog`: added validation matching creation (amount > 0, wallet/category required), excludes a transfer's destination wallet from the source picker, delete now confirms.
- Search on Transaction List now matches category/wallet/amount, not just the note field.
- Loan summary card states "You are owed" / "You owe" explicitly instead of relying on color alone.
- Unified the two disagreeing rounding implementations (`Math.round(x*100)/100` vs. `BigDecimal`) into one `Double.round()` in `util/Money.kt`.
- Deleted dead code: `JsonFinanceRepository.kt` (~200 lines, never called post-construction), `WalletListScreen.kt`, `closeMonthAndRollover()`/`clearMonthData()`/the `importFromJson` interface method (all empty stubs or unused), `Screen.WalletList` nav route.
- Added unit tests for the previously-untested money math: `MoneyTest`, `MonthlyDataTest` (transfer double-entry symmetry, self-transfer, income/expense/loan deltas), `PatternSecurityTest`.

## Deferred (flagged, not attempted)

These two were explicitly called out in the audit as large enough to warrant their own dedicated pass rather than being bundled into this one:

1. **Database encryption at rest.** The Room/SQLite database is still unencrypted on disk. With `allowBackup=false` the exposure is now limited to on-device access (root/forensic/debuggable-build), which is a much smaller window than before, but a proper fix (SQLCipher + an `AndroidKeyStore`-wrapped passphrase) is a self-contained project with its own migration-of-existing-data concerns and needs on-device testing to verify. Worth doing next.
2. **Currency as `Double`.** Rounding is now unified and tested, which removes the *inconsistency* bug, but amounts are still stored/summed as `Double` rather than integer cents or `BigDecimal`. Converting touches nearly every model, screen, and arithmetic site in the app — a bigger, separate change.

Smaller, lower-severity items not addressed (all were Low severity in the original audit):
- No dedicated "record a loan repayment" flow (still modeled as an opposite-direction loan transaction).
- Saving goal progress is still manually entered rather than derived from transactions.
- Auto-lock timeout (5 min) is still hardcoded, not user-configurable (there's no settings screen at all yet).
- The setup wizard's wallet/category list state still isn't `rememberSaveable` (would need `Wallet`/`Category` to be `Serializable`/`Parcelable` plus custom Savers) — lower priority than `TransactionEntryScreen` since it's a one-time, much shorter flow now (2 steps instead of 3).
