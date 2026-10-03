package com.example.myapplication.data.stats

import java.time.LocalDate
import java.time.YearMonth

/**
 * The period chips on the Statistics screen. The month on screen (shared with Home and Transactions)
 * is the *anchor*: "3M" is the three months ending at it, "Year" is its calendar year.
 */
enum class PeriodPreset(val label: String, val months: Int?, val stepMonths: Long) {
    MONTH("Month", 1, 1),
    LAST_3("3M", 3, 1),
    LAST_6("6M", 6, 1),
    LAST_12("12M", 12, 1),
    YEAR_TO_DATE("YTD", null, 12),
    YEAR("Year", null, 12)
}

/** The [Period] a preset stands for when [anchor] is the month on screen and [today] is the current date. */
fun resolvePeriod(preset: PeriodPreset, anchor: YearMonth, today: LocalDate = LocalDate.now()): Period = when (preset) {
    PeriodPreset.MONTH -> Period.Month(anchor)
    PeriodPreset.LAST_3, PeriodPreset.LAST_6, PeriodPreset.LAST_12 ->
        Period.MonthRange(anchor.minusMonths((preset.months!! - 1).toLong()), anchor)
    PeriodPreset.YEAR -> Period.Year(anchor.year)
    // Year to date up to today for the running year, the whole year for any other year.
    PeriodPreset.YEAR_TO_DATE -> Period.YearToDate(
        anchor.year,
        if (anchor.year == today.year) today else LocalDate.of(anchor.year, 12, 31)
    )
}

/** Human label of a period for headers: "Mar 2026", "Jan - Jun 2026", "2026", "2026 to date". */
fun Period.label(): String {
    val month = java.time.format.DateTimeFormatter.ofPattern("MMM yyyy")
    return when (this) {
        is Period.Month -> this.month.format(month)
        is Period.MonthRange -> "${start.format(month)} - ${end.format(month)}"
        is Period.Year -> year.toString()
        is Period.YearToDate -> "$year to date"
    }
}

/** A compact, route-safe text form of a period, e.g. `m_2026-03`, `r_2026-01_2026-06`, `y_2026`, `ytd_2026_2026-10-02`. */
fun Period.toToken(): String = when (this) {
    is Period.Month -> "m_$month"
    is Period.MonthRange -> "r_${start}_$end"
    is Period.Year -> "y_$year"
    is Period.YearToDate -> "ytd_${year}_$upTo"
}

/** Inverse of [toToken]; null for anything malformed. */
fun parsePeriodToken(token: String?): Period? = runCatching {
    val parts = token?.split('_') ?: return null
    when (parts[0]) {
        "m" -> Period.Month(YearMonth.parse(parts[1]))
        "r" -> Period.MonthRange.of(YearMonth.parse(parts[1]), YearMonth.parse(parts[2]))
        "y" -> Period.Year(parts[1].toInt())
        "ytd" -> Period.YearToDate(parts[1].toInt(), LocalDate.parse(parts[2]))
        else -> null
    }
}.getOrNull()
