package com.example.myapplication.ui.screen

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.util.CategoryIcons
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
    initialSavingGoalId: String? = null,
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
    var savingGoalId by mutableStateOf(initialSavingGoalId)
    var amountExpression by mutableStateOf(initialAmount)
    var concept by mutableStateOf(initialConcept)
    var note by mutableStateOf(initialNote)
    var dateTimestamp by mutableStateOf(initialTimestamp)

    val evaluatedAmount: Double
        get() = MathEvaluator.evaluate(amountExpression)

    val isValid: Boolean
        get() {
            val amt = evaluatedAmount
            if (amt <= 0.0 || walletId.isEmpty()) return false
            return when (type) {
                TransactionType.TRANSFER -> toWalletId.isNotEmpty() && toWalletId != walletId
                TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> personId.isNotEmpty()
                else -> categoryId.isNotEmpty()
            } && concept.isNotBlank()
        }

    /**
     * Builds the persisted [Transaction]. When [existing] is given (edit mode) its id and any
     * fields the form does not own are preserved, and every field the form does own - including
     * type and person - is written back.
     */
    fun toTransaction(existing: Transaction? = null): Transaction {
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
            concept = concept
        )
        return when (type) {
            TransactionType.TRANSFER -> common.copy(
                categoryId = toWalletId, personId = null, subCategoryId = null, savingGoalId = null
            )
            TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> common.copy(
                categoryId = "", personId = personId, subCategoryId = null, savingGoalId = savingGoalId
            )
            else -> common.copy(
                categoryId = categoryId, personId = null, subCategoryId = subCategoryId, savingGoalId = savingGoalId
            )
        }
    }

    companion object {
        fun from(tx: Transaction) = TransactionDraft(
            initialType = tx.type,
            initialWalletId = tx.walletId,
            initialToWalletId = if (tx.type == TransactionType.TRANSFER) tx.categoryId else "",
            initialPersonId = tx.personId ?: "",
            initialCategoryId = if (tx.type == TransactionType.TRANSFER ||
                tx.type == TransactionType.LOAN_GIVEN || tx.type == TransactionType.LOAN_TAKEN) "" else tx.categoryId,
            initialSubCategoryId = tx.subCategoryId,
            initialSavingGoalId = tx.savingGoalId,
            initialAmount = BigDecimal.valueOf(tx.amount).stripTrailingZeros().toPlainString(),
            initialConcept = tx.concept,
            initialNote = tx.note,
            initialTimestamp = tx.dateTimestamp
        )
    }
}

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
    viewModel: FinanceViewModel,
    keypadVisible: Boolean,
    onAmountClick: () -> Unit,
    onTextInputFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }

    // Initialize defaults
    LaunchedEffect(monthlyData.wallets) {
        if (draft.walletId.isEmpty() && monthlyData.wallets.isNotEmpty()) {
            draft.walletId = monthlyData.wallets.first().id
        }
    }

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
    LaunchedEffect(draft.categoryId, monthlyData.subcategories) {
        if (draft.categoryId != lastCategoryId) {
            lastCategoryId = draft.categoryId
            val generalSub = monthlyData.subcategories.find { it.categoryId == draft.categoryId && it.name == "General" }
            draft.subCategoryId = generalSub?.id ?: monthlyData.subcategories.firstOrNull { it.categoryId == draft.categoryId }?.id
        }
    }

    // Keep the auto-generated concept in sync with category/subcategory/type/person, but never
    // overwrite text the user typed themselves.
    var lastPreset by remember { mutableStateOf(getPresetConceptName(draft, monthlyData)) }
    LaunchedEffect(draft.categoryId, draft.subCategoryId, draft.type, draft.personId, monthlyData.categories, monthlyData.persons) {
        val preset = getPresetConceptName(draft, monthlyData)
        if (draft.concept.isBlank() || draft.concept == lastPreset) {
            draft.concept = preset
        }
        lastPreset = preset
    }

    val tendencyAmount = remember(draft.categoryId, draft.subCategoryId, monthlyData.transactions) {
        if (draft.categoryId.isEmpty()) null
        else viewModel.getTendencyAmount(draft.categoryId, draft.subCategoryId)
    }

    val formattedDate = remember(draft.dateTimestamp) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm"))
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned amount display
        AmountDisplay(
            draft = draft,
            active = keypadVisible,
            tendencyAmount = tendencyAmount,
            onClick = onAmountClick,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                WalletSelectorRow(monthlyData, monthlyData.wallets, draft.walletId) { draft.walletId = it }

                Text("To Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, monthlyData.wallets.filter { it.id != draft.walletId }, draft.toWalletId) { draft.toWalletId = it }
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
                }

                Text("Select Wallet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                WalletSelectorRow(monthlyData, monthlyData.wallets, draft.walletId) { draft.walletId = it }
            } else {
                Text("Select Category", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val filteredCategories = monthlyData.categories.filter { it.type == draft.type }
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
                    Text("Subcategory (Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.subCategoryId == null,
                            onClick = { draft.subCategoryId = null },
                            label = { Text("General") }
                        )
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
                WalletSelectorRow(monthlyData, monthlyData.wallets, draft.walletId) { draft.walletId = it }
            }

            // 3. Date & Time Picker with Quick Pills
            Text("Date & Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    label = { Text(formattedDate) },
                    icon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(16.dp)) }
                )
            }

            // 4. Concept & Note (these use the system keyboard; the amount keypad steps aside)
            OutlinedTextField(
                value = draft.concept,
                onValueChange = { draft.concept = it },
                label = { Text("Concept") },
                trailingIcon = {
                    IconButton(onClick = { draft.concept = getPresetConceptName(draft, monthlyData) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset Concept")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onTextInputFocused() },
                singleLine = true
            )

            OutlinedTextField(
                value = draft.note,
                onValueChange = { draft.note = it },
                label = { Text("Note (Optional)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onTextInputFocused() }
            )
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = draft.dateTimestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val oldDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(draft.dateTimestamp), ZoneId.systemDefault())
                        val newDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        val newDateTime = oldDateTime.withYear(newDate.year).withMonth(newDate.monthValue).withDayOfMonth(newDate.dayOfMonth)
                        draft.dateTimestamp = newDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDatePicker = false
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AmountDisplay(
    draft: TransactionDraft,
    active: Boolean,
    tendencyAmount: Double?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = typeColor(draft.type)
    val hasOperator = draft.amountExpression.any { it == '+' || it == '-' || it == '*' || it == '/' }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Edit amount", onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) accent else accent.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Amount", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = "$" + draft.amountExpression.replace("*", "×").ifEmpty { "0" },
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp),
                fontWeight = FontWeight.Bold,
                color = if (draft.amountExpression.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasOperator) {
                Text(
                    "= ${formatCurrency(draft.evaluatedAmount)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (tendencyAmount != null && tendencyAmount > 0.0 && draft.amountExpression.isEmpty()) {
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
        contentColor = if (isSelected) Color.White else color,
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

private fun getPresetConceptName(draft: TransactionDraft, monthlyData: MonthlyData): String {
    return when (draft.type) {
        TransactionType.TRANSFER -> "Transfer"
        TransactionType.LOAN_GIVEN -> {
            val person = monthlyData.persons.find { it.id == draft.personId }
            if (person != null) "Loan to ${person.name}" else "Loan given"
        }
        TransactionType.LOAN_TAKEN -> {
            val person = monthlyData.persons.find { it.id == draft.personId }
            if (person != null) "Loan from ${person.name}" else "Loan received"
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
