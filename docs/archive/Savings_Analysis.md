> **Archived 2026-10-05 - closed.** Describes the pre-pots savings model (goals, saving categories, allocations), which was replaced by saving pots and dropped in schema v16. See section 7 of `docs/App_Architecture.md` for the current model.

# Savings — Analysis and Redesign Proposal

Scope: how savings work today (models, math, screens, transaction linkage), why the *allocation* concept is confusing next to *goals* and *progress*, and what to change from a practicality and functionality point of view. Everything below was verified in the code; file references are given so each claim can be checked. Sections 1-8 describe the model **before** the redesign; section 9 records what was decided and built.

## 1. How it works today

### 1.1 The objects
| Object | Where | What it is |
|---|---|---|
| **Saving subcategory** (`SavingCategory`) | `data/model/SavingCategory.kt` | A grouping of goals, e.g. "Emergency Fund", "Investments", "Short-Term Savings". Shown as "Savings Subcategories" — subcategory *of what* is never explained (see 1.3) |
| **Allocation** (`SavingCategoryBudget`) | `SavingCategoryBudget.kt`, "Allocate" icon | A **per-month** amount *or* a **percentage of the "General Savings Credit"** assigned to a saving subcategory |
| **General Savings Credit** ("pool") | `MonthlyData.getAvailableSavingsPool()` | `max(0, total liquid balance − total expense budget)` |
| **Goal** (`SavingGoal`) | `SavingGoal.kt` | Name, `targetAmount` (total), `currentAmount` (manual base), unused `deadline`, belongs to one saving subcategory |
| **Progress** | `SavingGoalsScreen` | `currentAmount + net linked transactions` (my earlier change), editable through "Update Progress" |
| **Monthly saving target** (`MonthlySavingTarget`) | `monthly_saving_targets` table | Per goal, per month. **No UI sets it** (`FinanceViewModel.updateMonthlySavingTarget` has no callers) |
| **Contribution** | a `Transaction` with `savingGoalId` | EXPENSE/TRANSFER adds, INCOME subtracts (`Transaction.savingContribution()`) |

### 1.2 The numbers a user sees, and their time bases
| Number | Shown on | Computed as | Time base |
|---|---|---|---|
| General Savings Credit | Savings top card | liquid balance − expense budget | this month (but balance is cumulative) |
| Allocated (per subcategory) | Savings subcategory card | fixed amount, or `pool × %` | this month |
| Progress bar of the subcategory | same card | `Σ goal progress ÷ allocation` | **all-time** ÷ **monthly** |
| "x of y" per goal | goal row | `progress ÷ target` | all-time ÷ total |
| Savings Target Total | Statistics, Home ("Expenses / Savings"), month-start dialog | `Σ monthly targets` if any, **else `Σ goal.targetAmount`** | see 2.4 |
| Global Monthly Budget | Statistics, Home | expense budget + savings target total | mixed |

A user sees four different "how much" figures per subcategory (allocation, saved, goal targets, monthly target — the last invisible) with three different time bases. That is the root of the confusion.

### 1.3 How savings are wired into the rest of the app
- Saving subcategories are **injected as subcategories of a hidden system category** `cat_savings_system` ("Savings", type EXPENSE) when building `MonthlyData` (`RoomFinanceRepository.getMonthlyData`, `mappedSavingSubcategories`). Their allocations are merged into the normal subcategory budgets (`combinedSubBudgets`).
- A contribution is therefore normally recorded as an **EXPENSE** in category "Savings" + subcategory (the saving subcategory) + a goal chip (`TransactionFormContent`).
- Defaults (`Emergency Fund`, `Investments`, `Short-Term Savings`, and the system category) are only created by **migrations 9→10 / 10→11**; a fresh install never gets them.

## 2. Problems found (ranked)

