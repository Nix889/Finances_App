package com.example.myapplication.util

import androidx.compose.ui.graphics.Color
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * App-wide currency display. The chosen currency (Settings > Appearance & format) only changes how
 * amounts are *shown* - stored numbers are never converted. Symbol and fraction digits come from
 * [Currency]; grouping and decimal separators follow the device locale.
 *
 * `MainActivity` calls [set] whenever the setting changes, before the UI below it composes, and
 * provides the settings through a static CompositionLocal so everything recomposes.
 */
object CurrencyConfig {
    @Volatile
    private var format: NumberFormat = build("USD")

    @Volatile
    var code: String = "USD"
        private set

    @Volatile
    var symbol: String = symbolFor("USD")
        private set

    fun set(newCode: String) {
        if (newCode == code) return
        code = newCode
        format = build(newCode)
        symbol = symbolFor(newCode)
    }

    // NumberFormat is not thread-safe; amounts are formatted on the main thread and off it
    // (list search index), so every use is synchronized.
    fun format(amount: Double): String = synchronized(this) { format.format(amount) }

    private fun currencyOrUsd(code: String): Currency =
        runCatching { Currency.getInstance(code) }.getOrElse { Currency.getInstance("USD") }

    private fun build(code: String): NumberFormat {
        val chosen = currencyOrUsd(code)
        return NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
            currency = chosen
            // Setting the currency does not always adjust the digits (e.g. JPY has none, KWD has three).
            if (chosen.defaultFractionDigits >= 0) {
                minimumFractionDigits = chosen.defaultFractionDigits
                maximumFractionDigits = chosen.defaultFractionDigits
            }
        }
    }

    private fun symbolFor(code: String): String = currencyOrUsd(code).getSymbol(Locale.getDefault())
}

fun formatCurrency(amount: Double): String = CurrencyConfig.format(amount)

/** For privacy-mode masking: same visual weight as a real amount, no digits shown. */
val PRIVACY_MASK: String
    get() = CurrencyConfig.symbol + "••••"

fun formatCurrencyOrMask(amount: Double, isPrivacyMode: Boolean): String =
    if (isPrivacyMode) PRIVACY_MASK else formatCurrency(amount)

/**
 * Relative luminance (WCAG) of a hex color, used to decide whether white or dark text/icons
 * are legible on top of a user-picked swatch - several palette colors (yellow, lime, light
 * green) are too light for white-on-top to meet contrast guidelines.
 */
fun readableForegroundOn(backgroundColor: Color): Color {
    fun channel(c: Float): Double {
        val cs = c.toDouble()
        return if (cs <= 0.03928) cs / 12.92 else Math.pow((cs + 0.055) / 1.055, 2.4)
    }
    val luminance = 0.2126 * channel(backgroundColor.red) +
        0.7152 * channel(backgroundColor.green) +
        0.0722 * channel(backgroundColor.blue)
    // Contrast of white text (luminance 1.0) against this background:
    val whiteContrast = (1.0 + 0.05) / (luminance + 0.05)
    return if (whiteContrast >= 3.0) Color.White else Color(0xFF212121)
}
