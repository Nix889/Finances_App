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
- **Security Flag**: The app uses `FLAG_SECURE` in `MainActivity`, which prevents the Android system from taking screenshots or showing the app's content in the "Recents" screen.
