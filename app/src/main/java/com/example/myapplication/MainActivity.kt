package com.example.myapplication

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.*
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.data.settings.ThemeMode
import com.example.myapplication.ui.navigation.Screen
import com.example.myapplication.ui.screen.*
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.app.AppViewModelFactory
import com.example.myapplication.app.FinanceApp
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.parsePeriodToken
import com.example.myapplication.data.stats.toToken
import com.example.myapplication.ui.viewmodel.SavingsViewModel
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.util.PatternSecurity
import com.example.myapplication.util.isBiometricUnlockAvailable
import com.example.myapplication.util.performFullAppReset
import com.example.myapplication.util.showBiometricUnlockPrompt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ATTEMPTS_BEFORE_LOCKOUT = 5
private const val BASE_LOCKOUT_SECONDS = 30
private const val MAX_LOCKOUT_SECONDS = 300

class MainActivity : FragmentActivity() {
    private var lastBackgroundTimeElapsed: Long = 0
    private lateinit var db: AppDatabase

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
        db = app.database
        val container = app.container
        val viewModelFactory = AppViewModelFactory(container)
        val settingsRepository = container.settingsRepository

        val prefs = getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
        migrateLegacyPlaintextPatternIfPresent(prefs)

        lastBackgroundTimeElapsed = prefs.getLong("last_background_time_elapsed", 0)

