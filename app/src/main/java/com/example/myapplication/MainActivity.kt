package com.example.myapplication

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.*
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.data.settings.ThemeMode
import com.example.myapplication.ui.components.CenteredContent
import com.example.myapplication.ui.components.ContentMaxWidthNarrow
import com.example.myapplication.ui.components.ContentMaxWidthWide
import com.example.myapplication.ui.components.isWide
import com.example.myapplication.ui.components.rememberWindowWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.myapplication.ui.navigation.Screen
import com.example.myapplication.ui.screen.*
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.app.AppViewModelFactory
import com.example.myapplication.app.FinanceApp
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.parsePeriodToken
import com.example.myapplication.data.stats.toToken
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.ui.viewmodel.StatisticsTab
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.LockManager
import com.example.myapplication.util.createLockManager
import com.example.myapplication.util.isBiometricUnlockAvailable
import com.example.myapplication.util.performFullAppReset
import com.example.myapplication.util.screenLockGuard
import com.example.myapplication.util.showBiometricUnlockPrompt
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.example.myapplication.ui.components.BannerLift
import com.example.myapplication.ui.components.LocalBannerLift
import com.example.myapplication.ui.components.SwipeableBanner
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val STATE_UNLOCKED = "unlocked"
private const val MAIN_STATE_KEY = "main"
private const val BANNER_MILLIS = 5_000L
private val BANNER_ABOVE_FAB = 88.dp

class MainActivity : FragmentActivity() {
    private var isUnlocked by mutableStateOf(false)
    private lateinit var lockManager: LockManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sensitive financial data should never land in the Recents-app thumbnail or be
        // capturable by screen-recording; this applies regardless of the in-app Privacy
        // Mode toggle, which only masks rendered amounts, not the raw framebuffer.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        // The database, repository and shared state live in the Application's container, so they
        // are built once per process and survive rotation.
        val app = application as FinanceApp
        val db = app.database
        val container = app.container
        val viewModelFactory = AppViewModelFactory(container)
        val settingsRepository = container.settingsRepository

