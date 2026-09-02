package com.example.myapplication.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Single canonical rounding helper for monetary amounts. Every place in the app that
 * rounds a [Double] amount to cents should go through this function rather than
 * re-implementing rounding locally - a `Math.round(x * 100.0) / 100.0` and a
 * `BigDecimal`-based round can disagree on the same input, which previously caused
 * two different parts of the app to compute two different "correct" balances.
 */
fun Double.round(decimals: Int = 2): Double {
    return if (this.isNaN() || this.isInfinite()) 0.0
    else BigDecimal(this.toString()).setScale(decimals, RoundingMode.HALF_UP).toDouble()
}
