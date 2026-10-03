package com.example.myapplication.ui.screen

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.StatisticsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatisticsScreenTest {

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
            repo.seedInitialData(listOf(wallet), listOf(food), emptyList(), mapOf("w1" to 100.0))
            repo.insertTransaction(
                Transaction(
                    amount = 25.0, note = "", dateTimestamp = System.currentTimeMillis(), categoryId = "c1",
                    walletId = "w1", type = TransactionType.EXPENSE, concept = "Lunch"
                )
            )
        }
    }

    @After
    fun tearDown() = db.close()

    private fun show() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = testContainer(context, repo).createViewModel<StatisticsViewModel>()
        composeRule.setContent { StatisticsScreen(viewModel = viewModel) }
        composeRule.waitForIdle()
    }

    @Test
    fun showsThePresetChipsAndTheFourTabs() {
        show()
        listOf("Month", "3M", "6M", "12M", "YTD", "Year").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        listOf("Overview", "Spending", "Budgets", "Trends").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun spendingTabListsTheCategoryAndTrendsExplainsShortPeriods() {
        show()
        composeRule.onNodeWithText("Spending").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Food").assertIsDisplayed()
        composeRule.onNodeWithText("Trends").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose 3M", substring = true).assertIsDisplayed()
    }

    @Test
    fun budgetsTabPointsToCategoriesWhenNoBudgetIsSet() {
        show()
        composeRule.onNodeWithText("Budgets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No budgets for this period").assertIsDisplayed()
        composeRule.onNodeWithText("Open Categories").assertIsDisplayed()
    }

    @Test
    fun drillDownListsTheMatchingTransactionsAndNamesTheFilter() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = testContainer(context, repo).createViewModel<com.example.myapplication.ui.viewmodel.PeriodTransactionsViewModel>()
        composeRule.setContent {
            PeriodTransactionsScreen(
                period = com.example.myapplication.data.stats.Period.Month(java.time.YearMonth.now()),
                filter = com.example.myapplication.data.stats.PeriodFilter(categoryId = "c1", type = "EXPENSE"),
                viewModel = viewModel,
                onNavigateBack = {},
                onEditTransaction = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Food · Expense").assertIsDisplayed()
        composeRule.onNodeWithText("Lunch", substring = true).assertIsDisplayed()
    }
}
