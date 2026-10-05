> **Archived 2026-10-05 - closed.** Review closed: the fixes were implemented. Remaining "recommended" and "nice to have" items were not scheduled and stay here as an idea backlog.

# Transaction Workflow — UX Review & Recommendations

Review of add / batch-add / edit / browse flows (`TransactionEntryScreen`, `TransactionFormContent`, `NumericKeypad`, `TransactionListScreen`), written from an app-design perspective. Items are ranked by impact on the daily "log a transaction in seconds" job, which is what a finance app lives or dies on.

Legend: ✅ done in this change · 🔧 recommended · 💡 nice to have

## 1. What was wrong (and is now fixed)

| # | Problem | Cause | Status |
|---|---|---|---|
| 1 | Keypad covered the amount field | Keypad was an overlay on top of the form; the "scroll amount into view" call ran before the extra bottom padding existed and ignored the overlay | ✅ Amount display is **pinned** above the scrolling fields; keypad is **docked below** the pager and shrinks its viewport |
| 2 | Batch controls were buried in the bottom bar / top bar clutter | Prev/Next/Add/Delete split across two bars | ✅ One **batch strip** under the app bar (prev · numbered draft chips with ✓/⚠ · next · remove · add) that **collapses on scroll down and returns on scroll up** |
| 3 | System keyboard (Concept/Note) could overlap fields | No IME insets handling on the screen | ✅ `imePadding()` on the screen; focusing a text field auto-hides the custom keypad |
| 4 | Editing silently ignored changes to **type** and **person** | Edit path only copied some fields | ✅ `TransactionDraft.toTransaction(existing)` writes every form-owned field back |
| 5 | Editing reset the **subcategory** to "General" on open | Default-subcategory effect ran on first composition | ✅ Defaults only applied when the category actually changes |
| 6 | Concept stayed stale after switching category/type ("Food" on a Transport expense) | Preset only applied when blank | ✅ Concept follows category/subcategory/type/person until the user types their own |
| 7 | Wallet chips showed the *initial* balance, not the current one | Used `wallet.initialBalance` | ✅ Uses `getWalletBalance()` |
| 8 | Two different entry UIs (screen vs. bottom sheet) with duplicated save logic | Organic growth | ✅ Single `TransactionEntryScreen` with optional `transactionId`; bottom sheet deleted |

## 2. Recommendations (not yet implemented)

### A. Speed of entry — highest value
1. 🔧 **Put the amount first, type as a compact toggle.** The form currently opens on type → category → wallet; the amount (the one required, always-different input) is the pinned header now, but the keypad should open **automatically** on a new transaction so the first interaction is typing the number.
2. 🔧 **Remember the last-used wallet and type**, and default to them. Most people log from the same wallet repeatedly; today the default is always the first wallet.
3. 🔧 **Recent / frequent category shortcuts.** Show the top 4–5 categories by recent use as the first chips; the full list stays one tap away. Category selection is the slowest step on the screen (a wrapping chip grid of every category).
4. 🔧 **Add `÷` and a "=" key** to the keypad. The evaluator already supports `/`, but there is no key for it, and "=" lets users collapse `12+8` to `20` explicitly. Add a **"Save & new"** keypad action for rapid logging.
5. 🔧 **Swipe-free batch entry**: after saving a batch draft, copy wallet/date from the previous draft into the new one (receipt-style entry: same day, same wallet, many items).
6. 💡 Locale-aware decimal input (`,` as decimal separator). `MathEvaluator` already normalises `,` → `.`, but the keypad only emits `.`.

### B. Clarity & feedback
7. 🔧 **Say *why* Save is disabled.** The button just greys out. Show the first missing item inline ("Choose a wallet", "Concept is required") and mark the offending section header.
8. 🔧 **Make Concept optional.** It is required for validity but auto-filled, so it adds friction without information. If blank, fall back to the category/subcategory name at save time.
9. 🔧 **Confirm destructive/lossy exits.** Back with typed data silently discards a draft (and a whole batch). Show "Discard N unsaved transactions?" when any draft has an amount.
10. 🔧 **Undo snackbar after save/delete** on the list ("Transaction saved · Undo"). Cheap trust-builder for a finance app; also removes the need for the delete confirm on the list.
11. 🔧 Transfer: show the **resulting balance** of both wallets ("Cash $120 → $70 · Bank $300 → $350"), and block/flag overdraft if that is a rule you care about.
12. 💡 Loans: let "Select Person" create a person inline instead of sending the user to another screen.