### 2.1 The pool is circular and the allocation does not mean one thing — High
Because allocations are merged into the Savings system category's budget, and that category is an EXPENSE category, **allocating to savings raises the expense budget, which lowers the pool the allocation is a share of** (`getTotalExpenseBudget` → `getCategoryTotalBudget("cat_savings_system")` → `subcategoryBudgets[sc.id]`).

Worked example (balance 3,000, other expense budgets 1,500, one subcategory "Emergency" allocated 50 %):

| Step | Pool | What the card shows | What counts toward the expense budget |
|---|---|---|---|
| Before allocating | 1,500 | – | 1,500 |
| Dialog stores 50 % → numeric `0.5 × 1,500 = 750` | – | – | 1,500 + **750** = 2,250 |
| Pool recomputed | **750** | "Allocated" = `0.5 × 750` = **375** | 2,250 |

The displayed allocation (375) and the amount actually reserved (750) disagree, and the pool the percentage refers to shrank because of the allocation itself. With a fixed amount the same feedback applies (pool drops by the amount). On a **fresh install** the system category does not exist, so none of this happens — allocations then reduce nothing and can exceed the pool without any warning. Behaviour differs between migrated and fresh databases.

### 2.2 Progress and allocation use different units — High
The subcategory progress bar divides **all-time cumulative saved** (sum of goal progress) by **this month's allocation** (`SavingGoalsScreen`: `saved = Σ currentAmount + contributions`, `budget = getSavingCategoryBudget`). Switch months and the allocation changes while progress does not. The bar cannot be interpreted.

### 2.3 Where does saved money live? — High (conceptual)
- If a contribution is an **EXPENSE**, the money leaves the wallets (total balance drops) and is also counted as an expense in statistics ("Actual Expenses" sums all EXPENSE).
- If it is a **TRANSFER** into a "savings" wallet, total balance is unchanged, so the pool counts money that is already saved as *available to allocate again*.
- Either way the "General Savings Credit" is not "money I can still put aside". The app has no notion of a savings wallet or of earmarked money.

### 2.4 "Savings target" shown as a monthly budget is really the sum of goal totals — High
`monthlySavingTargets` is never populated by the UI, so `getTotalSavingsBudget()` falls back to `Σ goal.targetAmount`. A 10,000 car fund therefore adds **10,000 to the "Total Global Budget" of every month** (Statistics, Home, month-start dialog). The "Global Monthly Budget" is meaningless for anyone with a goal larger than a month's spending.

### 2.5 "Update Progress" fights the linked transactions — Medium
Progress = manual base + linked transactions (my previous change keeps old manual values). The dialog asks for "Current Amount Saved" and stores `base = typed − linked`, which can go **negative**; two sources of truth (typing vs. transactions) still exist; there is no audit trail for a manual change.

### 2.6 Orphans and dead fields — Medium
- Deleting a saving subcategory leaves its goals with a dangling `savingCategoryId` (only budgets are deleted). The screen renders goals only inside their subcategory, so those goals **disappear but still count** in totals and contributions, although the dialog says they are "unlinked".
- `SavingGoal.deadline` is accepted by `addSavingGoal` but has no UI; nothing uses it.
- A goal cannot be moved to another subcategory, completed/archived, or paused.
- Deleting a goal leaves transactions pointing at a non-existent `savingGoalId`.

### 2.7 First-run and wording — Medium
- Fresh install: no saving subcategories, so **"Add Goal" is disabled until the user first creates a "subcategory"** (the dialog needs one).
- Hard-coded "$" in `Numeric ($)` / `Allocation Amount ($)` (ignores the new currency setting).
- Terminology: "Savings Subcategories", "Allocation", "General Savings Credit", "Savings Credit Share", "Savings Target Total" are all different words for overlapping ideas.

### 2.8 Missing, practical features — Medium
No *required per month* figure (target − saved ÷ months to deadline), no projected completion date, no "contribute now" action on a goal, no withdrawal flow, no over-target handling, no history of contributions per goal.