        setContent {
            val settings by settingsRepository.settings.collectAsState()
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
                val scope = rememberCoroutineScope()
                val isSetupComplete = remember { mutableStateOf(prefs.getBoolean("is_setup_complete", false)) }

                var isUnlocked by rememberSaveable { mutableStateOf(false) }
                var isPrivacyMode by rememberSaveable { mutableStateOf(settings.privacyOnLaunch) }
                // 0 = not changing the pattern, 1 = verify the current one, 2 = draw the new one
                var changePatternStage by rememberSaveable { mutableIntStateOf(0) }
                var savedHash by remember { mutableStateOf(prefs.getString("app_pattern_hash", null)) }
                var savedSalt by remember { mutableStateOf(prefs.getString("app_pattern_salt", null)) }
                var failedAttempts by remember { mutableIntStateOf(prefs.getInt("failed_attempts", 0)) }
                var lockoutUntilElapsed by remember { mutableLongStateOf(prefs.getLong("lockout_until_elapsed", 0L)) }
                var nowTick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

                val isLockedOut = lockoutUntilElapsed > nowTick
                val lockoutSecondsRemaining = if (isLockedOut) ((lockoutUntilElapsed - nowTick) / 1000 + 1).toInt() else 0

                LaunchedEffect(isLockedOut) {
                    while (isLockedOut && lockoutUntilElapsed > SystemClock.elapsedRealtime()) {
                        delay(1000)
                        nowTick = SystemClock.elapsedRealtime()
                    }
                }

                val biometricAvailable = remember { isBiometricUnlockAvailable(this@MainActivity) }

                // Check auto-lock on start and resume
                val lifecycleOwner = LocalLifecycleOwner.current
                val latestSettings by rememberUpdatedState(settings)
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            if (isUnlocked && lastBackgroundTimeElapsed > 0) {
                                val elapsed = SystemClock.elapsedRealtime() - lastBackgroundTimeElapsed
                                if (elapsed > latestSettings.autoLockMinutes * 60_000L) {
                                    isUnlocked = false
                                }
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val handleFailedAttempt: () -> Unit = {
                    failedAttempts += 1
                    prefs.edit().putInt("failed_attempts", failedAttempts).apply()
                    if (failedAttempts >= ATTEMPTS_BEFORE_LOCKOUT) {
                        val overBy = failedAttempts - ATTEMPTS_BEFORE_LOCKOUT
                        val durationSeconds = (BASE_LOCKOUT_SECONDS * (1 shl overBy)).coerceAtMost(MAX_LOCKOUT_SECONDS)
                        lockoutUntilElapsed = SystemClock.elapsedRealtime() + durationSeconds * 1000L
                        prefs.edit().putLong("lockout_until_elapsed", lockoutUntilElapsed).apply()
                    }
                }
                val handleSuccessfulUnlock: () -> Unit = {
                    failedAttempts = 0
                    lockoutUntilElapsed = 0
                    prefs.edit().putInt("failed_attempts", 0).putLong("lockout_until_elapsed", 0).apply()
                }

                if (!isUnlocked) {
                    PatternLockScreen(
                        correctHash = savedHash,
                        correctSalt = savedSalt,
                        onPatternSet = { hash, salt ->
                            prefs.edit().putString("app_pattern_hash", hash).putString("app_pattern_salt", salt).apply()
                            savedHash = hash
                            savedSalt = salt
                        },
                        onUnlocked = { isUnlocked = true },
                        failedAttempts = failedAttempts,
                        isLockedOut = isLockedOut,
                        lockoutSecondsRemaining = lockoutSecondsRemaining,
                        onFailedAttempt = handleFailedAttempt,
                        onSuccessfulUnlock = handleSuccessfulUnlock,
                        biometricAvailable = biometricAvailable && settings.biometricEnabled && savedHash != null,
                        onRequestBiometric = {
                            showBiometricUnlockPrompt(
                                activity = this@MainActivity,
                                onSuccess = { isUnlocked = true },
                                onError = { /* user cancelled or biometric failed - stay on lock screen */ }
                            )
                        },
                        onResetApp = { performFullAppReset(context, db) }
                    )
                } else if (!isSetupComplete.value) {
                    SetupWizardScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onSetupComplete = { isSetupComplete.value = true }
                    )
                } else if (changePatternStage == 1) {
                    // Settings > Change pattern, step 1: prove it is you with the current pattern.
                    BackHandler { changePatternStage = 0 }
                    PatternLockScreen(
                        correctHash = savedHash,
                        correctSalt = savedSalt,
                        onPatternSet = { _, _ -> },
                        onUnlocked = { changePatternStage = 2 },
                        failedAttempts = failedAttempts,
                        isLockedOut = isLockedOut,
                        lockoutSecondsRemaining = lockoutSecondsRemaining,
                        onFailedAttempt = handleFailedAttempt,
                        onSuccessfulUnlock = handleSuccessfulUnlock,
                        biometricAvailable = false,
                        onRequestBiometric = {},
                        onResetApp = { performFullAppReset(context, db) },
                        titleOverride = "Enter your current pattern"
                    )
                } else if (changePatternStage == 2) {
                    // Step 2: draw and store the new pattern (salted hash, same as first setup).
                    BackHandler { changePatternStage = 0 }
                    PatternLockScreen(
                        correctHash = null,
                        correctSalt = null,
                        onPatternSet = { hash, salt ->
                            prefs.edit().putString("app_pattern_hash", hash).putString("app_pattern_salt", salt).apply()
                            savedHash = hash
                            savedSalt = salt
                        },
                        onUnlocked = { changePatternStage = 0 },
                        failedAttempts = 0,
                        isLockedOut = false,
                        lockoutSecondsRemaining = 0,
                        onFailedAttempt = {},
                        onSuccessfulUnlock = {},
                        biometricAvailable = false,
                        onRequestBiometric = {},
                        onResetApp = { performFullAppReset(context, db) },
                        titleOverride = "Draw your new pattern"
                    )
                } else {
                    CompositionLocalProvider(
                        LocalPrivacyMode provides isPrivacyMode,
                        LocalAppSettings provides settings
                    ) {
                        MainApp(
                            viewModelFactory = viewModelFactory,
                            events = container.events,
                            onChangePattern = { changePatternStage = 1 },
                            onTogglePrivacyMode = { isPrivacyMode = !isPrivacyMode }
                        )
                    }
                }
            }
        }
    }

    private fun migrateLegacyPlaintextPatternIfPresent(prefs: android.content.SharedPreferences) {
        val legacyPattern = prefs.getString("app_pattern", null) ?: return
        if (prefs.contains("app_pattern_hash")) {
            prefs.edit().remove("app_pattern").apply()
            return
        }
        val salt = PatternSecurity.generateSalt()
        val hash = PatternSecurity.hash(legacyPattern, salt)
        prefs.edit()
            .putString("app_pattern_hash", hash)
            .putString("app_pattern_salt", salt)
            .remove("app_pattern")
            .apply()
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundTimeElapsed = SystemClock.elapsedRealtime()
        getSharedPreferences("finance_prefs", Context.MODE_PRIVATE).edit()
            .putLong("last_background_time_elapsed", lastBackgroundTimeElapsed)
            .apply()
    }
}

val LocalPrivacyMode = staticCompositionLocalOf { false }

