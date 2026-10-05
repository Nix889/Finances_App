> **Archived 2026-10-05 - closed.** The original build plan (formerly `.agent/plan.md`). It predates the move from JSON files to Room, so its storage design is obsolete.

> **Historical document.** This is the original build plan (Tasks 1-8). It predates the move from JSON files to Room, so references to JSON storage, a storage-directory picker and `JsonFinanceRepository` are obsolete (removed; see `REMEDIATION_SUMMARY.md`). For the current design see `docs/App_Architecture.md`; for in-progress work see `.artifacts/`.

# Project Plan

Add a setup feature for the first time using the app:
1. Setup wizard to set first wallets, categories (from a pool), and budgets.
2. Allow users to select the directory for JSON file storage.
3. Improve the color palette for wallet and category personalization.
4. Ensure all previous features (Drawer, Transfers, Statistics, Rollover) are preserved and correctly implemented in the main codebase.

## Project Brief

# Project Brief: Vibrant Finance Manager

## Project Overview
An energetic and highly customizable personal finance manager built with Material Design 3. This app moves away from traditional databases, utilizing a monthly JSON-based storage system to provide a transparent and portable way to track wealth across multiple wallets, categories, and budgets.

## Features
1. **Intelligent Setup Wizard**: A streamlined onboarding experience that guides users through selecting a storage directory, creating initial wallets, and selecting budget categories with predefined color palettes.
2. **Multi-Wallet Transaction Engine**: Supports recording income, expenses, and inter-wallet transfers with real-time balance updates and detailed metadata (date, time, and category).
3. **Monthly Ledger & Rollover**: Automatically organizes financial data into distinct monthly JSON files and includes a closure feature to carry over final balances to the start of the next month.
4. **Visual Analytics Dashboard**: Provides vibrant statistical charts comparing actual spending against user-defined budgets and visualizing category-wise income/outcome distribution.
5. **Modern Navigation Architecture**: Utilizes a Navigation Drawer (Sidebar) for seamless access to wallet management, category settings, and reports, all wrapped in a full edge-to-edge Material 3 interface.

## High-Level Tech Stack
- **Kotlin**: The core language for robust and expressive Android development.
- **Jetpack Compose (Material 3)**: For building a declarative, vibrant UI that natively supports edge-to-edge displays and dynamic color schemes.
- **Kotlin Coroutines**: Essential for performing non-blocking asynchronous operations, particularly for monthly JSON file I/O and data processing.
- **Moshi (with KSP)**: Leveraged for high-performance JSON serialization and deserialization, using Kotlin Symbol Processing for efficient code generation.
- **Jetpack Navigation & ViewModel**: To manage the app’s navigation flow (including the drawer) and maintain state across the lifecycle.

## Implementation Steps

### Task_1_DataPersistence: Implement data models and JSON file-based storage using Moshi. Set up the repository for monthly data management.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 1: Data Persistence for the Vibrant Finance Manager app.

### Task_2_WalletTransactionUI: Develop the UI for multi-wallet management and categorized transaction recording.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 2: Wallet & Transaction UI for the Vibrant Finance Manager app.

### Task_3_AnalyticsAndRollover: Implement statistical charts and the monthly closure/rollover logic.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 3: Analytics & Rollover for the Vibrant Finance Manager app.

### Task_4_FinalPolishAndVerify: Apply vibrant Material 3 theme, full edge-to-edge display, adaptive icon, and conduct final verification.
- **Status:** COMPLETED
- **Updates:** I have successfully completed Task 4: Final Polish & Verification for the **Vibrant Finance Manager** app.

### Task_5_NavigationAndManagement: Implement Navigation Drawer and dedicated Management screens for Wallets and Categories. Add inter-wallet transfer functionality.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 5: Navigation and Management for the Vibrant Finance Manager app.

### Task_6_BudgetStatsAndVerify: Implement Budget vs Actual statistics and perform final Run and Verify.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 6: Budget vs Actual Statistics and completed the final verification of the **Vibrant Finance Manager** app.

### Task_7_SetupWizardAndStorage: Implement the Setup Wizard for first-time onboarding (wallets, categories, budgets) and add directory selection for JSON storage. Improve color personalization.
- **Status:** COMPLETED
- **Updates:** I have successfully implemented Task 7: **Setup Wizard & Storage Selection** for the Vibrant Finance Manager.

### Task_8_FinalIntegrationAndVerify: Integrate the setup flow with the existing codebase (Drawer, Transfers, Statistics, Rollover). Perform final Run and Verify.
- **Status:** COMPLETED
- **Updates:** I have addressed the recovery task and fixed the file duplication bug.

### 1. Fix: JSON File Duplication
I refactored `JsonFinanceRepository.kt` to ensure that data for the same month is overwritten rather than duplicated.
*   **Action**: Updated the `saveMonthlyData` method to use `context.contentResolver.openOutputStream(doc.uri, "wt")`. The `"wt"` (write-truncate) mode explicitly tells the system to overwrite the existing file content.
*   **Verification**: I read back the file and confirmed the fix is in place.

### 2. Restoration: Full Application Logic
I have verified that all core application files are present and contain the required logic:
*   **`MainActivity.kt`**: Confirmed to contain the `is_setup_complete` gatekeeper logic and the full `ModalNavigationDrawer` architecture.
*   **`SetupWizardScreen.kt`**: Verified to contain the 4-step onboarding flow (Storage, Wallets, Categories, Budgets).
*   **Screens & ViewModels**: Verified that all management screens and the `FinanceViewModel` are correctly written to disk.

### 3. Technical Standards
*   **Edge-to-Edge**: Enabled in `MainActivity` via `enableEdgeToEdge()`.
*   **Material 3**: All screens utilize M3 components and the vibrant 19-color palette for personalization.
*   **URI Storage**: The repository correctly uses `DocumentFile` to interact with the user-selected directory.

### 4. Build Status
Ran `./gradlew assembleDebug` and the project **built successfully**, confirming that all references and dependencies are correctly resolved.

