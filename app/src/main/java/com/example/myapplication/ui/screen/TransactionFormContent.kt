package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.example.myapplication.util.readableForegroundOn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.*
import com.example.myapplication.data.savings.OutflowGuard
import com.example.myapplication.data.savings.PotLinkMode
import com.example.myapplication.data.savings.SPLIT_ACROSS_POTS
import com.example.myapplication.data.savings.outflowGuard
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.viewmodel.TransactionsViewModel
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.AmountInput
import com.example.myapplication.util.MathEvaluator
import com.example.myapplication.util.formatCurrency
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class TransactionDraft(
    initialType: TransactionType = TransactionType.EXPENSE,
    initialWalletId: String = "",
    initialToWalletId: String = "",
    initialPersonId: String = "",
    initialCategoryId: String = "",
    initialSubCategoryId: String? = null,
    initialSavingPotId: String? = null,
    initialAmount: String = "",
    initialConcept: String = "",
    initialNote: String = "",
    initialTimestamp: Long = System.currentTimeMillis()
) {
    var type by mutableStateOf(initialType)
    var walletId by mutableStateOf(initialWalletId)
    var toWalletId by mutableStateOf(initialToWalletId)
    var personId by mutableStateOf(initialPersonId)
    var categoryId by mutableStateOf(initialCategoryId)
    var subCategoryId by mutableStateOf(initialSubCategoryId)
    var savingPotId by mutableStateOf(initialSavingPotId)
    var amountExpression by mutableStateOf(initialAmount)
    var concept by mutableStateOf(initialConcept)
    var note by mutableStateOf(initialNote)
    var dateTimestamp by mutableStateOf(initialTimestamp)

    // Cached: read several times per recomposition (validity, batch chips, hint, rail).
    val evaluatedAmount: Double by derivedStateOf { MathEvaluator.evaluate(amountExpression) }

    /** The first thing blocking save (shown as a hint above the Save button), or null if valid. */
    val firstProblem: String?
        get() = when {
            amountExpression.isEmpty() -> "Enter an amount"
            !AmountInput.isComplete(amountExpression) -> "Finish the amount"
            evaluatedAmount <= 0.0 -> "Enter an amount"
            walletId.isEmpty() -> if (type == TransactionType.TRANSFER) "Choose the source wallet" else "Choose a wallet"
            type == TransactionType.TRANSFER && toWalletId.isEmpty() -> "Choose the destination wallet"
            type == TransactionType.TRANSFER && toWalletId == walletId -> "Source and destination must differ"
            (type == TransactionType.LOAN_GIVEN || type == TransactionType.LOAN_TAKEN) && personId.isEmpty() -> "Choose a person"
            type != TransactionType.TRANSFER && type != TransactionType.LOAN_GIVEN &&
                type != TransactionType.LOAN_TAKEN && categoryId.isEmpty() -> "Choose a category"
            else -> null
        }

    val isValid: Boolean
        get() = firstProblem == null

    /** True when the user has typed or changed anything worth warning about before discarding. */
    val hasInput: Boolean
        get() = amountExpression.isNotEmpty() || note.isNotBlank()

    /**
     * Builds the persisted [Transaction]. When [existing] is given (edit mode) its id and any
     * fields the form does not own are preserved, and every field the form does own - including
     * type and person - is written back.
     */
    fun toTransaction(existing: Transaction? = null, fallbackConcept: String = ""): Transaction {
        val base = existing ?: Transaction(
            amount = 0.0, note = "", dateTimestamp = dateTimestamp, categoryId = "",
            walletId = walletId, type = type
        )
        val common = base.copy(
            amount = evaluatedAmount,
            note = note,
            dateTimestamp = dateTimestamp,
            walletId = walletId,
            type = type,
            concept = concept.ifBlank { fallbackConcept }
        )
        return when (type) {
            TransactionType.TRANSFER -> common.copy(
                categoryId = "", toWalletId = toWalletId, personId = null, subCategoryId = null, savingPotId = savingPotId
            )
            // A loan from (or paid back into) a savings wallet may use a pot, like any other withdrawal or deposit.
            TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> common.copy(
                categoryId = "", toWalletId = null, personId = personId, subCategoryId = null, savingPotId = savingPotId
            )
            else -> common.copy(
                categoryId = categoryId, toWalletId = null, personId = null, subCategoryId = subCategoryId, savingPotId = savingPotId
            )
        }
    }

    companion object {
        fun from(tx: Transaction) = TransactionDraft(
            initialType = tx.type,
            initialWalletId = tx.walletId,
            initialToWalletId = if (tx.type == TransactionType.TRANSFER) tx.toWalletId.orEmpty() else "",
            initialPersonId = tx.personId ?: "",
            initialCategoryId = if (tx.type == TransactionType.TRANSFER ||
                tx.type == TransactionType.LOAN_GIVEN || tx.type == TransactionType.LOAN_TAKEN) "" else tx.categoryId,
            initialSubCategoryId = tx.subCategoryId,
            initialSavingPotId = tx.savingPotId,
            initialAmount = BigDecimal.valueOf(tx.amount).stripTrailingZeros().toPlainString(),
            initialConcept = tx.concept,
            initialNote = tx.note,
            initialTimestamp = tx.dateTimestamp
        )
    }
}

