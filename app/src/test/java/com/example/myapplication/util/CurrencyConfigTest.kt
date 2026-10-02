package com.example.myapplication.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Currency
import java.util.Locale

class CurrencyConfigTest {

    @After
    fun reset() = CurrencyConfig.set("USD")

    @Test
    fun `symbol and mask follow the chosen currency`() {
        CurrencyConfig.set("EUR")
        val expected = Currency.getInstance("EUR").getSymbol(Locale.getDefault())
        assertEquals(expected, CurrencyConfig.symbol)
        assertEquals(expected + "••••", PRIVACY_MASK)
        assertEquals(PRIVACY_MASK, formatCurrencyOrMask(12.0, true))
    }

    @Test
    fun `formatted amount contains the symbol or code and the digits`() {
        CurrencyConfig.set("EUR")
        val text = formatCurrency(1234.5)
        assertTrue(text, text.contains("1") && text.contains("234"))
        assertTrue(text, text.contains(CurrencyConfig.symbol) || text.contains("EUR"))
    }

    @Test
    fun `zero-decimal currencies have no fraction digits`() {
        CurrencyConfig.set("JPY")
        val text = formatCurrency(1500.0)
        assertTrue(text, !text.contains(".") || text.substringAfterLast('.').none { it.isDigit() })
    }

    @Test
    fun `unknown code falls back to USD instead of crashing`() {
        CurrencyConfig.set("???")
        val text = formatCurrency(1.0)
        assertTrue(text, text.isNotEmpty())
    }

    @Test
    fun `formatting is safe from several threads`() {
        CurrencyConfig.set("USD")
        val results = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val threads = (1..8).map { n ->
            Thread { repeat(200) { results.add(formatCurrency(n * 1.5)) } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(1600, results.size)
        assertTrue(results.none { it.isEmpty() })
    }
}
