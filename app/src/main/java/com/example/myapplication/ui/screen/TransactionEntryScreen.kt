package com.example.myapplication.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import android.content.pm.ApplicationInfo
import androidx.compose.ui.graphics.Shape
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.EntryDefaults
import java.math.BigDecimal
import java.math.RoundingMode
import com.example.myapplication.ui.components.NumericKeypad
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.util.formatCurrency
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Single screen for adding (single or batch) and editing a transaction.
 *
 * Layout, top to bottom:
 *  1. Pinned top app bar (back, title, delete when editing)
 *  2. Collapsing batch strip - hides while the form scrolls down, returns on scroll up
 *  3. Pager of forms (each with a pinned amount display)
 *  4. Docked amount keypad - takes space from the form instead of covering it
 *  5. Primary action bar (hidden while the keypad is up; the keypad has its own Done)
 *
 * @param transactionId when non-null the screen edits that transaction instead of creating.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEntryScreen(
    viewModel: FinanceViewModel,
    transactionId: String? = null,
    /** When set, creates a *new* transaction prefilled from this one (date = now). */
    duplicateId: String? = null,
    onNavigateBack: () -> Unit
) {
    val isEditing = transactionId != null
    val seedId = transactionId ?: duplicateId
    val monthlyData by viewModel.monthlyData.collectAsState()

    // Wait for the source transaction to be available, then freeze a copy of it.
    var seed by remember { mutableStateOf<Transaction?>(null) }
    LaunchedEffect(seedId, monthlyData.transactions) {
        if (seedId != null && seed == null) {
            seed = monthlyData.transactions.find { it.id == seedId }
        }
    }
    // Only an edit keeps the original (to update/undo it); a duplicate saves as a brand-new row.
    val original = if (isEditing) seed else null

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val defaults = remember { EntryDefaults(context) }
    fun newDraft() = TransactionDraft(initialType = defaults.lastType, initialWalletId = defaults.lastWalletId)

    // Drafts survive rotation and process death (rememberSaveable + custom saver). When editing or
    // duplicating, the first draft is filled from the loaded transaction exactly once.
    val drafts = rememberSaveable(seedId, saver = TransactionDraftListSaver) { mutableStateListOf(newDraft()) }
    var seeded by rememberSaveable(seedId) { mutableStateOf(seedId == null) }
    LaunchedEffect(seed) {
        val source = seed
        if (source != null && !seeded) {
            drafts[0] = TransactionDraft.from(source).also { if (!isEditing) it.dateTimestamp = System.currentTimeMillis() }
            seeded = true
        }
    }
    val pagerState = rememberPagerState(pageCount = { drafts.size })
    val scope = rememberCoroutineScope()

    var isSubmitting by remember { mutableStateOf(false) }
    var keypadVisible by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    // Wide screens (tablet / landscape): keypad sits beside the form permanently.
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    BackHandler(enabled = keypadVisible && !wide) { keypadVisible = false }

    // Only a multi-draft batch is worth a "discard?" prompt; a single draft closes silently.
    val needsDiscardPrompt = !isEditing && drafts.size > 1 && drafts.any { it.hasInput }
    BackHandler(enabled = needsDiscardPrompt && (!keypadVisible || wide)) { showDiscardConfirm = true }
    val requestBack = { if (needsDiscardPrompt) showDiscardConfirm = true else onNavigateBack() }

    // --- Collapsing batch strip -------------------------------------------------------------
    // Scrolling the form down hides the strip; any upward scroll brings it straight back
    // ("enter always"). The strip is laid out at its natural height and only its visible height
    // shrinks, so the pager below grows into the freed space.
    var stripOffsetPx by remember { mutableFloatStateOf(0f) }
    var stripHeightPx by remember { mutableFloatStateOf(0f) }
    val stripConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                stripOffsetPx = (stripOffsetPx + available.y).coerceIn(-stripHeightPx, 0f)
                return Offset.Zero
            }
        }
    }
    // Always show the strip again when the user changes page or the batch size changes.
    LaunchedEffect(pagerState.currentPage, drafts.size) { stripOffsetPx = 0f }

    fun save() {
        if (isSubmitting) return
        if (isEditing) {
            val base = original ?: return
            val draft = drafts[0]
            if (!draft.isValid) return
            isSubmitting = true
            viewModel.updateTransaction(
                draft.toTransaction(base, presetConceptName(draft, monthlyData)),
                original = base
            )
        } else {
            val valid = drafts.filter { it.isValid }
            if (valid.isEmpty()) return
            isSubmitting = true
            viewModel.addTransactions(valid.map { it.toTransaction(fallbackConcept = presetConceptName(it, monthlyData)) })
            valid.last().let { defaults.remember(it.walletId, it.type) }
        }
        onNavigateBack()
    }

    // Saves the visible draft and swaps in a fresh one, staying on the screen for rapid logging.
    fun saveAndNew() {
        val page = pagerState.currentPage
        val draft = drafts.getOrNull(page) ?: return
        if (!draft.isValid) return
        viewModel.addTransactions(listOf(draft.toTransaction(fallbackConcept = presetConceptName(draft, monthlyData))))
        defaults.remember(draft.walletId, draft.type)
        drafts[page] = newDraft()
        stripOffsetPx = 0f
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // One combined inset (status + navigation + cutout + IME) avoids counting the
            // navigation bar twice when the system keyboard opens.
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = when {
                        isEditing -> "Edit Transaction"
                        duplicateId != null && drafts.size == 1 -> "Duplicate Transaction"
                        drafts.size > 1 -> "Transactions (${pagerState.currentPage + 1}/${drafts.size})"
                        else -> "New Transaction"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            navigationIcon = {
                IconButton(onClick = requestBack, enabled = !isSubmitting) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                if (isEditing) {
                    IconButton(
                        onClick = {
                            original?.let {
                                isSubmitting = true
                                viewModel.deleteTransaction(it.id)
                                onNavigateBack()
                            }
                        },
                        enabled = !isSubmitting && original != null
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete transaction", tint = MaterialTheme.colorScheme.error)
                    }
                }
            },
            windowInsets = WindowInsets(0)
        )

        if (seedId != null && (seed == null || !seeded)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        // Balance adjustments are created by the system; show them read-only (delete stays in the app bar).
        original?.takeIf { it.type == TransactionType.ADJUSTMENT }?.let { adjustment ->
            AdjustmentReadOnly(adjustment, monthlyData, Modifier.weight(1f))
            return@Column
        }

        Row(modifier = Modifier.weight(1f)) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight().nestedScroll(stripConnection)) {
            if (!isEditing) {
                Box(
                    modifier = Modifier
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val visible = (placeable.height + stripOffsetPx).roundToInt().coerceAtLeast(0)
                            layout(placeable.width, visible) {
                                placeable.placeRelative(0, stripOffsetPx.roundToInt())
                            }
                        }
                ) {
                    BatchStrip(
                        drafts = drafts,
                        pagerState = pagerState,
                        enabled = !isSubmitting,
                        onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
                        onAdd = {
                            drafts.add(newDraft())
                            scope.launch { pagerState.animateScrollToPage(drafts.size - 1) }
                        },
                        onRemoveCurrent = {
                            val toRemove = pagerState.currentPage
                            drafts.removeAt(toRemove)
                            scope.launch { pagerState.animateScrollToPage((toRemove - 1).coerceAtLeast(0)) }
                        },
                        modifier = Modifier.onSizeChanged { stripHeightPx = it.height.toFloat() }
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                val draft = drafts.getOrNull(page) ?: return@HorizontalPager
                // key(draft): a replaced draft (Save & new) must not inherit the old form's state.
                key(draft) {
                    TransactionFormContent(
                        draft = draft,
                        viewModel = viewModel,
                        keypadVisible = keypadVisible || wide,
                        onAmountClick = {
                            // The amount is not a text field, so Concept/Note would otherwise keep
                            // focus (and the system keyboard) while the keypad opens.
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            keypadVisible = true
                        },
                        onTextInputFocused = { keypadVisible = false },
                        modifier = Modifier.fillMaxSize(),
                        original = original
                    )
                }
            }
        }

        // Wide layout: permanent keypad panel to the right of the form.
        if (wide) {
            drafts.getOrNull(pagerState.currentPage)?.let { current ->
                KeypadPanel(
                    draft = current,
                    showDone = false,
                    onDone = {},
                    onSaveAndNew = if (isEditing) null else ::saveAndNew,
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    modifier = Modifier.width(340.dp).fillMaxHeight()
                )
            }
        }
        }

        // Docked keypad (narrow layout): it is a sibling below the pager, so the pager's viewport
        // shrinks and the pinned amount display can never end up underneath it.
        AnimatedVisibility(
            visible = keypadVisible && !wide,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            val current = drafts.getOrNull(pagerState.currentPage)
            if (current != null) {
                KeypadPanel(
                    draft = current,
                    showDone = true,
                    onDone = { keypadVisible = false },
                    onSaveAndNew = if (isEditing) null else ::saveAndNew,
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!keypadVisible || wide) {
            ActionBar(
                isEditing = isEditing,
                batchSize = drafts.size,
                validCount = drafts.count { it.isValid },
                canSave = if (isEditing) drafts[0].isValid else drafts.any { it.isValid },
                hint = drafts.getOrNull(if (isEditing) 0 else pagerState.currentPage)?.firstProblem,
                isSubmitting = isSubmitting,
                onSave = ::save
            )
        }
    }
    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
        InsetsDebugReadout(Modifier.align(Alignment.TopEnd))
    }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard transactions?") },
            text = { Text("${drafts.size} unsaved transactions will be lost.") },
            confirmButton = {
                TextButton(onClick = { showDiscardConfirm = false; onNavigateBack() }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
            }
        )
    }
}