## 3. What users actually want from savings
1. "I want to put aside X for goal Y" (one action).
2. "How far am I?" (saved / target, remaining, % and when I will get there).
3. "How much should I save per month?" (a plan, optionally tied to a deadline).
4. "Is this money still available to spend?" (spendable vs. saved money).
Everything else (subcategory allocations from a percentage pool) is bookkeeping the user did not ask for.

## 4. Design options

| | **A. Keep structure, fix the math** | **B. Goal-centred, savings wallets (recommended)** | **C. Envelope / earmark model** |
|---|---|---|---|
| Idea | Remove circularity, make units consistent, keep pool and allocations | Drop allocations-from-a-pool. A goal has a target, optional deadline and a **monthly plan**; money is saved by **transfers into a savings wallet** linked to the goal | Goals earmark part of a wallet balance (virtual); no money moves |
| Spendable balance | Still ambiguous | Total balance of **non-savings wallets**; savings wallets reported separately | Balance − earmarked |
| New data | none | `Wallet.isSavings` (+ migration), `SavingGoal.monthlyPlan` (optional) | new `saving_allocations` table |
| Effort | Low-medium | Medium | High |
| Fits the current transaction form | yes | yes (transfers already accept a goal) | needs a new entry type |
| Main risk | Still two overlapping concepts | Users who keep savings in the same account need a "savings wallet" | Larger model, harder to reason about balances |

## 5. Recommendation (Option B, in steps)

### Step 1 — Fix what is wrong regardless of the model (small, safe)
1. Stop merging saving allocations into the expense budget: exclude `cat_savings_system` from `getTotalExpenseBudget` (removes the circularity and the migrated-vs-fresh difference).
2. Make the progress bar unit-consistent (goal: `saved ÷ target`; subcategory: sum of saved ÷ sum of targets, no allocation).
3. `getTotalSavingsBudget()` must not fall back to the sum of goal totals; until monthly plans exist it should be 0 and the "Global Monthly Budget" should be labelled "Expense budget".
4. Delete a saving subcategory → reassign its goals (ask where) or block deletion while it has goals; clean `savingGoalId` on transactions when a goal is deleted (or keep a "deleted goal" label).
5. Seed the default saving subcategories on first run (setup wizard), and make "Add goal" work without having to create a subcategory first.
6. Currency-aware labels; one vocabulary (see 5.3).
7. Tests: pool/expense budget independence, progress math, delete cascades.

### Step 2 — Simplify the concepts (the actual answer to the confusion)
1. **Remove "allocation" and the pool.** Replace the three-level model (pool → subcategory allocation → goal) with: **Goal → optional group**. Groups ("Emergency", "Investments") become a *label/colour* for organising goals, with no money attached.
2. A goal shows exactly: **Saved**, **Target**, **Remaining**, a progress bar `saved ÷ target`, and — when a deadline is set — **"Save X / month"** and projected finish.
3. **Monthly plan** (`SavingGoal.monthlyPlan`, optional, replaces `monthly_saving_targets`): feeds the month's budget overview ("Savings plan this month") and a "this month: saved Y of X" line per goal. This is the only monthly figure.
4. **Saving = a transfer** to a savings wallet linked to a goal (the entry form already supports this). Add `Wallet.isSavings`: spendable balance = non-savings wallets; savings wallets are shown as "Savings: N" on the dashboard. Provide a **"Save now"** button on a goal that opens the entry form pre-set to a transfer + that goal.
5. Withdrawals: "Use savings" = transfer back (negative contribution), shown in the goal history.
6. Progress is **derived only from linked transactions**. A one-time "opening balance" per goal (existing manual `currentAmount`) is kept as a labelled starting amount; "Update progress" becomes **"Adjust"**, which records an adjustment entry rather than overwriting a number.

### Step 3 — Quality of life
Deadline UI, per-goal contribution history, complete/archive goals, move a goal between groups, confetti-free "goal reached" state that stops suggesting contributions, notifications/reminders if a monthly plan is missed (optional).

