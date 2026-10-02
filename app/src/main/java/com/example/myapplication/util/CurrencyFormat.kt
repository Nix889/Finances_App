package com.example.myapplication.util

import androidx.compose.ui.graphics.Color
import java.text.NumberFormat
import java.util.Locale

// The app has no per-user currency setting yet, so this pins USD formatting explicitly
// rather than following the device locale (which would silently relabel amounts with a
// different currency symbol without converting the underlying numbers). One shared
// formatter replaces the ad-hoc "$" + String.format(...) calls that were scattered - and
// inconsistent (Locale.US vs Locale.getDefault()) - across nearly every screen.
private val usdFormat: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)

// NumberFormat is not thread-safe and amounts are now also formatted off the main thread (list search index).
fun formatCurrency(amount: Double): String = synchronized(usdFormat) { usdFormat.format(amount) }

/** For privacy-mode masking: same visual weight as a real amount, no digits shown. */
const val PRIVACY_MASK = "$••••"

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
