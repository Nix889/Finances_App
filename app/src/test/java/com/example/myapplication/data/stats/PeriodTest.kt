package com.example.myapplication.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class PeriodTest {

    private val utc = ZoneOffset.UTC

    private fun millis(date: LocalDate, zone: ZoneId = utc) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `month bounds are start inclusive and next month start exclusive`() {
        val (start, end) = Period.Month(YearMonth.of(2026, 2)).bounds(utc)
        assertEquals(millis(LocalDate.of(2026, 2, 1)), start)
        assertEquals(millis(LocalDate.of(2026, 3, 1)), end)
    }

    @Test
    fun `december rolls over into the next year`() {
        val (start, end) = Period.Month(YearMonth.of(2026, 12)).bounds(utc)
        assertEquals(millis(LocalDate.of(2026, 12, 1)), start)
        assertEquals(millis(LocalDate.of(2027, 1, 1)), end)
    }

    @Test
    fun `range covers both end months`() {
        val p = Period.MonthRange(YearMonth.of(2025, 11), YearMonth.of(2026, 2))
        val (start, end) = p.bounds(utc)
        assertEquals(millis(LocalDate.of(2025, 11, 1)), start)
        assertEquals(millis(LocalDate.of(2026, 3, 1)), end)
        assertEquals(
            listOf(YearMonth.of(2025, 11), YearMonth.of(2025, 12), YearMonth.of(2026, 1), YearMonth.of(2026, 2)),
            p.months()
        )
    }

    @Test
    fun `range of builds a valid range from either order and the constructor rejects inversion`() {
        val a = YearMonth.of(2026, 1)
        val b = YearMonth.of(2026, 4)
        assertEquals(Period.MonthRange(a, b), Period.MonthRange.of(b, a))
        assertEquals(Period.MonthRange(a, b), Period.MonthRange.of(a, b))
        assertThrows(IllegalArgumentException::class.java) { Period.MonthRange(b, a) }
    }

    @Test
    fun `year spans january to december`() {
        val p = Period.Year(2026)
        val (start, end) = p.bounds(utc)
        assertEquals(millis(LocalDate.of(2026, 1, 1)), start)
        assertEquals(millis(LocalDate.of(2027, 1, 1)), end)
        assertEquals(12, p.months().size)
    }

    @Test
    fun `year to date includes the upTo day`() {
        val p = Period.YearToDate(2026, LocalDate.of(2026, 3, 15))
        val (start, end) = p.bounds(utc)
        assertEquals(millis(LocalDate.of(2026, 1, 1)), start)
        assertEquals(millis(LocalDate.of(2026, 3, 16)), end)
        assertEquals(listOf(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 3)), p.months())
    }

    @Test
    fun `year to date must stay inside its year`() {
        assertThrows(IllegalArgumentException::class.java) { Period.YearToDate(2026, LocalDate.of(2027, 1, 1)) }
    }

    @Test
    fun `bounds follow the time zone, including a DST change inside the period`() {
        val zone = ZoneId.of("America/New_York")
        // 2026-03-08 is the spring-forward day: March has 31 days but only 743 hours.
        val (start, end) = Period.Month(YearMonth.of(2026, 3)).bounds(zone)
        assertEquals(millis(LocalDate.of(2026, 3, 1), zone), start)
        assertEquals(millis(LocalDate.of(2026, 4, 1), zone), end)
        assertEquals(743L * 3_600_000L, end - start)
    }

    @Test
    fun `previous period has the same length immediately before`() {
        assertEquals(Period.Month(YearMonth.of(2025, 12)), Period.Month(YearMonth.of(2026, 1)).previous())
        assertEquals(
            Period.MonthRange(YearMonth.of(2025, 10), YearMonth.of(2025, 12)),
            Period.MonthRange(YearMonth.of(2026, 1), YearMonth.of(2026, 3)).previous()
        )
        assertEquals(Period.Year(2025), Period.Year(2026).previous())
        assertEquals(
            Period.YearToDate(2025, LocalDate.of(2025, 3, 15)),
            Period.YearToDate(2026, LocalDate.of(2026, 3, 15)).previous()
        )
    }

    @Test
    fun `year to date on a leap day moves to the last day of february`() {
        assertEquals(
            Period.YearToDate(2027, LocalDate.of(2027, 2, 28)),
            Period.YearToDate(2028, LocalDate.of(2028, 2, 29)).previous()
        )
    }

    @Test
    fun `single month has one month`() {
        assertEquals(listOf(YearMonth.of(2026, 5)), Period.Month(YearMonth.of(2026, 5)).months())
    }
}