@Composable
fun MainApp(
    viewModelFactory: AppViewModelFactory,
    events: AppEvents,
    onChangePattern: () -> Unit,
    onTogglePrivacyMode: () -> Unit
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(12.dp))
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                    label = { Text("Dashboard") },
                    selected = currentRoute == Screen.Home.route,
                    onClick = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                    label = { Text("Manage Wallets") },
                    selected = currentRoute == Screen.WalletManagement.route,
                    onClick = {
                        navController.navigate(Screen.WalletManagement.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Category, contentDescription = null) },
                    label = { Text("Manage Categories") },
                    selected = currentRoute == Screen.CategoryManagement.route,
                    onClick = {
                        navController.navigate(Screen.CategoryManagement.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.PieChart, contentDescription = null) },
                    label = { Text("Statistics") },
                    selected = currentRoute == Screen.Statistics.route,
                    onClick = {
                        navController.navigate(Screen.Statistics.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Repeat, contentDescription = null) },
                    label = { Text("Recurring") },
                    selected = currentRoute?.startsWith(Screen.Recurring.route) == true,
                    onClick = {
                        navController.navigate(Screen.Recurring.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.People, contentDescription = null) },
                    label = { Text("Loans & Debts") },
                    selected = currentRoute == Screen.LoanManagement.route,
                    onClick = {
                        navController.navigate(Screen.LoanManagement.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("Transactions") },
                    selected = currentRoute == Screen.TransactionList.route,
                    onClick = {
                        navController.navigate(Screen.TransactionList.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Star, contentDescription = null) },
                    label = { Text("Saving Goals") },
                    selected = currentRoute == "saving_goals",
                    onClick = {
                        navController.navigate("saving_goals") {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                    selected = currentRoute == Screen.Settings.route,
                    onClick = {
                        navController.navigate(Screen.Settings.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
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
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(events) {
                events.events.collect { event ->
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = if (event.undo != null) "Undo" else null,
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) event.undo?.invoke()
                }
            }
            Box(Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route
            ) {
                composable(Screen.Home.route) {
                    HomeScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onNavigateToWallets = { navController.navigate(Screen.WalletManagement.route) },
                        onNavigateToTransaction = { navController.navigate(Screen.TransactionEntry.route) },
                        onNavigateToStatistics = { navController.navigate(Screen.Statistics.route) },
                        onOpenWalletHistory = { id -> navController.navigate(Screen.WalletHistory.forWallet(id)) },
                        onQuickAdd = { type -> navController.navigate(Screen.TransactionEntry.quickAdd(type)) },
                        onOpenSavings = { navController.navigate("saving_goals") },
                        onOpenCategories = { navController.navigate(Screen.CategoryManagement.route) },
                        onOpenTransactions = { navController.navigate(Screen.TransactionList.route) },
                        onOpenRecurring = { navController.navigate(Screen.Recurring.route) },
                        onOpenDrawer = { scope.launch { drawerState.open() } }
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
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(Screen.Statistics.route) {
                    StatisticsScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNavigateToCategories = {
                            navController.navigate(Screen.CategoryManagement.route) { launchSingleTop = true }
                        },
                        onOpenPeriodTransactions = { period, filter ->
                            navController.navigate(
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
                            onEditTransaction = { id -> navController.navigate(Screen.TransactionEntry.edit(id)) }
                        )
                    }
                }
                composable(Screen.WalletManagement.route) {
                    WalletManagementScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onOpenHistory = { id -> navController.navigate(Screen.WalletHistory.forWallet(id)) }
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
                        onAddTransactions = { id, month -> navController.navigate(Screen.TransactionEntry.history(id, month)) }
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
                        onNavigateToTransactionEntry = { navController.navigate(Screen.TransactionEntry.route) },
                        onNavigateToEditTransaction = { id -> navController.navigate(Screen.TransactionEntry.edit(id)) },
                        onNavigateToDuplicateTransaction = { id -> navController.navigate(Screen.TransactionEntry.duplicate(id)) },
                        onMakeRecurring = { id -> navController.navigate(Screen.Recurring.fromTransaction(id)) }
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
                        onChangePattern = onChangePattern,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable("saving_goals") {
                    val savingsViewModel: SavingsViewModel = viewModel(factory = viewModelFactory)
                    val hasLegacySavings by savingsViewModel.hasLegacySavings.collectAsState()
                    if (hasLegacySavings) {
                        SavingsRedesignIntro(
                            savingsViewModel = savingsViewModel,
                            backupViewModel = viewModel(factory = viewModelFactory),
                            onOpenDrawer = { scope.launch { drawerState.open() } }
                        )
                    } else {
                        SavingGoalsScreen(
                            viewModel = savingsViewModel,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onNavigateToWallets = { navController.navigate(Screen.WalletManagement.route) }
                        )
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).navigationBarsPadding()
            )
            }
        }
    }
}