### 5.3 Proposed vocabulary
| Today | Proposed |
|---|---|
| Savings subcategory | Group (optional) |
| Allocation / Savings credit share | removed (or "Monthly plan" at goal level) |
| General Savings Credit | removed (spendable vs savings balance instead) |
| Update Progress | Adjust savings |
| Savings Target Total | Savings plan this month |

## 6. Data and migration impact (Option B)
- **Schema**: `wallets.isSavings` (default 0), `saving_goals.monthlyPlan` (nullable). Optional: drop `saving_category_budgets` and `monthly_saving_targets` after migrating (monthly targets → `monthlyPlan` = latest value). New Room migration 11→12 with exported schema and test.
- **Existing data**: saving categories remain as groups; their budgets are ignored then removed; goal progress is preserved (`currentAmount` stays as opening balance); saved-via-expense contributions keep working (progress counts them) but are flagged "recorded as expense" in the goal history with a one-tap "convert to transfer" later.
- **Backup**: bump `BACKUP_FORMAT_VERSION`; restore of v1 files must still work.
- **Statistics**: contributions recorded as transfers no longer inflate "Actual Expenses".

## 7. Suggested order of work
1. Step 1 (fixes) — about a day, no schema change.
2. Step 2.1–2.3 (simplified goal screen + monthly plan) — needs migration 11→12.
3. Step 2.4–2.6 (savings wallets, Save now, adjust) — touches entry form, wallets screen, dashboard.
4. Step 3 as time allows.

## 8. Decisions needed before implementing
1. Keep any notion of allocation (percentage of a pool), or drop it as proposed?
2. Savings wallets (money physically elsewhere) vs earmarking (money stays in the same account) — or support only the first?
3. Is a monthly plan per goal wanted, or only target + deadline?
4. Keep the "group" level, or flatten to goals only?
5. How to treat existing contributions recorded as expenses (leave, flag, or offer conversion)?

## 9. Outcome: the pots redesign (implemented)

Decisions taken with the user, and what was built:

| Topic | Decision | Status |
|---|---|---|
| Where saved money lives | Any wallet can be flagged **savings wallet** (wallet edit dialog) | Done |
| Source of truth | **Pots hold the amounts**: a pot's balance = sum of dated `saving_entries`; a wallet's reserved amount = sum of its pots; nothing is typed | Done |
| Structure | Flat **pots**: *Goal* (target) or *Open* (no target); each lives in one savings wallet | Done |
| Contributions | Prompts, never silent. Per-pot rule: % of each income, % of "what's left", fixed per month, or never | Done (Savings screen card + prompt after an income) |
| Funding | **Allocation only** - reserving does not move money between wallets | Done |
| Deposits | Transfer/income form: "Reserve for a pot" chips (None / pot / Split across pots) | Done |
| Withdrawals | Spending from a savings wallet that dips into reserved money: warning + "Take from which pot?" | Done |
| Old savings credit | Only a computed suggestion (spendable balance - unspent expense budget) | Done |
| Budget views | "Planned savings this month" = fixed monthly rules; global budget = expense budget + planned savings | Done |
| Goal reached | Shows "Reached", skipped by suggestions, money stays reserved | Done |
| Pot screen | History, Reserve, Release (to spendable), edit, archive/restore/delete | Done |
| Old data | Legacy tables dropped in schema v16 (rows could not be converted; export a backup first); the old Savings expense category stays as a normal category | Done |
| Dashboard / Home redesign | Deferred (needs its own analysis); only the budget text changed | Deferred |

Not built (by decision): moving money between pots, goal projections/deadlines, a typed "savings portion" shortcut.

How the original problems were resolved: the circular pool and the allocation-vs-progress unit mismatch are gone (no allocations or pool); "savings target" no longer adds goal totals to the monthly budget; deleting a wallet is blocked while it hosts pots; saving pots are created from a screen that works on a fresh install; goal links on transactions are cleared and replaced by pot entries; labels are currency-aware.
