# Agent Playbooks: How to Guide Improvements

If you want an AI agent to help you modify the app, copy-paste the relevant instructions below.

## Playbook 1: Modifying the UI (Visuals)
> "I want to change the look of [Screen Name].
> **Rules:**
> 1. Use the existing theme in `ui/theme/`.
> 2. Reuse components from `ui/components/SharedComponents.kt` if possible.
> 3. Ensure the UI respects `LocalPrivacyMode.current` for masking money amounts.
> 4. Use `Material3` components exclusively."

## Playbook 2: Adding a New Feature (Full Stack)
> "I want to add a feature for [Feature Description, e.g., 'Tracking Subscriptions'].
> **Steps:**
> 1. **Model:** Add a new data class in `data/model/`.
> 2. **Database:** Update `FinanceDao` and `AppDatabase`. Bump `version` (currently 16), add a `Migration` in `Migrations.kt`, append it to `ALL_MIGRATIONS`, and keep the exported schema JSON in `app/schemas/`. Never use destructive fallback. Bump `BACKUP_FORMAT_VERSION` if the backup bundle changes, and add a `MigrationTest` case (instrumented tests run on an emulator only: they uninstall the app).
> 3. **Repository:** Update `FinanceRepository` (interface) and `RoomFinanceRepository` (implementation).
> 4. **ViewModel:** Put rules in a use case in `domain/` (or a pure function) and expose a thin function on the feature ViewModel; run the write on `AppScope`, never `viewModelScope`. Use targeted single-entity writes, not rewrite-the-whole-month.
> 5. **UI:** Create a new Screen in `ui/screen/` and add it to `ui/navigation/Screen.kt` and `MainActivity.kt`."

## Playbook 3: Changing Calculation Logic
> [!CAUTION]
> Calculations affect your financial data.
> "I want to change how [Calculation, e.g., 'Monthly Balance'] is computed.
> **Rules:**
> 1. ALL currency math must use `.round()` from `Money.kt`.
> 2. Primary balance logic is in `MonthlyData.getWalletBalance`.
> 3. Verify that changes keep balances correct (`data/balance/WalletBalances.kt`; balances are computed from checkpoints, not carried forward).
> 4. Add or update unit tests (see `MonthlyDataTest`, `MoneyTest`)."

## Playbook 4: Security or Auth Changes
> "I want to modify the [Login/Security] flow.
> **Context:**
> 1. The lock rules are in `domain/AppLock.kt` (tests: `AppLockTest`); `MainActivity.kt` gates the UI and `ui/screen/LockScreens.kt` holds the screens.
> 2. Pattern hashing logic is in `util/PatternSecurity.kt`.
> 3. Biometric wrappers are in `util/BiometricAuth.kt`."

## Playbook 5: Changing Transaction Entry
> "I want to change how transactions are entered/edited.
> **Context:**
> 1. The form lives in `ui/screen/TransactionFormContent.kt`; it is hosted by `TransactionEntryScreen`, which handles create, batch and edit (`transactionId` route argument).
> 2. Amount input uses `NumericKeypad` + `MathEvaluator`.
> 3. Batch saves go through `TransactionsViewModel#addTransactions` (-> `RecordTransactions`) -> `insertTransactions` (atomic). Mutate transactions only via ViewModel methods so the undo snackbar fires.
> 3b. Any change to how a transaction affects balances must keep `signedEffect`, `WALLET_MONTH_DELTAS_SQL` and `MonthlyData.walletBalances` in sync (and their tests).
> 4. Keep the amount display pinned and the keypad a sibling of the pager (never an overlay); keep the rail layout (landscape/tablet) working and do not re-stack inset modifiers (single `safeDrawing`). Use `TransactionDraft.from/toTransaction` for conversions and add new draft fields to the saver (`draftToList/draftFromList`).
> 5. Leftover ideas from the original UX review are in `docs/archive/Transaction_UX_Review.md`."

## Playbook 6: Adding a Setting
> "I want a new setting for [thing].
> **Steps:**
> 1. Add the field (with a default) to `AppSettings` and read/write it in `SettingsRepository` (new key, tolerate a missing/corrupt value).
> 2. Add the control to the right section of `ui/screen/SettingsScreen.kt` (`SettingsSwitchRow`, segmented buttons or chips) using `SettingsViewModel.update`.
> 3. Consume it with `LocalAppSettings.current` (UI) or via the repository (non-UI); never read SharedPreferences directly from screens.
> 4. If it must apply before the UI composes (like currency), apply it in `MainActivity` next to `CurrencyConfig.set`.
> 5. Extend `SettingsRepositoryTest`; settings live in `app_settings`, which is intentionally not cleared by a full reset."

## Playbook 7: Changing Savings
> "I want to change how savings work.
> **Rules:**
> 1. Money rules live in `data/savings/SavingsMath.kt` (pure functions with `SavingsMathTest`/`PotLinkTest`); change them there first and keep the tests green.
> 2. A pot's balance is **always** the sum of its `SavingEntry` rows - never store a balance. A wallet's reserved amount is the sum of its active pots.
> 3. Any transaction that changes a pot must go through `TransactionsViewModel.addTransactions/updateTransaction` with `PotEntryPlan`s so entries stay atomic with the transaction and undoable.
> 4. Schema changes need a Room migration, an exported schema JSON, `MigrationTest`, and a `BACKUP_FORMAT_VERSION` bump (old files must still restore).
> 5. Reserving is *allocation only*; do not move money between wallets implicitly."

## Playbook 8: Changing Dependencies
> "I want to add or upgrade [library].
> **Rules:**
> 1. Versions live in `gradle/libs.versions.toml`; keep the Compose BOM current enough that libraries such as Vico do not raise Compose above it at runtime. `verifyComposeVersionAlignment` fails the build when compile and runtime Compose versions differ.
> 2. After a bump run `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease`, then open Settings, the transaction form, a chart tab and an export on a device (a missing method only fails when that screen opens).
> 3. Never run `connectedAndroidTest` on a phone with real data: it uninstalls the app. Use an emulator."