private fun draftToList(d: TransactionDraft): List<Any> = listOf(
    d.type.name, d.walletId, d.toWalletId, d.personId, d.categoryId, d.subCategoryId ?: "",
    d.savingPotId ?: "", d.amountExpression, d.concept, d.note, d.dateTimestamp
)

private fun draftFromList(l: List<Any>) = TransactionDraft(
    initialType = TransactionType.valueOf(l[0] as String),
    initialWalletId = l[1] as String,
    initialToWalletId = l[2] as String,
    initialPersonId = l[3] as String,
    initialCategoryId = l[4] as String,
    initialSubCategoryId = (l[5] as String).ifEmpty { null },
    initialSavingPotId = (l[6] as String).ifEmpty { null },
    initialAmount = l[7] as String,
    initialConcept = l[8] as String,
    initialNote = l[9] as String,
    initialTimestamp = l[10] as Long
)

/** Lets the batch of drafts survive rotation and process death via rememberSaveable. */
val TransactionDraftListSaver = listSaver<SnapshotStateList<TransactionDraft>, List<Any>>(
    save = { drafts -> drafts.map { draftToList(it) } },
    restore = { saved -> mutableStateListOf<TransactionDraft>().apply { saved.forEach { add(draftFromList(it)) } } }
)

private fun typeColor(type: TransactionType): Color = when (type) {
    TransactionType.INCOME -> IncomeColor
    TransactionType.TRANSFER -> TransferColor
    TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> LoanColor
    else -> ExpenseColor
}

