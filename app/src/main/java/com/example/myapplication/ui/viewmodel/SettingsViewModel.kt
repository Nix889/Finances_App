package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.settings.AppSettings
import com.example.myapplication.data.settings.SettingsRepository
import kotlinx.coroutines.flow.StateFlow

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    val settings: StateFlow<AppSettings> = repository.settings
    fun update(transform: (AppSettings) -> AppSettings) = repository.update(transform)
}
