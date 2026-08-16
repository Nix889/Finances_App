package com.example.myapplication

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import androidx.room.Room
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.repository.JsonFinanceRepository
import com.example.myapplication.data.repository.MigratingFinanceRepository
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.navigation.Screen
import com.example.myapplication.ui.screen.*
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.viewmodel.FinanceViewModelFactory
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var lastBackgroundTime: Long = 0
    private val lockTimeout = 5 * 60 * 1000 // 5 minutes

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
        
        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java, "finance-db"
        ).fallbackToDestructiveMigration().build()
        
        val roomRepository = RoomFinanceRepository(db.financeDao())
        val repository = MigratingFinanceRepository(applicationContext, moshi, roomRepository)
        val viewModelFactory = FinanceViewModelFactory(repository)
        
        lastBackgroundTime = getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
            .getLong("last_background_time", 0)

        setContent {
            MyApplicationTheme {
                val context = LocalContext.current
                val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
                val isSetupComplete = remember { mutableStateOf(prefs.getBoolean("is_setup_complete", false)) }
                
                var isUnlocked by rememberSaveable { mutableStateOf(false) }
                var isPrivacyMode by rememberSaveable { mutableStateOf(false) }
                var savedPattern by remember { mutableStateOf(prefs.getString("app_pattern", null)) }

                // Check auto-lock on start and resume
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            if (isUnlocked && lastBackgroundTime > 0) {
                                val currentTime = System.currentTimeMillis()
                                if (currentTime - lastBackgroundTime > lockTimeout) {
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

                if (!isUnlocked) {
                    PatternLockScreen(
                        correctPattern = savedPattern,
                        onPatternSet = { pattern ->
                            prefs.edit().putString("app_pattern", pattern).apply()
                            savedPattern = pattern
                        },
                        onUnlocked = { isUnlocked = true }
                    )
                } else if (!isSetupComplete.value) {
                    SetupWizardScreen(
                        viewModel = viewModel(factory = viewModelFactory),
                        onSetupComplete = { isSetupComplete.value = true }
                    )
                } else {
                    CompositionLocalProvider(LocalPrivacyMode provides isPrivacyMode) {
                        MainApp(
                            viewModelFactory = viewModelFactory,
                            onTogglePrivacyMode = { isPrivacyMode = !isPrivacyMode }
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundTime = System.currentTimeMillis()
        getSharedPreferences("finance_prefs", Context.MODE_PRIVATE).edit()
            .putLong("last_background_time", lastBackgroundTime)
            .apply()
    }
}

val LocalPrivacyMode = staticCompositionLocalOf { false }

@Composable
fun MainApp(
    viewModelFactory: FinanceViewModelFactory,
    onTogglePrivacyMode: () -> Unit
) {
    val navController = rememberNavController()
    val financeViewModel: FinanceViewModel = viewModel(factory = viewModelFactory)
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
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route
            ) {
                composable(Screen.Home.route) {
                    HomeScreen(
                        viewModel = financeViewModel,
                        onNavigateToWallets = { navController.navigate(Screen.WalletManagement.route) },
                        onNavigateToTransaction = { navController.navigate(Screen.TransactionEntry.route) },
                        onNavigateToStatistics = { navController.navigate(Screen.Statistics.route) },
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.WalletList.route) {
                    WalletListScreen(
                        viewModel = financeViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(Screen.TransactionEntry.route) {
                    TransactionEntryScreen(
                        viewModel = financeViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(Screen.Statistics.route) {
                    StatisticsScreen(
                        viewModel = financeViewModel,
                        onNavigateBack = { navController.popBackStack() },
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.WalletManagement.route) {
                    WalletManagementScreen(
                        viewModel = financeViewModel,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.CategoryManagement.route) {
                    CategoryManagementScreen(
                        viewModel = financeViewModel,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.LoanManagement.route) {
                    LoanManagementScreen(
                        viewModel = financeViewModel,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable(Screen.TransactionList.route) {
                    TransactionListScreen(
                        viewModel = financeViewModel,
                        onOpenDrawer = { scope.launch { drawerState.open() } }
                    )
                }
                composable("saving_goals") {
                    SavingGoalsScreen(
                        viewModel = financeViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