### C. Information architecture
13. 🔧 **Collapse rarely used fields.** Date defaults to now and the note is optional; show them as one-line summary rows ("Today, 14:32 ▸", "Add note ▸") that expand on tap. This shortens the scroll so the keypad + form + save fit without scrolling on small phones.
14. 🔧 **Subcategory duplication:** the form shows a synthetic "General" chip (null subcategory) *and* the real "General" subcategory created by `reconcileGeneralSubcategories()`. Pick one representation.
15. 🔧 **Savings linkage:** `Transaction.savingGoalId` exists but the form has no way to set it. Either expose a "Contributes to goal" picker for income/transfer, or drop the field from the draft.
16. 💡 `ADJUSTMENT` transactions cannot be edited cleanly (no matching type chip). Show them read-only or add a dedicated "Balance adjustment" editor.

### D. Transaction list (browse/search)
17. 🔧 **Group by day with sticky date headers and a daily subtotal** (Today / Yesterday / Mon 12 Sep). The list is a flat sorted stream and the "Daily Net Activity" chart above it takes ~180 dp of prime space; consider moving the chart to Statistics or making it collapsible.
18. 🔧 **Filters:** wallet filter state exists in code (`selectedWalletId`) but no UI sets it; add wallet and type chips, and a "clear filters" action with an active-filter count.
19. 🔧 **Swipe actions** on rows: swipe end → delete (with undo), swipe start → duplicate. "Duplicate" is the fastest way to log repeating expenses.
20. 💡 Show the month being viewed in the list header with prev/next arrows (it silently follows the global month today).

### E. Accessibility & polish
21. 🔧 Keypad keys need `contentDescription`s ("plus", "multiply", "clear") and a minimum 48 dp touch target (they are 46 dp high).
22. 🔧 Type colours (green / red / blue / purple) carry meaning by colour alone in the type selector; the label and icon already help, but selected-state contrast of white-on-green (`#4CAF50`) is ~2.8:1 — use a darker green or dark text for that state.
23. 🔧 The amount display announces as plain text; expose it as a button with the current value ("Amount, 12.50 dollars, double-tap to edit"). *(Click label is added; value announcement is not.)*
24. 🔧 Persist in-progress drafts across process death (`rememberSaveable` with a `Saver` for `TransactionDraft`) — the original audit flagged this for the old form and it applies again to batch drafts.
25. 💡 Haptic tick on keypad presses; subtle animation when the amount changes; tablet/landscape layout that puts the keypad beside the form.

### F. Known data-layer follow-ups surfaced during this work
- Editing a transfer so its **destination wallet changes** only recalculates the carry-forward chain for the source wallet(s) in `RoomFinanceRepository.insertTransaction`; the old/new destination wallets are not recomputed. Worth a fix + unit test.
- `FinanceViewModel.getTendencyAmount` and the old inline tendency code were duplicates; the form now uses the ViewModel method only.
- No unit tests yet for `MathEvaluator`, `TransactionDraft.toTransaction`, or batch insertion.

## 3. Suggested order of work
1. A1, A2, B7, B9 (hours; biggest feel-improvement per line of code)
2. A3, B10, C13, E21 (a day)
3. D17–D19 (list rework)
4. Data-layer fixes in §F, with tests

## 4. Implementation status (decisions and outcome)

| Item | Status |
|---|---|
| A1 auto-open keypad | Skipped by decision (manual) |
| A2 remember wallet + type | Done (`EntryDefaults`) |
| A3 recent categories | Done (top 5, ~90 days) |
| A4 keypad | Done: `=`, Save & new, haptics. No division key by decision |
| A5 batch carry-over | Skipped by decision |
| A6 locale decimal | Skipped by decision |
| B7 why Save is disabled | Done (inline hint, `firstProblem`) |
| B8 concept optional | Done (falls back to category/subcategory/person name) |
| B9 discard prompt | Done, batch only |
| B10 undo | Done for save, edit, delete (app-wide snackbar) |
| B11 transfer balances | Done, with non-blocking overdraft warning |
| B12 inline new person | Done |
| C13 collapsible rows | Done for Date & time and Note |
| C14 General subcategory | Done (real General only) |
| C15 goal link | Done for all non-loan types (the existing savings model records contributions as expenses, so the picker is not limited to income/transfer); progress = manual + linked |
| C16 ADJUSTMENT | Done (read-only + delete) |
| D17 day groups | Done; chart collapsible, collapsed by default |
| D18 filters | Done (sheet with badge and clear all) |
| D19 long-press actions | Done (Duplicate, Delete) |
| D20 month selector | Done |
| E21 keypad descriptions / 48dp | Skipped by decision |
| E22 contrast | Done for type buttons |
| E23 amount announcement | Done (value + live region) |
| E24 draft persistence | Done (rememberSaveable saver) |
| E25 haptics / wide layout | Done; animation skipped |
| F1 transfer recalculation | Done + tests (also covers delete and wallet deletion) |
| F3 tests | Unit tests run in CI-style `testDebugUnitTest`; instrumented repository and Compose tests are written and compile but need a device/emulator to run |
