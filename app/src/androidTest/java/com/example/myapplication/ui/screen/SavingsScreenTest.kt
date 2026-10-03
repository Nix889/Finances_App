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
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.ui.viewmodel.SavingsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class SavingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository
    private val month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun show() {
        composeRule.setContent {
            SavingGoalsScreen(viewModel = testContainer(ApplicationProvider.getApplicationContext<Context>(), repo).createViewModel<SavingsViewModel>(), onOpenDrawer = {}, onNavigateToWallets = {})
        }
        composeRule.waitForIdle()
    }

    @Test
    fun withoutASavingsWalletTheScreenExplainsHowToCreateOne() = runBlocking {
        repo.addWallet(Wallet("W", "Cash", "#000", "Wallet", 0L, 0.0, false), 100.0)
        show()
        composeRule.onNodeWithText("No savings wallet yet.").assertIsDisplayed()
        composeRule.onNodeWithText("Open Wallets").assertIsDisplayed()
    }

    @Test
    fun goalPotShowsProgressAndReachedState() = runBlocking {
        repo.addWallet(Wallet("S", "Vault", "#000", "Wallet", 0L, 0.0, true), 1000.0)
        repo.saveSavingPot(SavingPot(id = "p1", name = "Trip", kind = PotKind.GOAL, targetAmount = 500.0, walletId = "S"))
        repo.addSavingEntry(SavingEntry(potId = "p1", amount = 500.0, monthYear = month, source = EntrySource.ALLOCATION))
        show()
        composeRule.onNodeWithText("Trip").assertIsDisplayed()
        composeRule.onNodeWithText("Reached").assertIsDisplayed()
    }

    @Test
    fun openPotDetailShowsHistory() = runBlocking {
        repo.addWallet(Wallet("S", "Vault", "#000", "Wallet", 0L, 0.0, true), 1000.0)
        repo.saveSavingPot(SavingPot(id = "p1", name = "Rainy day", kind = PotKind.OPEN, walletId = "S"))
        repo.addSavingEntry(SavingEntry(potId = "p1", amount = 120.0, monthYear = month, note = "first deposit"))
        show()
        composeRule.onNodeWithText("Rainy day").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Reserved").assertIsDisplayed()
    }
}
