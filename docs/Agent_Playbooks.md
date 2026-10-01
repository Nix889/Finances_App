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
> 2. **Database:** Update `FinanceDao` and `AppDatabase`. If needed, add a migration in `Migrations.kt`.
> 3. **Repository:** Update `FinanceRepository` (interface) and `RoomFinanceRepository` (implementation).
> 4. **ViewModel:** Expose a function in `FinanceViewModel` for the new feature.
> 5. **UI:** Create a new Screen in `ui/screen/` and add it to `ui/navigation/Screen.kt` and `MainActivity.kt`."

## Playbook 3: Changing Calculation Logic
> [!CAUTION]
> Calculations affect your financial data.
> "I want to change how [Calculation, e.g., 'Monthly Balance'] is computed.
> **Rules:**
> 1. ALL currency math must use `.round()` from `Money.kt`.
> 2. Primary balance logic is in `MonthlyData.getWalletBalance`.
> 3. Verify that changes don't break the 'carry forward' logic in `RoomFinanceRepository.rollForwardBalance`."

## Playbook 4: Security or Auth Changes
> "I want to modify the [Login/Security] flow.
> **Context:**
> 1. Authentication logic is handled in `MainActivity.kt` (using Pattern/Biometric).
> 2. Pattern hashing logic is in `util/PatternSecurity.kt`.
> 3. Biometric wrappers are in `util/BiometricAuth.kt`."
