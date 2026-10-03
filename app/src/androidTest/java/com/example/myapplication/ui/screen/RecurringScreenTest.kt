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
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.HomeViewModel
import com.example.myapplication.ui.viewmodel.RecurringViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

/** A due recurring item is only a suggestion: it shows up with Add / Adjust / Skip and nothing is recorded by itself. */
@RunWith(AndroidJUnit4::class)
class RecurringScreenTest {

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
            val rent = Category(id = "c1", name = "Rent", iconName = "Home", colorHex = "#FF9800", type = TransactionType.EXPENSE)
            repo.seedInitialData(listOf(wallet), listOf(rent), emptyList(), mapOf("w1" to 500.0))
            // Started last month on the 1st, so last month's occurrence is always already due.
            repo.saveRecurringRule(
                RecurringRule(
                    id = "r1", amount = 400.0, walletId = "w1", categoryId = "c1", concept = "Flat rent",
                    dayOfMonth = 1, startMonth = YearMonth.now().minusMonths(1).toString()
                )
            )
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun recurringScreenListsWhatIsDueWithItsThreeChoices() {
        val viewModel = testContainer(ApplicationProvider.getApplicationContext(), repo).createViewModel<RecurringViewModel>()
        composeRule.setContent { RecurringScreen(viewModel = viewModel, onOpenDrawer = {}) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Due now").assertIsDisplayed()
        composeRule.onNodeWithText("Add").assertIsDisplayed()
        composeRule.onNodeWithText("Adjust").assertIsDisplayed()
        composeRule.onNodeWithText("Skip").assertIsDisplayed()
    }

    @Test
    fun homeShowsTheDueCard() {
        val viewModel = testContainer(ApplicationProvider.getApplicationContext(), repo).createViewModel<HomeViewModel>()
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

        composeRule.onNodeWithText("Due").assertIsDisplayed()
        composeRule.onNodeWithText("Flat rent").assertIsDisplayed()
    }
}
