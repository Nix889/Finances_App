package com.example.myapplication.data.stats

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * A span of whole days that statistics are computed over. Pure `java.time`, no Android.
 *
 * Periods resolve to `[startMillis, endMillis)` in a time zone ([bounds]), which is what the SQL
 * aggregates filter on, so DST changes and year boundaries are handled by `java.time` rather than
 * by string comparison on `monthYear`.
 */
sealed interface Period {
    /** First day of the period. */
    val startDate: LocalDate

    /** The day after the period's last day. */
    val endExclusiveDate: LocalDate

    /** One calendar month. */
    data class Month(val month: YearMonth) : Period {
        override val startDate: LocalDate get() = month.atDay(1)
        override val endExclusiveDate: LocalDate get() = month.plusMonths(1).atDay(1)
    }

    /** From [start] to [end], both months inclusive. Use [of] to accept the ends in any order. */
    data class MonthRange(val start: YearMonth, val end: YearMonth) : Period {
        init {
            require(start <= end) { "start $start is after end $end" }
        }

        override val startDate: LocalDate get() = start.atDay(1)
        override val endExclusiveDate: LocalDate get() = end.plusMonths(1).atDay(1)

        companion object {
            /** A range from the earlier to the later of [a] and [b], so it can never be inverted. */
            fun of(a: YearMonth, b: YearMonth): MonthRange = if (a <= b) MonthRange(a, b) else MonthRange(b, a)
        }
    }

    /** A calendar year, 1 January to 31 December. */
    data class Year(val year: Int) : Period {
        override val startDate: LocalDate get() = LocalDate.of(year, 1, 1)
        override val endExclusiveDate: LocalDate get() = LocalDate.of(year + 1, 1, 1)
    }

    /** 1 January of [year] up to and including [upTo]. */
    data class YearToDate(val year: Int, val upTo: LocalDate) : Period {
        init {
            require(upTo.year == year) { "upTo $upTo is not in $year" }
        }

        override val startDate: LocalDate get() = LocalDate.of(year, 1, 1)
        override val endExclusiveDate: LocalDate get() = upTo.plusDays(1)
    }

    /** Epoch milliseconds of the period: start inclusive, end exclusive. */
    fun bounds(zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
        startDate.atStartOfDay(zone).toInstant().toEpochMilli() to
            endExclusiveDate.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Every calendar month the period touches, oldest first. */
    fun months(): List<YearMonth> {
        val first = YearMonth.from(startDate)
        val last = YearMonth.from(endExclusiveDate.minusDays(1))
        return generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.toList()
    }

    /**
     * The period immediately before this one with the same length: a month -> the month before; a
     * range of N months -> the N months before it; a year -> the previous year; year-to-date -> the
     * same span of the previous year.
     */
    fun previous(): Period = when (this) {
        is Month -> Month(month.minusMonths(1))
        is MonthRange -> {
            val length = months().size.toLong()
            MonthRange(start.minusMonths(length), end.minusMonths(length))
        }
        is Year -> Year(year - 1)
        is YearToDate -> YearToDate(year - 1, upTo.minusYears(1))
    }
}
