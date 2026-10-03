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
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.WalletHistoryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalletHistoryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun show(walletId: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        composeRule.setContent {
            WalletHistoryScreen(
                walletId = walletId,
                viewModel = testContainer(context, repo).createViewModel<WalletHistoryViewModel>(),
                onNavigateBack = {},
                onAddTransactions = { _, _ -> }
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun showsTheWalletsStartingBalanceAndHowHistoryWorks() = runBlocking {
        repo.addWallet(Wallet("A", "Cash", "#000", "Wallet", 0L, 0.0, false), 100.0)
        show("A")
        composeRule.onNodeWithText("Balance history", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Starting balance", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Add starting balance").assertIsDisplayed()
    }

    @Test
    fun anUnsettledDifferenceOffersToSettleIt() = runBlocking {
        repo.addWallet(Wallet("A", "Cash", "#000", "Wallet", 0L, 0.0, false), 100.0)
        // The first checkpoint sits in 1970 (creation timestamp 0); assert a very different balance later.
        repo.setBalanceCheckpoint("A", "2026-03", 500.0)
        show("A")
        composeRule.onNodeWithText("Untracked difference", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Settle as adjustment").assertIsDisplayed()
        composeRule.onNodeWithText("Settle as adjustment").performClick()
        composeRule.waitForIdle()
    }
}
