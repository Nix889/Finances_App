package com.example.myapplication.ui.screen

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.settings.AppSettings
import com.example.myapplication.data.settings.KeypadSize
import com.example.myapplication.data.settings.LocalAppSettings
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.TransactionsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class TransactionEntryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TransactionsViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = RoomFinanceRepository(db)
        val month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
        runBlocking {
            val wallet = Wallet(id = "w1", name = "Cash", colorHex = "#4CAF50", iconName = "Wallet")
            val food = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF9800", type = TransactionType.EXPENSE)
            repo.seedInitialData(listOf(wallet), listOf(food), emptyList(), mapOf("w1" to 100.0))
        }
        viewModel = testContainer(context, repo).createViewModel()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun show() {
        composeRule.setContent { TransactionEntryScreen(viewModel = viewModel, onNavigateBack = {}) }
        composeRule.waitForIdle()
    }

    @Test
    fun saveShowsHintUntilAmountEntered() {
        show()
        composeRule.onNodeWithText("Enter an amount").assertIsDisplayed()
    }

    @Test
    fun keypadOpensBelowTheAmountDisplay() {
        show()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        composeRule.waitForIdle()

        val amount = composeRule.onNodeWithContentDescription("Amount, zero dollars").getUnclippedBoundsInRoot()
        val key = composeRule.onNodeWithText("7").getUnclippedBoundsInRoot()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").assertIsDisplayed()
        composeRule.onNodeWithText("7").assertIsDisplayed()
        assertTrue("amount display must end above the keypad", amount.bottom <= key.top)
    }

    @Test
    fun typingOnKeypadUpdatesAmountAndResult() {
        show()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        listOf("7", "+", "3").forEach { composeRule.onNodeWithText(it).performClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Amount, 7 plus 3, equals $10.00").assertIsDisplayed()
    }

    @Test
    fun tappingAmountDropsFocusFromConcept() {
        show()
        composeRule.onNodeWithText("Concept (optional)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Concept (optional)").assertIsNotFocused()
        composeRule.onNodeWithText("7").assertIsDisplayed()
    }

    @Test
    fun addAnotherRevealsBatchNavigation() {
        show()
        composeRule.onNodeWithText("Add another").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Next transaction").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Previous transaction").assertIsDisplayed()
    }

    @Test
    fun keypadKeyHeightFollowsTheSizeSetting() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppSettings provides AppSettings(keypadSize = KeypadSize.LARGE)) {
                TransactionEntryScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("7").assertHeightIsEqualTo(56.dp)
    }

    @Test
    fun landscapeShowsAmountAndConfirmTogetherInTheRail() {
        val landscape = android.content.res.Configuration(
            androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>().resources.configuration
        ).apply {
            screenWidthDp = 800
            screenHeightDp = 360
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides landscape) {
                TransactionEntryScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").assertIsDisplayed()
        composeRule.onNodeWithText("Confirm").assertIsDisplayed()
    }

    // ---- saving pots -------------------------------------------------------------------------

    private fun seedSavingsWorld() = runBlocking {
        val repo = RoomFinanceRepository(db)
        val month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
        repo.addWallet(Wallet("v", "Vault", "#000", "Wallet", 0L, 0.0, true), 1000.0)
        repo.saveSavingPot(com.example.myapplication.data.model.SavingPot(id = "p1", name = "Trip", walletId = "v"))
        repo.addSavingEntry(com.example.myapplication.data.model.SavingEntry(potId = "p1", amount = 900.0, monthYear = month))
    }

    @Test
    fun spendingReservedMoneyAsksWhichPotToTakeFrom() {
        seedSavingsWorld()
        show()
        composeRule.onNodeWithText("Vault", substring = true).performClick()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        listOf("5", "0", "0").forEach { composeRule.onNodeWithText(it).performClick() }
        composeRule.waitForIdle()
        // balance 1000, 900 reserved, spending 500 dips 400 into the pot
        composeRule.onNodeWithText("Take from which pot?").assertIsDisplayed()
    }

    @Test
    fun spendingOnlyUnreservedMoneyShowsNoPotQuestion() {
        seedSavingsWorld()
        show()
        composeRule.onNodeWithText("Vault", substring = true).performClick()
        composeRule.onNodeWithContentDescription("Amount, zero dollars").performClick()
        listOf("5", "0").forEach { composeRule.onNodeWithText(it).performClick() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Take from which pot?").assertCountEquals(0)
    }
}