        val prefs = getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
        lockManager = createLockManager(this)
        lockManager.migrateLegacyPlaintextPattern()
        // Restored after rotation or process death; onStart still locks if the app was away too long.
        isUnlocked = savedInstanceState?.getBoolean(STATE_UNLOCKED) ?: false

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle()
            // Must run before any amount is formatted below this point.
            com.example.myapplication.util.CurrencyConfig.set(settings.currencyCode)
            MyApplicationTheme(
                darkTheme = when (settings.themeMode) {
                    ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                },
                dynamicColor = settings.dynamicColor
            ) {
                val context = LocalContext.current
                val isSetupComplete = remember { mutableStateOf(prefs.getBoolean("is_setup_complete", false)) }

                var isPrivacyMode by rememberSaveable { mutableStateOf(settings.privacyOnLaunch) }
                var securityAction by rememberSaveable { mutableStateOf<SecurityAction?>(null) }
                // Bumped after the lock configuration changes, to read it again.
                var lockRevision by remember { mutableIntStateOf(0) }
                val lock = remember(lockRevision) { lockManager.status() }
                val biometricAvailable = remember { isBiometricUnlockAvailable(this@MainActivity) }
                // Keeps the screen stack and unsaved drafts while a lock or security screen covers the app.
                val mainState = rememberSaveableStateHolder()

                LaunchedEffect(lock.enabled, isUnlocked) {
                    if (lock.enabled && !isUnlocked) securityAction = null
                }

                val action = securityAction
                if (lock.enabled && !lock.hasPattern) {
                    NewPatternScreen(title = "Set your 9-dot pattern") { pattern ->
                        lockManager.setPattern(pattern)
                        isUnlocked = true
                        lockRevision++
                    }
                } else if (lock.enabled && !isUnlocked) {
                    LockScreen(
                        manager = lockManager,
                        biometricAllowed = biometricAvailable && settings.biometricEnabled,
                        onRequestBiometric = {
                            showBiometricUnlockPrompt(
                                activity = this@MainActivity,
                                onSuccess = {
                                    lockManager.onBiometricSuccess()
                                    isUnlocked = true
                                },
                                onError = { /* user cancelled or biometric failed - stay on lock screen */ }
                            )
                        },
                        onUnlocked = {
                            isUnlocked = true
                            lockRevision++
                        }
                    )
                } else if (lock.enabled && !lock.hasPassword) {
                    CreatePasswordScreen { password ->
                        lockManager.setRecoveryPassword(password)
                        lockRevision++
                    }
                } else if (!isSetupComplete.value) {
                    SetupWizardScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onSetupComplete = { isSetupComplete.value = true },
                        backupViewModel = viewModel(factory = viewModelFactory)
                    )
                } else if (action != null) {
                    SecurityFlowScreen(
                        action = action,
                        manager = lockManager,
                        onErase = {
                            val saved = container.backupService.saveCopyBeforeReset(settings.currencyCode)
                            if (saved) performFullAppReset(context, db)
                            saved
                        },
                        onFinished = {
                            isUnlocked = true
                            securityAction = null
                            lockRevision++
                        }
                    )
                } else {
                    mainState.SaveableStateProvider(MAIN_STATE_KEY) {
                        CompositionLocalProvider(
                            LocalPrivacyMode provides isPrivacyMode,
                            LocalAppSettings provides settings
                        ) {
                            MainApp(
                                viewModelFactory = viewModelFactory,
                                events = container.events,
                                lockEnabled = lock.enabled,
                                onSecurityAction = { securityAction = it },
                                onTogglePrivacyMode = { isPrivacyMode = !isPrivacyMode }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val settings = (application as FinanceApp).container.settingsRepository.settings.value
        if (lockManager.consumeShouldLock(settings.autoLockMinutes)) isUnlocked = false
    }

    override fun onStop() {
        super.onStop()
        val forPicker = screenLockGuard.consumeStop()
        // A rotation stops the activity too, but the user never left the app.
        if (isChangingConfigurations) return
        if (isUnlocked) lockManager.recordBackground(forPicker)
        val container = (application as FinanceApp).container
        container.appScope.launch { container.autoBackup?.run() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_UNLOCKED, isUnlocked)
    }
}

val LocalPrivacyMode = staticCompositionLocalOf { false }

@Composable
fun MainApp(
    viewModelFactory: AppViewModelFactory,
    events: AppEvents,
    lockEnabled: Boolean,
    onSecurityAction: (SecurityAction) -> Unit,
    onTogglePrivacyMode: () -> Unit
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val wide = rememberWindowWidth().isWide
    // Home (two columns) and the entry form (rail + keypad) use the whole width; everything else stays readable.
    val contentMax = if (currentRoute == Screen.Home.route ||
        currentRoute?.startsWith(Screen.TransactionEntry.route) == true
    ) ContentMaxWidthWide else ContentMaxWidthNarrow

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(12.dp))
                navTargets.forEach { target ->
                    NavigationDrawerItem(
                        icon = { Icon(target.icon, contentDescription = null) },
                        label = { Text(target.label) },
                        selected = target.selected(currentRoute),
                        onClick = {
                            navController.navigateTopLevel(target.route)
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavigationDrawerItem(
                    icon = { Icon(if (LocalPrivacyMode.current) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null) },
                    label = { Text(if (LocalPrivacyMode.current) "Disable Privacy Mode" else "Enable Privacy Mode") },
                    selected = false,
                    onClick = {
                        onTogglePrivacyMode()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
    ) {
        Row(Modifier.fillMaxSize()) {
        if (wide) {
            NavigationRail {
                // Scrolls on landscape phones, where nine items are taller than the screen.
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                ) {
                    navTargets.forEach { target ->
                        NavigationRailItem(
                            icon = { Icon(target.icon, contentDescription = target.label) },
                            label = { Text(target.shortLabel, maxLines = 1) },
                            selected = target.selected(currentRoute),
                            onClick = { navController.navigateTopLevel(target.route) }
                        )
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            color = MaterialTheme.colorScheme.background
        ) {
            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(events) {
                // collectLatest: a new message replaces the one on screen instead of queueing behind it, so the
                // Undo offered is always for the last action.
                events.events.collectLatest { event ->
                    coroutineScope {
                        val timeout = launch {
                            delay(BANNER_MILLIS)
                            snackbarHostState.currentSnackbarData?.dismiss()
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = event.message,
                            actionLabel = if (event.undo != null) "Undo" else null,
                            duration = SnackbarDuration.Indefinite
                        )
                        timeout.cancel()
                        if (result == SnackbarResult.ActionPerformed) event.undo?.invoke()
                    }
                }
            }
            val bannerLift = remember { BannerLift() }
            var hostBottom by remember { mutableFloatStateOf(0f) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalBannerLift provides bannerLift) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { hostBottom = it.boundsInWindow().bottom }) {
            CenteredContent(max = contentMax) {
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route
            ) {
                composable(Screen.Home.route) {
                    val backups: BackupViewModel = viewModel(factory = viewModelFactory)
                    val backupStatus by backups.backupStatus.collectAsStateWithLifecycle()
                    HomeScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onNavigateToWallets = { navController.navigateSingleTop(Screen.WalletManagement.route) },
                        onNavigateToTransaction = { navController.navigateSingleTop(Screen.TransactionEntry.route) },
                        onNavigateToStatistics = { navController.navigateSingleTop(Screen.Statistics.route) },
                        onOpenBudgets = { navController.navigateSingleTop(Screen.Statistics.withTab(StatisticsTab.BUDGETS.name)) },
                        onOpenWalletHistory = { id -> navController.navigateSingleTop(Screen.WalletHistory.forWallet(id)) },
                        onQuickAdd = { type -> navController.navigateSingleTop(Screen.TransactionEntry.quickAdd(type)) },
                        onQuickPick = { pick ->
                            navController.navigateSingleTop(
                                Screen.TransactionEntry.quickPick(pick.type.name, pick.walletId, pick.categoryId, pick.subCategoryId)
                            )
                        },
                        onOpenSavings = { navController.navigateSingleTop(Screen.Savings.route) },
                        onOpenCategories = { navController.navigateSingleTop(Screen.CategoryManagement.route) },
                        onOpenTransactions = { navController.navigateSingleTop(Screen.TransactionList.route) },
                        onOpenRecurring = { navController.navigateSingleTop(Screen.Recurring.route) },
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        backupWarning = backupStatus.warning,
                        onOpenSettings = { navController.navigateTopLevel(Screen.Settings.route) }
                    )
                }
                composable(
                    route = Screen.TransactionEntry.PATTERN,
                    arguments = listOf(
                        navArgument(Screen.TransactionEntry.ARG_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_DUPLICATE_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_WALLET_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_TYPE) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_MONTH) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_CATEGORY_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.TransactionEntry.ARG_SUBCATEGORY_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    TransactionEntryScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        transactionId = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_ID),
                        duplicateId = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_DUPLICATE_ID),
                        presetWalletId = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_WALLET_ID),
                        presetMonth = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_MONTH),
                        presetType = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_TYPE),
                        presetCategoryId = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_CATEGORY_ID),
                        presetSubCategoryId = backStackEntry.arguments?.getString(Screen.TransactionEntry.ARG_SUBCATEGORY_ID),
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(
                    route = Screen.Statistics.PATTERN,
                    arguments = listOf(
                        navArgument(Screen.Statistics.ARG_TAB) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    StatisticsScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        initialTab = StatisticsTab.entries.firstOrNull { it.name == backStackEntry.arguments?.getString(Screen.Statistics.ARG_TAB) },
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNavigateToCategories = {
                            navController.navigate(Screen.CategoryManagement.route) { launchSingleTop = true }
                        },
                        onOpenPeriodTransactions = { period, filter ->
                            navController.navigateSingleTop(
                                Screen.PeriodTransactions.route(
                                    token = period.toToken(),
                                    categoryId = filter.categoryId,
                                    subCategoryId = filter.subCategoryId,
                                    withoutSub = filter.withoutSubcategory,
                                    type = filter.type,
                                    walletId = filter.walletId
                                )
                            )
                        }
                    )
                }
                composable(
                    route = Screen.PeriodTransactions.PATTERN,
                    arguments = listOf(
                        Screen.PeriodTransactions.ARG_PERIOD, Screen.PeriodTransactions.ARG_CATEGORY,
                        Screen.PeriodTransactions.ARG_SUBCATEGORY, Screen.PeriodTransactions.ARG_WITHOUT_SUB,
                        Screen.PeriodTransactions.ARG_TYPE, Screen.PeriodTransactions.ARG_WALLET
                    ).map { name ->
                        navArgument(name) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    }
                ) { backStackEntry ->
                    val args = backStackEntry.arguments
                    val period = parsePeriodToken(args?.getString(Screen.PeriodTransactions.ARG_PERIOD))
                    if (period == null) {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    } else {
                        PeriodTransactionsScreen(
                            period = period,
                            filter = PeriodFilter(
                                categoryId = args?.getString(Screen.PeriodTransactions.ARG_CATEGORY),
                                subCategoryId = args?.getString(Screen.PeriodTransactions.ARG_SUBCATEGORY),
                                withoutSubcategory = args?.getString(Screen.PeriodTransactions.ARG_WITHOUT_SUB) == "true",
                                type = args?.getString(Screen.PeriodTransactions.ARG_TYPE),
                                walletId = args?.getString(Screen.PeriodTransactions.ARG_WALLET)
                            ),
                            viewModel = viewModel(factory = viewModelFactory),
                            onNavigateBack = { navController.popBackStack() },
                            onEditTransaction = { id -> navController.navigateSingleTop(Screen.TransactionEntry.edit(id)) }
                        )
                    }
                }
                composable(Screen.WalletManagement.route) {
                    WalletManagementScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onOpenHistory = { id -> navController.navigateSingleTop(Screen.WalletHistory.forWallet(id)) }
                    )
                }
                composable(
                    route = Screen.WalletHistory.route,
                    arguments = listOf(navArgument(Screen.WalletHistory.ARG_WALLET_ID) { type = NavType.StringType })
                ) { backStackEntry ->
                    WalletHistoryScreen(
                        walletId = backStackEntry.arguments?.getString(Screen.WalletHistory.ARG_WALLET_ID).orEmpty(),
                        viewModel = viewModel(factory = viewModelFactory),
                        onNavigateBack = { navController.popBackStack() },
                        onAddTransactions = { id, month -> navController.navigateSingleTop(Screen.TransactionEntry.history(id, month)) }
                    )
                }
                composable(Screen.CategoryManagement.route) {
                    CategoryManagementScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.LoanManagement.route) {
                    LoanManagementScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.TransactionList.route) {
                    TransactionListScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNavigateToTransactionEntry = { navController.navigateSingleTop(Screen.TransactionEntry.route) },
                        onNavigateToEditTransaction = { id -> navController.navigateSingleTop(Screen.TransactionEntry.edit(id)) },
                        onNavigateToDuplicateTransaction = { id -> navController.navigateSingleTop(Screen.TransactionEntry.duplicate(id)) },
                        onMakeRecurring = { id -> navController.navigateSingleTop(Screen.Recurring.fromTransaction(id)) }
                    )
                }
                composable(
                    route = Screen.Recurring.PATTERN,
                    arguments = listOf(
                        navArgument(Screen.Recurring.ARG_FROM_TRANSACTION) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    RecurringScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        fromTransactionId = backStackEntry.arguments?.getString(Screen.Recurring.ARG_FROM_TRANSACTION),
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.Settings.route) {
                    SettingsScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        backupViewModel = viewModel(factory = viewModelFactory),
                        lockEnabled = lockEnabled,
                        onSecurityAction = onSecurityAction,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.Savings.route) {
                    SavingsScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNavigateToWallets = { navController.navigateSingleTop(Screen.WalletManagement.route) }
                    )
                }
            }
            }
            // Above the controls the screen reports, or above a floating action button when it reports none.
            val controlsTop = bannerLift.controlsTop
            val bottomPadding = if (controlsTop != null && hostBottom > 0f) {
                with(density) { (hostBottom - controlsTop).coerceAtLeast(0f).toDp() } + 8.dp
            } else {
                with(density) { WindowInsets.navigationBars.getBottom(this).toDp() } + BANNER_ABOVE_FAB
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .padding(
                        start = if (bannerLift.reservedAtEnd) 0.dp else bannerLift.reservedSide,
                        end = if (bannerLift.reservedAtEnd) bannerLift.reservedSide else 0.dp,
                        bottom = bottomPadding
                    )
            ) { data -> key(data) { SwipeableBanner(data) } }
            }
            }
        }
        }
    }
}

