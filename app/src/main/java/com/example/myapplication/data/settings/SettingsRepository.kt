package com.example.myapplication.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SharedPreferences-backed settings. Lives in its own file ("app_settings") so a full app reset
 * (which clears "finance_prefs") does not silently change the user's preferences.
 */
class SettingsRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        write(next)
    }

    private fun read(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            keypadSize = enumOf(KEY_KEYPAD_SIZE, d.keypadSize),
            keypadAlignment = enumOf(KEY_KEYPAD_ALIGNMENT, d.keypadAlignment),
            railSide = enumOf(KEY_RAIL_SIDE, d.railSide),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, d.hapticsEnabled),
            autoLockMinutes = prefs.getInt(KEY_AUTO_LOCK, d.autoLockMinutes),
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC, d.biometricEnabled),
            privacyOnLaunch = prefs.getBoolean(KEY_PRIVACY_LAUNCH, d.privacyOnLaunch),
            privacySmallAmount = prefs.getFloat(KEY_PRIVACY_SMALL, d.privacySmallAmount.toFloat()).toDouble(),
            themeMode = enumOf(KEY_THEME, d.themeMode),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC, d.dynamicColor),
            currencyCode = prefs.getString(KEY_CURRENCY, d.currencyCode) ?: d.currencyCode
        )
    }

    private fun write(s: AppSettings) {
        prefs.edit()
            .putString(KEY_KEYPAD_SIZE, s.keypadSize.name)
            .putString(KEY_KEYPAD_ALIGNMENT, s.keypadAlignment.name)
            .putString(KEY_RAIL_SIDE, s.railSide.name)
            .putBoolean(KEY_HAPTICS, s.hapticsEnabled)
            .putInt(KEY_AUTO_LOCK, s.autoLockMinutes)
            .putBoolean(KEY_BIOMETRIC, s.biometricEnabled)
            .putBoolean(KEY_PRIVACY_LAUNCH, s.privacyOnLaunch)
            .putFloat(KEY_PRIVACY_SMALL, s.privacySmallAmount.toFloat())
            .putString(KEY_THEME, s.themeMode.name)
            .putBoolean(KEY_DYNAMIC, s.dynamicColor)
            .putString(KEY_CURRENCY, s.currencyCode)
            .apply()
    }

    private inline fun <reified E : Enum<E>> enumOf(key: String, default: E): E =
        prefs.getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        const val FILE = "app_settings"
        const val KEY_KEYPAD_SIZE = "keypad_size"
        const val KEY_KEYPAD_ALIGNMENT = "keypad_alignment"
        const val KEY_RAIL_SIDE = "rail_side"
        const val KEY_HAPTICS = "haptics"
        const val KEY_AUTO_LOCK = "auto_lock_minutes"
        const val KEY_BIOMETRIC = "biometric_enabled"
        const val KEY_PRIVACY_LAUNCH = "privacy_on_launch"
        const val KEY_PRIVACY_SMALL = "privacy_small_amount"
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_CURRENCY = "currency_code"
    }
}
