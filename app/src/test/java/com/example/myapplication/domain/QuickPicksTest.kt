package com.example.myapplication.domain

import com.example.myapplication.data.model.FrequentCombo
import com.example.myapplication.data.model.TransactionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickPicksTest {

    private fun combo(category: String, uses: Int = 1, wallet: String = "w1", sub: String? = "s-$category") =
        FrequentCombo(TransactionType.EXPENSE, category, sub, wallet, uses)

    @Test
    fun `the most used combinations come first as suggestions`() = runTest {
        val frequent = MutableStateFlow(listOf(combo("food", 9), combo("bus", 5)))
        val picks = QuickPicks(frequent, MemoryKeyValueStore(), backgroundScope).picks.first { it.isNotEmpty() }
        assertEquals(listOf("food", "bus"), picks.map { it.categoryId })
        assertTrue(picks.none { it.pinned })
    }

    @Test
    fun `a pinned combination goes first and is not repeated`() = runTest {
        val frequent = MutableStateFlow(listOf(combo("food", 9), combo("bus", 5)))
        val quick = QuickPicks(frequent, MemoryKeyValueStore(), backgroundScope)
        val bus = quick.picks.first { it.isNotEmpty() }.last()

        quick.togglePin(bus)

        val picks = quick.picks.first { list -> list.firstOrNull()?.pinned == true }
        assertEquals(listOf("bus", "food"), picks.map { it.categoryId })
        assertEquals(listOf(true, false), picks.map { it.pinned })
    }

    @Test
    fun `a pin survives a restart and can be removed`() = runTest {
        val store = MemoryKeyValueStore()
        val frequent = MutableStateFlow(emptyList<FrequentCombo>())
        val first = QuickPicks(frequent, store, backgroundScope)
        first.togglePin(QuickPick(TransactionType.INCOME, "salary", null, "w2", pinned = false))

        val second = QuickPicks(frequent, store, backgroundScope)
        val pick = second.picks.first { it.isNotEmpty() }.single()
        assertEquals(TransactionType.INCOME, pick.type)
        assertEquals("salary", pick.categoryId)
        assertEquals(null, pick.subCategoryId)
        assertEquals("w2", pick.walletId)
        assertTrue(pick.pinned)

        second.togglePin(pick)
        assertTrue(second.picks.first { it.isEmpty() }.isEmpty())
        assertFalse(QuickPicks(frequent, store, backgroundScope).picks.value.any())
    }

    @Test
    fun `no more than eight shortcuts are offered`() = runTest {
        val frequent = MutableStateFlow((1..12).map { combo("c$it", 20 - it) })
        val picks = QuickPicks(frequent, MemoryKeyValueStore(), backgroundScope).picks.first { it.isNotEmpty() }
        assertEquals(8, picks.size)
    }
}