/** One top-level destination, shared by the drawer and the side rail. */
private data class NavTarget(
    val label: String,
    val shortLabel: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val route: String,
    val selected: (String?) -> Boolean
)

private val navTargets = listOf(
    NavTarget("Dashboard", "Home", Icons.Default.Dashboard, Screen.Home.route) { it == Screen.Home.route },
    NavTarget("Manage Wallets", "Wallets", Icons.Default.AccountBalanceWallet, Screen.WalletManagement.route) { it == Screen.WalletManagement.route },
    NavTarget("Manage Categories", "Categories", Icons.Default.Category, Screen.CategoryManagement.route) { it == Screen.CategoryManagement.route },
    NavTarget("Statistics", "Stats", Icons.Default.PieChart, Screen.Statistics.route) { it?.startsWith(Screen.Statistics.route) == true },
    NavTarget("Recurring", "Recurring", Icons.Default.Repeat, Screen.Recurring.route) { it?.startsWith(Screen.Recurring.route) == true },
    NavTarget("Loans & Debts", "Loans", Icons.Default.People, Screen.LoanManagement.route) { it == Screen.LoanManagement.route },
    NavTarget("Transactions", "Activity", Icons.AutoMirrored.Filled.List, Screen.TransactionList.route) { it == Screen.TransactionList.route },
    NavTarget("Savings", "Savings", Icons.Default.Star, Screen.Savings.route) { it == Screen.Savings.route },
    NavTarget("Settings", "Settings", Icons.Default.Settings, Screen.Settings.route) { it == Screen.Settings.route }
)

/** Opens [route] unless it is already the screen on top, so a double tap does not stack two copies. */
private fun androidx.navigation.NavHostController.navigateSingleTop(route: String) {
    navigate(route) { launchSingleTop = true }
}

private fun androidx.navigation.NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
