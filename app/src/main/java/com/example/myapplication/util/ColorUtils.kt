package com.example.myapplication.util

import androidx.compose.ui.graphics.Color

/**
 * Parses `#RRGGBB` or `#AARRGGBB` (the `#` is optional). Returns null for anything else, so a bad
 * value from an imported backup can never crash the UI.
 */
fun parseHexColorOrNull(hex: String): Color? {
    val digits = hex.trim().removePrefix("#")
    if (digits.length != 6 && digits.length != 8) return null
    val value = digits.toLongOrNull(16) ?: return null
    if (digits.any { Character.digit(it, 16) < 0 }) return null
    val argb = if (digits.length == 6) 0xFF000000L or value else value
    return Color(argb.toInt())
}

fun colorFromHex(hex: String?, fallback: Color = Color.Gray): Color =
    hex?.let { parseHexColorOrNull(it) } ?: fallback