/**
 * One transaction form.
 *
 * Layout contract: the amount display is **pinned** above the scrolling fields, so it can never
 * be scrolled away or covered by the keypad. The keypad itself is owned by the host screen and
 * docked *below* this composable (it shrinks this composable's viewport instead of overlaying it).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionFormContent(
    draft: TransactionDraft,
    viewModel: TransactionsViewModel,
    keypadVisible: Boolean,
    onAmountClick: () -> Unit,
    onTextInputFocused: () -> Unit,
    modifier: Modifier = Modifier,
    /** The saved row when editing; used to compute balances as if it had not been applied yet. */
    original: Transaction? = null,
    /** False in the landscape/tablet layout, where the amount lives in the side rail instead. */
    showAmount: Boolean = true
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showAddPerson by remember { mutableStateOf(false) }
    val quickPicks by viewModel.quickPicks.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val recentCategoryIds by remember(draft.type) { viewModel.recentCategoryIds(draft.type) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    // Initialize defaults
    LaunchedEffect(monthlyData.wallets) {
        // Also covers a remembered default wallet that has since been deleted or archived (an edit keeps its own).
        val current = monthlyData.wallets.find { it.id == draft.walletId }
        val unusable = current == null || (current.archived && original == null)
        if (unusable && monthlyData.activeWallets.isNotEmpty()) {
            draft.walletId = monthlyData.activeWallets.first().id
        }
    }
    // Archived wallets are not offered, except the one this transaction already uses.
    val selectableWallets = monthlyData.wallets.filter { !it.archived || it.id == draft.walletId || it.id == draft.toWalletId }

    LaunchedEffect(monthlyData.categories, draft.type) {
        val filtered = monthlyData.categories.filter { it.type == draft.type }
        if (draft.categoryId.isEmpty() || monthlyData.categories.none { it.id == draft.categoryId && it.type == draft.type }) {
            draft.categoryId = filtered.firstOrNull()?.id ?: ""
            draft.subCategoryId = null
        }
    }

    // Only apply the default subcategory when the category actually *changes*. Running this on
    // first composition would overwrite the subcategory of a transaction that is being edited.
    var lastCategoryId by remember { mutableStateOf(draft.categoryId) }
    LaunchedEffect(draft.categoryId, draft.subCategoryId, monthlyData.subcategories) {
        // Every category has a real "General" subcategory, so "no subcategory" is never a state.
        val categoryChanged = draft.categoryId != lastCategoryId
        if (categoryChanged || (draft.categoryId.isNotEmpty() && draft.subCategoryId == null)) {
            lastCategoryId = draft.categoryId
            val generalSub = monthlyData.subcategories.find { it.categoryId == draft.categoryId && it.name == "General" }
            draft.subCategoryId = generalSub?.id ?: monthlyData.subcategories.firstOrNull { it.categoryId == draft.categoryId }?.id
        }
    }

    // Keep the auto-generated concept in sync with category/subcategory/type/person, but never
    // overwrite text the user typed themselves.
    var lastPreset by remember { mutableStateOf(presetConceptName(draft, monthlyData)) }
    LaunchedEffect(draft.categoryId, draft.subCategoryId, draft.type, draft.personId, monthlyData.categories, monthlyData.persons) {
        val preset = presetConceptName(draft, monthlyData)
        if (draft.concept.isBlank() || draft.concept == lastPreset) {
            draft.concept = preset
        }
        lastPreset = preset
    }

    val tendencyAmount = rememberTendencyAmount(draft, viewModel)

    val allPots by viewModel.savingPots.collectAsStateWithLifecycle()
    val potBalancesNow by viewModel.potBalances.collectAsStateWithLifecycle()
    val allEntries by viewModel.savingEntries.collectAsStateWithLifecycle()
    val reservedByWallet by viewModel.walletReserved.collectAsStateWithLifecycle()
    val potContext = potLinkContext(draft, monthlyData, allPots, potBalancesNow, allEntries, reservedByWallet, original)
    // A pot choice that no longer applies (wallet or type changed) is dropped.
    LaunchedEffect(potContext.mode, potContext.potWalletId) {
        val chosen = draft.savingPotId
        if (chosen != null && (potContext.mode == PotLinkMode.NONE ||
                (chosen != SPLIT_ACROSS_POTS && potContext.pots.none { it.id == chosen }) ||
                (chosen == SPLIT_ACROSS_POTS && potContext.mode == PotLinkMode.WITHDRAW))
        ) {
            draft.savingPotId = null
        }
    }

    val dateLabel = remember(draft.dateTimestamp) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
    }
    val timeLabel = remember(draft.dateTimestamp) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    val dateSummary = remember(draft.dateTimestamp) {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
        val day = when (dt.toLocalDate()) {
            java.time.LocalDate.now() -> "Today"
            java.time.LocalDate.now().minusDays(1) -> "Yesterday"
            else -> dt.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
        }
        "$day, ${dt.format(DateTimeFormatter.ofPattern("HH:mm"))}"
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned amount display
        if (showAmount) {
            AmountDisplay(
                draft = draft,
                active = keypadVisible,
                tendencyAmount = tendencyAmount,
                onClick = onAmountClick,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                // Tapping empty form space drops focus from Concept/Note.
                .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Transaction Type Selector
            Text("Transaction Type", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TypeSegmentButton(
                    text = "Expense",
                    icon = Icons.AutoMirrored.Filled.TrendingDown,
                    isSelected = draft.type == TransactionType.EXPENSE,
                    onClick = { draft.type = TransactionType.EXPENSE },
                    color = ExpenseColor,
                    modifier = Modifier.weight(1f)
                )
                TypeSegmentButton(
                    text = "Income",
                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                    isSelected = draft.type == TransactionType.INCOME,
                    onClick = { draft.type = TransactionType.INCOME },
                    color = IncomeColor,
                    modifier = Modifier.weight(1f)
                )
                TypeSegmentButton(
                    text = "Transfer",
                    icon = Icons.Default.SwapHoriz,
                    isSelected = draft.type == TransactionType.TRANSFER,
                    onClick = { draft.type = TransactionType.TRANSFER },
                    color = TransferColor,
                    modifier = Modifier.weight(1f)
                )
                TypeSegmentButton(
                    text = "Lend",
                    icon = Icons.Default.CallMade,
                    isSelected = draft.type == TransactionType.LOAN_GIVEN,
                    onClick = { draft.type = TransactionType.LOAN_GIVEN },
                    color = LoanColor,
                    modifier = Modifier.weight(1f)
                )
                TypeSegmentButton(
                    text = "Borrow",
                    icon = Icons.Default.CallReceived,
                    isSelected = draft.type == TransactionType.LOAN_TAKEN,
                    onClick = { draft.type = TransactionType.LOAN_TAKEN },
                    color = LoanColor,
                    modifier = Modifier.weight(1f)
                )
            }

            // 2. Category / person / wallet selection
            if (draft.type == TransactionType.TRANSFER) {
                Text("From Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, selectableWallets, draft.walletId) { draft.walletId = it }

                Text("To Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, selectableWallets.filter { it.id != draft.walletId }, draft.toWalletId) { draft.toWalletId = it }

                TransferPreview(draft, monthlyData, original)
            } else if (draft.type == TransactionType.LOAN_GIVEN || draft.type == TransactionType.LOAN_TAKEN) {
                Text("Select Person", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(monthlyData.persons) { person ->
                        val isSelected = person.id == draft.personId
                        FilterChip(
                            selected = isSelected,
                            onClick = { draft.personId = person.id },
                            label = { Text(person.name) },
                            leadingIcon = if (isSelected) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showAddPerson = true },
                            label = { Text("New person") },
                            leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) }
                        )
                    }
                }

                Text("Select Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, selectableWallets, draft.walletId) { draft.walletId = it }
            } else {
                // One tap for the combinations used most (category, subcategory and wallet together).
                if (original == null) {
                    val shortcuts = quickPicks.filter { it.type == draft.type }
                    if (shortcuts.isNotEmpty()) {
                        Text("Frequent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        QuickPickRow(
                            picks = shortcuts,
                            categories = monthlyData.categories,
                            subcategories = monthlyData.subcategories,
                            wallets = monthlyData.activeWallets,
                            onPick = { pick ->
                                draft.categoryId = pick.categoryId
                                draft.subCategoryId = pick.subCategoryId
                                draft.walletId = pick.walletId
                            },
                            onTogglePin = viewModel::togglePin
                        )
                    }
                }
                Text("Select Category", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val filteredCategories = monthlyData.categories.filter { it.type == draft.type }
                val recentCategories = recentCategoryIds.mapNotNull { id -> filteredCategories.find { it.id == id } }
                if (recentCategories.size >= 2 && filteredCategories.size > recentCategories.size) {
                    Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentCategories) { category ->
                            FilterChip(
                                selected = category.id == draft.categoryId,
                                onClick = { draft.categoryId = category.id },
                                label = { Text(category.name) },
                                leadingIcon = { Icon(CategoryIcons.getIconByName(category.iconName), null, Modifier.size(18.dp)) }
                            )
                        }
                    }
                    Text("All categories", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredCategories.forEach { category ->
                        val isSelected = category.id == draft.categoryId
                        FilterChip(
                            selected = isSelected,
                            onClick = { draft.categoryId = category.id },
                            label = { Text(category.name) },
                            leadingIcon = {
                                val icon = CategoryIcons.getIconByName(category.iconName)
                                Icon(icon, null, Modifier.size(18.dp))
                            }
                        )
                    }
                }

                val availableSubcategories = monthlyData.subcategories.filter { it.categoryId == draft.categoryId }
                if (availableSubcategories.isNotEmpty()) {
                    Text("Subcategory", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableSubcategories.forEach { sub ->
                            val isSelected = sub.id == draft.subCategoryId
                            FilterChip(
                                selected = isSelected,
                                onClick = { draft.subCategoryId = sub.id },
                                label = { Text(sub.name) }
                            )
                        }
                    }
                }

                Text("Select Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, selectableWallets, draft.walletId) { draft.walletId = it }
            }

            // 2b. Saving pots: reserve a deposit for a pot, or say which pot a withdrawal comes from
            PotLinkSection(draft, potContext, monthlyData)

            // 3. Date & Time (collapsed into a summary row)
            CollapsibleSection(
                title = "Date & time",
                summary = dateSummary,
                icon = Icons.Default.CalendarToday
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                SuggestionChip(
                    onClick = { draft.dateTimestamp = System.currentTimeMillis() },
                    label = { Text("Now") }
                )
                SuggestionChip(
                    onClick = {
                        val yesterday = LocalDateTime.now().minusDays(1)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        draft.dateTimestamp = yesterday
                    },
                    label = { Text("Yesterday") }
                )
                SuggestionChip(
                    onClick = { showDatePicker = true },
                    label = { Text(dateLabel) },
                    icon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(16.dp)) }
                )
                SuggestionChip(
                    onClick = { showTimePicker = true },
                    label = { Text(timeLabel) },
                    icon = { Icon(Icons.Default.Schedule, null, Modifier.size(16.dp)) }
                )
                }
            }

            // 4. Concept & Note (these use the system keyboard; the amount keypad steps aside)
            OutlinedTextField(
                value = draft.concept,
                onValueChange = { draft.concept = it },
                label = { Text("Concept (optional)") },
                supportingText = { Text("Defaults to the category name") },
                trailingIcon = {
                    IconButton(onClick = { draft.concept = presetConceptName(draft, monthlyData) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset Concept")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onTextInputFocused() },
                singleLine = true
            )

            CollapsibleSection(
                title = "Note",
                summary = draft.note.ifBlank { "Add a note" },
                icon = Icons.Default.Notes,
                initiallyExpanded = draft.note.isNotBlank()
            ) {
                OutlinedTextField(
                    value = draft.note,
                    onValueChange = { draft.note = it },
                    label = { Text("Note") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) onTextInputFocused() }
                )
            }
        }
    }

    if (showAddPerson) {
        AddPersonDialog(
            onDismiss = { showAddPerson = false },
            onConfirm = { name, colorHex ->
                draft.personId = viewModel.addPerson(name, colorHex)
                showAddPerson = false
            }
        )
    }

    if (showTimePicker) {
        val current = LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
        val timeState = rememberTimePickerState(
            initialHour = current.hour,
            initialMinute = current.minute,
            is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Time") },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = timeState) } },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = current.withHour(timeState.hour).withMinute(timeState.minute).withSecond(0).withNano(0)
                    draft.dateTimestamp = chosen.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Keep current time") } }
        )
    }

    if (showDatePicker) {
        // The picker works in UTC days: hand it the local date as that day's UTC midnight, or an evening
        // in a timezone behind UTC would open on tomorrow.
        val localDate = Instant.ofEpochMilli(draft.dateTimestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = localDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val oldDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
                        val newDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        // Set the whole date at once: changing year, month and day one by one fails on days like the 31st.
                        val newDateTime = oldDateTime.with(newDate)
                        draft.dateTimestamp = newDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDatePicker = false
                    // The day is chosen; the time of day follows.
                    showTimePicker = true
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/** Large, always-visible amount readout. Tapping it opens the keypad. */
/** Average amount of past transactions in the draft's category/subcategory, if any. */
@Composable
fun rememberTendencyAmount(draft: TransactionDraft, viewModel: TransactionsViewModel): Double? {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    return remember(draft.categoryId, draft.subCategoryId, monthlyData.transactions) {
        if (draft.categoryId.isEmpty()) null
        else viewModel.getTendencyAmount(draft.categoryId, draft.subCategoryId)
    }
}

/**
 * Large, always-visible amount readout; tapping it opens the keypad. [compact] drops the label,
 * the evaluated-result line and the suggestion chip for very short (landscape) screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmountDisplay(
    draft: TransactionDraft,
    active: Boolean,
    tendencyAmount: Double?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val accent = typeColor(draft.type)
    val hasOperator = draft.amountExpression.any { it == '+' || it == '-' || it == '*' || it == '/' }

    val spoken = remember(draft.amountExpression) {
        draft.amountExpression
            .replace("*", " times ").replace("+", " plus ").replace("-", " minus ").replace("/", " divided by ")
            .ifEmpty { "zero" }
    }
    val description = if (hasOperator) {
        "Amount, $spoken, equals ${formatCurrency(draft.evaluatedAmount)}"
    } else {
        "Amount, $spoken"
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Edit amount", onClick = onClick)
            // Announces the new value (and evaluated result) whenever it changes while typing.
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) accent else accent.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 10.dp)) {
            if (!compact) {
                Text("Amount", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = com.example.myapplication.util.CurrencyConfig.symbol + draft.amountExpression.replace("*", "×").ifEmpty { "0" },
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = if (compact) 26.sp else 34.sp),
                fontWeight = FontWeight.Bold,
                color = if (draft.amountExpression.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasOperator && !compact) {
                Text(
                    "= ${formatCurrency(draft.evaluatedAmount)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (!compact && tendencyAmount != null && tendencyAmount > 0.0 && draft.amountExpression.isEmpty()) {
                SuggestionChip(
                    onClick = {
                        draft.amountExpression = BigDecimal.valueOf(tendencyAmount).setScale(2, java.math.RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString()
                    },
                    label = { Text("Usual: ${formatCurrency(tendencyAmount)}") },
                    icon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, null, Modifier.size(16.dp)) }
                )
            }
        }
    }
}

@Composable
fun WalletSelectorRow(
    monthlyData: MonthlyData,
    wallets: List<Wallet>,
    selectedId: String,
    onSelected: (String) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(wallets) { wallet ->
            val isSelected = wallet.id == selectedId
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(wallet.id) },
                label = { Text("${wallet.name} (${formatCurrency(monthlyData.getWalletBalance(wallet.id))})") },
                leadingIcon = if (isSelected) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null
            )
        }
    }
}

@Composable
fun TypeSegmentButton(
    text: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) color else color.copy(alpha = 0.1f),
        contentColor = if (isSelected) readableForegroundOn(color) else color,
        border = if (isSelected) null else BorderStroke(1.dp, color)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

fun presetConceptName(draft: TransactionDraft, monthlyData: MonthlyData): String {
    return when (draft.type) {
        TransactionType.TRANSFER -> "Transfer"
        TransactionType.LOAN_GIVEN -> {
            val person = monthlyData.persons.find { it.id == draft.personId }
            if (person != null) "Lend to ${person.name}" else "Lend"
        }
        TransactionType.LOAN_TAKEN -> {
            val person = monthlyData.persons.find { it.id == draft.personId }
            if (person != null) "Borrow from ${person.name}" else "Borrow"
        }
        else -> {
            val subcategory = monthlyData.subcategories.find { it.id == draft.subCategoryId }
            if (subcategory != null) {
                subcategory.name
            } else {
                monthlyData.categories.find { it.id == draft.categoryId }?.name ?: ""
            }
        }
    }
}

/** "Cash: $120.00 -> $70.00" lines for both wallets, plus a non-blocking overdraft warning. */
@Composable
private fun TransferPreview(draft: TransactionDraft, monthlyData: MonthlyData, original: Transaction?) {
    val amount = draft.evaluatedAmount
    if (amount <= 0.0 || draft.walletId.isEmpty() || draft.toWalletId.isEmpty() || draft.toWalletId == draft.walletId) return

    fun before(walletId: String): Double {
        val current = monthlyData.getWalletBalance(walletId)
        // When editing, the saved row is already counted in the balance; take it back out first.
        val saved = original?.let { effectOn(walletId, it.type, it.walletId, it.toWalletId.orEmpty(), it.amount) } ?: 0.0
        return current - saved
    }

    val lines = listOf(draft.walletId, draft.toWalletId).mapNotNull { id ->
        val wallet = monthlyData.wallets.find { it.id == id } ?: return@mapNotNull null
        val b = before(id)
        val a = b + effectOn(id, TransactionType.TRANSFER, draft.walletId, draft.toWalletId, amount)
        Triple(wallet.name, b, a)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lines.forEach { (name, b, a) ->
            Text(
                "$name: ${formatCurrency(b)} \u2192 ${formatCurrency(a)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val source = lines.firstOrNull()
        if (source != null && source.third < 0.0) {
            Text(
                "This will leave ${source.first} overdrawn",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** One-line summary row that expands in place; keeps rarely changed fields out of the way. */
@Composable
private fun CollapsibleSection(
    title: String,
    summary: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse $title" else "Edit $title") { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(summary, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() }
            }
        }
    }
}

/**
 * Pot controls under the wallet picker. Deposits into a savings wallet offer "reserve for a pot";
 * spending from one asks "which pot?" - but only when the amount really eats into reserved money.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PotLinkSection(draft: TransactionDraft, ctx: PotLinkContext, monthlyData: MonthlyData) {
    if (ctx.mode == PotLinkMode.NONE) return
    val amount = draft.evaluatedAmount
    val wallet = ctx.walletName.orEmpty()

    if (ctx.mode == PotLinkMode.DEPOSIT) {
        Text("Reserve for a pot (optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (ctx.pots.isEmpty()) {
            Text(
                "$wallet has no pots yet. Create one on the Savings screen to reserve money for it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(selected = draft.savingPotId == null, onClick = { draft.savingPotId = null }, label = { Text("None") })
            }
            items(ctx.pots) { pot ->
                FilterChip(
                    selected = draft.savingPotId == pot.id,
                    onClick = { draft.savingPotId = pot.id },
                    label = { Text(pot.name) },
                    leadingIcon = { Icon(Icons.Default.Savings, null, Modifier.size(18.dp)) }
                )
            }
            if (ctx.pots.size >= 2) {
                item {
                    FilterChip(
                        selected = draft.savingPotId == SPLIT_ACROSS_POTS,
                        onClick = { draft.savingPotId = SPLIT_ACROSS_POTS },
                        label = { Text("Split across pots") }
                    )
                }
            }
        }
        val plan = ctx.plan(draft)
        if (plan.isNotEmpty()) {
            val names = ctx.pots.associate { it.id to it.name }
            Text(
                plan.joinToString(" · ") { "${formatCurrency(it.amount)} to ${names[it.potId].orEmpty()}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    } else {
        val guard = outflowGuard(ctx.walletBalanceBefore, ctx.reservedBefore, amount)
        if (guard !is OutflowGuard.DipsIntoPots) return
        Text(
            "This takes ${formatCurrency(guard.dip)} out of money reserved in $wallet's pots.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold
        )
        Text("Take from which pot?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(selected = draft.savingPotId == null, onClick = { draft.savingPotId = null }, label = { Text("Don't adjust pots") })
            }
            items(ctx.pots.filter { (ctx.balances[it.id] ?: 0.0) > 0.0 }) { pot ->
                FilterChip(
                    selected = draft.savingPotId == pot.id,
                    onClick = { draft.savingPotId = pot.id },
                    label = { Text("${pot.name} (${formatCurrency(ctx.balances[pot.id] ?: 0.0)})") },
                    leadingIcon = { Icon(Icons.Default.Savings, null, Modifier.size(18.dp)) }
                )
            }
        }
        val plan = ctx.plan(draft)
        if (plan.isNotEmpty()) {
            val names = ctx.pots.associate { it.id to it.name }
            Text(
                plan.joinToString(" · ") { "${formatCurrency(-it.amount)} released from ${names[it.potId].orEmpty()}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
