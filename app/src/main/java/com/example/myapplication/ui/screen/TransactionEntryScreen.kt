package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.pm.ApplicationInfo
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.data.savings.PotLinkMode
import com.example.myapplication.data.savings.PotSuggestion
import com.example.myapplication.data.savings.suggestions
import com.example.myapplication.util.formatCurrency as formatMoney
import java.time.YearMonth
import com.example.myapplication.data.settings.KeypadAlignment
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.data.settings.RailSide
import com.example.myapplication.ui.components.NumericKeypad
import com.example.myapplication.ui.components.ReserveBannerSide
import com.example.myapplication.ui.components.bannerStaysAbove
import com.example.myapplication.ui.viewmodel.TransactionsViewModel
import com.example.myapplication.util.EntryDefaults
import com.example.myapplication.util.formatCurrency
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt

private val RAIL_WIDTH = 320.dp

/**
 * Single screen for adding (single or batch), editing and duplicating a transaction.
 *
 * Narrow portrait, top to bottom:
 *  1. Pinned top app bar (back, title, delete when editing)
 *  2. Collapsing batch strip - hides while the form scrolls down, returns on scroll up
 *  3. Pager of forms (each with a pinned amount display)
 *  4. Docked amount keypad - takes space from the form instead of covering it
 *  5. Primary action bar (hidden while the keypad is up; the keypad has its own Done)
 *
 * Rail layout (landscape phones, height < 480dp, or any width >= 600dp): the pager of forms
 * (fields only) fills one side and a rail on the side chosen in Settings holds batch navigation,
 * the amount, the validation hint, Confirm and - when opened - the keypad. On tablets the keypad
 * is permanent; on short landscape screens it opens when the amount is tapped.
 *
 * @param transactionId when non-null the screen edits that transaction instead of creating.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEntryScreen(
    viewModel: TransactionsViewModel,
    transactionId: String? = null,
    /** When set, creates a *new* transaction prefilled from this one (date = now). */
    duplicateId: String? = null,
    /** History mode: new drafts start on this wallet ... */
    presetWalletId: String? = null,
    /** ... and in this month ("yyyy-MM"), so old transactions can be entered in a row. */
    presetMonth: String? = null,
    /** New drafts start with this transaction type (`EXPENSE`, `INCOME`, `TRANSFER`), e.g. from Home quick add. */
    presetType: String? = null,
    /** ... and, from a shortcut, this category and subcategory. */
    presetCategoryId: String? = null,
    presetSubCategoryId: String? = null,
    onNavigateBack: () -> Unit
) {
    val isEditing = transactionId != null
    val seedId = transactionId ?: duplicateId
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val allPots by viewModel.savingPots.collectAsStateWithLifecycle()
    val potBalancesNow by viewModel.potBalances.collectAsStateWithLifecycle()
    val allEntries by viewModel.savingEntries.collectAsStateWithLifecycle()
    val reservedByWallet by viewModel.walletReserved.collectAsStateWithLifecycle()

    // Load the source transaction and freeze a copy of it. It is looked up by id, not in the month on screen:
    // the editor can be opened from Statistics for a transaction of another month.
    var seed by remember { mutableStateOf<Transaction?>(null) }
    LaunchedEffect(seedId) {
        if (seedId != null && seed == null) {
            val found = viewModel.transactionById(seedId)
            if (found == null) onNavigateBack() else seed = found
        }
    }
    // Only an edit keeps the original (to update/undo it); a duplicate saves as a brand-new row.
    val original = if (isEditing) seed else null

    // The form shows balances (wallet chips, transfer preview, pot limits) of the month on screen. A new transaction
    // is dated now, so it must see the current month's data whichever month was being browsed; an edit sees the
    // month its transaction belongs to.
    LaunchedEffect(isEditing, presetMonth) {
        if (!isEditing && presetMonth == null) viewModel.changeMonth(YearMonth.now().toString())
    }
    LaunchedEffect(seed) {
        val source = seed
        if (isEditing && source != null) {
            val month = YearMonth.from(java.time.Instant.ofEpochMilli(source.dateTimestamp).atZone(java.time.ZoneId.systemDefault()))
            viewModel.changeMonth(month.toString())
        }
    }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val settings = LocalAppSettings.current
    val defaults = remember { EntryDefaults(context) }
    // History mode: last day of the preset month at noon (never in the future).
    val presetTimestamp = remember(presetMonth) {
        presetMonth?.let { m ->
            runCatching {
                YearMonth.parse(m).atEndOfMonth().atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()?.coerceAtMost(System.currentTimeMillis())
        }
    }
    fun newDraft(dateFrom: Long? = null) = TransactionDraft(
        initialType = presetType?.let { name -> runCatching { TransactionType.valueOf(name) }.getOrNull() } ?: defaults.lastType,
        initialWalletId = presetWalletId ?: defaults.lastWalletId,
        initialCategoryId = presetCategoryId.orEmpty(),
        initialSubCategoryId = presetSubCategoryId,
        initialTimestamp = dateFrom ?: presetTimestamp ?: System.currentTimeMillis()
    )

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
    // Income-percentage savings suggestions offered right after an income was saved.
    var incomePrompt by remember { mutableStateOf<List<PotSuggestion>?>(null) }

    // Layout mode. "rail" = side rail; on tall wide screens (tablets) the keypad is permanent.
    val configuration = LocalConfiguration.current
    val compactHeight = configuration.screenHeightDp < 480
    val rail = compactHeight || configuration.screenWidthDp >= 600
    val keypadAlwaysOn = rail && !compactHeight
    val keypadShown = keypadVisible || keypadAlwaysOn

    BackHandler(enabled = keypadVisible && !keypadAlwaysOn) { keypadVisible = false }

    // Only a multi-draft batch is worth a "discard?" prompt; a single draft closes silently.
    val needsDiscardPrompt = !isEditing && drafts.size > 1 && drafts.any { it.hasInput }
    BackHandler(enabled = needsDiscardPrompt && (!keypadVisible || keypadAlwaysOn)) { showDiscardConfirm = true }
    val requestBack = { if (needsDiscardPrompt) showDiscardConfirm = true else onNavigateBack() }

    // --- Collapsing batch strip (narrow layout) ----------------------------------------------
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

    // How a draft interacts with saving pots (deposit / withdrawal) given the current balances.
    fun linkFor(draft: TransactionDraft, base: Transaction?) =
        potLinkContext(draft, monthlyData, allPots, potBalancesNow, allEntries, reservedByWallet, base)

    // The transaction row to store: the pot choice is kept only when it actually applies.
    fun buildTransaction(draft: TransactionDraft, base: Transaction?): Pair<Transaction, List<PotEntryPlan>> {
        val ctx = linkFor(draft, base)
        val tx = draft.toTransaction(base, presetConceptName(draft, monthlyData))
            .let { if (ctx.mode == PotLinkMode.NONE) it.copy(savingPotId = null) else it }
        return tx to ctx.plan(draft)
    }

    fun save() {
        if (isSubmitting) return
        if (isEditing) {
            val base = original ?: return
            val draft = drafts[0]
            if (!draft.isValid) return
            isSubmitting = true
            val (tx, plan) = buildTransaction(draft, base)
            viewModel.updateTransaction(tx, original = base, potPlan = plan)
        } else {
            val valid = drafts.filter { it.isValid }
            if (valid.isEmpty()) return
            isSubmitting = true
            val built = valid.map { buildTransaction(it, null) }
            viewModel.addTransactions(built.map { it.first }, built.associate { (tx, plan) -> tx.id to plan })
            valid.last().let { defaults.remember(it.walletId, it.type) }

            // After an income, offer to reserve the pots' income percentages before leaving.
            val income = valid.filter { it.type == TransactionType.INCOME }.sumOf { it.evaluatedAmount }
            val offers = if (income > 0.0) {
                suggestions(allPots, potBalancesNow, allEntries, YearMonth.now().toString(), 0.0, incomeAmount = income)
            } else emptyList()
            if (offers.isNotEmpty()) {
                incomePrompt = offers
                return
            }
        }
        onNavigateBack()
    }

    // Saves the visible draft and swaps in a fresh one, staying on the screen for rapid logging.
    fun saveAndNew() {
        val page = pagerState.currentPage
        val draft = drafts.getOrNull(page) ?: return
        if (!draft.isValid) return
        val (tx, plan) = buildTransaction(draft, null)
        viewModel.addTransactions(listOf(tx), mapOf(tx.id to plan))
        defaults.remember(draft.walletId, draft.type)
        // Entering old transactions: the next one starts on the same date.
        drafts[page] = newDraft(if (presetMonth != null) draft.dateTimestamp else null)
        stripOffsetPx = 0f
    }

    // The amount is not a text field, so Concept/Note would otherwise keep focus (and the system
    // keyboard) while the keypad opens.
    fun openKeypad() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        keypadVisible = true
    }

    val onSelectPage: (Int) -> Unit = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
    val onAddDraft = {
        drafts.add(newDraft(if (presetMonth != null) drafts.lastOrNull()?.dateTimestamp else null))
        scope.launch { pagerState.animateScrollToPage(drafts.size - 1) }
        Unit
    }
    val onRemoveCurrentDraft = {
        val toRemove = pagerState.currentPage
        drafts.removeAt(toRemove)
        scope.launch { pagerState.animateScrollToPage((toRemove - 1).coerceAtLeast(0)) }
        Unit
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
                        presetMonth != null -> "Add history"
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

        val currentDraft = drafts.getOrNull(pagerState.currentPage)
        val validCount = drafts.count { it.isValid }
        val canSave = if (isEditing) drafts[0].isValid else drafts.any { it.isValid }
        val hint = drafts.getOrNull(if (isEditing) 0 else pagerState.currentPage)?.firstProblem

        // The pager of forms. In the rail layout the amount lives in the rail, not above the fields.
        // A draft dated before its wallet's first balance checkpoint cannot move the balance shown today.
        val balanceTimeline by viewModel.balanceTimeline.collectAsStateWithLifecycle()
        val beforeFirstCheckpoint: YearMonth? = currentDraft?.let { draft ->
            val first = balanceTimeline.firstCheckpointMonth(draft.walletId)
            val month = YearMonth.from(java.time.Instant.ofEpochMilli(draft.dateTimestamp).atZone(java.time.ZoneId.systemDefault()))
            first?.takeIf { month < it }
        }

        val formPager: @Composable (Modifier) -> Unit = { pagerModifier ->
            Column(pagerModifier) {
                beforeFirstCheckpoint?.let { first ->
                    Text(
                        "Dated before $first, the start of this wallet's recorded balance: it won't change your current balance.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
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
                            keypadVisible = keypadShown,
                            onAmountClick = ::openKeypad,
                            onTextInputFocused = { if (!keypadAlwaysOn) keypadVisible = false },
                            modifier = Modifier.fillMaxSize(),
                            original = original,
                            showAmount = !rail
                        )
                    }
                }
            }
        }

        if (!rail) {
            Column(modifier = Modifier.weight(1f).nestedScroll(stripConnection)) {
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
                            onSelect = onSelectPage,
                            onAdd = onAddDraft,
                            onRemoveCurrent = onRemoveCurrentDraft,
                            modifier = Modifier.onSizeChanged { stripHeightPx = it.height.toFloat() }
                        )
                    }
                }
                formPager(Modifier.weight(1f).fillMaxWidth())
            }

            // The keypad or the action bar: everything along the bottom, which the banner stays above.
            Column(Modifier.bannerStaysAbove()) {
                // Docked keypad: a sibling below the pager, so the pager's viewport shrinks and the
                // pinned amount display can never end up underneath it. Width/side from Settings.
                AnimatedVisibility(
                    visible = keypadVisible,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    currentDraft?.let { current ->
                        Box(Modifier.fillMaxWidth()) {
                            KeypadPanel(
                                draft = current,
                                showTitle = true,
                                showDone = true,
                                onDone = { keypadVisible = false },
                                onSaveAndNew = if (isEditing) null else ::saveAndNew,
                                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                                modifier = when (settings.keypadAlignment) {
                                    KeypadAlignment.FULL -> Modifier.fillMaxWidth()
                                    KeypadAlignment.LEFT -> Modifier.fillMaxWidth(0.82f).align(Alignment.CenterStart)
                                    KeypadAlignment.RIGHT -> Modifier.fillMaxWidth(0.82f).align(Alignment.CenterEnd)
                                }
                            )
                        }
                    }
                }

                if (!keypadVisible) {
                    ActionBar(
                        isEditing = isEditing,
                        batchSize = drafts.size,
                        validCount = validCount,
                        canSave = canSave,
                        hint = hint,
                        isSubmitting = isSubmitting,
                        onSave = ::save
                    )
                }
            }
        } else {
            ReserveBannerSide(RAIL_WIDTH, atEnd = settings.railSide == RailSide.RIGHT)
            val railPanel: @Composable (Modifier) -> Unit = { railModifier ->
                if (currentDraft != null) {
                    EntryRail(
                        viewModel = viewModel,
                        drafts = drafts,
                        pagerState = pagerState,
                        current = currentDraft,
                        isEditing = isEditing,
                        isSubmitting = isSubmitting,
                        keypadShown = keypadShown,
                        keypadAlwaysOn = keypadAlwaysOn,
                        compactHeight = compactHeight,
                        onOpenKeypad = ::openKeypad,
                        onDone = { keypadVisible = false },
                        onSaveAndNew = if (isEditing) null else ::saveAndNew,
                        onSelect = onSelectPage,
                        onAdd = onAddDraft,
                        onRemoveCurrent = onRemoveCurrentDraft,
                        validCount = validCount,
                        canSave = canSave,
                        hint = hint,
                        onSave = ::save,
                        modifier = railModifier
                    )
                }
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (settings.railSide == RailSide.LEFT) railPanel(Modifier.width(RAIL_WIDTH).fillMaxHeight())
                formPager(Modifier.weight(1f).fillMaxHeight())
                if (settings.railSide == RailSide.RIGHT) railPanel(Modifier.width(RAIL_WIDTH).fillMaxHeight())
            }
        }
    }
    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
        InsetsDebugReadout(Modifier.align(Alignment.TopEnd))
    }
    }

    incomePrompt?.let { offers ->
        IncomeSavingsDialog(
            offers = offers,
            onApply = { chosen ->
                viewModel.applySuggestions(chosen, "Share of income")
                incomePrompt = null
                onNavigateBack()
            },
            onSkip = {
                incomePrompt = null
                onNavigateBack()
            }
        )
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

/**
 * Side rail for landscape / tablet layouts: batch navigation, the amount, the validation hint and
 * Confirm - or, when the keypad is open, the (compact) amount and the keypad. Scrolls if the
 * screen is too short for everything.
 */
@Composable
private fun EntryRail(
    viewModel: TransactionsViewModel,
    drafts: List<TransactionDraft>,
    pagerState: PagerState,
    current: TransactionDraft,
    isEditing: Boolean,
    isSubmitting: Boolean,
    keypadShown: Boolean,
    keypadAlwaysOn: Boolean,
    compactHeight: Boolean,
    onOpenKeypad: () -> Unit,
    onDone: () -> Unit,
    onSaveAndNew: (() -> Unit)?,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onRemoveCurrent: () -> Unit,
    validCount: Int,
    canSave: Boolean,
    hint: String?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tendency = rememberTendencyAmount(current, viewModel)
    Surface(modifier = modifier, tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // On a short screen with the keypad open, every dp counts: hide batch navigation.
            if (!isEditing && !(compactHeight && keypadShown)) {
                BatchStrip(
                    drafts = drafts,
                    pagerState = pagerState,
                    enabled = !isSubmitting,
                    onSelect = onSelect,
                    onAdd = onAdd,
                    onRemoveCurrent = onRemoveCurrent
                )
            }
            AmountDisplay(
                draft = current,
                active = keypadShown,
                tendencyAmount = tendency,
                onClick = onOpenKeypad,
                compact = compactHeight && keypadShown
            )
            if (keypadShown) {
                KeypadPanel(
                    draft = current,
                    showTitle = false,
                    showDone = !keypadAlwaysOn,
                    onDone = onDone,
                    onSaveAndNew = onSaveAndNew,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (!keypadShown || keypadAlwaysOn) {
                ActionBar(
                    isEditing = isEditing,
                    batchSize = drafts.size,
                    validCount = validCount,
                    canSave = canSave,
                    hint = hint,
                    isSubmitting = isSubmitting,
                    onSave = onSave,
                    elevated = false
                )
            }
        }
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
    hint: String? = null,
    /** False inside the side rail, which supplies its own surface. */
    elevated: Boolean = true
) {
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(if (elevated) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
    if (elevated) Surface(tonalElevation = 8.dp, shadowElevation = 8.dp) { content() } else content()
}

@Composable
private fun AdjustmentReadOnly(tx: Transaction, monthlyData: MonthlyData, modifier: Modifier = Modifier) {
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
    showTitle: Boolean,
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
            if (showTitle || showDone) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showTitle) {
                        Text(
                            "Amount",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (showDone) {
                        TextButton(onClick = onDone) { Text("Done", fontWeight = FontWeight.Bold) }
                    }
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

/** Offered after saving an income: reserve each pot's percentage of it (all pre-selected, all optional). */
@Composable
private fun IncomeSavingsDialog(
    offers: List<PotSuggestion>,
    onApply: (Map<String, Double>) -> Unit,
    onSkip: () -> Unit
) {
    val selected = remember { mutableStateMapOf<String, Boolean>().apply { offers.forEach { put(it.pot.id, true) } } }
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("Save part of this income?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Reserve these shares for your pots. Nothing moves between wallets.", style = MaterialTheme.typography.bodySmall)
                offers.forEach { offer ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected[offer.pot.id] == true, onCheckedChange = { selected[offer.pot.id] = it })
                        Column(Modifier.weight(1f)) {
                            Text(offer.pot.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${offer.pot.ruleValue.toInt()}% of the income", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatMoney(offer.suggested), fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(offers.filter { selected[it.pot.id] == true }.associate { it.pot.id to it.suggested }) },
                enabled = offers.any { selected[it.pot.id] == true }
            ) { Text("Reserve") }
        },
        dismissButton = { TextButton(onClick = onSkip) { Text("Not now") } }
    )
}