/** Batch navigation: prev / numbered draft chips / next, plus add and remove-current. */
@Composable
private fun BatchStrip(
    drafts: List<TransactionDraft>,
    pagerState: PagerState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onRemoveCurrent: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current = pagerState.currentPage
    val listState = rememberLazyListState()
    LaunchedEffect(current) { listState.animateScrollToItem(current) }

    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 2.dp) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (drafts.size > 1) {
                IconButton(onClick = { onSelect(current - 1) }, enabled = enabled && current > 0) {
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous transaction")
                }
                LazyRow(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(drafts) { index, draft ->
                        val amount = draft.evaluatedAmount
                        FilterChip(
                            selected = index == current,
                            onClick = { onSelect(index) },
                            enabled = enabled,
                            label = { Text(if (amount > 0.0) "${index + 1} · ${formatCurrency(amount)}" else "${index + 1}") },
                            leadingIcon = {
                                Icon(
                                    if (draft.isValid) Icons.Default.Done else Icons.Default.ErrorOutline,
                                    contentDescription = if (draft.isValid) "Ready" else "Incomplete",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
                IconButton(onClick = { onSelect(current + 1) }, enabled = enabled && current < drafts.size - 1) {
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next transaction")
                }
                IconButton(onClick = onRemoveCurrent, enabled = enabled) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove this transaction")
                }
                IconButton(onClick = onAdd, enabled = enabled) {
                    Icon(Icons.Default.Add, contentDescription = "Add another transaction")
                }
            } else {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onAdd, enabled = enabled) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add another")
                }
            }
        }
    }
}

