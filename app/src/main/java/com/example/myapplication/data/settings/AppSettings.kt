package com.example.myapplication.data.settings

import androidx.compose.runtime.staticCompositionLocalOf

/** Keypad size presets for the amount keypad. */
enum class KeypadSize(val label: String, val keyHeightDp: Int, val fontSp: Int) {
    COMPACT("Compact", 40, 18),
    DEFAULT("Default", 46, 20),
    LARGE("Large", 56, 24)
}

/** Where the keypad sits on narrow (portrait) screens. */
enum class KeypadAlignment(val label: String) { FULL("Full width"), LEFT("Left"), RIGHT("Right") }

/** Which side the amount/confirm rail takes in landscape / tablet layouts. */
enum class RailSide(val label: String) { LEFT("Left"), RIGHT("Right") }

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Largest expense Privacy Mode still shows, to choose from in Settings; 0 hides every transaction. */
val PRIVACY_SMALL_AMOUNT_CHOICES = listOf(0.0, 10.0, 20.0, 50.0, 100.0, 200.0)

/** Minutes of background time before the app locks again; 0 locks immediately. */
val AUTO_LOCK_CHOICES_MINUTES = listOf(0, 1, 5, 15, 30)

data class AppSettings(
    // Transaction entry
    val keypadSize: KeypadSize = KeypadSize.DEFAULT,
    val keypadAlignment: KeypadAlignment = KeypadAlignment.FULL,
    val railSide: RailSide = RailSide.RIGHT,
    val hapticsEnabled: Boolean = true,
    // Security & privacy
    val autoLockMinutes: Int = 5,
    val biometricEnabled: Boolean = true,
    val privacyOnLaunch: Boolean = false,
    /** In Privacy Mode an expense of up to this amount stays visible (balances, income and loans never do). */
    val privacySmallAmount: Double = 50.0,
    // Appearance & format
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val currencyCode: String = "USD"
)

/** Current settings for any composable; provided once at the app root. */
val LocalAppSettings = staticCompositionLocalOf { AppSettings() }
