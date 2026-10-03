package com.example.myapplication.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PeriodPresetTest {

    private val today = LocalDate.of(2026, 10, 2)
    private val oct = YearMonth.of(2026, 10)

    @Test
    fun `month preset is the anchor month`() {
        assertEquals(Period.Month(oct), resolvePeriod(PeriodPreset.MONTH, oct, today))
    }

    @Test
    fun `n month presets end at the anchor`() {
        assertEquals(Period.MonthRange(YearMonth.of(2026, 8), oct), resolvePeriod(PeriodPreset.LAST_3, oct, today))
        assertEquals(Period.MonthRange(YearMonth.of(2026, 5), oct), resolvePeriod(PeriodPreset.LAST_6, oct, today))
        assertEquals(Period.MonthRange(YearMonth.of(2025, 11), oct), resolvePeriod(PeriodPreset.LAST_12, oct, today))
    }

    @Test
    fun `n month presets cross a year boundary`() {
        val feb = YearMonth.of(2026, 2)
        val p = resolvePeriod(PeriodPreset.LAST_3, feb, today) as Period.MonthRange
        assertEquals(YearMonth.of(2025, 12), p.start)
        assertEquals(feb, p.end)
        assertEquals(3, p.months().size)
    }

    @Test
    fun `year to date runs up to today in the running year and covers past years fully`() {
        assertEquals(Period.YearToDate(2026, today), resolvePeriod(PeriodPreset.YEAR_TO_DATE, oct, today))
        assertEquals(
            Period.YearToDate(2025, LocalDate.of(2025, 12, 31)),
            resolvePeriod(PeriodPreset.YEAR_TO_DATE, YearMonth.of(2025, 3), today)
        )
        assertEquals(
            Period.YearToDate(2027, LocalDate.of(2027, 12, 31)),
            resolvePeriod(PeriodPreset.YEAR_TO_DATE, YearMonth.of(2027, 1), today)
        )
    }

    @Test
    fun `year preset is the calendar year of the anchor`() {
        assertEquals(Period.Year(2025), resolvePeriod(PeriodPreset.YEAR, YearMonth.of(2025, 7), today))
    }

    @Test
    fun `step sizes match what the chips mean`() {
        assertEquals(1L, PeriodPreset.MONTH.stepMonths)
        assertEquals(1L, PeriodPreset.LAST_6.stepMonths)
        assertEquals(12L, PeriodPreset.YEAR.stepMonths)
        assertEquals(12L, PeriodPreset.YEAR_TO_DATE.stepMonths)
    }

    @Test
    fun `tokens round trip for every period type`() {
        val periods = listOf(
            Period.Month(YearMonth.of(2026, 3)),
            Period.MonthRange(YearMonth.of(2025, 11), YearMonth.of(2026, 2)),
            Period.Year(2024),
            Period.YearToDate(2026, LocalDate.of(2026, 10, 2))
        )
        periods.forEach { assertEquals(it, parsePeriodToken(it.toToken())) }
    }

    @Test
    fun `tokens contain nothing that needs escaping in a route`() {
        val token = Period.YearToDate(2026, today).toToken()
        assertEquals("ytd_2026_2026-10-02", token)
        assertEquals(false, token.any { it == '/' || it == '?' || it == '&' || it == '=' || it == ' ' })
    }

    @Test
    fun `malformed tokens parse to null`() {
        assertNull(parsePeriodToken(null))
        assertNull(parsePeriodToken(""))
        assertNull(parsePeriodToken("x_2026"))
        assertNull(parsePeriodToken("m_not-a-month"))
        assertNull(parsePeriodToken("y_abc"))
        assertNull(parsePeriodToken("r_2026-01"))
        assertNull(parsePeriodToken("ytd_2025_2026-10-02"))
    }

    @Test
    fun `a range token written backwards still gives a valid range`() {
        assertEquals(
            Period.MonthRange(YearMonth.of(2026, 1), YearMonth.of(2026, 4)),
            parsePeriodToken("r_2026-04_2026-01")
        )
    }

    @Test
    fun `labels are readable`() {
        assertEquals("2026", Period.Year(2026).label())
        assertEquals("2026 to date", Period.YearToDate(2026, today).label())
    }
}
