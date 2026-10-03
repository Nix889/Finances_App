package com.example.myapplication.ui.screen

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        runBlocking {
            val wallet = Wallet(id = "w1", name = "Cash", colorHex = "#4CAF50", iconName = "Wallet")
            val food = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF9800", type = TransactionType.EXPENSE)
            repo.seedInitialData(listOf(wallet), listOf(food), emptyList(), mapOf("w1" to 500.0))
        }
    }

    @After
    fun tearDown() = db.close()

    private fun show() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = testContainer(context, repo).createViewModel<HomeViewModel>()
        composeRule.setContent {
            HomeScreen(
                viewModel = viewModel,
                onNavigateToWallets = {},
                onNavigateToTransaction = {},
                onNavigateToStatistics = {},
                onOpenDrawer = {}
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun withoutABudgetTheHeroAsksForOne() {
        show()
        composeRule.onNodeWithText("Spendable now").assertIsDisplayed()
        composeRule.onNodeWithText("Set a budget", substring = true).assertIsDisplayed()
    }

    @Test
    fun withABudgetTheHeroShowsSafeToSpendToday() = runBlocking {
        repo.updateCategoryBudget("c1", YearMonth.now().toString(), 300.0)
        show()
        composeRule.onNodeWithText("Safe to spend today").assertIsDisplayed()
    }

    @Test
    fun showsTheBalanceStripQuickAddAndWallets() {
        show()
        listOf("Spendable", "Reserved", "Net worth", "Expense", "Income", "Transfer", "My Wallets").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("Cash").assertIsDisplayed()
    }
}
