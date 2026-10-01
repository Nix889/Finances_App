# Developer Map: Where is Everything?

Use this map to find the specific files that control the features you want to modify.

## 1. Feature-to-File Index

| Feature | UI Screen (Compose) | Logic (ViewModel / Repository) |
| :--- | :--- | :--- |
| **Home Dashboard** | `ui/screen/HomeScreen.kt` | `FinanceViewModel#monthlyData` |
| **Transactions List** | `ui/screen/TransactionListScreen.kt` | `FinanceViewModel#getTransactionsForRange` |
| **Adding Transactions** | `ui/screen/TransactionEntryScreen.kt` | `FinanceViewModel#insertTransaction` |
| **Statistics & Charts** | `ui/screen/StatisticsScreen.kt` | `FinanceViewModel#monthlyData` |
| **Wallets Management** | `ui/screen/WalletManagementScreen.kt` | `FinanceViewModel#addWallet`, `deleteWallet` |
| **Categories & Budgets** | `ui/screen/CategoryManagementScreen.kt` | `FinanceViewModel#updateCategoryBudget` |
| **Savings Goals** | `ui/screen/SavingGoalsScreen.kt` | `FinanceViewModel#addSavingGoal` |
| **Setup Wizard** | `ui/screen/SetupWizardScreen.kt` | `FinanceViewModel#seedInitialData` |

---

## 2. Shared Utilities
These files provide "helper" functions used across the whole app:
- **Currency Formatting**: `util/CurrencyFormat.kt` — Controls how money amounts look (e.g., "$1,000.00").
- **Money Math**: `util/Money.kt` — Contains the `.round()` extension used for all math.
- **Shared UI Parts**: `ui/components/SharedComponents.kt` — Reusable buttons, cards, and headers.
- **Navigation**: `ui/navigation/Screen.kt` — Defines the "routes" between different screens.

---

## 3. Data Storage (The "Brain")
- **Database Definition**: `data/local/AppDatabase.kt`
- **SQL Queries**: `data/local/FinanceDao.kt` — Where the raw database commands live.
- **Repository Implementation**: `data/repository/RoomFinanceRepository.kt` — Orchestrates how data is saved (including the "seed/roll forward" logic).
