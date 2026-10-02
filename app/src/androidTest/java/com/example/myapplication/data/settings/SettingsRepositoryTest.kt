package com.example.myapplication.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {

    private lateinit var context: Context

    @Before
    fun clear() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun defaultsWhenNothingStored() {
        assertEquals(AppSettings(), SettingsRepository(context).settings.value)
    }

    @Test
    fun valuesSurviveANewRepositoryInstance() {
        val first = SettingsRepository(context)
        first.update {
            it.copy(
                keypadSize = KeypadSize.LARGE, keypadAlignment = KeypadAlignment.LEFT, railSide = RailSide.LEFT,
                hapticsEnabled = false, autoLockMinutes = 15, biometricEnabled = false, privacyOnLaunch = true,
                themeMode = ThemeMode.DARK, dynamicColor = false, currencyCode = "EUR"
            )
        }
        assertEquals(first.settings.value, SettingsRepository(context).settings.value)
    }

    @Test
    fun corruptEnumFallsBackToDefault() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().putString("keypad_size", "HUGE").commit()
        assertEquals(KeypadSize.DEFAULT, SettingsRepository(context).settings.value.keypadSize)
    }

    @Test
    fun settingsAreNotStoredInTheWipedPrefsFile() {
        SettingsRepository(context).update { it.copy(autoLockMinutes = 30) }
        assertEquals(false, context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE).contains("auto_lock_minutes"))
    }
}
