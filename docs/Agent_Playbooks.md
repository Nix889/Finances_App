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
> 2. **Database:** Update `FinanceDao` and `AppDatabase`. Bump `version` (currently 11), add a `Migration` in `Migrations.kt`, append it to `ALL_MIGRATIONS`, and keep the exported schema JSON in `app/schemas/`. Never use destructive fallback.
> 3. **Repository:** Update `FinanceRepository` (interface) and `RoomFinanceRepository` (implementation).
> 4. **ViewModel:** Expose a function in `FinanceViewModel` for the new feature. Use targeted single-entity writes, not rewrite-the-whole-month.
> 5. **UI:** Create a new Screen in `ui/screen/` and add it to `ui/navigation/Screen.kt` and `MainActivity.kt`."

## Playbook 3: Changing Calculation Logic
> [!CAUTION]
> Calculations affect your financial data.
> "I want to change how [Calculation, e.g., 'Monthly Balance'] is computed.
> **Rules:**
> 1. ALL currency math must use `.round()` from `Money.kt`.
> 2. Primary balance logic is in `MonthlyData.getWalletBalance`.
> 3. Verify that changes don't break the 'carry forward' logic (`ensureMonthSeeded` in `RoomFinanceRepository`).
> 4. Add or update unit tests (see `MonthlyDataTest`, `MoneyTest`)."

## Playbook 4: Security or Auth Changes
> "I want to modify the [Login/Security] flow.
> **Context:**
> 1. Authentication logic is handled in `MainActivity.kt` (using Pattern/Biometric).
> 2. Pattern hashing logic is in `util/PatternSecurity.kt`.
> 3. Biometric wrappers are in `util/BiometricAuth.kt`."

## Playbook 5: Changing Transaction Entry
> "I want to change how transactions are entered/edited.
> **Context:**
> 1. The form lives in `ui/screen/TransactionFormContent.kt`; it is hosted by `TransactionEntryScreen`, which handles create, batch and edit (`transactionId` route argument).
> 2. Amount input uses `NumericKeypad` + `MathEvaluator`.
> 3. Batch saves go through `FinanceViewModel#addTransactions` -> `insertTransactions` (atomic). Mutate transactions only via ViewModel methods so the undo snackbar fires.
> 3b. Any change to how a transaction affects balances must keep `TransactionImpact.kt` and `RoomFinanceRepositoryTest` in sync.
> 4. Keep the amount display pinned and the keypad a sibling of the pager (never an overlay); keep the wide (>= 600dp) layout working. Use `TransactionDraft.from/toTransaction` for conversions and add new draft fields to the saver (`draftToList/draftFromList`).
> 5. See `docs/Transaction_UX_Review.md` for the improvement backlog."