@Composable
private fun ActionBar(
    isEditing: Boolean,
    batchSize: Int,
    validCount: Int,
    canSave: Boolean,
    isSubmitting: Boolean,
    onSave: () -> Unit,
    hint: String? = null
) {
    Surface(tonalElevation = 8.dp, shadowElevation = 8.dp) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Button(
            onClick = onSave,
            enabled = canSave && !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Done, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        isEditing -> "Save Changes"
                        batchSize > 1 -> "Save All ($validCount)"
                        else -> "Confirm"
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun AdjustmentReadOnly(tx: Transaction, monthlyData: com.example.myapplication.data.model.MonthlyData, modifier: Modifier = Modifier) {
    val wallet = monthlyData.wallets.find { it.id == tx.walletId }?.name ?: "Unknown wallet"
    val date = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(tx.dateTimestamp), java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm"))
    Column(modifier = modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Balance adjustment", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(formatCurrency(tx.amount), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Wallet: $wallet", style = MaterialTheme.typography.bodyLarge)
        Text("Date: $date", style = MaterialTheme.typography.bodyLarge)
        if (tx.note.isNotBlank()) Text("Note: ${tx.note}", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Adjustments are created automatically to correct a wallet balance and cannot be edited. You can delete it from the top bar.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun KeypadPanel(
    draft: TransactionDraft,
    showDone: Boolean,
    onDone: () -> Unit,
    onSaveAndNew: (() -> Unit)?,
    shape: Shape,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = shape,
        tonalElevation = 12.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Amount",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp)
                )
                if (showDone) {
                    TextButton(onClick = onDone) { Text("Done", fontWeight = FontWeight.Bold) }
                }
            }
            NumericKeypad(
                currentValue = draft.amountExpression,
                onValueChange = { draft.amountExpression = it },
                onEquals = {
                    val result = draft.evaluatedAmount
                    if (result > 0.0) {
                        draft.amountExpression = BigDecimal.valueOf(result)
                            .setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                    }
                },
                onSaveAndNew = onSaveAndNew,
                saveAndNewEnabled = draft.isValid
            )
        }
    }
}

/** Debug-only: shows the bottom inset values to verify keyboard/navigation-bar handling on a device. */
@Composable
private fun InsetsDebugReadout(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val ime = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val nav = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val status = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    Surface(modifier = modifier.padding(top = 56.dp, end = 4.dp), color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f), shape = RoundedCornerShape(6.dp)) {
        Text(
            "ime=${ime.value.toInt()} nav=${nav.value.toInt()} status=${status.value.toInt()}",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
